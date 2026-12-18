package com.termux.app.wayland;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.store.InstalledPackageVersion;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;

/**
 * Whether the patched {@code libEGL_mesa.so.0} that tlstore's {@code mesa-wayland-egl} item
 * installs can be used. The item puts the library and a {@code MESA_VERSION} line (the Termux
 * {@code mesa} package version it was built from) in {@link #DIR_PATH}; it is used only while
 * that version names the same Mesa release as the installed one: the {@code Version:} of package
 * {@code mesa} in dpkg's status file, else the {@code %VERSION%} of the pacman local database
 * entry whose {@code %NAME%} is {@code mesa}. Only the upstream release is compared (epoch and
 * package revision dropped): the library must match Mesa's release, while the package revision
 * differs between package managers ({@code 26.3.1-0} on pacman, {@code 26.3.1-1} on apt).
 * {@link #resolve} is pure; {@link #check} reads the files.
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
        return resolveVersion(libPresent, overlayVersion, mesa, libDir, null);
    }

    /** As above; {@code vulkanIcd} is the overlay's Turnip ICD file when it has one. */
    @NonNull
    public static Answer resolveVersion(boolean libPresent, @Nullable String overlayVersion,
                                        @Nullable String mesa, @NonNull String libDir,
                                        @Nullable String vulkanIcd) {
        String overlay = firstLine(overlayVersion);
        if (!libPresent || overlay.isEmpty()) return new Answer(State.MISSING, null, null, null);
        if (mesa == null) return new Answer(State.NO_MESA, null, overlay, null);
        if (!upstreamVersion(mesa).equals(upstreamVersion(overlay))) return new Answer(State.MISMATCH, null, overlay, mesa);
        return new Answer(State.USE, libDir, overlay, mesa, vulkanIcd);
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
        return resolveVersion(lib, InstalledPackageVersion.firstLine(new File(dir, "MESA_VERSION")),
            InstalledPackageVersion.installed("mesa"), LIB_DIR_PATH, icd);
    }

    @NonNull
    private static String firstLine(@Nullable String text) {
        if (text == null) return "";
        int nl = text.indexOf('\n');
        return (nl < 0 ? text : text.substring(0, nl)).trim();
    }
}
