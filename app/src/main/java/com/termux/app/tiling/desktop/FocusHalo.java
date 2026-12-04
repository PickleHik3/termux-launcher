package com.termux.app.tiling.desktop;

import androidx.annotation.ColorInt;

/**
 * The faint light just outside the focused window's outline: the light beneath its glass
 * ({@code chrome.UnderLight}) catching the edge and spilling a few dp past it, in the accent.
 * Rings of {@link #RING_DP}, each a share {@link #FALLOFF} of the one inside it, hug the rounded
 * outline; it shows wherever the focus cue does ({@link FocusRim#cueStrength}), a tile's only.
 * Pure arithmetic; the page's strip draws it beneath its windows, so a neighbour's glass stays over
 * it.
 */
public final class FocusHalo {

    private FocusHalo() { }

    /** How many rings the halo is made of, outward from the outline. */
    public static final int RINGS = 4;
    /** One ring's width, dp: the halo reaches {@code RINGS × RING_DP} past the outline. */
    public static final float RING_DP = 1f;
    /** The innermost ring's alpha at full strength, 0..255: faint, light catching the edge. */
    public static final int PEAK_ALPHA = 0x30;
    /** Each ring's alpha as a share of the one inside it. */
    public static final float FALLOFF = 0.5f;

    /** One ring's width, px, never under 1. */
    public static float ringPx(float density) {
        return Math.max(1f, RING_DP * density);
    }

    /** How far past the outline the halo reaches, px. */
    public static float reachPx(float density) {
        return RINGS * ringPx(density);
    }

    /** Where ring {@code ring} is centred, px outward from the outline. */
    public static float ringOutsetPx(int ring, float ringPx) {
        return ringPx * (ring + 0.5f);
    }

    /**
     * The corner radius of ring {@code ring}: the window's {@code cornerPx} grown by the ring's
     * outset, so every ring stays the same distance off the outline round the corner.
     */
    public static float ringRadiusPx(float cornerPx, int ring, float ringPx) {
        return Math.max(0f, cornerPx) + ringOutsetPx(ring, ringPx);
    }

    /** Ring {@code ring}'s alpha, 0..255, at the cue's {@code strength} 0..1 and the window's {@code alpha} 0..1. */
    public static int ringAlpha(int ring, float strength, float alpha) {
        if (ring < 0 || ring >= RINGS) return 0;
        float k = Math.max(0f, Math.min(1f, strength)) * Math.max(0f, Math.min(1f, alpha));
        return Math.round(PEAK_ALPHA * (float) Math.pow(FALLOFF, ring) * k);
    }

    /** Ring {@code ring}'s colour: the accent at {@link #ringAlpha}. */
    @ColorInt public static int ringColour(@ColorInt int accent, int ring, float strength, float alpha) {
        return (ringAlpha(ring, strength, alpha) << 24) | (accent & 0xFFFFFF);
    }

    /** The halo's strength for a window: the focus cue's, and none for a Float's content. */
    public static float strength(boolean inFloat, boolean focused, boolean crowded, boolean rimOn) {
        return inFloat ? 0f : FocusRim.cueStrength(focused, crowded, rimOn);
    }
}
