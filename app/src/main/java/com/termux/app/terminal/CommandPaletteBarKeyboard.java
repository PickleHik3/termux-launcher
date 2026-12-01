package com.termux.app.terminal;

import androidx.annotation.NonNull;

/**
 * Which keyboard the control bar's search raises to type into the palette, and so which one it
 * puts away again when it closes: only one it raised itself. A keyboard already up stays up. Pure.
 */
public final class CommandPaletteBarKeyboard {

    /** What to raise. */
    public enum Raise {
        /** Nothing: a keyboard is up already, or the phone's own keys type. */
        NONE,
        /** The launcher's keyboard. */
        IN_APP,
        /** The system keyboard, typing through the terminal view (the overlay's code points). */
        SYSTEM,
        /**
         * The phone's keyboard over the Display's own view, as the Display raises it: what it
         * types is offered to the palette before X ({@code TermuxActivity.textLeftAfterOpenLayer}),
         * so the hidden terminal is never its target and the Display keeps the focus.
         */
        DISPLAY_SYSTEM
    }

    private CommandPaletteBarKeyboard() {}

    /**
     * The one rule every door into the bar's palette reads, whatever window is in front. Over a
     * terminal (or anything but the Display): the rule below. Over the Display the palette types on
     * the keyboard the Display uses ({@link com.termux.app.x11.DisplayKeyboardRoute}): the
     * launcher's when it is on and the Display does not take the phone's, else the phone's over the
     * Display's own view; never the system keyboard aimed at the terminal hidden behind it.
     *
     * @param front              the window in front
     * @param displayTakesSystemIme the Display is typed into with the phone's keyboard
     */
    @NonNull
    public static Raise raise(@NonNull CommandPaletteDoor.Front front, boolean displayTakesSystemIme,
                              boolean inAppEnabled, boolean inAppVisible, boolean yieldsToHardware,
                              boolean hardwareKeys, boolean systemImeVisible) {
        if (front != CommandPaletteDoor.Front.DISPLAY)
            return raise(inAppEnabled, inAppVisible, yieldsToHardware, hardwareKeys, systemImeVisible);
        if (inAppEnabled && !displayTakesSystemIme)
            return inAppVisible || yieldsToHardware ? Raise.NONE : Raise.IN_APP;
        return hardwareKeys || systemImeVisible ? Raise.NONE : Raise.DISPLAY_SYSTEM;
    }

    /**
     * @param inAppEnabled  the launcher's keyboard is on
     * @param inAppVisible  it is up
     * @param yieldsToHardware it stands aside for a hardware keyboard that is typing
     * @param hardwareKeys  the phone has keys of its own
     * @param systemImeVisible the system keyboard is up
     */
    @NonNull
    public static Raise raise(boolean inAppEnabled, boolean inAppVisible, boolean yieldsToHardware,
                              boolean hardwareKeys, boolean systemImeVisible) {
        if (inAppEnabled) return inAppVisible || yieldsToHardware ? Raise.NONE : Raise.IN_APP;
        if (hardwareKeys || systemImeVisible) return Raise.NONE;
        return Raise.SYSTEM;
    }
}
