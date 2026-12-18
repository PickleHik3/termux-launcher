package com.termux.app.dock;

/**
 * Where the dock's glass is placed: as the Floating card (in from the screen's sides, a gap under
 * it, its own rounded outline, nothing under the gesture pill) or flush with the screen's bottom
 * edge as it is Docked (no gap, the strip under the pill continuing it). The half's Style decides
 * it; there is no other design to override it (ADR 0057). Pure.
 */
public final class DockPlacement {

    private DockPlacement() {}

    /**
     * Whether the dock's own surface reaches under the navigation inset (D8): the dock stands on
     * the screen's bottom edge, the in-app keyboard is down, the system keyboard is away, and
     * there is an inset to reach under.
     */
    public static boolean footExists(boolean dockShown, boolean floats, boolean keyboardShown,
                                     boolean imeVisible, int navInsetPx) {
        return dockShown && !floats && !keyboardShown && !imeVisible && navInsetPx > 0;
    }
}
