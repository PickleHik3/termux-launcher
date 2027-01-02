package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where a cold start and a home press land: the one place Start in is decided. Start in names Home
 * ({@link #START_IN_HOME}), a Workspace ({@link #START_IN_TERMINAL}), the Linux
 * display ({@link #START_IN_DISPLAY}) or the AI page ({@link #START_IN_ASSISTANT}).
 * Display holds only while the display starts with the launcher, which choosing it turns on. Pure.
 */
public final class StartInPolicy {

    /** Start in: a cold start shows Home page 1. The default. */
    public static final String START_IN_HOME = "home";
    /** Start in: a cold start shows the Terminal, with one fresh shell window if it has none. */
    public static final String START_IN_TERMINAL = "workspace";
    /**
     * Start in: a cold start shows the display window, which starts with the launcher. Only while
     * that is on; see {@link #effective}.
     */
    public static final String START_IN_DISPLAY = "display";
    /** Start in when the Assistant page is home. */
    public static final String START_IN_ASSISTANT = "assistant";

    private StartInPolicy() {}

    /** What choosing Home writes: Start in, and whether the display starts with the launcher. */
    public static final class Choice {
        @NonNull public final String startIn;
        /** The display must start with the launcher for Start in to hold. */
        public final boolean startsDisplay;

        Choice(@NonNull String startIn, boolean startsDisplay) {
            this.startIn = startIn;
            this.startsDisplay = startsDisplay;
        }
    }

    /** A stored value as this version reads it; anything unknown is Home, as it always was. */
    @NonNull
    public static String read(@Nullable String stored) {
        if (START_IN_TERMINAL.equals(stored)) return START_IN_TERMINAL;
        if (START_IN_DISPLAY.equals(stored)) return START_IN_DISPLAY;
        if (START_IN_ASSISTANT.equals(stored)) return START_IN_ASSISTANT;
        return START_IN_HOME;
    }

    /**
     * Start in as it stands: what is stored, except Display while the display does not start with
     * the launcher ({@code displayStarts} false: switched off, or a build with no display), which
     * is Home then.
     */
    @NonNull
    public static String effective(@Nullable String stored, boolean displayStarts) {
        String startIn = read(stored);
        if (START_IN_DISPLAY.equals(startIn) && !displayStarts) {
            return START_IN_HOME;
        }
        return startIn;
    }

    /** What Start in = {@code startIn} writes beside it: Display turns the display's start on. */
    @NonNull
    public static Choice choose(@Nullable String startIn) {
        String value = read(startIn);
        return new Choice(value, START_IN_DISPLAY.equals(value));
    }
}
