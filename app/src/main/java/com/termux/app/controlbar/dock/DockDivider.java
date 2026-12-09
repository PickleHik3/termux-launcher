package com.termux.app.controlbar.dock;

import java.util.Objects;

/**
 * A divider: a short rule drawn on the line between two cells of one line of a {@link DockRow}'s
 * page. It takes no cell. {@link #cell()} is the cell on its right (left to right), so it is 1 to
 * the row's cells - 1; {@link #line()} is 0-based. Immutable.
 */
public final class DockDivider {

    private final int mLine;
    private final int mCell;

    public DockDivider(int line, int cell) {
        mLine = line;
        mCell = cell;
    }

    /** The line of the row it stands on. */
    public int line() {
        return mLine;
    }

    /** The cell it stands before. */
    public int cell() {
        return mCell;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockDivider)) return false;
        DockDivider that = (DockDivider) other;
        return mLine == that.mLine && mCell == that.mCell;
    }

    @Override
    public int hashCode() {
        return Objects.hash(mLine, mCell);
    }

    @Override
    public String toString() {
        return "DockDivider{" + (mLine == 0 ? "" : "line " + mLine + " ") + "before " + mCell + "}";
    }
}
