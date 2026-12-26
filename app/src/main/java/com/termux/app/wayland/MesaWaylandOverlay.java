package com.termux.app.wayland;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.store.InstalledPackageVersion;
import com.termux.app.store.TlstoreInstaller;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;

/**
 * Whether the patched {@code libEGL_mesa.so.0} that tlstore's {@code mesa-wayland-egl} item
 * installs can be used. The item puts the library and a {@code MESA_VERSION} line (the Termux
 * {@code mesa} package version it was built from) in {@link #DIR_PATH}. The library loads the
 * driver library named after its own release ({@link #driverLibrary}). An item that carries that
 * one too works beside any installed {@code mesa}, which it still needs for the files that lead
 * apps to Mesa. An older item takes the driver from the installed {@code mesa}, so it is used only
 * while both name the same Mesa release: the {@code Version:} of package {@code mesa} in dpkg's
 * status file, else the {@code %VERSION%} of the pacman local database entry whose
 * {@code %NAME%} is {@code mesa}. Only the upstream release is compared (epoch and package
 * revision dropped): the package revision differs between package managers ({@code 26.3.1-0} on
 * pacman, {@code 26.3.1-1} on apt). {@link #resolve} is pure; {@link #check} reads the files.
 */
public final class MesaWaylandOverlay {

    public static final String ITEM_ID = "mesa-wayland-egl";
    public static final String DIR_PATH = TermuxConstants.TERMUX_PREFIX_DIR_PATH + "/opt/tl-mesa-wayland";
    public static final String LIB_DIR_PATH = DIR_PATH + "/lib";
    /**
     * Turnip built with the same patched Mesa, whose Vulkan WSI hands each frame's finished fence
     * to the Wayland display: the ICD file naming it. Items from before it carry none.
     */
    public static final String VULKAN_ICD_PATH = DIR_PATH + "/share/vulkan/icd.d/freedreno_icd.aarch64.json";

    /** The Mesa release of the store's first item with its own driver library: from it on, any Mesa fits. */
    static final String OWN_DRIVER_SINCE = "26.3.3";

    public enum State { USE, MISSING, MISMATCH, NO_MESA }

    /** One answer; {@link #libDir} only for USE, the versions only where known. */
    public static final class Answer {
        @NonNull public final State state;
        @Nullable public final String libDir;
        @Nullable public final String overlayVersion;
        @Nullable public final String mesaVersion;
        /** The overlay's Turnip ICD file; only for USE, and only when the item carries one. */
        @Nullable public final String vulkanIcd;

        Answer(@NonNull State state, @Nullable String libDir, @Nullable String overlayVersion,
               @Nullable String mesaVersion) {
            this(state, libDir, overlayVersion, mesaVersion, null);
        }

        Answer(@NonNull State state, @Nullable String libDir, @Nullable String overlayVersion,
               @Nullable String mesaVersion, @Nullable String vulkanIcd) {
            this.state = state;
            this.libDir = libDir;
            this.overlayVersion = overlayVersion;
            this.mesaVersion = mesaVersion;
            this.vulkanIcd = vulkanIcd;
        }

        /**
         * This answer without the overlay's Turnip: for a profile that only needs the patched
         * EGL library (the virgl ones, whose software Wayland path draws into lent buffers).
         */
        @NonNull
        public Answer libraryOnly() {
            return vulkanIcd == null ? this : new Answer(state, libDir, overlayVersion, mesaVersion, null);
        }
    }

    private MesaWaylandOverlay() {}

    /**
     * @param libPresent     the overlay's library file exists.
     * @param overlayVersion the text of {@code MESA_VERSION}, or null when absent.
     * @param dpkgStatus     the text of dpkg's status file, or null when unreadable.
     * @param libDir         what USE answers with.
     */
    @NonNull
    public static Answer resolve(boolean libPresent, @Nullable String overlayVersion,
                                 @Nullable String dpkgStatus, @NonNull String libDir) {
        return resolveVersion(libPresent, overlayVersion, mesaVersion(dpkgStatus), libDir);
    }

