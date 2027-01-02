package com.termux.app.controlbar;

import com.termux.app.controlbar.dock.model.DockBlock;

/**
 * The Dock's sizes for status items, from the one number every reading is set in: the gap between
 * a glyph and its number and the air an item keeps from its cell's edges grow with the number; the
 * glyph grows with the font scale too, by its square root, so larger digits never stand beside an
 * unchanged glyph and a one-cell item at a large font scale still has room for its number. Pure;
 * the drawer asks it.
 */
final class DockMetrics {

    private DockMetrics() {}

    /** A status glyph's box at font scale 1, dp: beside the 14.5 sp reading. */
    static final float GLYPH_DP = ReadingGlyphLayout.GLYPH_DP;

    /** The gap between a glyph and its number over the number's size: 2 dp at font scale 1. */
    static final float GAP_PER_NUMBER = 2f / BarType.READING_SP;

    /**
     * The air an item keeps from each side of its cell over the number's size: 2 dp at font scale
     * 1, so two items side by side stand 4 dp apart and a number never touches the next glyph.
     */
    static final float EDGE_PER_NUMBER = 2f / BarType.READING_SP;

    /**
     * A status glyph's box at {@code fontScale} and {@code density}, px: 16 dp at 1, about 18 dp at
     * 1.3 and 23 dp at 2, where the number beside it has grown to 1.3 and 2 times.
     */
    static float glyphPx(float fontScale, float density) {
        return GLYPH_DP * density * (float) Math.sqrt(Math.max(1f, fontScale));
    }

    /** The gap between a glyph and a number {@code numberPx} tall, px. */
    static float gapPx(float numberPx) {
        return numberPx * GAP_PER_NUMBER;
    }

    /** The air an item with a number {@code numberPx} tall keeps from each side of its cell, px. */
    static float edgePx(float numberPx) {
        return numberPx * EDGE_PER_NUMBER;
    }

    /**
     * How much larger or smaller {@code block}'s glyph stands than the box, so the glyphs on a line
     * look one size: their art shares a 24-unit box and a 1.8 stroke, but the processor's chip
     * fills it 14.4 units square while the memory stick is 10 tall and the battery 8.4, so at one
     * box the chip read largest and the battery smallest (pong 12-10, 39z.png). Each is scaled to
     * about the same inked area.
     */
    static float optical(@androidx.annotation.NonNull DockBlock block) {
        switch (block) {
            case CPU: return 0.88f;
            case MEMORY: return 1.07f;
            case BATTERY: return 1.12f;
            default: return 1f;
        }
    }
}
