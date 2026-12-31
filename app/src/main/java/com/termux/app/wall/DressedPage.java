package com.termux.app.wall;

import androidx.annotation.Nullable;

import com.termux.app.terminal.PaneSurfaceStyle;

/**
 * What the wall asks of a page's frame beside {@link com.termux.app.page.Page}: wear the wall's
 * surface style, show as much of the rim as a slide leaves, say whether a sideways touch pages
 * the wall, and let go when the page is dropped for good. The wall fans these out through
 * {@link DressedPages}, once per distinct frame (the Home pages share one), so a page kind is one
 * implementation and no edit to the controller. The Terminal's panes dress themselves through
 * {@code TerminalPaneController} and do not implement this. Main thread only.
 */
public interface DressedPage {

    /** Dress the frame from the wall's surface style; run again on every style change. */
    void applyStyle(@Nullable PaneSurfaceStyle style);

    /** Whether the page is a framed pane, which the wall keeps clear of its edges; else it is laid out to them. */
    default boolean framed() {
        return true;
    }

    /** How much of the page's rim the wall's slide leaves showing; 1 at rest. */
    void setOutlineTravelAlpha(float alpha);

    /**
     * Whether a sideways swipe starting at the screen point pages the wall. A frame that takes
     * every touch itself keeps the default.
     */
    default boolean bodySwipePagesWall(float rawX, float rawY) {
        return false;
    }

    /** The wall drops the page for good: the frame lets go of its clocks and listeners. */
    default void release() { }
}
