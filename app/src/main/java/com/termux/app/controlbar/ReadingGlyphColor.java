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
    /** Light bars: the tone each band's hue needs to read as itself (yellow turns olive when dark). */
    static final double TONE_LIGHT = 42d;
    static final double TONE_LIGHT_YELLOW = 60d;
    static final double TONE_LIGHT_ORANGE = 52d;

    /**
     * The hue of use {@code percent} (0 to 100, held to it): flat inside a band and a smoothstep
     * across the {@link #EDGE_BLEND} either side of each edge.
     */
    static double hueFor(float percent) {
        return along(percent, HUE_GREEN, HUE_YELLOW, HUE_ORANGE, HUE_RED);
    }

    /** The tone of use {@code percent}: one for a dark bar, the bands' own on a light one. */
    static double toneFor(float percent, boolean dark) {
        if (dark) return TONE_DARK;
        return along(percent, TONE_LIGHT, TONE_LIGHT_YELLOW, TONE_LIGHT_ORANGE, TONE_LIGHT);
    }

    private static double along(float percent, double green, double yellow, double orange, double red) {
        float u = Math.max(0f, Math.min(100f, percent));
        double v = green;
        v = blend(v, yellow, u, GREEN_TO);
        v = blend(v, orange, u, YELLOW_TO);
        v = blend(v, red, u, ORANGE_TO);
        return v;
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
        int design = Hct.from(hueFor(percent), CHROMA, toneFor(percent, dark)).toInt();
        return MaterialColors.harmonize(design, primary);
    }

    /** The fill of a battery holding {@code level} percent: the bands inverted, full green, low red. */
    @ColorInt
    public static int batteryFill(float level, @ColorInt int primary, boolean dark) {
        return fill(100f - Math.max(0f, Math.min(100f, level)), primary, dark);
    }
}
