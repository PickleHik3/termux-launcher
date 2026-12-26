package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * One Dock layout: its rows top to bottom and whether it stays steady with the keyboard up.
 * Immutable. A layout with no rows is legal and shows no Dock. Every line is {@link #UNITS} wide: an
 * item stands at a first unit and a width in units, so it can be any width (spec
 * {@code project-docs/active/dock-canvas-2026-12-11.md}); a line's height comes from its items
 * ({@code DockBands}). What is allowed (the row limits, whether the items fit) is
 * {@link DockLimits}'s answer; this class holds what is stored.
 */
public final class DockLayout {

    /**
     * How many units a line is across. A unit is far under a pixel, so a width reads as free; 2520
     * is divisible by 6, 7, 8, 9, 10 and 12, so a cell of the old cell grid lands on whole units.
     */
    public static final int UNITS = 2520;
    /** A standard item's width in units: a sixth of the line. */
    public static final int STANDARD_WIDTH = UNITS / 6;
    /** The least width of a button, and of a block per least cell it had, in units: a twelfth of the line. */
    public static final int LEAST_WIDTH = UNITS / 12;

    private final List<DockRow> mRows;
    /** The Dock stays as it is with the keyboard down while a keyboard is up ({@link #atRest}). */
    private final boolean mSteady;
    /** What the Pinned apps item draws round its icons ({@link PinnedLook}). */
    private final PinnedLook mLook;
    /** Which apps the Frequent apps item shows; null while it is the layout's usual ({@link FrequentShow#usual}). */
    @Nullable private final FrequentShow mFrequent;

    public DockLayout(@NonNull List<DockRow> rows) {
        this(rows, false);
    }

    public DockLayout(@NonNull List<DockRow> rows, boolean steady) {
        this(rows, steady, PinnedLook.DEFAULT);
    }

    public DockLayout(@NonNull List<DockRow> rows, boolean steady, @NonNull PinnedLook look) {
        this(rows, steady, look, null);
    }

    public DockLayout(@NonNull List<DockRow> rows, boolean steady, @NonNull PinnedLook look,
                      @Nullable FrequentShow frequent) {
        mRows = Collections.unmodifiableList(new ArrayList<>(rows));
        mSteady = steady;
        mLook = look;
        mFrequent = frequent;
    }

    /** A layout of {@code rows}. */
    @NonNull
    public static DockLayout of(@NonNull List<DockRow> rows) {
        return new DockLayout(rows);
    }

    /** Unit {@code cell} of a line cut into {@code cells} even cells: where the old cell grid's cell starts. */
    public static int unitOfCell(int cell, int cells) {
        return (int) ((long) cell * UNITS / Math.max(1, cells));
    }

    /** A layout with no rows: no Dock. */
    @NonNull
    public static DockLayout empty() {
        return of(Collections.<DockRow>emptyList());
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
        return steady == mSteady ? this : new DockLayout(mRows, steady, mLook, mFrequent);
    }

    /** The Pinned apps item's Reflection and Background switches in this layout. */
    @NonNull
    public PinnedLook look() {
        return mLook;
    }

    @NonNull
    public DockLayout withLook(@NonNull PinnedLook look) {
        return look.equals(mLook) ? this : new DockLayout(mRows, mSteady, look, mFrequent);
    }

    /** Which apps the Frequent apps item shows when the user chose; null for the layout's usual. */
    @Nullable
    public FrequentShow frequent() {
        return mFrequent;
    }

    @NonNull
    public DockLayout withFrequent(@Nullable FrequentShow frequent) {
        return frequent == mFrequent ? this : new DockLayout(mRows, mSteady, mLook, frequent);
    }

    /** Whether a row of this layout holds {@code block}, on any of its pages. */
    public boolean holds(@NonNull DockBlock block) {
        for (DockRow row : mRows) if (row.holds(block)) return true;
        return false;
    }

    /** Whether a tap on one of its buttons, on any page, does {@code act}; the top bar's count too when {@code top}. */
    public boolean taps(@NonNull DockAct act, boolean top) {
        for (DockRow row : mRows)
            if (top || !row.isTop()) for (int page = 0; page < row.pageCount(); page++)
                for (DockItem item : row.itemsOf(page))
                    if (!item.isBlock() && item.button().tap().equals(act)) return true;
        return false;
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
        return new DockLayout(rows, true, mLook, mFrequent);
    }

    /**
     * Whether Edit Dock shows {@code row} among the Dock's own rows: those of both keyboard states
     * together, less the typing ones of a layout that stands still ({@link #atRest}).
     */
    public boolean standsOnBoard(@NonNull DockRow row) {
        return row.shows(false) || (row.show() == DockRow.Show.TYPING && !mSteady);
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
    public DockLayout withRows(@NonNull List<DockRow> rows) {
        return new DockLayout(rows, mSteady, mLook, mFrequent);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockLayout)) return false;
        DockLayout that = (DockLayout) other;
        return mRows.equals(that.mRows) && mSteady == that.mSteady && mLook.equals(that.mLook)
            && mFrequent == that.mFrequent;
    }

    @Override
    public int hashCode() {
        return Objects.hash(mRows, mSteady, mLook, mFrequent);
    }

    @Override
    public String toString() {
        return "DockLayout{" + (mSteady ? "steady, " : "") + (mLook.equals(PinnedLook.DEFAULT) ? "" : mLook + ", ")
            + (mFrequent == null ? "" : "frequent " + mFrequent.id() + ", ") + mRows + "}";
    }
}
