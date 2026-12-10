package com.termux.app.controlbar;

/**
 * How a status item's glyph and its number share one line ({@link DockItemForm.Form#GLYPH_LINE}),
 * in the Dock and in the top row alike: at full size where the pair fits its cell, shrunk together
 * to the room where it nearly does, and the glyph alone where even the least size does not. One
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
}
