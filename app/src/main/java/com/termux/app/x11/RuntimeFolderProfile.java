package com.termux.app.x11;

import androidx.annotation.NonNull;

import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.IOException;

/**
 * The one runtime folder every shell shares (ADR 0036): {@code XDG_RUNTIME_DIR} defaults to the
 * prefix's tmp folder. The prefix's shells get it from the environment file
 * ({@link ShellEnvironment}); the scripts the launcher starts itself begin with
 * {@link #prefixLaunchBlock()}. Every text fills the variable only when it is empty, so a user's
 * own value stays. Inside a proot-distro container the same rule gives a private folder of its
 * own, the one a container's desktop is started with, written into each container with its
 * display profile ({@link DistroDisplayProfile#refreshInstalled}).
 */
public final class RuntimeFolderProfile {

    /** The sh file, relative to a container's rootfs. */
    public static final String SH_PATH = "etc/profile.d/termux-launcher-runtime.sh";
    /**
     * A container's folder, as its shell reads it: under the container's own tmp, private to it.
     * A container's desktop is started with this same value.
     */
    public static final String CONTAINER_FOLDER = "${TMPDIR:-/tmp}/termux-x11-runtime";

    private static final String MARKER = "# written by termux-launcher";

    private RuntimeFolderProfile() {}

    /** A container's sh text: its own private folder, made when the login shell starts. */
    @NonNull
    public static String containerSh() {
        return MARKER + " for the runtime folder; it rewrites this file.\n"
            + "# A login shell here gets a private XDG_RUNTIME_DIR; one you set yourself is kept.\n"
            + "if [ -z \"${XDG_RUNTIME_DIR:-}\" ]; then\n"
            + "    XDG_RUNTIME_DIR=\"" + CONTAINER_FOLDER + "\"\n"
            + "    export XDG_RUNTIME_DIR\n"
            + "    mkdir -p \"$XDG_RUNTIME_DIR\" && chmod 700 \"$XDG_RUNTIME_DIR\"\n"
            + "fi\n";
    }

    /** The sh lines without the comments: what a script the launcher starts begins with. */
    @NonNull
    public static String prefixLaunchBlock() {
        return prefixLaunchBlock(TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH);
    }

    @NonNull
    static String prefixLaunchBlock(@NonNull String prefixTmp) {
        return "if [ -z \"${XDG_RUNTIME_DIR:-}\" ]; then\n"
            + "    XDG_RUNTIME_DIR=\"${TMPDIR:-" + prefixTmp + "}\"\n"
            + "    export XDG_RUNTIME_DIR\n"
            + "fi\n";
    }

    /** One container's file. */
    static void writeContainer(@NonNull File rootfs) throws IOException {
        DistroDisplayProfile.write(rootfs, SH_PATH, containerSh());
    }
}
