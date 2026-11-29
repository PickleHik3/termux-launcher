package com.termux.app.controlbar;

import com.termux.app.statusbar.AiUnloadGauge;

/**
 * Where the reading pill's glyphs stand and how much of each body a level fills. Pure arithmetic;
 * the bar's drawing applies the answers. The glyph drawables are 24 unit squares drawn at
 * {@link #GLYPH_DP}; each stands in a cell as wide as its ink, so the cluster takes little room.
 */
public final class ReadingGlyphLayout {

    private ReadingGlyphLayout() {}

    /** The side of the square every glyph drawable is drawn in, dp. */
    public static final float GLYPH_DP = 22f;
    /** The room each glyph's ink needs along a row, dp (the chip's pins, the stick, the battery). */
    public static final float CPU_CELL_DP = 16f;
    public static final float RAM_CELL_DP = 10f;
    public static final float BATTERY_CELL_DP = 10f;
    /** The air between two glyphs, dp. */
    public static final float GAP_DP = 3f;
    /** The weather's icon and its distance from the temperature, dp. */
    public static final float WEATHER_ICON_DP = 14f;
    public static final float WEATHER_GAP_DP = 2f;

    /** Where each body's ink starts and ends down its drawable, as fractions of its 24 units. */
    public static final float CPU_BODY_TOP = 8.4f / 24f;
    public static final float CPU_BODY_BOTTOM = 15.6f / 24f;
    public static final float RAM_BODY_TOP = 5.3f / 24f;
    public static final float RAM_BODY_BOTTOM = 15.7f / 24f;
    public static final float BATTERY_BODY_TOP = 6.3f / 24f;
    public static final float BATTERY_BODY_BOTTOM = 19.7f / 24f;

    /** The weather's cell along a row: icon, gap and the temperature, or nothing when there is none. */
    public static float weatherWidthPx(float density, float textPx) {
        if (textPx <= 0f) return 0f;
        return (WEATHER_ICON_DP + WEATHER_GAP_DP) * density + textPx;
    }

    /**
     * The cluster's length along a row: the three glyph cells, the weather's cell when there is
     * one, a gap between each pair.
     */
    public static float rowWidthPx(float density, float weatherPx) {
        float glyphs = (CPU_CELL_DP + RAM_CELL_DP + BATTERY_CELL_DP + 2f * GAP_DP) * density;
        return weatherPx > 0f ? glyphs + GAP_DP * density + weatherPx : glyphs;
    }

    /** The cluster's length across the glyph row alone (the rail's first line). */
    public static float glyphsWidthPx(float density) {
        return rowWidthPx(density, 0f);
    }

    /**
     * The first pixel row of a body's fill for {@code step} of {@link ReadingGlyphs#STEPS}, between
     * its ink top and bottom rows: the body is filled from the bottom up to here. {@code step} below
     * zero (unknown) fills nothing.
     */
    public static int fillTopRow(int step, int inkTopPx, int inkBottomPx) {
        if (step < 0) return inkBottomPx;
        return AiUnloadGauge.fillTopRow(step / (float) ReadingGlyphs.STEPS, inkTopPx, inkBottomPx);
    }
}
