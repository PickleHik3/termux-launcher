package com.termux.app.launcher.icon;

import androidx.annotation.NonNull;

/**
 * The numbers behind the App deck's icon art, as pure functions: how big the circle is, how a
 * foreground is sized by visual mass, where the notification bead sits and what its reflection may
 * cover. The renderer and the view both read them, so a number appears once.
 *
 * <p>Every position is relative to the icon's own box, a square of {@link #diameterPx} with its
 * top-left at the origin; the reflection hangs below that box.
 */
public final class AppDeckGeometry {

    /** The circle's visible diameter. */
    public static final float ICON_DIAMETER_DP = 34f;
    /** Share of the diameter the foreground's content may span. */
    public static final float SAFE_ZONE = 0.76f;
    /** The share of the visible window a foreground of average weight covers (opaque area). */
    static final float TARGET_MASS = 0.30f;
    /** The optical-size clamp, as a multiple of the foreground as authored. */
    public static final float OPTICAL_MIN = 0.88f;
    public static final float OPTICAL_MAX = 1.08f;

    public static final float HIGHLIGHT_STROKE_DP = 0.6f;
    public static final float HIGHLIGHT_ALPHA = 0.25f;
    public static final float SHADOW_OFFSET_DP = 1f;
    public static final float SHADOW_BLUR_DP = 2.5f;
    public static final float SHADOW_ALPHA = 0.28f;

    /**
     * Draw-time opacity of a reflection; never baked in, so the caller can fade it. Always the
     * full strength: the Dock card's Reflection slider was retired (2026-12-11).
     */
    public static final float REFLECTION_ALPHA = 0.70f;
    /** Reflection height as a share of the icon's: how far it is squashed. */
    public static final float REFLECTION_HEIGHT = 0.5f;
    /**
     * The most of a reflection that shows, in dp of the screen: today's icon's whole. A bigger icon
     * shows this much of its own, faded out over it, since the room under it does not grow.
     */
    public static final float REFLECTION_MOST_DP = ICON_DIAMETER_DP * REFLECTION_HEIGHT;
    public static final float REFLECTION_GAP_DP = 2f;
    public static final float REFLECTION_BLUR_DP = 1.2f;

    public static final float BEAD_DIAMETER_DP = 8.5f;

    private AppDeckGeometry() {
    }

    public static int diameterPx(float density) {
        return Math.max(1, Math.round(ICON_DIAMETER_DP * Math.max(0f, density)));
    }

    /** The height of an icon {@code diameterPx} across's whole reflection. */
    public static int fullReflectionPx(int diameterPx) {
        return Math.max(1, Math.round(diameterPx * REFLECTION_HEIGHT));
    }

    /** The part of it that shows on a screen of {@code screenDensity} ({@link #REFLECTION_MOST_DP}). */
    public static int reflectionHeightPx(int diameterPx, float screenDensity) {
        return Math.min(fullReflectionPx(diameterPx), Math.max(1, Math.round(REFLECTION_MOST_DP * screenDensity)));
    }

    public static int reflectionGapPx(float density) {
        return Math.round(REFLECTION_GAP_DP * density);
    }

    /** Alpha-weighted share of the first {@code count} pixels that is opaque: 0 for nothing, 1 for solid. */
    public static float massOf(@NonNull int[] argb, int count) {
        if (count <= 0) return 0f;
        long sum = 0;
        for (int i = 0; i < count; i++) sum += argb[i] >>> 24;
        return sum / (255f * count);
    }

    /**
     * The factor a foreground is scaled by about the circle's centre. A dense mark (high mass) is
     * pulled in and a sparse glyph pushed out, by the square root of the mass ratio (mass is an
     * area, the factor a length), held to {@link #OPTICAL_MIN}..{@link #OPTICAL_MAX} of the
     * authored size, then never past the safe zone: a foreground whose content already spans more
     * than {@link #SAFE_ZONE} of the circle is brought inside it even when that goes below the
     * clamp.
     *
     * @param mass {@link #massOf} of the foreground drawn over the visible window
     * @param extent how much of the window the foreground's visible bounds span, 0..1
     */
    public static float opticalScale(float mass, float extent) {
        float scale = 1f;
        if (mass > 0f) {
            scale = (float) Math.sqrt(TARGET_MASS / mass);
            scale = Math.max(OPTICAL_MIN, Math.min(OPTICAL_MAX, scale));
        }
        if (extent > 0f) scale = Math.min(scale, SAFE_ZONE / extent);
        return scale;
    }

    /** Opacity multiplier down a reflection: 1 at its top (t = 0), 0 at its bottom (t = 1), smooth. */
    public static float fade(float t) {
        float rest = 1f - Math.max(0f, Math.min(1f, t));
        return rest * rest * (3f - 2f * rest);
    }

    /** The bead's diameter in pixels. */
    public static float beadDiameterPx(float density) {
        return BEAD_DIAMETER_DP * density;
    }

    /**
     * The bead's centre on the circle's upper-right edge (45 degrees), in the icon box.
     *
     * @param out receives x, y
     */
    public static void beadAnchor(int diameterPx, @NonNull float[] out) {
        float radius = diameterPx * 0.5f;
        float offset = radius * 0.70710678f;
        out[0] = radius + offset;
        out[1] = radius - offset;
    }

    /**
     * The reflection footprint in the icon box: the only area the icon's reflection, and anything
     * reflected with it, may touch.
     *
     * @param out receives left, top, right, bottom
     */
    public static void reflectionFootprint(int diameterPx, float density, float screenDensity,
                                           @NonNull float[] out) {
        out[0] = 0f;
        out[1] = diameterPx + reflectionGapPx(density);
        out[2] = diameterPx;
        out[3] = out[1] + reflectionHeightPx(diameterPx, screenDensity);
    }

    /**
     * Where the bead's centre lands in the reflection: mirrored about the circle's bottom edge and
     * squashed with the icon.
     *
     * @param out receives x, y
     */
    public static void beadReflectionCentre(int diameterPx, float density, @NonNull float[] out) {
        beadAnchor(diameterPx, out);
        out[1] = diameterPx + reflectionGapPx(density) + (diameterPx - out[1]) * REFLECTION_HEIGHT;
    }
}
