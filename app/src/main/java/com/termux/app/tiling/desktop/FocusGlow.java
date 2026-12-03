package com.termux.app.tiling.desktop;

import androidx.annotation.ColorInt;

/**
 * The focus cue's colours: the accent drawn as light on the window's glass, in the titlebar's
 * language (a translucent tint, a rim, a lit top edge), never an opaque stroke. Pure arithmetic;
 * {@link FocusGlowDrawable} draws it. The glow lies on the window's glass beneath its content, so where
 * the ground is opaque (Solid) only the lit rim shows. A translucent titlebar is part of the window's glass
 * and catches the same light, so the glow lies under it too.
 */
public final class FocusGlow {

    private FocusGlow() { }

    /** How far the rim's accent is lifted toward white: light catching the glass's edge. */
    public static final float LIFT = 0.45f;
    /** The rim's alpha along the top edge and at the bottom, 0..255 (it fades down the sides). */
    public static final int RIM_TOP_ALPHA = 0xC8;
    public static final int RIM_BOTTOM_ALPHA = 0x40;
    /** The darker hairline just outside the lit rim: the accent scaled by {@link #DARKEN}, so the edge reads on a light ground. */
    public static final float DARKEN = 0.35f;
    public static final int HAIRLINE_TOP_ALPHA = 0x90;
    public static final int HAIRLINE_BOTTOM_ALPHA = 0x58;
    /** The glow's alpha per band from the outline inward; it hugs the edge, off the text. */
    public static final int[] GLOW_BAND_ALPHA = {0x38, 0x22, 0x10};
    /** The glow at the bottom edge, as a share of its top strength. */
    public static final float GLOW_BOTTOM_SHARE = 0.45f;
    /** A lone window's own Look rim is this share of the cue, so the cue among others stays the louder. */
    public static final float QUIET = 0.5f;

    /** Scales an alpha 0..255 by {@code strength} 0..1. */
    public static int scale(int alpha, float strength) {
        return Math.max(0, Math.min(255, Math.round(alpha * strength)));
    }

    private static int lift(int channel) {
        int c = channel & 0xFF;
        return Math.round(c + (255 - c) * LIFT);
    }

    private static int withAlpha(int colour, int alpha) {
        return (alpha << 24) | (colour & 0xFFFFFF);
    }

    /** The accent lifted toward white, opaque. */
    @ColorInt public static int lifted(@ColorInt int accent) {
        return 0xFF000000 | (lift(accent >> 16) << 16) | (lift(accent >> 8) << 8) | lift(accent);
    }

    /** The rim's colour at the top edge or the bottom edge, translucent. */
    @ColorInt public static int rim(@ColorInt int accent, boolean top, float strength) {
        return withAlpha(lifted(accent), scale(top ? RIM_TOP_ALPHA : RIM_BOTTOM_ALPHA, strength));
    }

    /** The glow's colour for {@code band} at the top or the bottom: the accent itself, so it reads on light glass too. */
    @ColorInt public static int glow(@ColorInt int accent, int band, boolean top, float strength) {
        int a = scale(GLOW_BAND_ALPHA[band], strength);
        if (!top) a = Math.round(a * GLOW_BOTTOM_SHARE);
        return withAlpha(accent, a);
    }

    /** Where band {@code band} of the glow is centred, in px inward from the outline, for bands {@code bandPx} wide. */
    public static float glowInsetPx(int band, float bandPx) {
        return bandPx * (band + 0.5f);
    }

    /** Where the rim's stroke is centred, in px inward from the outline: {@code gapPx} to its edge, then half its width. */
    public static float rimInsetPx(float gapPx, float strokePx) {
        return gapPx + strokePx / 2f;
    }

    /** A ring {@code widthPx} wide centred {@code centre} in from the outline: its outer edge, in px inward. */
    public static float ringOuterPx(float centre, float widthPx) {
        return centre - widthPx / 2f;
    }

    /** The same ring's inner edge, in px inward. */
    public static float ringInnerPx(float centre, float widthPx) {
        return centre + widthPx / 2f;
    }

    /** The accent darkened, opaque. */
    @ColorInt public static int darkened(@ColorInt int accent) {
        return 0xFF000000 | (dark(accent >> 16) << 16) | (dark(accent >> 8) << 8) | dark(accent);
    }

    private static int dark(int channel) {
        return Math.round((channel & 0xFF) * DARKEN);
    }

    /** The hairline's colour outside the lit rim, at the top edge or the bottom, translucent. */
    @ColorInt public static int hairline(@ColorInt int accent, boolean top, float strength) {
        return withAlpha(darkened(accent), scale(top ? HAIRLINE_TOP_ALPHA : HAIRLINE_BOTTOM_ALPHA, strength));
    }
}