    /** As {@link #resolve} with the installed Mesa version already found (null when none). */
    @NonNull
    public static Answer resolveVersion(boolean libPresent, @Nullable String overlayVersion,
                                        @Nullable String mesa, @NonNull String libDir) {
        return resolveVersion(libPresent, overlayVersion, false, mesa, libDir, null);
    }

    /**
     * As above; {@code ownDriver} is whether the overlay carries its {@link #driverLibrary}, and
     * {@code vulkanIcd} its Turnip ICD file when it has one.
     */
    @NonNull
    public static Answer resolveVersion(boolean libPresent, @Nullable String overlayVersion,
                                        boolean ownDriver, @Nullable String mesa, @NonNull String libDir,
                                        @Nullable String vulkanIcd) {
        String overlay = firstLine(overlayVersion);
        if (!libPresent || overlay.isEmpty()) return new Answer(State.MISSING, null, null, null);
        if (mesa == null) return new Answer(State.NO_MESA, null, overlay, null);
        if (!ownDriver && !upstreamVersion(mesa).equals(upstreamVersion(overlay)))
            return new Answer(State.MISMATCH, null, overlay, mesa);
        return new Answer(State.USE, libDir, overlay, mesa, vulkanIcd);
    }

    /** The file name of the driver library the overlay's EGL library loads, for its {@code MESA_VERSION}. */
    @NonNull
    static String driverLibrary(@Nullable String overlayVersion) {
        return "libgallium-" + upstreamVersion(firstLine(overlayVersion)) + ".so";
    }

    /**
     * Whether the store's item, listed at {@code listed} (say {@code 26.3.3+tl.7}), would answer USE
     * beside the installed {@code mesa}: any one for an item with its own driver, else the same release.
     */
    public static boolean listedFits(@Nullable String listed, @Nullable String mesa) {
        if (listed == null || mesa == null) return false;
        int plus = listed.indexOf('+');
        String release = upstreamVersion(plus > 0 ? listed.substring(0, plus) : listed);
        return release.equals(upstreamVersion(mesa))
            || release.matches("[0-9]+(\\.[0-9]+)*") && !TlstoreInstaller.isNewerVersion(OWN_DRIVER_SINCE, release);
    }

    /** The {@code Version:} of package {@code mesa} in dpkg status text, or null. */
    @Nullable
    public static String mesaVersion(@Nullable String dpkgStatus) {
        return InstalledPackageVersion.dpkg(dpkgStatus, "mesa");
    }

    /** The version without its epoch and package revision ({@link InstalledPackageVersion#upstream}). */
    @NonNull
    public static String upstreamVersion(@NonNull String version) {
        return InstalledPackageVersion.upstream(version);
    }

    /** The {@code %VERSION%} of a pacman {@code desc} whose {@code %NAME%} is exactly {@code mesa}, or null. */
    @Nullable
    public static String pacmanMesaVersion(@Nullable String desc) {
        return InstalledPackageVersion.pacman(desc, "mesa");
    }

    /** Reads the overlay and package database files. Off the main thread; never throws. */
    @NonNull
    public static Answer check() {
        File dir = new File(DIR_PATH);
        boolean lib = new File(dir, "lib/libEGL_mesa.so.0").isFile();
        String icd = new File(VULKAN_ICD_PATH).isFile() ? VULKAN_ICD_PATH : null;
        String version = InstalledPackageVersion.firstLine(new File(dir, "MESA_VERSION"));
        return resolveVersion(lib, version, new File(LIB_DIR_PATH, driverLibrary(version)).isFile(),
            InstalledPackageVersion.installed("mesa"), LIB_DIR_PATH, icd);
    }

    @NonNull
    private static String firstLine(@Nullable String text) {
        if (text == null) return "";
        int nl = text.indexOf('\n');
        return (nl < 0 ? text : text.substring(0, nl)).trim();
    }
}
