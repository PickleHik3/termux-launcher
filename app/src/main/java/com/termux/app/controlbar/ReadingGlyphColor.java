package com.termux.app.controlbar;

import androidx.annotation.ColorInt;

import com.google.android.material.color.utilities.Hct;
import com.termux.app.controlbar.ReadingGlyphTone.Role;

/**
 * The colour a status glyph's fill wears (#491). Normally the scheme's own role colour (primary for
 * the processor, tertiary for memory, secondary for the battery) at low saturation: its hue kept,
 * its chroma held to {@link #TONAL_CHROMA_MAX} and its tone fixed per polarity, so it reads on a
 * light bar, a dark one and under the wallpaper-colour scheme and is never grey or a surface colour.
 * Amber and red appear only for the warning and critical roles ({@link ReadingGlyphTone}). Pure.
 */
public final class ReadingGlyphColor {

    private ReadingGlyphColor() {}

    /** The most chroma a tonal fill keeps: muted, never loud. */
    static final double TONAL_CHROMA_MAX = 36d;
    /** The least it keeps, so a near-grey scheme role still reads as a colour. */
    static final double TONAL_CHROMA_MIN = 16d;
    static final double TONE_DARK = 76d;
    static final double TONE_LIGHT = 46d;

    /** The warning and critical hues in HCT degrees, at a stronger chroma so they are never missed. */
    static final double HUE_AMBER = 75d;
    static final double HUE_RED = 27d;
    static final double ALERT_CHROMA = 72d;
    static final double AMBER_TONE_DARK = 80d;
    static final double AMBER_TONE_LIGHT = 56d;
    static final double RED_TONE_DARK = 68d;
    static final double RED_TONE_LIGHT = 46d;

    /** The fill of a glyph in {@code role}: {@code scheme} is the scheme colour its glyph owns. */
    @ColorInt
    public static int fill(Role role, @ColorInt int scheme, boolean dark) {
        switch (role) {
            case CRITICAL:
                return Hct.from(HUE_RED, ALERT_CHROMA, dark ? RED_TONE_DARK : RED_TONE_LIGHT).toInt();
            case WARNING:
                return Hct.from(HUE_AMBER, ALERT_CHROMA, dark ? AMBER_TONE_DARK : AMBER_TONE_LIGHT).toInt();
            default:
                return tonal(scheme, dark);
        }
    }

    /** {@code scheme}'s hue, muted, at the polarity's tone. */
    @ColorInt
    static int tonal(@ColorInt int scheme, boolean dark) {
        Hct source = Hct.fromInt(scheme);
        double chroma = Math.max(TONAL_CHROMA_MIN, Math.min(TONAL_CHROMA_MAX, source.getChroma()));
        return Hct.from(source.getHue(), chroma, dark ? TONE_DARK : TONE_LIGHT).toInt();
    }
}
