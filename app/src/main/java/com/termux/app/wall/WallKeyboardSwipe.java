package com.termux.app.wall;

/**
 * The keyboard swipe off the page's bottom border: what the wall asks the keyboard, and the
 * finger's progress it hands over. {@link #NONE} is a keyboard that follows nothing. Main thread
 * only.
 */
public interface WallKeyboardSwipe {

    /**
     * Whether the keyboard swipe is armed on the page in view. Always on the Terminal; on a
     * Home page it is the palette gesture, which Settings can turn off.
     */
    default boolean isEnabled() { return true; }

    /**
     * {@link #isEnabled} on a Home page: the palette gesture ({@code paletteGesture}), or a
     * launcher keyboard that is up ({@code keyboardUp}) for the swipe to put away. Never while the
     * app drawer is engaged ({@code drawerEngaged}: open, dragged or closing): it covers Home and
     * holds the keyboard band, its search keyboard is its own, and an armed swipe's pill stood on
     * that keyboard's top as the drawer closed. Nor over a keyboard that is up with a handle of its
     * own ({@code keyboardHandle}): that one puts it away, and the swipe's pill stood beside it.
     */
    static boolean armedOnHome(boolean paletteGesture, boolean keyboardUp, boolean keyboardHandle,
                               boolean drawerEngaged) {
        return !drawerEngaged && (keyboardUp ? !keyboardHandle : paletteGesture);
    }

    /**
     * A vertical swipe off the page's bottom border asked for the keyboard: {@code open} up,
     * closed down. On every place and in every mode, and it turns a keyboard switched off
     * back on, as the keyboard key does: it is the one way back that is always there. Only
     * for a swipe the keyboard could not follow ({@link #onRevealBegin}).
     */
    default void onSwipe(boolean open) { }

    /**
     * The keyboard swipe was claimed, going up ({@code opening}) or down, and the keyboard is
     * to follow the finger: the keyboard's height in px the finger drives it over, or 0 where
     * it cannot follow, and the swipe then asks through {@link #onSwipe} on
     * release. See {@link PaneWallLayout.Listener#onKeyboardRevealBegin}.
     */
    default int onRevealBegin(boolean opening) { return 0; }

    /** How much of the keyboard a swipe it follows shows this frame, 0 down to 1 up. */
    default void onRevealProgress(float reveal) { }

    /** The keyboard a swipe carried came to rest, up ({@code open}) or down. */
    default void onRevealEnd(boolean open) { }

    /** A keyboard swipe that does nothing, for a wall whose host has none. */
    WallKeyboardSwipe NONE = new WallKeyboardSwipe() { };
}
