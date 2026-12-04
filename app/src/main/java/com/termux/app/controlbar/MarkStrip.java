package com.termux.app.controlbar;

/**
 * The marks' cells along the control bar's row (#424), pure: packed from the row's start at their
 * own width with a fixed gap between, all narrowed alike when they would run past the length (the gaps too, once the cells are gone).
 * Home's page numbers and a Workspace's window pips ({@link WindowPips}) stand in these cells.
 * Positions run from the strip's start along it, x on a row and y down the rail. Built only when
 * the marks or the length change, never per draw.
 */
public final class MarkStrip {

    /** No mark: {@link #indexAt} past the marks, or no marks at all. */
    public static final int NONE = -1;

    private final int mCount;
    private final float mCell;
    private final float mGap;

    /**
     * @param count how many marks
     * @param cellPx a mark's width when they fit
     * @param gapPx the gap between two marks
     * @param lengthPx the room the strip has
     */
    public MarkStrip(int count, float cellPx, float gapPx, float lengthPx) {
        mCount = Math.max(0, count);
        float gap = Math.max(0f, gapPx);
        float cell = Math.max(0f, cellPx);
        if (mCount > 0) {
            float length = Math.max(0f, lengthPx);
            float fit = (length - gap * (mCount - 1)) / mCount;
            if (fit < 0f && mCount > 1) {
                // Even zero-width cells and the gaps do not fit: the gaps shrink too, so the strip
                // never reaches past its length (its taps stay in its own span).
                gap = length / (mCount - 1);
            }
            cell = Math.max(0f, Math.min(cell, fit));
        }
        mGap = gap;
        mCell = cell;
    }

    public int count() {
        return mCount;
    }

    public float cellWidth() {
        return mCell;
    }

    public float cellStart(int index) {
        return index * (mCell + mGap);
    }

    public float cellEnd(int index) {
        return cellStart(index) + mCell;
    }

    public float cellCentre(int index) {
        return cellStart(index) + mCell / 2f;
    }

    /** From the first cell's start to the last one's end. */
    public float packedLength() {
        return mCount == 0 ? 0f : cellEnd(mCount - 1);
    }

    /**
     * The mark under {@code x}: a cell, or the gap beside it (each half goes to its own side);
     * {@link #NONE} before the first or past the last.
     */
    public int indexAt(float x) {
        if (mCount == 0 || x < 0f || x > packedLength()) return NONE;
        return nearestIndex(x);
    }

    /** The mark nearest {@code x}, clamped to the ends; {@link #NONE} with no marks. */
    public int nearestIndex(float x) {
        if (mCount == 0) return NONE;
        float pitch = mCell + mGap;
        if (pitch <= 0f) return 0;
        // A cell owns its own width and half the gap either side.
        int index = (int) Math.floor((x + mGap / 2f) / pitch);
        return Math.max(0, Math.min(mCount - 1, index));
    }
}
