package com.termux.app.tiling.desktop;

/**
 * The cue for which window takes the typing: with two or more windows on the Workspace, the
 * focused one wears a rim of at least {@link #STRONG_DP}, or the Look's own when that is wider, while
 * the others wear none (drawn whatever the Look's glass, Solid and Clear included, in the Look's rim
 * colour). A lone window and every unfocused one keep what
 * {@link WindowLook#rimWidthPx} gives, because a cue that never changes tells nothing.
 */
public final class FocusRim {

    private FocusRim() { }

    /** The focused window's rim among others, in dp (the Look's own is {@link TilingDesktopView#RIM_DP}). */
    public static final float STRONG_DP = 2f;

    /** The rim's width in px for a window: the Look's own, or {@link #STRONG_DP} for the focused one among others. */
    public static int widthPx(boolean focused, boolean crowded, boolean rimOn, float lookRimDp, float density) {
        if (focused && crowded) return Math.max(1, Math.round(Math.max(STRONG_DP, lookRimDp) * density));
        return WindowLook.rimWidthPx(focused, rimOn, lookRimDp, density);
    }

    /** Whether a Workspace of {@code windowsOnScreen} windows shows the cue. */
    public static boolean crowded(int windowsOnScreen) {
        return windowsOnScreen >= 2;
    }

    /** Whether a page's {@code tiles} and {@code floats}, with the {@code pinnedFloats} over every page, show the cue. */
    public static boolean crowded(int tiles, int floats, int pinnedFloats) {
        return crowded(tiles + floats + pinnedFloats);
    }
}
