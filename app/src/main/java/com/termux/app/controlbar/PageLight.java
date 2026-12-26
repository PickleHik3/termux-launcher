package com.termux.app.controlbar;

import androidx.annotation.ColorInt;

import com.google.android.material.color.utilities.Hct;

/**
 * The colour the page in front is lit in, on the pinned apps' page line and the Dock's page dots:
 * the accent's hue made vivid, at a tone that stands off the glass. The accent itself is a text
 * colour, near black on a light theme, and would mark the page without lighting it. Pure.
 */
final class PageLight {

    /** The least chroma it wears: past what a role colour keeps, so it reads as a light. */
    static final double CHROMA_MIN = 64d;
    /** Under this the scheme is grey on purpose, and so is the light. */
    static final double GREY_CHROMA = 8d;
    static final double TONE_DARK = 84d;
    static final double TONE_LIGHT = 48d;
    /** The darkest accent that reads on a dark bar, and the lightest on a light one. */
    static final double READS_ON_DARK = 60d;
    static final double READS_ON_LIGHT = 55d;

    private PageLight() {
    }

    /** The light for {@code accent}, on a {@code dark} bar or a light one. */
    @ColorInt
    static int of(@ColorInt int accent, boolean dark) {
        Hct source = Hct.fromInt(accent);
        double chroma = source.getChroma() < GREY_CHROMA ? source.getChroma()
            : Math.max(CHROMA_MIN, source.getChroma());
        return Hct.from(source.getHue(), chroma, dark ? TONE_DARK : TONE_LIGHT).toInt();
    }

    /**
     * What a lit tool or key is drawn in: {@code accent} where it reads, else the light. The bar's
     * ink follows what lies under its glass and the accent the theme, so a light theme's accent
     * can stand on a dark bar.
     */
    @ColorInt
    static int legible(@ColorInt int accent, boolean dark) {
        double tone = Hct.fromInt(accent).getTone();
        return (dark ? tone >= READS_ON_DARK : tone <= READS_ON_LIGHT) ? accent : of(accent, dark);
    }
}
