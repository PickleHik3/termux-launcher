package com.termux.app.controlbar;

/**
 * The marks' cells along the control bar's row (#424), pure: packed from the row's start at their
 * own width with a fixed gap between, all narrowed alike when they would run past the length.
 * Home's page numbers and a Workspace's window pips ({@link WindowPips}) stand in these cells.
 * Positions run from the strip's start along it, x on a row and y down the rail. Built only when
 * the marks or the length change, never per draw.
 */
public final class MarkStrip {

    /** No mark: {@link #indexAt} past the marks, or no marks at all. */
    public static final int NONE = -1;

    private final int mCount;
    private final float mCell;
    /** The first cell's width: its own where the first mark is wider than the rest (the AI page's). */
    private final float mFirst;
    private final float mGap;

    /**
     * @param count how many marks
     * @param cellPx a mark's width when they fit
     * @param gapPx the gap between two marks
     * @param lengthPx the room the strip has
     */
    public MarkStrip(int count, float cellPx, float gapPx, float lengthPx) {
        this(count, cellPx, gapPx, lengthPx, cellPx);
    }

    /**
     * As above with the first cell {@code firstCellPx} wide; when the room is short every cell is
     * narrowed by the same share.
     */
    public MarkStrip(int count, float cellPx, float gapPx, float lengthPx, float firstCellPx) {
        mCount = Math.max(0, count);
        mGap = Math.max(0f, gapPx);
        float cell = Math.max(0f, cellPx);
        float first = Math.max(0f, firstCellPx);
        if (mCount > 0) {
            float natural = first + cell * (mCount - 1);
            float room = Math.max(0f, lengthPx) - mGap * (mCount - 1);
            if (natural > 0f && room < natural) {
                float share = Math.max(0f, room) / natural;
                cell *= share;
                first *= share;
            }
        }
        mCell = cell;
        mFirst = first;
    }

    public int count() {
        return mCount;
    }

    public float cellWidth() {
        return mCell;
    }

    public float cellStart(int index) {
        return index <= 0 ? 0f : mFirst + mGap + (index - 1) * (mCell + mGap);
    }

    public float cellEnd(int index) {
        return cellStart(index) + (index == 0 ? mFirst : mCell);
    }

    public float cellCentre(int index) {
        return (cellStart(index) + cellEnd(index)) / 2f;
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
        // A cell owns its own width and half the gap either side.
        float past = x - (mFirst + mGap / 2f);
        if (past < 0f || pitch <= 0f) return 0;
        return Math.max(0, Math.min(mCount - 1, 1 + (int) Math.floor(past / pitch)));
    }
}
