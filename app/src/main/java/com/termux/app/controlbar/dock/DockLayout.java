package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * One Dock layout: cells across, the height of a button row in dp, and the rows top to bottom.
 * Immutable. A layout with no rows is legal and shows no Dock. What is allowed (the ranges, the row
 * limits, whether the items fit) is {@link DockLimits}'s answer; this class holds what is stored.
 */
public final class DockLayout {

    /** Cells across by default: it lines a Dock key up with a key of the launcher keyboard. */
    public static final int DEFAULT_CELLS = 10;
    public static final int MIN_CELLS = 6;
    public static final int MAX_CELLS = 12;

    /**
     * The height of a row that holds only buttons by default, in dp; the one place to change it after
     * a design review. A row that holds a block keeps the block's own height, which the view decides
     * (the shipped Workspace row stays 52 dp).
     */
    public static final int DEFAULT_ROW_HEIGHT_DP = 44;
    public static final int MIN_ROW_HEIGHT_DP = 36;
    public static final int MAX_ROW_HEIGHT_DP = 56;

    private final int mCells;
    private final int mRowHeightDp;
    private final List<DockRow> mRows;
    /** The Dock stays as it is with the keyboard down while a keyboard is up ({@link #atRest}). */
    private final boolean mSteady;

    public DockLayout(int cells, int rowHeightDp, @NonNull List<DockRow> rows) {
        this(cells, rowHeightDp, rows, false);
    }

    public DockLayout(int cells, int rowHeightDp, @NonNull List<DockRow> rows, boolean steady) {
        mCells = cells;
        mRowHeightDp = rowHeightDp;
        mRows = Collections.unmodifiableList(new ArrayList<>(rows));
        mSteady = steady;
    }

    /** A layout with the default cells and row height. */
    @NonNull
    public static DockLayout of(@NonNull List<DockRow> rows) {
        return new DockLayout(DEFAULT_CELLS, DEFAULT_ROW_HEIGHT_DP, rows);
    }

    /** A layout with no rows: no Dock. */
    @NonNull
    public static DockLayout empty() {
        return of(Collections.<DockRow>emptyList());
    }

    public int cells() {
        return mCells;
    }

    /**
     * The height in dp of rows that hold only buttons. A row that holds a block ({@link DockRow#holdsBlock})
     * keeps the block's own height, which the view decides: the shipped Workspace row stays 52 dp.
     */
    public int rowHeightDp() {
        return mRowHeightDp;
    }

    /** The rows top to bottom. */
    @NonNull
    public List<DockRow> rows() {
        return mRows;
    }

    /**
     * Whether the Dock keeps the rows it shows with the keyboard down while a keyboard is up (the
     * Dock editor's keyboard glyph held): no row swaps in or out as the keyboard comes and goes.
     */
    public boolean steady() {
        return mSteady;
    }

    @NonNull
    public DockLayout withSteady(boolean steady) {
        return steady == mSteady ? this : new DockLayout(mCells, mRowHeightDp, mRows, steady);
    }

    /**
     * This layout as the Dock shows it outside the editor: itself, or for a steady layout the rows
     * shown with the keyboard down standing in both states (a typing row stays hidden). The
     * editor keeps every row, so a typing row can still be edited or removed.
     */
    @NonNull
    public DockLayout atRest() {
        if (!mSteady) return this;
        List<DockRow> rows = new ArrayList<>(mRows.size());
        for (DockRow row : mRows) {
            if (row.isTop() || row.show() == DockRow.Show.ALWAYS) rows.add(row);
            else if (row.show() == DockRow.Show.KEYBOARD_DOWN) rows.add(row.withShow(DockRow.Show.ALWAYS));
        }
        return new DockLayout(mCells, mRowHeightDp, rows, true);
    }

    /**
     * The rows that show while {@code typing} or with the keyboard down, top to bottom. A new list
     * each call: ask when the state changes, not per frame.
     */
    @NonNull
    public List<DockRow> rowsShown(boolean typing) {
        List<DockRow> shown = new ArrayList<>(mRows.size());
        for (DockRow row : mRows) if (row.shows(typing)) shown.add(row);
        return shown;
    }

    /** How many pages the Dock turns through: the most any turning row has; at least 1. */
    public int pageCount() {
        int count = 1;
        for (DockRow row : mRows) count = Math.max(count, row.pageCount());
        return count;
    }

    /** The items of row {@code row} (an index of {@link #rows()}) on {@code page} (0-based). */
    @NonNull
    public List<DockItem> itemsOf(int row, int page) {
        if (row < 0 || row >= mRows.size()) return Collections.emptyList();
        return mRows.get(row).itemsOf(page);
    }

    @NonNull
    public DockLayout withCells(int cells) {
        return new DockLayout(cells, mRowHeightDp, mRows, mSteady);
    }

    @NonNull
    public DockLayout withRowHeightDp(int rowHeightDp) {
        return new DockLayout(mCells, rowHeightDp, mRows, mSteady);
    }

    @NonNull
    public DockLayout withRows(@NonNull List<DockRow> rows) {
        return new DockLayout(mCells, mRowHeightDp, rows, mSteady);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockLayout)) return false;
        DockLayout that = (DockLayout) other;
        return mCells == that.mCells && mRowHeightDp == that.mRowHeightDp && mRows.equals(that.mRows)
            && mSteady == that.mSteady;
    }

    @Override
    public int hashCode() {
        return Objects.hash(mCells, mRowHeightDp, mRows, mSteady);
    }

    @Override
    public String toString() {
        return "DockLayout{" + mCells + " cells, " + mRowHeightDp + "dp, " + (mSteady ? "steady, " : "") + mRows + "}";
    }
}
