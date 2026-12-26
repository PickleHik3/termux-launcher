package com.termux.app.terminal;

import androidx.annotation.NonNull;

/**
 * What the command palette offers over the window in front. There is one palette: every door (the
 * space-bar swipe, the Super key, the context menu, the chords, the dock's tile, the Prompt line,
 * the Home gesture, typed text on Home, the control bar's search) opens it, with or without the
 * Trmx desktop. Pure.
 */
public final class CommandPaletteDoor {

    /** The kind of window in front when the palette opens, as far as the palette cares. */
    public enum Front {
        /** A terminal pane: its actions, session writes and the row that runs the line in the shell are offered. */
        TERMINAL,
        /**
         * The Display (X11) window: typing goes through the keyboard the Display uses, and nothing
         * writes to the terminal hidden behind it.
         */
        DISPLAY,
        /** Anything else (a Linux app window, nothing): no terminal rows. */
        OTHER
    }

    private CommandPaletteDoor() {}

    /**
     * Whether the palette lists the terminal's own rows (its terminal-only actions)
     * and the row that runs the typed line in the shell: only over a terminal pane.
     */
    public static boolean offersTerminalRows(@NonNull Front front) {
        return front == Front.TERMINAL;
    }
}
