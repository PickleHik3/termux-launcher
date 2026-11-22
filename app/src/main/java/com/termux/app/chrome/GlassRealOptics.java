package com.termux.app.chrome;

import androidx.annotation.NonNull;

/**
 * Experiment ({@code debug.tl.glass_edge=real}): the optics of a real glass slab in a page's
 * motion, on top of the thin edge ({@link GlassEdgeModel}). Every number to tune is here, and the
 * program mirrors each function ({@code uReal}, {@code uGlint}, {@code kReal*}).
 *
 * <ul>
 * <li>Turned (Carousel's box faces, Stack and the plank's tip): the picture through the slab
 * shifts sideways by the slab's thickness ({@link #shiftPx}); the bevel facing away catches more
 * light by Fresnel ({@link #rimFresnel}) and darkens a little ({@link #FAR_DARK}); a soft glint
 * travels across the face as its normal sweeps past the light ({@link #glint}).</li>
 * <li>Scaled (Depth's sink, Stack's rise): the picture through the glass is magnified a little
 * with the scale ({@link #magnify}) and the rim's lines tighten or spread ({@link #lineScale}).</li>
 * <li>Slid (Slide, Fade): nothing of its own; the room light of the motion experiment, where on.</li>
 * </ul>
 * Flat, still and unscaled, every term here is exactly nothing.
 */
public final class GlassRealOptics {

    private GlassRealOptics() {}

    /** The slab's thickness, dp: how far the picture shifts through it when turned. */
    static final float THICKNESS_DP = 6f;
    /** Glass's refractive index. */
    static final float IOR = 1.5f;
    /** The most the picture shifts, dp, near edge-on. */
    static final float MAX_SHIFT_DP = 24f;
    /** The bevel's angle to the viewer at rest, degrees: what a turn adds to on the far side. */
    static final float BEVEL_DEG = 60f;
    /** Glass's reflectance head-on (Schlick's F0). */
    static final float F0 = 0.04f;
    /** White added on the far rim's line per unit of reflectance gained over rest. */
    static final float FRESNEL_GAIN = 1.5f;
    /**
     * The most a turn's Fresnel adds to a rim's line, approached softly: a turned side brightens
     * without outshining the baseline round the rest of the outline.
     */
    static final float FRESNEL_MAX = 0.3f;
    /** How much the far rim's line darkens at a whole sine of turn. */
    static final float FAR_DARK = 0.25f;
    /** How far the viewer stands from the glass, dp: the glint's travel per degree of turn. */
    static final float VIEW_DP = 600f;
    /** The light's horizontal reach over its height: a light high above, up and to the left. */
    static final float LIGHT_SPREAD = 0.25f;
    /** The glint's half width across its travel, dp; three times that along its length. */
    static final float GLINT_WIDTH_DP = 36f;
    /** The glint's white at its peak. */
    static final float GLINT_PEAK = 0.10f;
    /** The sine of turn over which the glint fades in: none flat, all of it from about 4 degrees. */
    static final float GLINT_ONSET_SINE = 0.07f;
    /** How much of a scale change the picture through the glass is magnified by. */
    static final float ZOOM_MAG = 0.06f;
    /** The rim lines' width in the slab's own px goes as scale to minus this. */
    static final float ZOOM_LINE_EXP = 0.5f;

    /** The picture's sideways shift through the slab, px, at a turn of sine {@code sine}. */
    static float shiftPx(float sine, float density) {
        float s = Math.min(Math.abs(sine), 0.99f);
        if (s == 0f) return 0f;
        double inc = Math.asin(s);
        double ref = Math.asin(s / IOR);
        double dp = THICKNESS_DP * (Math.tan(inc) - Math.tan(ref));
        return (float) Math.min(dp, MAX_SHIFT_DP) * density;
    }

    /** Schlick's reflectance at incidence {@code radians}. */
    static float fresnel(double radians) {
        double c = Math.cos(Math.min(radians, Math.PI / 2));
        double m = 1.0 - c;
        return (float) (F0 + (1.0 - F0) * m * m * m * m * m);
    }

    /**
     * The white the rim's line gains by Fresnel at a turn of sine {@code sine}, on an outline whose
     * normal faces the edge going away by {@code along} (-1..1): the far bevel meets the eye more
     * steeply, the near one less, which never takes light away. 0 flat.
     */
    static float rimFresnel(float sine, float along) {
        if (sine == 0f || along <= 0f) return 0f;
        double bevel = Math.toRadians(BEVEL_DEG);
        double turn = Math.asin(Math.min(Math.abs(sine), 1f));
        float raw = FRESNEL_GAIN * Math.max(0f, fresnel(bevel + turn * along) - fresnel(bevel));
        return (float) (FRESNEL_MAX * (1.0 - Math.exp(-raw / FRESNEL_MAX)));
    }

    /**
     * Where the glint stands on a slab turned by {@code (tiltX, tiltY)} ({@link GlassRefraction#tiltVector}),
     * into {@code out}: its centre in px from the slab's centre, its half width in px, and its white.
     * The face's normal leans toward the edge going away; the glint sits where that normal
     * reflects the light (high, up and to the left) to a viewer {@link #VIEW_DP} above, so it
     * travels across the face as the slab turns. White 0 flat.
     */
    static void glint(float tiltX, float tiltY, float density, @NonNull float[] out) {
        float s = (float) Math.hypot(tiltX, tiltY);
        out[2] = GLINT_WIDTH_DP * density;
        if (!(s > 0f)) {
            out[0] = 0f;
            out[1] = 0f;
            out[3] = 0f;
            return;
        }
        float nz = (float) Math.sqrt(Math.max(0f, 1f - Math.min(s * s, 1f)));
        float lx = GlassRefraction.KEY_LIGHT_X * LIGHT_SPREAD;
        float ly = GlassRefraction.KEY_LIGHT_Y * LIGHT_SPREAD;
        float ll = (float) Math.sqrt(lx * lx + ly * ly + 1f);
        lx /= ll;
        ly /= ll;
        float lz = 1f / ll;
        float nl = tiltX * lx + tiltY * ly + nz * lz;
        // The light reflected about the normal: the way the glint's ray leaves toward the eye.
        float vx = 2f * nl * tiltX - lx;
        float vy = 2f * nl * tiltY - ly;
        float vz = Math.max(2f * nl * nz - lz, 0.05f);
        float view = VIEW_DP * density;
        out[0] = -view * vx / vz;
        out[1] = -view * vy / vz;
        float u = Math.min(s / GLINT_ONSET_SINE, 1f);
        out[3] = GLINT_PEAK * u * u * (3f - 2f * u);
    }

    /** How much the picture through the glass is magnified at scale {@code scale}; 1 unscaled. */
    static float magnify(float scale) {
        if (!(scale > 0f)) return 1f;
        return Math.max(0.9f, Math.min(1.1f, 1f + ZOOM_MAG * (scale - 1f)));
    }

    /** The rim lines' width at scale {@code scale}, as a share of their flat width; 1 unscaled. */
    static float lineScale(float scale) {
        if (!(scale > 0f) || scale == 1f) return 1f;
        return (float) Math.pow(scale, -ZOOM_LINE_EXP);
    }
}
