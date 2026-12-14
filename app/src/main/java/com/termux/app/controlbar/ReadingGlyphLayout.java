package com.termux.app.controlbar;

import com.termux.app.statusbar.AiUnloadGauge;

/**
 * The reading glyphs' art: where each body's ink stands in its 24-unit drawable and how much of it
 * a level fills. Pure arithmetic; the drawer applies the answers. The drawables are drawn at
 * {@link #GLYPH_DP} at font scale 1 (one stroke of 1.8 units, #491).
 */
public final class ReadingGlyphLayout {

    private ReadingGlyphLayout() {}

    /** The side of the square every glyph drawable is drawn in, dp. */
    public static final float GLYPH_DP = 16f;
    /** The air between a glyph and the words beside it in the larger forms, dp. */
    public static final float GAP_DP = 5f;
    /** Where each body's ink starts and ends down its drawable, as fractions of its 24 units. */
    public static final float CPU_BODY_TOP = 8.4f / 24f;
    public static final float CPU_BODY_BOTTOM = 15.6f / 24f;
    public static final float RAM_BODY_TOP = 9f / 24f;
    public static final float RAM_BODY_BOTTOM = 13.8f / 24f;
    /** The horizontal battery's body fills left to right between these columns (the nub stays outside). */
    public static final float BATTERY_BODY_LEFT = 3.9f / 24f;
    public static final float BATTERY_BODY_RIGHT = 18.3f / 24f;
    /** Where the bolt is centred along the battery's drawable, as a fraction. */
    public static final float BATTERY_BOLT_CENTRE = 11.1f / 24f;
    /** The battery body's top and bottom rows, as fractions (where its dash stands). */
    public static final float BATTERY_BODY_TOP = 9f / 24f;
    public static final float BATTERY_BODY_BOTTOM = 15f / 24f;
    /** The neutral dash of an unknown reading: half its length and its thickness, as fractions of the glyph's side. */
    public static final float DASH_HALF_WIDTH = 2.6f / 24f;
    public static final float DASH_THICKNESS = 1.8f / 24f;

    /**
     * The first pixel row of a body's fill for {@code step} of {@link ReadingGlyphs#STEPS}, between
     * its ink top and bottom rows: the body is filled from the bottom up to here. {@code step} below
     * zero (unknown) fills nothing.
     */
    public static int fillTopRow(int step, int inkTopPx, int inkBottomPx) {
        if (step < 0) return inkBottomPx;
        return AiUnloadGauge.fillTopRow(step / (float) ReadingGlyphs.STEPS, inkTopPx, inkBottomPx);
    }

    /**
     * The first pixel column past a horizontal body's fill for {@code step} of
     * {@link ReadingGlyphs#STEPS}, between its ink left and right columns: the body is filled from
     * the left up to here. {@code step} below zero (unknown) fills nothing.
     */
    public static int fillRightCol(int step, int inkLeftPx, int inkRightPx) {
        if (step < 0) return inkLeftPx;
        float clamped = Math.min(1f, step / (float) ReadingGlyphs.STEPS);
        return inkLeftPx + Math.round(clamped * Math.max(0, inkRightPx - inkLeftPx));
    }
}
