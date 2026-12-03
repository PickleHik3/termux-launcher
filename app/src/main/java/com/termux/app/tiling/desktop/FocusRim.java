package com.termux.app.tiling.desktop;

/**
 * The cue for which window takes the typing: with two or more windows on the Workspace, the
 * focused one is lit from beneath its glass in the accent ({@link #underLight}; ADR 0033, amendment
 * 2026-12-03), while the others are not. A lone window is lit quieter when the Look's rim is on,
 * because a cue that never changes tells nothing. The light is part of what the glass shows through
 * its bent edge ({@code chrome.UnderLight}): where the window's ground is opaque (Opacity 100) there
 * is no glass to see it through, so its lamp is off and no stroke stands in. A Float still wears the
 * drawn rim ({@link FocusGlow}) at {@link #cueStrength} until its Live glass refracts.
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
     * How loud the focus cue is: 1 for the focused window among others, the
     * quieter {@link FocusGlow#QUIET} for a lone window's own Look rim, 0 for everything else.
     */
    public static float cueStrength(boolean focused, boolean crowded, boolean rimOn) {
        if (!focused) return 0f;
        if (crowded) return 1f;
        return rimOn ? FocusGlow.QUIET : 0f;
    }

    /**
     * The strength of the light beneath a window's glass: {@link #cueStrength}, and nothing where
     * the window's Opacity ({@code opacityPercent}) leaves no glass to see it through.
     */
    public static float underLight(boolean focused, boolean crowded, boolean rimOn, int opacityPercent) {
        return underLight(focused, crowded, rimOn, opacityPercent, 0);
    }

    /**
     * As {@link #underLight(boolean, boolean, boolean, int)}, and nothing where the window's content
     * ({@code contentOpacityPercent}: an opaque Linux app, 0 for content that shows its glass)
     * covers the glass, so the lamp could not be seen.
     */
    public static float underLight(boolean focused, boolean crowded, boolean rimOn, int opacityPercent,
                                   int contentOpacityPercent) {
        return opacityPercent >= 100 || contentOpacityPercent >= 100 ? 0f : cueStrength(focused, crowded, rimOn);
    }

    /**
     * The strength of the drawn rim that stands in for the light: {@link #cueStrength} wherever the
     * light is not seen (Opacity 100, or {@code glassLights} false: no program runs, no wallpaper to
     * sample, below Android 13), and 0 where the glass shows it. The focus cue never vanishes.
     */
    public static float rimStrength(boolean focused, boolean crowded, boolean rimOn, int opacityPercent,
                                    boolean glassLights) {
        return rimStrength(focused, crowded, rimOn, opacityPercent, 0, glassLights);
    }

    /**
     * As {@link #rimStrength(boolean, boolean, boolean, int, boolean)}, and the rim stays where the
     * content ({@code contentOpacityPercent}) is opaque over the glass: an opaque Linux window.
     */
    public static float rimStrength(boolean focused, boolean crowded, boolean rimOn, int opacityPercent,
                                    int contentOpacityPercent, boolean glassLights) {
        if (opacityPercent < 100 && contentOpacityPercent < 100 && glassLights) return 0f;
        return cueStrength(focused, crowded, rimOn);
    }
}
