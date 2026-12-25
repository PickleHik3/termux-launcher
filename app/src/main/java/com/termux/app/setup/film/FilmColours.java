package com.termux.app.setup.film;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;

/**
 * What the films are painted with: three warm blocks on a dark ground, tuned to the phone's accent.
 * The block nearest the accent takes its hue and the other two lean towards it, so the three stay
 * apart whatever the phone's colour is.
 */
final class FilmColours {

    private static final int MINT = 0xFFA6D9CF;
    private static final int SAND = 0xFFECDCB6;
    private static final int CORAL = 0xFFEE8F76;
    private static final int BLUE = 0xFF8FB3E8;
    private static final int GROUND_TOP = 0xFF0A1413;
    /** How far a block that is not the accent's leans towards it, in degrees. */
    private static final float LEAN = 12f;
    /** Below this chroma the accent is a grey, with no hue to take. */
    private static final float GREY = 6f;

    @ColorInt final int mint;
    @ColorInt final int sand;
    @ColorInt final int coral;
    /** The fourth block, for the one film that sorts into four. */
    @ColorInt final int blue;
    @ColorInt final int teal;
    @ColorInt final int ink;
    @ColorInt final int soft;
    @ColorInt final int groundTop;
    @ColorInt final int groundBottom;
    @ColorInt final int far;
    @ColorInt final int near;

    FilmColours(@ColorInt int accent) {
        float[] to = hct(accent);
        int[] blocks = {MINT, SAND, CORAL, BLUE};
        int nearest = 0;
        for (int i = 1; i < 3; i++)
            if (apart(hct(blocks[i])[0], to[0]) < apart(hct(blocks[nearest])[0], to[0])) nearest = i;
        boolean grey = to[1] < GREY;
        for (int i = 0; i < blocks.length && !grey; i++) blocks[i] = turned(blocks[i], to[0], i == nearest);
        mint = blocks[0];
        sand = blocks[1];
        coral = blocks[2];
        blue = blocks[3];
        float ground = grey ? hct(GROUND_TOP)[0] : to[0];
        groundTop = ColorUtils.M3HCTToColor(ground, 7f, 5.5f);
        groundBottom = ColorUtils.M3HCTToColor(ground, 9f, 11f);
        near = ColorUtils.M3HCTToColor(ground, 12f, 11.5f);
        far = ColorUtils.M3HCTToColor(ground, 14f, 17f);
        teal = ColorUtils.M3HCTToColor(ground, 18f, 34f);
        ink = ColorUtils.M3HCTToColor(ground, 8f, 8f);
        soft = ColorUtils.M3HCTToColor(ground, 8f, 92f);
    }

    @VisibleForTesting
    @NonNull
    static float[] hct(@ColorInt int colour) {
        float[] out = new float[3];
        ColorUtils.colorToM3HCT(colour, out);
        return out;
    }

    /** Degrees between two hues, the short way round. */
    static float apart(float a, float b) {
        float d = Math.abs(a - b) % 360f;
        return d > 180f ? 360f - d : d;
    }

    @ColorInt
    private static int turned(@ColorInt int colour, float hue, boolean whole) {
        float[] own = hct(colour);
        float way = ((hue - own[0]) % 360f + 540f) % 360f - 180f;
        float turn = whole ? way : Math.max(-LEAN, Math.min(LEAN, way));
        return ColorUtils.M3HCTToColor((own[0] + turn + 360f) % 360f, own[1], own[2]);
    }
}
