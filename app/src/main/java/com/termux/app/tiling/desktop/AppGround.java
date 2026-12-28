package com.termux.app.tiling.desktop;

/** What a pane holds when an app of its own draws there, and draws room it grew into only a moment later. */
public interface AppGround {

    /** The colour that stands in the room the app has not drawn yet, 0 to leave the pane's glass there. */
    int appGround();

    /** Whether the app draws across the pane; one shown at a size of its own leaves the glass round it. */
    default boolean fillsPane() {
        return true;
    }
}
