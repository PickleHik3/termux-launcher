package com.termux.app.tiling.desktop;

/**
 * The cue for which window takes the typing: with two or more windows on the Workspace, the
 * focused one wears the accent as light on its glass ({@link FocusGlow}, see {@link #cueStrength}), while
 * the others wear none (drawn whatever the Look's glass, Solid and Clear included). A lone window wears a
 * quieter one when the Look's rim is on, because a cue that never changes tells nothing. Where the
 * window's ground is opaque (Solid, Opacity 100, or an opaque Linux or card content) there is no glass
 * to light and the glow lies hidden under it: the lit rim alone is the cue there.
 */
public final class FocusRim {

    private FocusRim() { }

    /** Whether a Workspace of {@code windowsOnScreen} windows shows the cue. */
    public static boolean crowded(int windowsOnScreen) {
        return windowsOnScreen >= 2;
    }

    /** Whether a page's {@code tiles} and {@code floats}, with the {@code pinnedFloats} over every page, show the cue. */
    public static boolean crowded(int tiles, int floats, int pinnedFloats) {
        return crowded(tiles + floats + pinnedFloats);
    }

    /**
     * How loud the light-on-glass cue ({@link FocusGlow}) is: 1 for the focused window among others, the
     * quieter {@link FocusGlow#QUIET} for a lone window's own Look rim, 0 for everything else.
     */
    public static float cueStrength(boolean focused, boolean crowded, boolean rimOn) {
        if (!focused) return 0f;
        if (crowded) return 1f;
        return rimOn ? FocusGlow.QUIET : 0f;
    }
}
