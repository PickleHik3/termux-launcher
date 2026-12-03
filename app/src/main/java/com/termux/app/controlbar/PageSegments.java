package com.termux.app.controlbar;

/**
 * The numbered Home-page segments beside the Home pill (control bar refinement, "Home bar"), pure
 * geometry: how wide a segment is for its number, when they show, the segment's rect in a cell and
 * how far a number shrinks when the strip narrows the cells. The cells themselves, and so the hit
 * rects, are {@link MarkStrip}'s.
 */
public final class PageSegments {

    private PageSegments() {}

    /** A segment's height, in dp. */
    public static final float HEIGHT_DP = 28f;
    /** The least a segment is wide, in dp. */
    public static final float MIN_WIDTH_DP = 26f;
    /** The room each side of a number, in dp. */
    public static final float PAD_DP = 7f;
    /** The number's opacity when its page is not in front, of the ink. */
    public static final float IDLE_INK = 0.65f;
    /** The room a number keeps from the cell's edges when the cell is narrowed, in dp. */
    public static final float EDGE_DP = 1f;
    /** The least a number is shrunk to. */
    public static final float MIN_SCALE = 0.6f;
    /** How far the page in front's fill stands inside the track, in dp. */
    public static final float TRACK_PAD_DP = 3f;
    /** The fill under the page in front, of the ink. */
    public static final float LIT_FILL = 0.3f;

    /** Whether the segments show: not with a single Home page. */
    public static boolean shown(int pages) {
        return pages > 1;
    }

    /** A segment's width for its widest number, {@code widestPx} across. */
    public static float cellPx(float widestPx, float density) {
        return Math.max(MIN_WIDTH_DP * density, Math.max(0f, widestPx) + 2f * PAD_DP * density);
    }

    /** The segment's height in a row {@code rowPx} tall. */
    public static float heightPx(float rowPx, float density) {
        return Math.min(HEIGHT_DP * density, Math.max(0f, rowPx));
    }

    /** The segment's top when it is {@code heightPx} tall and centred on {@code centreY}. */
    public static float top(float centreY, float heightPx) {
        return centreY - heightPx / 2f;
    }

    /**
     * The track: one long capsule behind every number, from the first cell's start to the last
     * cell's end, written into {@code out} as {left, top, right, bottom}.
     */
    public static void track(float firstStart, float lastEnd, float top, float heightPx,
                             float[] out) {
        out[0] = firstStart;
        out[1] = top;
        out[2] = Math.max(firstStart, lastEnd);
        out[3] = top + heightPx;
    }

    /**
     * The fill under the page in front: its cell inside the track, {@link #TRACK_PAD_DP} in from
     * every side, written into {@code out} as {left, top, right, bottom}.
     */
    public static void litFill(float cellStart, float cellEnd, float top, float heightPx,
                               float density, float[] out) {
        float pad = Math.min(TRACK_PAD_DP * density, Math.min(cellEnd - cellStart, heightPx) / 4f);
        out[0] = cellStart + pad;
        out[1] = top + pad;
        out[2] = Math.max(out[0], cellEnd - pad);
        out[3] = Math.max(out[1], top + heightPx - pad);
    }

    /** The air each side of the AI page's mark inside its thumb, in dp: what a number has inside its own. */
    public static final float AIR_DP = PAD_DP - TRACK_PAD_DP;

    /**
     * The AI page's cell for a mark {@code markPx} wide: the thumb stands {@link #TRACK_PAD_DP} in
     * from the cell and leaves {@link #AIR_DP} round the mark.
     */
    public static float markCellPx(float markPx, float density) {
        return markPx + 2f * (TRACK_PAD_DP + AIR_DP) * density;
    }

    /** The scale a number {@code labelPx} wide is drawn at in a cell {@code cellPx} wide: 1 when it fits. */
    public static float labelScale(float labelPx, float cellPx, float density) {
        float room = cellPx - 2f * EDGE_DP * density;
        if (labelPx <= 0f || labelPx <= room) return 1f;
        return Math.max(MIN_SCALE, Math.max(0f, room) / labelPx);
    }
}
