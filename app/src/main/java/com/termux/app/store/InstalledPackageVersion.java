package com.termux.app.store;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The installed version of a Termux package, for the tlstore overlays that patch one library of a
 * package and must match its release ({@code mesa-wayland-egl}, {@code pulse-aaudio-sink}): the
 * {@code Version:} in dpkg's status file, else the {@code %VERSION%} of the pacman local database
 * entry with that {@code %NAME%}. Compare with {@link #upstream}: the package revision differs
 * between package managers ({@code 26.3.1-0} on pacman, {@code 26.3.1-1} on apt).
 */
public final class InstalledPackageVersion {

    public static final String DPKG_STATUS_PATH = TermuxConstants.TERMUX_PREFIX_DIR_PATH + "/var/lib/dpkg/status";
    public static final String PACMAN_LOCAL_PATH = TermuxConstants.TERMUX_PREFIX_DIR_PATH + "/var/lib/pacman/local";

    /** What tlstore has installed: {@code name <tab> kind <tab> version <tab> ...} per line. */
    public static final String STORE_STATE_PATH = TermuxConstants.TERMUX_HOME_DIR_PATH + "/.local/share/tlstore/installed.tsv";

    private InstalledPackageVersion() {}

    /** The {@code Version:} of {@code name} in dpkg status text, or null. Tolerant of CRLF and junk. */
    @Nullable
    public static String dpkg(@Nullable String dpkgStatus, @NonNull String name) {
        if (dpkgStatus == null) return null;
        boolean inPackage = false;
        for (String raw : dpkgStatus.split("\n", -1)) {
            String line = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
            if (line.trim().isEmpty()) { inPackage = false; continue; }
            if (line.startsWith("Package:")) {
                inPackage = line.substring("Package:".length()).trim().equals(name);
            } else if (inPackage && line.startsWith("Version:")) {
                String v = line.substring("Version:".length()).trim();
                return v.isEmpty() ? null : v;
            }
        }
        return null;
    }

    /** The {@code %VERSION%} of a pacman {@code desc} whose {@code %NAME%} is exactly {@code name}, or null. */
    @Nullable
    public static String pacman(@Nullable String desc, @NonNull String name) {
        if (desc == null) return null;
        String found = null, version = null, section = null;
        for (String raw : desc.split("\n", -1)) {
            String line = raw.trim();
            if (line.isEmpty()) { section = null; continue; }
            if (line.startsWith("%") && line.endsWith("%")) { section = line; continue; }
            if ("%NAME%".equals(section) && found == null) found = line;
            else if ("%VERSION%".equals(section) && version == null) version = line;
        }
        return name.equals(found) ? version : null;
    }

    /** The version without its epoch ({@code N:}) and package revision (from the last {@code -}). */
    @NonNull
    public static String upstream(@NonNull String version) {
        String v = version.trim();
        int colon = v.indexOf(':');
        if (colon >= 0) v = v.substring(colon + 1);
        int dash = v.lastIndexOf('-');
        return dash > 0 ? v.substring(0, dash) : v;
    }

    /** The installed version of {@code name}, or null when neither database has it. Never throws. */
    @Nullable
    public static String installed(@NonNull String name) {
        String v = dpkg(read(new File(DPKG_STATUS_PATH)), name);
        if (v != null) return v;
        try {
            File[] dirs = new File(PACMAN_LOCAL_PATH).listFiles();
            if (dirs == null) return null;
            for (File d : dirs) {
                if (!d.getName().startsWith(name + "-")) continue;
                v = pacman(read(new File(d, "desc")), name);
                if (v != null) return v;
            }
        } catch (RuntimeException e) {
            // unreadable database: treated as not installed
        }
        return null;
    }

    /**
     * Every package fully installed per dpkg's status text (its {@code Status:} ends in
     * {@code installed}, so one removed with its config kept does not count) and per pacman's
     * local database folder names ({@code name-version-release}). Pure.
     */
    @NonNull
    public static java.util.Set<String> installedNames(@Nullable String dpkgStatus, @Nullable String[] pacmanDirs) {
        java.util.Set<String> out = new java.util.HashSet<>();
        if (dpkgStatus != null) {
            String name = null;
            for (String raw : dpkgStatus.split("\n", -1)) {
                String line = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
                if (line.trim().isEmpty()) { name = null; continue; }
                if (line.startsWith("Package:")) name = line.substring("Package:".length()).trim();
                else if (name != null && line.startsWith("Status:")
                    && line.trim().endsWith(" installed")) out.add(name);
            }
        }
        if (pacmanDirs != null) {
            for (String dir : pacmanDirs) {
                int release = dir.lastIndexOf('-');
                int version = release > 0 ? dir.lastIndexOf('-', release - 1) : -1;
                if (version > 0) out.add(dir.substring(0, version));
            }
        }
        return out;
    }

    /** {@link #installedNames(String, String[])} for this prefix. File work; never throws. */
    @NonNull
    public static java.util.Set<String> installedNames() {
        String[] dirs = null;
        try {
            dirs = new File(PACMAN_LOCAL_PATH).list();
        } catch (RuntimeException ignored) {
            // No pacman database: an apt prefix.
        }
        return installedNames(read(new File(DPKG_STATUS_PATH)), dirs);
    }

    /** The version of the tlstore item {@code name} as the store recorded it, or null when it is not installed. */
    @Nullable
    public static String storeItem(@NonNull String name) {
        String text = read(new File(STORE_STATE_PATH));
        if (text == null) return null;
        for (String line : text.split("\n")) {
            String[] fields = line.split("\t", 4);
            if (fields.length >= 3 && fields[0].equals(name) && !fields[2].trim().isEmpty()) return fields[2].trim();
        }
        return null;
    }

    /** The first line of a file, trimmed; null when it cannot be read. */
    @Nullable
    public static String firstLine(@NonNull File file) {
        String text = read(file);
        if (text == null) return null;
        int nl = text.indexOf('\n');
        return (nl < 0 ? text : text.substring(0, nl)).trim();
    }

    @Nullable
    private static String read(@NonNull File file) {
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
