package com.termux.app.controlbar;

/**
 * How the status row's items stand by their content, one gap apart, in either bar: the Dock's grid
 * ({@code ControlBarView.placeGrid}) and the top bar (the top spot, {@code ControlBarView.topSpot}) read it the
 * same way, so the status row is one thing wherever it shows.
 *
 * <p>Each item has the run of cells its span gives it. Home's badge stands from its span's start as
 * wide as its glyph (and label, when that fits); a Workspace's chip as long as its number and dots.
 * The marks or the readings, when their span starts where the item before them ends (the marks
 * after the badge, the readings after the marks), start one gap after what that one drew, so a badge narrower than its span leaves
 * no hole. Its room still ends at its own span's end. Anything else the layout puts between two
 * items, an empty cell included, keeps its room; an item that drew nothing passes the run on.
 *
 * <p>Fed in cell order, line by line; {@link #reset} before each row. Holds four numbers, so a bar
 * keeps one and allocates nothing.
 */
public final class StatusRun {

    /** The gap between two status items, dp. */
    public static final float GAP_DP = 8f;

    private int mLine = -1;
    private int mEndCell = -1;
    private float mDrawnEndPx = Float.NaN;

    /** Starts a new row: nothing drawn before the next item. */
    public void reset() {
        mLine = -1;
        mEndCell = -1;
        mDrawnEndPx = Float.NaN;
    }

    /**
     * Where an item on {@code line} from cell {@code firstCell} starts, its span starting at
     * {@code spanFromPx}: one {@code gapPx} after what the item before drew when their spans meet
     * and that is before the span's start; else the span's start.
     */
    public float startPx(int line, int firstCell, float spanFromPx, float gapPx) {
        if (!follows(line, firstCell) || Float.isNaN(mDrawnEndPx)) return spanFromPx;
        float after = mDrawnEndPx + gapPx;
        return after < spanFromPx ? after : spanFromPx;
    }

    /**
     * The item on {@code line} over cells {@code firstCell} to {@code endCell} drew up to
     * {@code drawnEndPx} (NaN: it drew nothing, and what stood before it stays the run's end).
     */
    public void drew(int line, int firstCell, int endCell, float drawnEndPx) {
        if (!follows(line, firstCell)) mDrawnEndPx = Float.NaN;
        if (!Float.isNaN(drawnEndPx)) mDrawnEndPx = drawnEndPx;
        mLine = line;
        mEndCell = endCell;
    }

    private boolean follows(int line, int firstCell) {
        return line == mLine && firstCell == mEndCell;
    }
}
