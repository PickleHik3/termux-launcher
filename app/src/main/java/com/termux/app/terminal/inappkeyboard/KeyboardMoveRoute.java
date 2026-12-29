package com.termux.app.terminal.inappkeyboard;

import androidx.annotation.NonNull;

/**
 * Which ways of showing or hiding the launcher keyboard run as the keyboard's one move (#490,
 * {@code controlbar/KeyboardMove}) and which happen at once. Pure: the keyboard asks its mover
 * ({@link TermuxInAppKeyboard#setMover}) only for a {@link Way#MOVE}.
 *
 * <p>Every person's or screen's ask moves: a tap on a terminal, the keyboard key and the pill, a
 * tool or chord, a field taking focus, a field that needs typing, the drawer's search, a keyboard
 * coming back with its place. What stays
 * at once: the drawer's search ending (its close has slid the keyboard out by then),
 * the first enable and the height editor (they lay the keyboard out, nothing to watch),
 * a page change (the crossing carries the keyboard on its own seam), the setting switched off,
 * the keyboard torn down, a hardware keyboard arriving. Reduced motion shows and hides at once
 * (the board's rule). A floating keyboard is a card of its own, not a band of the stack the dock
 * stands on, so nothing rides it: it appears in place. The phone's keyboard is never this one and
 * keeps following its own inset animation.</p>
 */
public final class KeyboardMoveRoute {

    /** How a show or hide happens. */
    public enum Way { MOVE, INSTANT }

    private KeyboardMoveRoute() {}

    /** How a show for {@code reason} happens. */
    @NonNull
    public static Way show(@NonNull TermuxInAppKeyboard.ShowReason reason, boolean reducedMotion,
                           boolean floating) {
        if (reducedMotion || floating) return Way.INSTANT;
        switch (reason) {
            case TERMINAL_TAP:
            case KEYBOARD_ACTION:
            case TOOL:
            case FOCUS:
            case TEXT_ENTRY:
            case DRAWER_SEARCH:
            case RETURN:
                return Way.MOVE;
            default:
                return Way.INSTANT;
        }
    }

    /** How a hide for {@code reason} happens. */
    @NonNull
    public static Way hide(@NonNull TermuxInAppKeyboard.HideReason reason, boolean reducedMotion,
                           boolean floating) {
        if (reducedMotion || floating) return Way.INSTANT;
        switch (reason) {
            case KEYBOARD_ACTION:
            case USER_EVENT:
            case TOOL:
            case FOCUS:
            case PARKED:
                return Way.MOVE;
            default:
                return Way.INSTANT;
        }
    }
}
