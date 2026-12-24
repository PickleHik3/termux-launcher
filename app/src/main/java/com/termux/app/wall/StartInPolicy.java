package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where a cold start and a home press land: the one place Start in is decided. Start in names Home
 * ({@link WallRow#START_IN_HOME}), a Workspace ({@link WallRow#START_IN_TERMINAL}), the Linux
 * display ({@link WallRow#START_IN_DISPLAY}) or the AI page ({@link WallRow#START_IN_ASSISTANT}).
 * Display holds only while the display starts with the launcher, which choosing it turns on. Pure.
 */
public final class StartInPolicy {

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
        if (WallRow.START_IN_TERMINAL.equals(stored)) return WallRow.START_IN_TERMINAL;
        if (WallRow.START_IN_DISPLAY.equals(stored)) return WallRow.START_IN_DISPLAY;
        if (WallRow.START_IN_ASSISTANT.equals(stored)) return WallRow.START_IN_ASSISTANT;
        return WallRow.START_IN_HOME;
    }

    /**
     * Start in as it stands: what is stored, except Display while the display does not start with
     * the launcher ({@code displayStarts} false: switched off, or a build with no display), which
     * is Home then.
     */
    @NonNull
    public static String effective(@Nullable String stored, boolean displayStarts) {
        String startIn = read(stored);
        if (WallRow.START_IN_DISPLAY.equals(startIn) && !displayStarts) {
            return WallRow.START_IN_HOME;
        }
        return startIn;
    }

    /** What Start in = {@code startIn} writes beside it: Display turns the display's start on. */
    @NonNull
    public static Choice choose(@Nullable String startIn) {
        String value = read(startIn);
        return new Choice(value, WallRow.START_IN_DISPLAY.equals(value));
    }
}
