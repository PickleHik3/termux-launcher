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
     * Programs known to need Xwayland, by executable name (lower case, basename). Electron-based
     * programs only. Chromium is left off on purpose: since the smithay patch it opens natively, and
     * whether it belongs here is a speed question (natively about half the posts a second of
     * Xwayland on pong, in different sizes) that has not been decided.
     */
    static final List<String> BUILT_IN_LIST = Collections.unmodifiableList(Arrays.asList(
        "electron", "code", "code-oss", "codium", "vscodium", "discord", "obsidian",
        "signal-desktop", "element-desktop", "slack"));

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
     * Whether the program an {@code Exec} line runs is on the list: its first word after any
     * leading {@code env} and {@code NAME=value} words, unquoted, basename only, case-insensitive.
     */
    public static boolean onBuiltInList(@Nullable String exec) {
        if (exec == null) return false;
        String binary = null;
        int i = 0;
        int n = exec.length();
        while (i < n) {
            while (i < n && Character.isWhitespace(exec.charAt(i))) i++;
            if (i >= n) break;
            char quote = exec.charAt(i);
            int end;
            String word;
            if (quote == '"' || quote == '\'') {
                end = exec.indexOf(quote, i + 1);
                if (end < 0) end = n;
                word = exec.substring(i + 1, end);
                i = Math.min(n, end + 1);
                binary = word;
                break;
            }
            end = i;
            while (end < n && !Character.isWhitespace(exec.charAt(end))) end++;
            word = exec.substring(i, end);
            i = end;
            if (word.equals("env") || word.indexOf('=') > 0) continue;
            binary = word;
            break;
        }
        if (binary == null) return false;
        binary = binary.substring(binary.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        return BUILT_IN_LIST.contains(binary);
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
