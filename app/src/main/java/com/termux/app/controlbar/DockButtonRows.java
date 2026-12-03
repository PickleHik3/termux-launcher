package com.termux.app.controlbar;

import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockGrid;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.tiling.WindowKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The button rows of the Dock layout in front (ADR 0051), pure: which of the layout's rows the Dock
 * draws as rows of buttons for each keyboard state, how tall they stand and where their cells land.
 *
 * <p>A row that holds a block (the place chip, marks, readings, Pinned apps, A-Z), or that equals a
 * row of the derived shipped layout of the same kind, is a <em>shipped row</em>: the Dock keeps
 * deciding it from {@link ControlBarRows}, as before layouts. Every other row is a <em>button
 * row</em>, its tool actions drawn with the tools' own glyphs. A user row that equals a derived
 * row with no block is therefore drawn once, by the shipped band. Button rows stand
 * with the shipped rows in the layout's order: those before the first shipped row above them, the
 * rest under them (over Home's A-Z band). Made once per layout; every read after that is a field
 * read, so the height policy may read it on any frame.</p>
 */
public final class DockButtonRows {

    /**
     * The space between two button rows, and between a button row and a shipped row, dp: none.
     * Rows stack edge to edge as the Dock's own two rows do; a row's air is inside it (a 38 dp
     * plate in a 44 dp row).
     */
    public static final float ROW_GAP_DP = 0f;
    /** The space between two cells of a row, dp: none, so each button's target fills its cells. */
    public static final float CELL_GAP_DP = 0f;

    /** No layout, or a layout with no button rows: the shipped Dock, unchanged. */
    @NonNull public static final DockButtonRows NONE = new DockButtonRows(null, null);

    @NonNull private final List<DockRow> mAboveDown;
    @NonNull private final List<DockRow> mBelowDown;
    @NonNull private final List<DockRow> mAboveTyping;
    @NonNull private final List<DockRow> mBelowTyping;
    private final float mRowDp;
    private final int mCells;
    /** How many pages the layout's turning rows go through ({@link DockPages#pageCount}). */
    private final int mPagesDown;
    private final int mPagesTyping;
    /** How the layout is placed with the keyboard down and while typing ({@link DockPlacement}). */
    @NonNull private final DockPlacement.Case mCaseDown;
    @NonNull private final DockPlacement.Case mCaseTyping;
    /** A changed layout's rows shown with items, top to bottom, and each one's height, dp. */
    @NonNull private final List<DockRow> mGridDown = new ArrayList<>();
    @NonNull private final List<DockRow> mGridTyping = new ArrayList<>();
    @NonNull private final List<Float> mGridDownDp = new ArrayList<>();
    @NonNull private final List<Float> mGridTypingDp = new ArrayList<>();

    private DockButtonRows(@Nullable DockLayout layout, @Nullable DockLayout shipped) {
        mAboveDown = new ArrayList<>();
        mBelowDown = new ArrayList<>();
        mAboveTyping = new ArrayList<>();
        mBelowTyping = new ArrayList<>();
        mRowDp = layout == null ? DockLayout.DEFAULT_ROW_HEIGHT_DP : layout.rowHeightDp();
        mCells = layout == null ? DockLayout.DEFAULT_CELLS : layout.cells();
        mPagesDown = DockPages.pageCount(layout, false);
        mPagesTyping = DockPages.pageCount(layout, true);
        mCaseDown = DockPlacement.caseOf(layout, shipped, false);
        mCaseTyping = DockPlacement.caseOf(layout, shipped, true);
        if (layout == null) return;
        if (mCaseDown == DockPlacement.Case.CHANGED) gridRows(layout, false, mGridDown, mGridDownDp);
        if (mCaseTyping == DockPlacement.Case.CHANGED) gridRows(layout, true, mGridTyping, mGridTypingDp);
        boolean fixedDown = mCaseDown == DockPlacement.Case.UNCHANGED;
        boolean fixedTyping = mCaseTyping == DockPlacement.Case.UNCHANGED;
        List<DockRow> rows = layout.rows();
        int firstDown = firstShipped(rows, shipped, false);
        int firstTyping = firstShipped(rows, shipped, true);
        for (int i = 0; i < rows.size(); i++) {
            DockRow row = rows.get(i);
            if (!isButtonRow(row, shipped)) continue;
            // Bands beside the fixed rows exist only where the fixed rows keep their placement.
            if (fixedDown && row.shows(false)) {
                (firstDown >= 0 && i < firstDown ? mAboveDown : mBelowDown).add(row);
            }
            if (fixedTyping && row.shows(true)) {
                (firstTyping >= 0 && i < firstTyping ? mAboveTyping : mBelowTyping).add(row);
            }
        }
    }

    /** The index of the first shipped row shown while {@code typing}; -1 when none shows. */
    private static int firstShipped(@NonNull List<DockRow> rows, @Nullable DockLayout shipped, boolean typing) {
        for (int i = 0; i < rows.size(); i++) {
            DockRow row = rows.get(i);
            if (row.shows(typing) && DockPlacement.hasItems(row) && !isButtonRow(row, shipped)) return i;
        }
        return -1;
    }

    private static void gridRows(@NonNull DockLayout layout, boolean typing, @NonNull List<DockRow> rows,
                                 @NonNull List<Float> heights) {
        for (DockRow row : layout.rows()) {
            if (!row.shows(typing) || !DockPlacement.hasItems(row)) continue;
            rows.add(row);
            heights.add(DockPlacement.rowDp(row, layout));
        }
    }

    /** How the layout in front is placed while {@code typing} or with the keyboard down. */
    @NonNull
    public DockPlacement.Case placement(boolean typing) {
        return typing ? mCaseTyping : mCaseDown;
    }

    /**
     * The Dock's whole thickness while {@code typing} when the layout does not keep the fixed rows,
     * dp ({@link DockPlacement#gridDp}; 0 for an empty Dock); NaN when it keeps them (the fixed
     * rows' own heights and {@link #heightDp} apply). Read by {@link ControlBarPlacement#thicknessDp}.
     */
    public float layoutDp(boolean typing) {
        switch (placement(typing)) {
            case EMPTY:
                return 0f;
            case CHANGED: {
                List<Float> heights = typing ? mGridTypingDp : mGridDownDp;
                float rows = 0f;
                for (int i = 0; i < heights.size(); i++) rows += heights.get(i);
                return 2 * ControlBarPlacement.PAD_DP + rows;
            }
            default:
                return Float.NaN;
        }
    }

    /** A changed layout's rows shown while {@code typing}, top to bottom; empty otherwise. */
    @NonNull
    public List<DockRow> gridRows(boolean typing) {
        return Collections.unmodifiableList(typing ? mGridTyping : mGridDown);
    }

    /** The height of {@link #gridRows}' row {@code index}, dp. */
    public float gridRowDp(boolean typing, int index) {
        return (typing ? mGridTypingDp : mGridDownDp).get(index);
    }

    /**
     * The button rows of {@code layout} with no derived layout to compare against: only a block
     * makes a row a shipped one.
     */
    @NonNull
    public static DockButtonRows of(@Nullable DockLayout layout) {
        return of(layout, null);
    }

    /**
     * The button rows of {@code layout}, where {@code shipped} is the layout of the same kind the
     * settings derive today; {@link #NONE} for none or no layout.
     */
    @NonNull
    public static DockButtonRows of(@Nullable DockLayout layout, @Nullable DockLayout shipped) {
        if (layout == null) return NONE;
        DockButtonRows rows = new DockButtonRows(layout, shipped);
        if (rows.mAboveDown.isEmpty() && rows.mBelowDown.isEmpty() && rows.mAboveTyping.isEmpty()
            && rows.mBelowTyping.isEmpty() && rows.mCaseDown == DockPlacement.Case.UNCHANGED
            && rows.mCaseTyping == DockPlacement.Case.UNCHANGED) {
            return NONE;
        }
        return rows;
    }

    /**
     * Whether {@code row} is drawn as a row of buttons: it holds no block on any page and is not a
     * row of {@code shipped} (content, show and every-page alike). An empty row is not one: there
     * is nothing to draw.
     */
    public static boolean isButtonRow(@NonNull DockRow row, @Nullable DockLayout shipped) {
        boolean any = false;
        for (List<DockItem> page : row.pages()) {
            for (DockItem item : page) {
                if (item.isBlock()) return false;
                any = true;
            }
        }
        if (!any) return false;
        return shipped == null || !shipped.rows().contains(row);
    }

    /**
     * The layout of the window in front: Home's on the Home page; Linux apps' when the focused
     * window (else the first, as the tools take it) is a Linux app or the Display; else Terminal's.
     */
    @NonNull
    public static DockLayoutKind kindOf(@NonNull ControlBarFront front) {
        if (front.home) return DockLayoutKind.HOME;
        WindowKind kind = null;
        for (ControlBarFront.Window window : front.windows) if (window.id == front.focusedId) kind = window.kind;
        if (kind == null && !front.windows.isEmpty()) kind = front.windows.get(0).kind;
        return DockLayoutKind.of(false, kind == WindowKind.LINUX_APP || kind == WindowKind.DISPLAY);
    }

    /**
     * Whether a key has a window to go to, kept apart from which layout shows ({@link #kindOf}):
     * on Home a floating terminal holding the focus there ({@code homeFloatFocused}); in a Workspace
     * its focused window, unless that is minimised. Keys dim exactly when this is false, and a key
     * sent goes to the same window.
     */
    public static boolean keysHaveTarget(@NonNull ControlBarFront front, boolean homeFloatFocused) {
        if (front.home) return homeFloatFocused;
        for (ControlBarFront.Window window : front.windows) {
            if (window.id == front.focusedId) return !window.minimised;
        }
        return false;
    }

    /** The button rows shown above the shipped rows, top to bottom. */
    @NonNull
    public List<DockRow> above(boolean typing) {
        return Collections.unmodifiableList(typing ? mAboveTyping : mAboveDown);
    }

    /** The button rows shown under the shipped rows, top to bottom. */
    @NonNull
    public List<DockRow> below(boolean typing) {
        return Collections.unmodifiableList(typing ? mBelowTyping : mBelowDown);
    }

    /** How many button rows show while {@code typing} or with the keyboard down. */
    public int count(boolean typing) {
        return typing ? mAboveTyping.size() + mBelowTyping.size() : mAboveDown.size() + mBelowDown.size();
    }

    /** The band above the shipped rows, dp: its rows and the gap under it. */
    public float aboveDp(boolean typing) {
        return bandDp(typing ? mAboveTyping.size() : mAboveDown.size());
    }

    /** The band under the shipped rows, dp: the gap over it and its rows. */
    public float belowDp(boolean typing) {
        return bandDp(typing ? mBelowTyping.size() : mBelowDown.size());
    }

    /**
     * What the button rows add to the Dock's thickness while {@code typing} or with the keyboard
     * down, dp ({@link ControlBarPlacement#thicknessDp}): every row shown and a gap beside each.
     */
    public float heightDp(boolean typing) {
        return aboveDp(typing) + belowDp(typing);
    }

    private float bandDp(int rows) {
        return rows * (mRowDp + ROW_GAP_DP);
    }

    /** One row's height, dp: the layout's. */
    public float rowDp() {
        return mRowDp;
    }

    /** How many pages the layout's turning rows go through; 1 for none. A row's height is the same on each. */
    public int pages() {
        return Math.max(mPagesDown, mPagesTyping);
    }

    /** How many pages the turning rows that show in the keyboard state {@code typing} go through; 1 for none. */
    public int pages(boolean typing) {
        return typing ? mPagesTyping : mPagesDown;
    }

    /** How many cells a row has across. */
    public int cells() {
        return mCells;
    }

    /**
     * Places page {@code page} of {@code row} between {@code left} and {@code right}, from
     * {@code top} to {@code bottom}: each button's target is its whole span of cells and the row's
     * full height ({@code outCells}, beside {@code outItems}); each pill one run ({@code outPills}).
     * Appends; allocates the rectangles it adds, so it runs on a change, never per frame.
     */
    public void place(@NonNull DockRow row, int page, float left, float right, float top, float bottom,
                      float cellGapPx, @NonNull List<DockItem> outItems, @NonNull List<RectF> outCells,
                      @NonNull List<RectF> outPills) {
        DockGrid grid = new DockGrid(left, right, cellGapPx, mCells);
        List<DockItem> items = row.itemsOf(page);
        for (DockItem item : items) {
            if (item.isBlock() || item.first() < 0 || item.end() > mCells) continue;
            DockGrid.Span span = grid.span(item);
            outItems.add(item);
            outCells.add(new RectF(span.from, top, span.to, bottom));
        }
        for (DockGrid.Span span : grid.pills(items)) outPills.add(new RectF(span.from, top, span.to, bottom));
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockButtonRows)) return false;
        // The rows each state draws, not the layout: the same layout over another derived one may
        // draw other rows.
        DockButtonRows that = (DockButtonRows) other;
        return mRowDp == that.mRowDp && mCells == that.mCells && mPagesDown == that.mPagesDown && mPagesTyping == that.mPagesTyping && mAboveDown.equals(that.mAboveDown)
            && mBelowDown.equals(that.mBelowDown) && mAboveTyping.equals(that.mAboveTyping)
            && mBelowTyping.equals(that.mBelowTyping) && mCaseDown == that.mCaseDown
            && mCaseTyping == that.mCaseTyping && mGridDown.equals(that.mGridDown)
            && mGridTyping.equals(that.mGridTyping) && mGridDownDp.equals(that.mGridDownDp)
            && mGridTypingDp.equals(that.mGridTypingDp);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mAboveDown, mBelowDown, mAboveTyping, mBelowTyping, mRowDp, mCells,
            mCaseDown, mCaseTyping, mGridDown, mGridTyping);
    }
}
