package com.termux.app.wayland;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.x11.X11AppLaunchEnv;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The per-app "Run through X11" row: whether a Linux app that opens in Windows draws through
 * Xwayland or natively. Pure; {@code X11LinuxAppRunner} and {@link LinuxWindowsProot} take the
 * lines from here, the settings page reads and writes {@link Stored}.
 *
 * <p>Automatic is today's environment ({@link LinuxWindowsEnv#forClient}), except for a program on
 * {@link #BUILT_IN_LIST}, which gets On's. On and Off are the user's word and always win.
 */
public final class LinuxAppX11Route {

    /** What the row stores; Automatic is stored as nothing. */
    public enum Stored {
        AUTOMATIC(null), ON("on"), OFF("off");

        @Nullable public final String value;

        Stored(@Nullable String value) {
            this.value = value;
        }

        /** The choice {@code stored} names; anything unknown is Automatic. */
        @NonNull
        public static Stored parse(@Nullable String stored) {
            if (stored == null) return AUTOMATIC;
            String trimmed = stored.trim();
            for (Stored s : values()) {
                if (s.value != null && s.value.equals(trimmed)) return s;
            }
            return AUTOMATIC;
        }
    }

    /** How a launch is set up. */
    public enum Route {
        /** Today's lines: the toolkit picks Wayland or X11 by itself. */
        NATIVE_OR_AUTO,
        /** Pinned to X11 through Xwayland. */
        X11,
        /** Pinned to Wayland. */
        WAYLAND
    }

    /**
     * Chromium-family browsers, by executable name (lower case, basename). They take
     * {@code --ozone-platform=} like Electron does, so every route reaches them through the
     * command ({@link #withOzoneFlag}).
     */
    static final List<String> OZONE_FLAG_BROWSERS = Collections.unmodifiableList(Arrays.asList(
        "chromium", "chromium-browser", "google-chrome", "google-chrome-stable", "brave",
        "brave-browser", "vivaldi", "vivaldi-stable", "microsoft-edge"));

    /**
     * Programs Automatic sends through Xwayland, by executable name (lower case, basename):
     * Electron-based programs, and the Chromium family. Chromium opens natively too (since the
     * smithay patch), but is faster through Xwayland: on a phone, in the same tile, 52 frames a
     * second at 2.6 cores against 37 at 3.0 natively (2026-12-04, two rounds). Off still opens
     * either natively.
     */
    static final List<String> BUILT_IN_LIST;
    static {
        List<String> list = new ArrayList<>(Arrays.asList(
            "electron", "code", "code-oss", "codium", "vscodium", "discord", "obsidian",
            "signal-desktop", "element-desktop", "slack"));
        list.addAll(OZONE_FLAG_BROWSERS);
        BUILT_IN_LIST = Collections.unmodifiableList(list);
    }

    private LinuxAppX11Route() {}

    /** On and Off win; Automatic is X11 for a program on the list and today's lines otherwise. */
    @NonNull
    public static Route resolve(@NonNull Stored stored, boolean onBuiltInList) {
        switch (stored) {
            case ON: return Route.X11;
            case OFF: return Route.WAYLAND;
            default: return onBuiltInList ? Route.X11 : Route.NATIVE_OR_AUTO;
        }
    }

    /** {@link #resolve(Stored, boolean)} for an app whose {@code Exec} line is {@code exec}. */
    @NonNull
    public static Route resolve(@NonNull Stored stored, @Nullable String exec) {
        return resolve(stored, onBuiltInList(exec));
    }

    /**
     * Whether the program an {@code Exec} line runs is on the list: see {@link #programName}.
     */
    public static boolean onBuiltInList(@Nullable String exec) {
        return BUILT_IN_LIST.contains(programName(exec));
    }

    /**
     * {@code exec} for a launch on {@code route}: for an Electron program or a Chromium-family
     * browser and a route of X11 or Wayland, any {@code --ozone-platform=} and
     * {@code --ozone-platform-hint=} word is removed and {@code --ozone-platform=x11} or
     * {@code =wayland} stands right after the program word, before its other arguments. Anything
     * else (Automatic, any other program) comes back unchanged. Newer Electron ignores
     * {@code ELECTRON_OZONE_PLATFORM_HINT}, an explicit flag in an {@code Exec} beats it, and
     * Chromium goes native only with the flag.
     */
    @NonNull
    public static String withOzoneFlag(@NonNull String exec, @NonNull Route route) {
        if (route == Route.NATIVE_OR_AUTO) return exec;
        int[] span = programSpan(exec);
        if (span == null) return exec;
        String name = nameOf(exec, span);
        if (!BUILT_IN_LIST.contains(name) && !OZONE_FLAG_BROWSERS.contains(name)) return exec;
        int regionEnd = span[2];
        StringBuilder out = new StringBuilder(exec.length() + 24);
        out.append(exec, 0, span[1]);
        out.append(route == Route.X11 ? " --ozone-platform=x11" : " --ozone-platform=wayland");
        int i = span[1];
        while (i < regionEnd) {
            int start = i;
            while (i < regionEnd && Character.isWhitespace(exec.charAt(i))) i++;
            if (i >= regionEnd) {
                out.append(exec, start, regionEnd);
                break;
            }
            int end = wordEnd(exec, i, regionEnd);
            if (!isOzoneSwitch(exec.substring(i, end))) out.append(exec, start, end);
            i = end;
        }
        if (regionEnd < exec.length()) {
            // The program sat inside an env -S string: env appends the words after the string to
            // the program's arguments, so an ozone switch there is the program's too.
            int tail = regionEnd;
            char c = exec.charAt(tail);
            if (c == '"' || c == '\'') {
                out.append(c);
                tail++;
            }
            int n = exec.length();
            int j = tail;
            while (j < n) {
                int start = j;
                while (j < n && Character.isWhitespace(exec.charAt(j))) j++;
                if (j >= n) {
                    out.append(exec, start, n);
                    break;
                }
                int end = wordEnd(exec, j, n);
                if (!isOzoneSwitch(exec.substring(j, end))) out.append(exec, start, end);
                j = end;
            }
        }
        return out.toString();
    }

    /**
     * {@code exec} for a launch on {@code route} in which the route's variables survive: for X11
     * or Wayland, each assignment of a variable the route sets ({@link #clientLines}) written
     * before the program (as a shell prefix, in an {@code env} wrapper or inside {@code env -S}),
     * and each {@code env -u} of one, is removed; unrelated assignments stay. Automatic comes
     * back unchanged: the entry's own word stands.
     */
    @NonNull
    public static String withRouteEnv(@NonNull String exec, @NonNull Route route) {
        if (route == Route.NATIVE_OR_AUTO) return exec;
        List<String> names = new ArrayList<>();
        for (String line : clientLines(route, "/s", 0, null)) {
            names.add(line.substring(0, line.indexOf('=')));
        }
        List<int[]> cuts = new ArrayList<>();
        scan(exec, 0, exec.length(), names, cuts);
        if (cuts.isEmpty()) return exec;
        StringBuilder out = new StringBuilder(exec.length());
        int at = 0;
        for (int[] cut : cuts) {
            out.append(exec, at, cut[0]);
            at = cut[1];
        }
        out.append(exec, at, exec.length());
        return out.toString();
    }

    /** {@link #withRouteEnv} then {@link #withOzoneFlag}: the command a launch on {@code route} runs. */
    @NonNull
    public static String forLaunch(@NonNull String exec, @NonNull Route route) {
        return withOzoneFlag(withRouteEnv(exec, route), route);
    }

    /** Whether the word is an ozone platform switch, quoted or not (the shell drops the quotes). */
    private static boolean isOzoneSwitch(@NonNull String word) {
        String bare = word.replace("\"", "").replace("'", "");
        return bare.startsWith("--ozone-platform=") || bare.startsWith("--ozone-platform-hint=");
    }

    /**
     * The program an {@code Exec} line runs: its first word after leading {@code env} words (any
     * path ending in {@code env}), the options of {@code env} and {@code NAME=value} words,
     * unquoted, basename only, lower case. Empty when there is none.
     */
    @NonNull
    static String programName(@Nullable String exec) {
        if (exec == null) return "";
        int[] span = programSpan(exec);
        return span == null ? "" : nameOf(exec, span);
    }

    @NonNull
    private static String nameOf(@NonNull String exec, @NonNull int[] span) {
        String word = exec.substring(span[0], span[1]);
        if (word.length() >= 2 && (word.startsWith("\"") && word.endsWith("\"")
            || word.startsWith("'") && word.endsWith("'"))) {
            word = word.substring(1, word.length() - 1);
        }
        return word.substring(word.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * Start and end of the program word in {@code exec}, and the end of the text it belongs to
     * (the whole line, or the end of an {@code env -S} string), or null.
     */
    @Nullable
    private static int[] programSpan(@NonNull String exec) {
        return scan(exec, 0, exec.length(), null, null);
    }

    /**
     * The span of the program word in {@code exec[from, to)}: see {@link #programSpan}. With
     * {@code names}, each word before it that sets or unsets one of them goes to {@code cuts} as
     * {start, end}, the whitespace before the word included.
     */
    @Nullable
    private static int[] scan(@NonNull String exec, int from, int to, @Nullable List<String> names,
                              @Nullable List<int[]> cuts) {
        int i = from;
        boolean afterEnv = false;
        while (i < to) {
            int gap = i;
            while (i < to && Character.isWhitespace(exec.charAt(i))) i++;
            if (i >= to) return null;
            int end = wordEnd(exec, i, to);
            String word = exec.substring(i, end);
            int[] span = {i, end, to};
            int wordStart = i;
            i = end;
            if (!afterEnv && nameOf(exec, span).equals("env")) {
                afterEnv = true;
                continue;
            }
            if (afterEnv && word.startsWith("-")) {
                String value = null;
                int valueAt = -1;
                if (word.equals("-S") || word.equals("--split-string")) {
                    int s = skipSpace(exec, i, to);
                    if (s < to) {
                        i = wordEnd(exec, s, to);
                        valueAt = s;
                        value = exec.substring(s, i);
                    }
                } else if (word.startsWith("--split-string=")) {
                    valueAt = wordStart + "--split-string=".length();
                    value = word.substring("--split-string=".length());
                } else if (word.startsWith("-S") && !word.startsWith("--")) {
                    valueAt = wordStart + 2;
                    value = word.substring(2);
                }
                if (value != null) {
                    int a = valueAt;
                    int b = valueAt + value.length();
                    if (value.length() >= 2 && (value.charAt(0) == '"' || value.charAt(0) == '\'')
                        && value.charAt(value.length() - 1) == value.charAt(0)) {
                        a++;
                        b--;
                    }
                    int[] inner = scan(exec, a, b, names, cuts);
                    if (inner != null) return inner;
                    continue;
                }
                // env's options that take a value in the next word.
                if (word.equals("-u") || word.equals("-C") || word.equals("--unset")
                    || word.equals("--chdir")) {
                    int s = skipSpace(exec, i, to);
                    i = wordEnd(exec, s, to);
                    if (cuts != null && (word.equals("-u") || word.equals("--unset"))
                        && names.contains(exec.substring(s, i))) {
                        cuts.add(new int[] {gap, i});
                    }
                }
                continue;
            }
            int eq = word.indexOf('=');
            if (eq > 0 && !word.startsWith("\"") && !word.startsWith("'")) {
                if (cuts != null && names.contains(word.substring(0, eq))) cuts.add(new int[] {gap, end});
                continue;
            }
            return span;
        }
        return null;
    }

    private static int skipSpace(@NonNull String text, int from, int limit) {
        int i = from;
        while (i < limit && Character.isWhitespace(text.charAt(i))) i++;
        return i;
    }

    /** The end of the word starting at {@code from}: whitespace outside quotes ends it. */
    private static int wordEnd(@NonNull String text, int from, int limit) {
        char quote = 0;
        int i = from;
        while (i < limit) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == quote) quote = 0;
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (Character.isWhitespace(c)) {
                break;
            }
            i++;
        }
        return i;
    }

    /**
     * {@code route} as it can be carried out: the X11 route needs Xwayland's display, so with none
     * ({@code xDisplay} below 0) it is today's lines.
     */
    @NonNull
    public static Route usable(@NonNull Route route, int xDisplay) {
        return route == Route.X11 && xDisplay < 0 ? Route.NATIVE_OR_AUTO : route;
    }

    /**
     * The lines a client gets under Windows for {@code route} (as {@link #usable} leaves it):
     * {@link LinuxWindowsEnv#forClient} for {@link Route#NATIVE_OR_AUTO}, byte for byte.
     * X11: {@code DISPLAY} and the lines of {@link X11AppLaunchEnv#X11_DISPLAY_ONLY} (an empty
     * {@code WAYLAND_DISPLAY} included, which stops libwayland from finding {@code wayland-0}),
     * and Electron's hint. Wayland: the socket, {@code DISPLAY} for helpers, each toolkit pinned
     * to Wayland. {@code SDL_VIDEODRIVER} stays unset on Wayland, as in {@link LinuxWindowsEnv}:
     * one name would leave SDL before 2.0.22 no X fallback.
     */
    @NonNull
    public static List<String> clientLines(@NonNull Route route, @NonNull String socketPath, int xDisplay,
                                           @Nullable String gpuProfile) {
        Route use = usable(route, xDisplay);
        if (use == Route.NATIVE_OR_AUTO) return LinuxWindowsEnv.forClient(socketPath, xDisplay, gpuProfile);
        if (!socketPath.startsWith("/")) {
            throw new IllegalArgumentException("socket path must be absolute: " + socketPath);
        }
        List<String> env = new ArrayList<>();
        if (use == Route.X11) {
            env.add("DISPLAY=:" + xDisplay);
            env.addAll(X11AppLaunchEnv.X11_DISPLAY_ONLY);
            env.add("ELECTRON_OZONE_PLATFORM_HINT=x11");
        } else {
            env.add("WAYLAND_DISPLAY=" + socketPath);
            if (xDisplay >= 0) env.add("DISPLAY=:" + xDisplay);
            env.add("GDK_BACKEND=wayland");
            env.add("QT_QPA_PLATFORM=wayland");
            env.add("MOZ_ENABLE_WAYLAND=1");
            env.add("ELECTRON_OZONE_PLATFORM_HINT=wayland");
        }
        return Collections.unmodifiableList(env);
    }
}
