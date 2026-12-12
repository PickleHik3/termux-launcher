package com.termux.app.controlbar;

/**
 * The marks' cells along the control bar's row (#424), pure: packed from the row's start at their
 * own widths with a fixed gap between, all narrowed alike when they would run past the length (the
 * gaps too, once the cells are gone). Home's page numbers and a Workspace's window pips
 * ({@link WindowPips}) stand in cells of one width; a window's tab is as wide as its name
 * ({@link WindowPips#hugTabsPx}). Positions run from the strip's start along it, x on a row and y
 * down the rail. Built only when the marks or the length change, never per draw.
 */
public final class MarkStrip {

    /** No mark: {@link #indexAt} past the marks, or no marks at all. */
    public static final int NONE = -1;

    private final int mCount;
    /** Each cell's start along the strip, then the end of the last: {@code mCount + 1} entries. */
    private final float[] mStarts;
    private final float[] mWidths;
    private final float mGap;

    /**
     * @param count how many marks
     * @param cellPx a mark's width when they fit
     * @param gapPx the gap between two marks
     * @param lengthPx the room the strip has
     */
    public MarkStrip(int count, float cellPx, float gapPx, float lengthPx) {
        this(uniform(count, cellPx), gapPx, lengthPx);
    }

    /**
     * @param cellsPx each mark's width when they fit
     * @param gapPx the gap between two marks
     * @param lengthPx the room the strip has
     */
    public MarkStrip(float[] cellsPx, float gapPx, float lengthPx) {
        mCount = cellsPx.length;
        mWidths = new float[mCount];
        mStarts = new float[mCount + 1];
        float gap = Math.max(0f, gapPx);
        float sum = 0f;
        for (int i = 0; i < mCount; i++) {
            mWidths[i] = Math.max(0f, cellsPx[i]);
            sum += mWidths[i];
        }
        if (mCount > 0) {
            float length = Math.max(0f, lengthPx);
            float fit = length - gap * (mCount - 1);
            if (fit < 0f && mCount > 1) {
                // Even zero-width cells and the gaps do not fit: the gaps shrink too, so the strip
                // never reaches past its length (its taps stay in its own span).
                gap = length / (mCount - 1);
            }
            if (sum > Math.max(0f, fit)) {
                float shrink = sum <= 0f ? 0f : Math.max(0f, fit) / sum;
                for (int i = 0; i < mCount; i++) mWidths[i] *= shrink;
            }
        }
        mGap = gap;
        float at = 0f;
        for (int i = 0; i < mCount; i++) {
            mStarts[i] = at;
            at += mWidths[i] + (i < mCount - 1 ? gap : 0f);
        }
        mStarts[mCount] = at;
    }

    private static float[] uniform(int count, float cellPx) {
        float[] cells = new float[Math.max(0, count)];
        java.util.Arrays.fill(cells, cellPx);
        return cells;
    }

    public int count() {
        return mCount;
    }

    /** A mark's width: the narrowest, when they differ (a window's form reads it, {@link WindowPips#form}). */
    public float cellWidth() {
        if (mCount == 0) return 0f;
        float least = mWidths[0];
        for (int i = 1; i < mCount; i++) least = Math.min(least, mWidths[i]);
        return least;
    }

    public float cellStart(int index) {
        return mStarts[index];
    }

    public float cellEnd(int index) {
        return mStarts[index] + mWidths[index];
    }

    public float cellCentre(int index) {
        return mStarts[index] + mWidths[index] / 2f;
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
        if (packedLength() <= 0f) return 0;
        // A cell owns its own width and half the gap either side.
        for (int i = 0; i < mCount - 1; i++) {
            if (x < cellEnd(i) + mGap / 2f) return i;
        }
        return mCount - 1;
    }
}
