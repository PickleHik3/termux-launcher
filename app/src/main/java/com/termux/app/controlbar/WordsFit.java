package com.termux.app.controlbar;

/**
 * How a status item's text takes the room it has: at its most (on one line, the size its
 * neighbours stand at), shrunk with the width until it fits whole, and cut with an ellipsis only
 * below the least size a reading stands at ({@link GlyphLineFit#leastScale}). Everything on one
 * line (glyph, number, words and the gaps between) shares one scale, so the line keeps its
 * proportions as it shrinks. Pure; the drawer measures and draws.
 */
final class WordsFit {

    private WordsFit() {}

    /**
     * The scale a line {@code naturalPx} wide at scale 1 stands at in {@code roomPx}: {@code most}
     * where it fits, shrunk to the room where it does not, never below {@code least} (nor above
     * {@code most}). Where even {@code least} overruns, the caller cuts its words.
     */
    static float scale(float naturalPx, float roomPx, float most, float least) {
        float floor = Math.min(least, most);
        if (naturalPx <= 0f) return most;
        if (roomPx <= 0f) return floor;
        return Math.max(floor, Math.min(most, roomPx / naturalPx));
    }
}
