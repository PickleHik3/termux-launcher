package com.termux.app.settings;

/**
 * The extra-keys strip's move into the Dock (ADR 0051): with the Terl desktop on its keys are Dock
 * buttons arranged in the Dock editor, the strip never shows and every way into the old
 * extra-keys editor opens the Dock editor instead. With the desktop off nothing changes.
 */
public final class ExtraKeysMoved {

    private ExtraKeysMoved() {}

    /** Whether a way into the old extra-keys editor opens the Dock editor instead. */
    public static boolean opensDockEditor(boolean terlDesktopOn) {
        return terlDesktopOn;
    }

    /**
     * Whether the one-time notice that the extra keys moved is due: the desktop is on, the old
     * strip was switched on, and the notice has not been settled (dismissed or acted on) yet.
     */
    public static boolean noticeDue(boolean terlDesktopOn, boolean stripWasOn, boolean settled) {
        return terlDesktopOn && stripWasOn && !settled;
    }

    /**
     * Whether the notice may show now: it is due, on a Home page, after the setup wizard and its
     * cards, and never beside the Appearance reset card. It is asked on resume, when Home comes
     * to the front and when the reset card is settled, so a session that begins elsewhere still shows it.
     */
    public static boolean mayShowNow(boolean due, boolean onHome, boolean appearanceCardDue,
                                     boolean setupFirst, boolean cardSheetShowing) {
        return due && onHome && !appearanceCardDue && !setupFirst && !cardSheetShowing;
    }
}
