package com.termux.app.controlbar;

/**
 * How a status item's text takes the room it has: as large as the item's height allows, shrunk
 * with the width until it fits whole, and cut with an ellipsis only below the least size a reading
 * stands at ({@link GlyphLineFit#leastScale}). Everything on one line (glyph, number, words and the
 * gaps between) shares one scale, so the line keeps its proportions as it grows and shrinks. Pure;
 * the drawer measures and draws.
 */
final class WordsFit {

    private WordsFit() {}

    /** The share of an item's height one line of its text and glyph may fill. */
    static final float LINE_FILL = 0.45f;

    /** The most an item's line grows to, however tall the item: twice its size on a Dock line. */
    static final float MOST_SCALE = 2f;

    /**
     * The scale a line fills an item {@code heightPx} tall at: its tallest part, {@code tallestPx}
     * at scale 1, takes {@link #LINE_FILL} of the height, at most {@link #MOST_SCALE}.
     */
    static float heightScale(float heightPx, float tallestPx) {
        if (tallestPx <= 0f || heightPx <= 0f) return 1f;
        return Math.min(MOST_SCALE, heightPx * LINE_FILL / tallestPx);
    }

    /**
     * The scale a line {@code naturalPx} wide at scale 1 stands at in {@code roomPx}: {@code most}
     * where it fits, shrunk to the room where it does not, never below {@code least} (nor above
     * {@code most}). Below {@link #fits} the caller cuts its words.
     */
    static float scale(float naturalPx, float roomPx, float most, float least) {
        float floor = Math.min(least, most);
        if (naturalPx <= 0f) return most;
        if (roomPx <= 0f) return floor;
        return Math.max(floor, Math.min(most, roomPx / naturalPx));
    }

    /** Whether a line {@code naturalPx} wide at scale 1 holds whole in {@code roomPx} at {@code scale}. */
    static boolean fits(float naturalPx, float roomPx, float scale) {
        return naturalPx * scale <= roomPx + 0.5f;
    }
}
