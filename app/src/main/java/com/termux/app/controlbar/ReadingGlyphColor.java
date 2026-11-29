package com.termux.app.controlbar;

import androidx.annotation.ColorInt;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.color.utilities.Hct;

/**
 * The colour a reading glyph's fill wears: green while there is room, then yellow, orange and red as
 * the load climbs, each hue harmonized toward the scheme's primary (Material's
 * {@code Blend.harmonize}: the hue moves at most 15 degrees toward it) at one fixed tone and chroma
 * per polarity, so it reads on a light bar, a dark one, black and Material You, and under the
 * launcher's scheme chrome, whose primary is what the bar already carries. The battery runs the
 * other way ({@link #batteryFill}): full is green, low is red. Pure.
 */
public final class ReadingGlyphColor {

    private ReadingGlyphColor() {}

    /** Where each band ends, in percent of use: green to 50, yellow to 70, orange to 85, red above. */
    static final float GREEN_TO = 50f;
    static final float YELLOW_TO = 70f;
    static final float ORANGE_TO = 85f;
    /** How far either side of an edge the two bands blend, in percent. */
    static final float EDGE_BLEND = 5f;

    /** The bands' hues in HCT degrees. */
    static final double HUE_GREEN = 145d;
    static final double HUE_YELLOW = 105d;
    static final double HUE_ORANGE = 62d;
    static final double HUE_RED = 27d;

    /** HCT chroma and tone of every hue: the tone is the polarity's, so lightness never tells the bands apart. */
    static final double CHROMA = 62d;
    static final double TONE_DARK = 72d;
    static final double TONE_LIGHT = 42d;

    /**
     * The hue of use {@code percent} (0 to 100, held to it): flat inside a band and a smoothstep
     * across the {@link #EDGE_BLEND} either side of each edge.
     */
    static double hueFor(float percent) {
        float u = Math.max(0f, Math.min(100f, percent));
        double hue = HUE_GREEN;
        hue = blend(hue, HUE_YELLOW, u, GREEN_TO);
        hue = blend(hue, HUE_ORANGE, u, YELLOW_TO);
        hue = blend(hue, HUE_RED, u, ORANGE_TO);
        return hue;
    }

    /** {@code from} turning to {@code to} across {@code edge} +- {@link #EDGE_BLEND}; {@code from} below, {@code to} above. */
    private static double blend(double from, double to, float u, float edge) {
        float t = (u - (edge - EDGE_BLEND)) / (2f * EDGE_BLEND);
        if (t <= 0f) return from;
        if (t >= 1f) return to;
        double eased = t * t * (3d - 2d * t);
        return from + (to - from) * eased;
    }

    /** The fill of a glyph showing {@code percent} in use, harmonized toward {@code primary}. */
    @ColorInt
    public static int fill(float percent, @ColorInt int primary, boolean dark) {
        int design = Hct.from(hueFor(percent), CHROMA, dark ? TONE_DARK : TONE_LIGHT).toInt();
        return MaterialColors.harmonize(design, primary);
    }

    /** The fill of a battery holding {@code level} percent: the bands inverted, full green, low red. */
    @ColorInt
    public static int batteryFill(float level, @ColorInt int primary, boolean dark) {
        return fill(100f - Math.max(0f, Math.min(100f, level)), primary, dark);
    }
}
