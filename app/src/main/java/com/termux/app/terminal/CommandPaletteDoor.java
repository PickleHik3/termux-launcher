package com.termux.app.terminal;

import androidx.annotation.NonNull;

/**
 * Where every way into the command palette lands, and what it offers over the window in front.
 * Pure: the controller reads it for every door (the space-bar swipe, the Super key, the context
 * menu, the chords, the dock's tile, the Prompt line, the Home gesture, typed text on Home, the
 * control bar's search), whatever window is in front.
 *
 * <p>Under Terl there is one palette: every door opens the control bar's
 * ({@link CommandPaletteContext#CONTROL_BAR}). Off Terl (v1) each door keeps its own row set.
 */
public final class CommandPaletteDoor {

    /** The kind of window in front when the palette opens, as far as the palette cares. */
    public enum Front {
        /** A terminal pane: its actions, session writes and the shell fallback on ⏎ are offered. */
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

    /** The presentation a door that asked for {@code asked} opens. */
    @NonNull
    public static CommandPaletteContext presentation(boolean terlDesktop,
                                                     @NonNull CommandPaletteContext asked) {
        return terlDesktop ? CommandPaletteContext.CONTROL_BAR : asked;
    }

    /**
     * Whether a door asking for {@code asked} must open the control bar's palette instead, through
     * its own door (which raises the keyboard it types on).
     */
    public static boolean redirectsToBar(boolean terlDesktop, @NonNull CommandPaletteContext asked) {
        return asked != CommandPaletteContext.CONTROL_BAR
            && presentation(terlDesktop, asked) == CommandPaletteContext.CONTROL_BAR;
    }

    /**
     * Whether the control bar's palette lists the terminal's own rows (its terminal-only actions)
     * and hands an unmatched query to the shell on ⏎: only over a terminal pane.
     */
    public static boolean offersTerminalRows(@NonNull Front front) {
        return front == Front.TERMINAL;
    }
}
