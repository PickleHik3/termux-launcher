package com.termux.app.controlbar;

/**
 * How a status item's glyph and its number share one line ({@link DockItemForm.Form#GLYPH_LINE}),
 * in the Dock and in the top row alike: at full size where the pair fits its cell, shrunk together
 * to the room where it nearly does, the number without its unit ("100" for "100%") where even the
 * least size does not hold it whole, and the glyph alone where nothing does. One
 * line never turns into two: the glyph over its number is the two-line form
 * ({@link DockItemForm.Form#STACK}), which only an item two lines tall wears. Pure; the drawer
 * draws the answer.
 */
final class GlyphLineFit {

    private GlyphLineFit() {}

    /**
     * The least a pair shrinks to: its number at the size the pane's row draws its readings at,
     * the smallest a reading's number stands anywhere.
     */
    static final float LEAST_SCALE = com.termux.app.statusbar.PaneRowPolicy.READING_SP / BarType.READING_SP;

    /** The answer when the pair does not fit at its least size: the glyph stands alone. */
    static final float GLYPH_ALONE = 0f;

    /** The unit a reading drops before its number: a cramped cell shows "100" beside the glyph. */
    static final String UNIT = "%";

    /** The least air a pair keeps from each side of its cell, dp. */
    static final float EDGE_DP = 1f;

    /**
     * The scale a glyph and number {@code pairPx} wide at full size are drawn at in a cell
     * {@code cellPx} wide: 1 where they fit, less where they must shrink, or {@link #GLYPH_ALONE}.
     */
    static float scale(float pairPx, float cellPx, float density) {
        float room = cellPx - 2f * EDGE_DP * density;
        if (pairPx <= room) return 1f;
        if (room <= 0f) return GLYPH_ALONE;
        float scale = room / pairPx;
        return scale >= LEAST_SCALE ? scale : GLYPH_ALONE;
    }

    /** Where {@code text}'s number ends without its {@link #UNIT}: its length when it has none. */
    static int bareEnd(String text) {
        return text.length() > UNIT.length() && text.endsWith(UNIT) ? text.length() - UNIT.length() : text.length();
    }

    /**
     * Whether a reading stands without its unit: its whole pair ({@code wholePairPx} at full size)
     * does not fit {@code cellPx} even at the least size, and the pair without the unit
     * ({@code barePairPx}) does.
     */
    static boolean dropsUnit(float wholePairPx, float barePairPx, float cellPx, float density) {
        return scale(wholePairPx, cellPx, density) == GLYPH_ALONE && scale(barePairPx, cellPx, density) != GLYPH_ALONE;
    }

    /**
     * The scale Minimal's caption {@code captionPx} wide over its meter is drawn at in a cell
     * {@code cellPx} wide: 1 where it fits, less where it must shrink. A caption wider than its
     * cell was cut at the cell's edge and read as one word with its neighbour's ("CPUMEM" on pong
     * at font scale 2.0).
     */
    static float captionScale(float captionPx, float cellPx, float density) {
        return fitScale(captionPx, cellPx - 2f * EDGE_DP * density);
    }

    /** The scale that brings {@code px} into {@code roomPx}: 1 where it fits, 0 where there is no room. */
    static float fitScale(float px, float roomPx) {
        if (px <= roomPx) return 1f;
        return roomPx <= 0f ? 0f : roomPx / px;
    }
}
