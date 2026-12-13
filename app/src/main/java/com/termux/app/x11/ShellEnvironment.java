package com.termux.app.x11;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The variables every shell on the launcher gets, in one file any shell reads, the way a Linux
 * desktop keeps its session's environment in one place. The launcher writes
 * {@link #FILE_PATH} (one {@code NAME=value} per line, each with what it is for) whenever what
 * shells should get changes; {@code etc/profile.d} (bash, zsh, sh) and fish's {@code conf.d} read
 * it through one POSIX reader ({@link #READER_PATH}, the asset {@link #READER_ASSET}), which then
 * reads the user's own {@code ~/.config/environment.d/*.conf}. The launcher's lines fill a
 * variable only when the shell has none; the user's win, and an empty value of theirs removes the
 * variable. Settings shows the same list ({@code LinuxEnvironmentFragment}); the switches there
 * write {@link #SWITCHES_FILE}, an {@code environment.d} file of the launcher's.
 *
 * <p>The launcher's own terminals get the same values in their process environment as well
 * ({@link X11DisplayServerState}), so a shell that reads no profile has them too.
 * {@code docs/en/Linux_Environment.md} lists these and what apps opened from the app drawer get;
 * {@code EnvironmentVariablesDocumentedTest} keeps that page in step with the code.
 */
public final class ShellEnvironment {

    /** The launcher's variables, relative to the prefix. */
    public static final String FILE_PATH = "etc/termux-launcher/environment";
    /** The reader, relative to the prefix; written from {@link #READER_ASSET}. */
    public static final String READER_PATH = "libexec/termux-launcher/environment";
    public static final String READER_ASSET = "environment/termux-launcher-env.sh";
    /** The hooks that run the reader, relative to the prefix. */
    public static final String SH_HOOK_PATH = "etc/profile.d/termux-launcher-env.sh";
    public static final String FISH_HOOK_PATH = "etc/fish/conf.d/termux-launcher-env.fish";
    /** The user's folder, relative to home, as {@code environment.d} on a Linux desktop. */
    public static final String USER_DIR = ".config/environment.d";
    /** The launcher's file in it: the switches the Environment page turns off. */
    public static final String SWITCHES_FILE = USER_DIR + "/90-termux-launcher.conf";

    static final String MARKER = DistroDisplayProfile.MARKER;

    /** One variable a shell gets: its name, what it is for, and whether a switch turns it off. */
    public static final class Variable {
        @NonNull public final String name;
        /** One plain sentence or two for the file and the docs. */
        @NonNull public final String purpose;
        /** The same, as the Environment page shows it. */
        @StringRes public final int summary;
        /** Turned off on the Environment page (an empty value in {@link #SWITCHES_FILE}). */
        public final boolean switchable;

        Variable(@NonNull String name, @NonNull String purpose, @StringRes int summary, boolean switchable) {
            this.name = name;
            this.purpose = purpose;
            this.summary = summary;
            this.switchable = switchable;
        }
    }

    public static final Variable XDG_RUNTIME_DIR = new Variable("XDG_RUNTIME_DIR",
        "The folder programs keep their sockets in: one for every shell, so programs started from "
            + "different shells find each other (Herdr, the Wayland display).",
        R.string.settings_environment_xdg_runtime_dir, false);
    public static final Variable WAYLAND_DISPLAY = new Variable("WAYLAND_DISPLAY",
        "The launcher's Wayland display, for Linux apps started from a shell. Set while it runs and "
            + "Connect new shells is on (Settings > Workspace > Linux apps > Startup).",
        R.string.settings_environment_wayland_display, false);
    public static final Variable DISPLAY = new Variable("DISPLAY",
        "The X display, for X11 apps started from a shell: X11 Display, or the Wayland display's "
            + "Xwayland. Set while one runs and Connect new shells is on.",
        R.string.settings_environment_display, false);
    public static final Variable MESA_VK_WSI_DEBUG = new Variable("MESA_VK_WSI_DEBUG",
        "sw: Mesa's Vulkan drivers (and OpenGL through Zink) wait for the GPU to finish each frame "
            + "and hand it to the Wayland display through shared memory. Android's GPU drivers cannot "
            + "tell the display when a frame handed over as a GPU buffer is finished, so without it "
            + "the display may show frames half drawn, or almost none of a steady animation. It costs "
            + "a copy of each frame: apps that draw at the screen's rate lose little, an app drawing "
            + "as fast as it can loses its headroom above it (a full-screen GL test: 169 to 92 frames "
            + "a second). Set while the Wayland display runs.",
        R.string.settings_environment_mesa_wsi, true);

    /** Every variable a shell may get, in the file's order. */
    public static final List<Variable> VARIABLES = Collections.unmodifiableList(Arrays.asList(
        XDG_RUNTIME_DIR, WAYLAND_DISPLAY, DISPLAY, MESA_VK_WSI_DEBUG));

    private ShellEnvironment() {}

    /**
     * The launcher's file: {@code XDG_RUNTIME_DIR} always (the prefix's tmp unless {@code TMPDIR}
     * says otherwise), then each of {@code session} ({@code LinuxWindowsEnv#forSession}, what a new
     * terminal gets now) under its purpose; a variable it does not hold now says so as a comment.
     */
    @NonNull
    public static String fileText(@NonNull String prefixTmp, @NonNull Map<String, String> session) {
        StringBuilder out = new StringBuilder();
        out.append(MARKER).append(": the variables every shell on the launcher gets; it rewrites this file.\n")
            .append("#\n")
            .append("# Each line fills its variable only when the shell has none. Your own go in\n")
            .append("# ~/").append(USER_DIR).append("/*.conf, NAME=value, read after this file: yours win,\n")
            .append("# and an empty value of yours (NAME=) removes the variable. New shells read both;\n")
            .append("# Settings > Workspace > Linux apps > Environment shows the same list.\n");
        for (Variable variable : VARIABLES) {
            out.append('\n');
            appendComment(out, variable.name + ": " + variable.purpose);
            String value = variable == XDG_RUNTIME_DIR ? "${TMPDIR:-" + prefixTmp + "}" : session.get(variable.name);
            if (value == null) {
                out.append("# ").append(variable.name).append(" is not set now.\n");
            } else {
                out.append(variable.name).append('=').append(value).append('\n');
            }
        }
        return out.toString();
    }

    /** {@code text} as {@code #} lines no wider than 100 columns. */
    private static void appendComment(@NonNull StringBuilder out, @NonNull String text) {
        StringBuilder line = new StringBuilder("#");
        for (String word : text.split(" ")) {
            if (line.length() + 1 + word.length() > 100) {
                out.append(line).append('\n');
                line = new StringBuilder("#");
            }
            line.append(' ').append(word);
        }
        out.append(line).append('\n');
    }

    /** The reader asset's text for {@code prefix}. */
    @NonNull
    public static String readerText(@NonNull String asset, @NonNull String prefix) {
        return asset.replace("@PREFIX@", prefix);
    }

    /** The {@code profile.d} hook: bash and zsh (through {@code etc/profile}) and sh source it. */
    @NonNull
    public static String shHook(@NonNull String prefix) {
        return MARKER + " for the environment every shell gets; it rewrites this file.\n"
            + "# The variables and what each is for: " + prefix + "/" + FILE_PATH + "\n"
            + "# Your own: ~/" + USER_DIR + "/*.conf\n"
            + "if [ -r \"" + prefix + "/" + READER_PATH + "\" ]; then\n"
            + "    . \"" + prefix + "/" + READER_PATH + "\"\n"
            + "fi\n";
    }

    /** fish's hook: fish reads no {@code profile.d}, so it runs the reader and sources its answer. */
    @NonNull
    public static String fishHook(@NonNull String prefix) {
        return MARKER + " for the environment every shell gets; it rewrites this file.\n"
            + "# The variables and what each is for: " + prefix + "/" + FILE_PATH + "\n"
            + "# Your own: ~/" + USER_DIR + "/*.conf\n"
            + "if test -r \"" + prefix + "/" + READER_PATH + "\"\n"
            + "    \"" + prefix + "/bin/sh\" \"" + prefix + "/" + READER_PATH + "\" --fish | source\n"
            + "end\n";
    }

    /**
     * The switches file with {@code off} turned off (an empty value each), or null when none is:
     * the file is then removed.
     */
    @Nullable
    public static String switchesText(@NonNull List<String> off) {
        if (off.isEmpty()) return null;
        StringBuilder out = new StringBuilder(MARKER)
            .append(" for Settings > Workspace > Linux apps > Environment; it rewrites this file.\n")
            .append("# Each empty value turns off one of the launcher's variables. Put your own in another file.\n");
        for (String name : off) out.append(name).append("=\n");
        return out.toString();
    }

    /** The names {@code switches} (the switches file's text, or null) turns off. */
    @NonNull
    public static List<String> switchedOff(@Nullable String switches) {
        if (switches == null) return Collections.emptyList();
        java.util.ArrayList<String> off = new java.util.ArrayList<>();
        for (String raw : switches.split("\n", -1)) {
            String line = raw.trim();
            if (line.endsWith("=") && !line.startsWith("#")) {
                String name = line.substring(0, line.length() - 1);
                for (Variable variable : VARIABLES) {
                    if (variable.switchable && variable.name.equals(name) && !off.contains(name)) off.add(name);
                }
            }
        }
        return off;
    }
}
