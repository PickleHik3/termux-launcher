package com.termux.app.controlbar;

import com.termux.app.statusbar.AiUnloadGauge;

/**
 * Where the reading pill's glyphs stand and how much of each body a level fills. Pure arithmetic;
 * the bar's drawing applies the answers. The glyph drawables are 24 unit squares drawn at
 * {@link #GLYPH_DP} (16 dp, one stroke of 1.8 units and one optical size for all four, #491); each stands in a cell as wide as its ink, so the cluster takes little room.
 */
public final class ReadingGlyphLayout {

    private ReadingGlyphLayout() {}

    /** The side of the square every glyph drawable is drawn in, dp. */
    public static final float GLYPH_DP = 16f;
    /** The room each glyph's ink needs along a row, dp (the chip's pins, the stick, the battery). */
    public static final float CPU_CELL_DP = 15.5f;
    public static final float RAM_CELL_DP = 15.5f;
    public static final float BATTERY_CELL_DP = 15.5f;
    /** The air between two glyphs along a row, and on each side of the divider, dp. */
    public static final float GAP_DP = 5f;
    /** The air between two glyphs down the rail: its fixed 52 dp width holds the three cells and no more. */
    public static final float RAIL_GAP_DP = 2.5f;
    /** The weather's icon and its distance from the temperature, dp. */
    public static final float WEATHER_ICON_DP = 16f;
    public static final float WEATHER_GAP_DP = 2f;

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

    /** The fine divider between the meters and the weather: its width and its ink alpha, of 255. */
    public static final float DIVIDER_DP = 1f;
    public static final int DIVIDER_ALPHA = 64;
    /** How far the divider stops short of the capsule's top and bottom (and of the rail's cluster ends), dp. */
    public static final float DIVIDER_INSET_DP = 7f;
    /** Down the rail: the air between the glyph box and the weather's line, and the divider's inset at each end, dp. */
    public static final float RAIL_LINE_GAP_DP = 2f;
    public static final float RAIL_DIVIDER_INSET_DP = 4f;
    /** The lowest ink in a glyph box (the chip's pins), as a fraction of its side. */
    public static final float GLYPH_INK_BOTTOM = 22.8f / 24f;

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
        float glyphs = cellsPx(density, GAP_DP);
        return weatherPx > 0f ? glyphs + dividerSpanPx(density) + weatherPx : glyphs;
    }

    /** What the divider takes along a row between the battery and the weather: the gap, the line, the gap. */
    public static float dividerSpanPx(float density) {
        return (2f * GAP_DP + DIVIDER_DP) * density;
    }

    /** The three cells and the two gaps between them, px. */
    private static float cellsPx(float density, float gapDp) {
        return (CPU_CELL_DP + RAM_CELL_DP + BATTERY_CELL_DP + 2f * gapDp) * density;
    }

    /** The cluster's length across the glyph row alone (the rail's first line), at the rail's gap. */
    public static float glyphsWidthPx(float density) {
        return cellsPx(density, RAIL_GAP_DP);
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

    /**
     * Down the rail, where the hairline's centre stands below the glyph line's top: halfway between
     * the lowest glyph ink and the weather's line, so the air above and below it is equal. At 16 dp
     * the ink ends 15.2 dp down and the weather's line starts at 18 dp, so the hairline centres at
     * 16.6 dp with 1.4 dp of air either side of its 1 dp.
     */
    public static float railDividerCentrePx(float glyphSidePx, float density) {
        float inkBottom = glyphSidePx * GLYPH_INK_BOTTOM;
        float weatherTop = glyphSidePx + RAIL_LINE_GAP_DP * density;
        return (inkBottom + weatherTop) / 2f;
    }
}
