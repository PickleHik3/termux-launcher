package com.termux.app.controlbar;

import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockDivider;
import com.termux.app.controlbar.dock.DockGrid;
import com.termux.app.controlbar.dock.DockGroup;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.controlbar.dock.StatusItems;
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

    /**
     * The empty line a staged layout keeps under its last row inside the card, dp: where the Dock
     * editor draws the page line ({@code DockEditorStage#show}, {@code DockEditorOverlay.PAGE_LINE_DP}).
     */
    public static final float STAGE_LINE_DP = 28f;

    /** No layout, or a layout with no button rows: the shipped Dock, unchanged. */
    @NonNull public static final DockButtonRows NONE = new DockButtonRows(null, null, ControlBarPlacement.Place.HOME);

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
    /** Each grid row's index in {@code DockLayout.rows()}, beside {@link #mGridDown} and {@link #mGridTyping}. */
    @NonNull private final List<Integer> mGridDownIndex = new ArrayList<>();
    @NonNull private final List<Integer> mGridTypingIndex = new ArrayList<>();
    /**
     * Whether the layout or the derived one holds an A–Z strip: the layout then says where Home's
     * letters stand under the card, whatever the A–Z setting says ({@link #azStripShown}).
     */
    private final boolean mAzOwned;
    /** Whether the layout's A–Z strip shows with the keyboard down, and while typing. */
    private final boolean mAzDown;
    private final boolean mAzTyping;
    /** Staged for the Dock editor ({@link #staged}): every shown row on the grid, empty ones too. */
    private final boolean mStaged;
    /**
     * Staged as the editor's board: empty rows keep their cells and the card keeps its page line.
     * Off, a staged layout stands as the Dock does outside the editor: only the rows that hold
     * something, and no line (edit mode's miniature).
     */
    private final boolean mBoard;

    /**
     * A layout staged for the Dock editor ({@code DockEditorStage}): placed on its grid in one
     * keyboard state whichever the keyboard is in, every row that shows in that state laid out
     * (an empty one too, so its cells can take a drop), an empty layout as an empty card.
     */
    private DockButtonRows(@Nullable DockLayout layout, boolean typing,
                           @NonNull ControlBarPlacement.Place place, @Nullable DockLayout drawn) {
        boolean board = drawn == null;
        mStaged = true;
        mBoard = board;
        mAboveDown = new ArrayList<>();
        mBelowDown = new ArrayList<>();
        mAboveTyping = mAboveDown;
        mBelowTyping = mBelowDown;
        mRowDp = layout == null ? DockLayout.DEFAULT_ROW_HEIGHT_DP : layout.rowHeightDp();
        mCells = layout == null ? DockLayout.DEFAULT_CELLS : layout.cells();
        mPagesDown = DockPages.pageCount(layout, typing);
        mPagesTyping = mPagesDown;
        mCaseDown = DockPlacement.Case.CHANGED;
        mCaseTyping = DockPlacement.Case.CHANGED;
        mAzOwned = holdsAzStrip(layout);
        mAzDown = azStripShows(layout, typing);
        mAzTyping = mAzDown;
        if (layout == null) return;
        List<DockRow> rows = layout.rows();
        // The board shows the top row first, over the Dock's own rows (it is the layout's last row).
        for (int k = 0; k < rows.size() + (board ? 1 : 0); k++) {
            int top = board ? StatusItems.topIndex(layout) : -1;
            int i = !board ? k : k == 0 ? top : k - 1;
            if (i < 0 || (board && k > 0 && i == top)) continue;
            DockRow row = rows.get(i);
            boolean onBoard = board && row.isTop();
            // Off the board a row stands only if the Dock draws something in it (drawn has the same rows).
            if (!onBoard && (!row.shows(typing) || (!board && (i >= drawn.rows().size()
                || !DockPlacement.hasItems(drawn.rows().get(i)))))) continue;
            float dp = DockPlacement.rowDp(row, layout, place);
            // One state for both: the keyboard is neither raised nor lowered for the editor.
            mGridDown.add(row);
            mGridDownDp.add(dp);
            mGridDownIndex.add(i);
            mGridTyping.add(row);
            mGridTypingDp.add(dp);
            mGridTypingIndex.add(i);
        }
    }

    private DockButtonRows(@Nullable DockLayout layout, @Nullable DockLayout shipped,
                           @NonNull ControlBarPlacement.Place place) {
        mStaged = false;
        mBoard = false;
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
        mAzOwned = holdsAzStrip(layout) || holdsAzStrip(shipped);
        mAzDown = azStripShows(layout, false);
        mAzTyping = azStripShows(layout, true);
        if (layout == null) return;
        if (mCaseDown == DockPlacement.Case.CHANGED) gridRows(layout, false, place, mGridDown, mGridDownDp, mGridDownIndex);
        if (mCaseTyping == DockPlacement.Case.CHANGED) gridRows(layout, true, place, mGridTyping, mGridTypingDp, mGridTypingIndex);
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
            // The A–Z strip is the letters' own band, no fixed row (DockPlacement.caseOf).
            if (row.shows(typing) && DockPlacement.hasItems(row) && !row.isAzStrip()
                && !isButtonRow(row, shipped)) {
                return i;
            }
        }
        return -1;
    }

    private static void gridRows(@NonNull DockLayout layout, boolean typing,
                                 @NonNull ControlBarPlacement.Place place, @NonNull List<DockRow> rows,
                                 @NonNull List<Float> heights, @NonNull List<Integer> indexes) {
        List<DockRow> all = layout.rows();
        for (int i = 0; i < all.size(); i++) {
            DockRow row = all.get(i);
            if (!row.shows(typing) || !DockPlacement.hasItems(row)) continue;
            rows.add(row);
            heights.add(DockPlacement.rowDp(row, layout, place));
            indexes.add(i);
        }
    }

    /** Whether {@code layout} holds an A–Z strip on any row. */
    private static boolean holdsAzStrip(@Nullable DockLayout layout) {
        if (layout == null) return false;
        for (DockRow row : layout.rows()) if (row.isAzStrip()) return true;
        return false;
    }

    /** Whether {@code layout}'s A–Z strip shows while {@code typing}. */
    private static boolean azStripShows(@Nullable DockLayout layout, boolean typing) {
        if (layout == null) return false;
        for (DockRow row : layout.rows()) if (row.isAzStrip() && row.shows(typing)) return true;
        return false;
    }

    /**
     * Whether the layout says where Home's letters stand: it or the derived layout holds an A–Z
     * strip. Otherwise the A–Z setting does (a side, or none).
     */
    public boolean azOwned() {
        return mAzOwned;
    }

    /** Whether the layout's A–Z strip shows while {@code typing}: the letters stand under the card. */
    public boolean azStripShown(boolean typing) {
        return typing ? mAzTyping : mAzDown;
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
                // Staged as the editor's board, the card keeps its page line under the rows.
                return 2 * ControlBarPlacement.PAD_DP + rows + (mBoard ? STAGE_LINE_DP : 0f);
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

    /** The index in {@code DockLayout.rows()} of {@link #gridRows}' row {@code index}. */
    public int gridRowIndex(boolean typing, int index) {
        return (typing ? mGridTypingIndex : mGridDownIndex).get(index);
    }

    /** Whether these are a layout staged for the Dock editor ({@link #staged(DockLayout, boolean)}). */
    public boolean staged() {
        return mStaged;
    }

    /**
     * {@code layout} staged for the Dock editor in the keyboard state {@code typing}: always on its
     * grid, whichever state the keyboard is in, every row shown in that state laid out (an empty
     * one too), and no layout or no rows an empty card ({@code DockEditorStage}); Home's Dock.
     */
    @NonNull
    public static DockButtonRows staged(@Nullable DockLayout layout, boolean typing) {
        return staged(layout, typing, ControlBarPlacement.Place.HOME);
    }

    /** {@link #staged(DockLayout, boolean)} for {@code place}'s Dock, whose top row is its own height. */
    @NonNull
    public static DockButtonRows staged(@Nullable DockLayout layout, boolean typing,
                                        @NonNull ControlBarPlacement.Place place) {
        return new DockButtonRows(layout, typing, place, null);
    }

    /**
     * {@code layout} staged as edit mode's miniature shows the Dock, not as the editor's board:
     * only the rows in which the Dock draws something, with no page line under them. {@code drawn}
     * is {@code layout} as the Dock draws it outside the editor, row for row ({@code
     * StatusRow.forDock}: a row holding only status items is empty while status stands elsewhere).
     */
    @NonNull
    public static DockButtonRows stagedInUse(@Nullable DockLayout layout, @NonNull DockLayout drawn,
                                             boolean typing, @NonNull ControlBarPlacement.Place place) {
        return new DockButtonRows(layout, typing, place, drawn);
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
     * settings derive today, in Home's Dock; {@link #NONE} for none or no layout.
     */
    @NonNull
    public static DockButtonRows of(@Nullable DockLayout layout, @Nullable DockLayout shipped) {
        return of(layout, shipped, ControlBarPlacement.Place.HOME);
    }

    /**
     * {@link #of(DockLayout, DockLayout)} for {@code place}'s Dock: a grid row holding the status
     * blocks takes that place's top row ({@link ControlBarPlacement#topRowDp}).
     */
    @NonNull
    public static DockButtonRows of(@Nullable DockLayout layout, @Nullable DockLayout shipped,
                                    @NonNull ControlBarPlacement.Place place) {
        if (layout == null) return NONE;
        DockButtonRows rows = new DockButtonRows(layout, shipped, place);
        if (rows.mAboveDown.isEmpty() && rows.mBelowDown.isEmpty() && rows.mAboveTyping.isEmpty()
            && rows.mBelowTyping.isEmpty() && rows.mCaseDown == DockPlacement.Case.UNCHANGED
            && rows.mCaseTyping == DockPlacement.Case.UNCHANGED && !rows.mAzOwned) {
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
        return bandDp(typing ? mAboveTyping : mAboveDown);
    }

    /** The band under the shipped rows, dp: the gap over it and its rows. */
    public float belowDp(boolean typing) {
        return bandDp(typing ? mBelowTyping : mBelowDown);
    }

    /**
     * What the button rows add to the Dock's thickness while {@code typing} or with the keyboard
     * down, dp ({@link ControlBarPlacement#thicknessDp}): every row shown and a gap beside each.
     */
    public float heightDp(boolean typing) {
        return aboveDp(typing) + belowDp(typing);
    }

    private float bandDp(@NonNull List<DockRow> rows) {
        float dp = 0f;
        for (int i = 0; i < rows.size(); i++) dp += buttonRowDp(rows.get(i)) + ROW_GAP_DP;
        return dp;
    }

    /** A row of buttons' height, dp: its lines at the layout's row height ({@link DockBands#linesDp}). */
    public float buttonRowDp(@NonNull DockRow row) {
        return DockBands.linesDp(row.lines(), mRowDp, ROW_GAP_DP);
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
     * full height of its lines ({@code outCells}, beside {@code outItems}); each pill one run
     * ({@code outPills}). The row's lines share {@code top} to {@code bottom} as its cells share
     * its width ({@link #lines}). Appends; allocates the rectangles it adds, so it runs on a change,
     * never per frame.
     */
    public void place(@NonNull DockRow row, int page, float left, float right, float top, float bottom,
                      float cellGapPx, @NonNull List<DockItem> outItems, @NonNull List<RectF> outCells,
                      @NonNull List<RectF> outPills) {
        DockGrid grid = new DockGrid(left, right, cellGapPx, mCells);
        DockGrid lines = lines(row, top, bottom, cellGapPx);
        List<DockItem> items = row.itemsOf(page);
        for (DockItem item : items) {
            if (item.isBlock() || item.first() < 0 || item.end() > mCells || item.lineEnd() > row.lines()) continue;
            DockGrid.Span span = grid.span(item);
            outItems.add(item);
            outCells.add(new RectF(span.from, lines.from(item.line()), span.to, lines.to(item.line(), item.height())));
        }
        // A group's plate: its rectangle of cells, across the lines it covers.
        for (DockGroup group : row.trimOf(page).groups()) {
            if (group.first() < 0 || group.end() > mCells || group.line() < 0 || group.bottom() > row.lines()) continue;
            outPills.add(new DockPlate(grid.from(group.first()), lines.from(group.line()),
                grid.to(group.first(), group.width()), lines.to(group.line(), group.lines()), group.lines(), cellGapPx));
        }
    }

    /**
     * As {@link #place}, down a rail: the row is a column from {@code left} to {@code right}, its
     * lines side by side across it, and its cells run from {@code top} to {@code bottom}.
     */
    public void placeDown(@NonNull DockRow row, int page, float left, float right, float top, float bottom,
                          float cellGapPx, @NonNull List<DockItem> outItems, @NonNull List<RectF> outCells,
                          @NonNull List<RectF> outPills) {
        DockGrid grid = new DockGrid(top, bottom, cellGapPx, mCells);
        DockGrid lines = lines(row, left, right, cellGapPx);
        for (DockItem item : row.itemsOf(page)) {
            if (item.isBlock() || item.first() < 0 || item.end() > mCells || item.lineEnd() > row.lines()) continue;
            DockGrid.Span span = grid.span(item);
            outItems.add(item);
            outCells.add(new RectF(lines.from(item.line()), span.from, lines.to(item.line(), item.height()), span.to));
        }
        for (DockGroup group : row.trimOf(page).groups()) {
            if (group.first() < 0 || group.end() > mCells || group.line() < 0 || group.bottom() > row.lines()) continue;
            outPills.add(new DockPlate(lines.from(group.line()), grid.from(group.first()),
                lines.to(group.line(), group.lines()), grid.to(group.first(), group.width()), group.lines(), cellGapPx));
        }
    }

    /**
     * The dividers of page {@code page} of {@code row}, placed as {@link #place} places its items:
     * each a rule {@code widthPx} wide, centred in the gap before its cell, {@code insetPx} short
     * of its line's top and bottom. Appends; allocates, so it runs on a change.
     */
    public void placeDividers(@NonNull DockRow row, int page, float left, float right, float top, float bottom,
                              float cellGapPx, float widthPx, float insetPx, @NonNull List<RectF> out) {
        List<DockDivider> dividers = row.trimOf(page).dividers();
        if (dividers.isEmpty()) return;
        DockGrid grid = new DockGrid(left, right, cellGapPx, mCells);
        DockGrid lines = lines(row, top, bottom, cellGapPx);
        for (DockDivider divider : dividers) {
            if (divider.cell() < 1 || divider.cell() >= mCells || divider.line() < 0 || divider.line() >= row.lines()) continue;
            float x = (grid.to(divider.cell() - 1, 1) + grid.from(divider.cell())) / 2f;
            out.add(new RectF(x - widthPx / 2f, lines.from(divider.line()) + insetPx, x + widthPx / 2f,
                lines.to(divider.line(), 1) - insetPx));
        }
    }

    /**
     * The lines of {@code row} from {@code top} to {@code bottom}, px: the same grid as the cells,
     * across the row ({@link DockBands}). One line is the whole band.
     */
    @NonNull
    public static DockGrid lines(@NonNull DockRow row, float top, float bottom, float gapPx) {
        return new DockGrid(top, bottom, gapPx, Math.max(1, row.lines()));
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockButtonRows)) return false;
        // The rows each state draws, not the layout: the same layout over another derived one may
        // draw other rows.
        DockButtonRows that = (DockButtonRows) other;
        return mStaged == that.mStaged && mBoard == that.mBoard && mRowDp == that.mRowDp && mCells == that.mCells && mPagesDown == that.mPagesDown && mPagesTyping == that.mPagesTyping && mAboveDown.equals(that.mAboveDown)
            && mBelowDown.equals(that.mBelowDown) && mAboveTyping.equals(that.mAboveTyping)
            && mBelowTyping.equals(that.mBelowTyping) && mCaseDown == that.mCaseDown
            && mCaseTyping == that.mCaseTyping && mGridDown.equals(that.mGridDown)
            && mGridTyping.equals(that.mGridTyping) && mGridDownDp.equals(that.mGridDownDp)
            && mGridTypingDp.equals(that.mGridTypingDp) && mGridDownIndex.equals(that.mGridDownIndex)
            && mGridTypingIndex.equals(that.mGridTypingIndex) && mAzOwned == that.mAzOwned
            && mAzDown == that.mAzDown && mAzTyping == that.mAzTyping;
    }

    @Override
    public int hashCode() {
        return Objects.hash(mStaged, mBoard, mAboveDown, mBelowDown, mAboveTyping, mBelowTyping, mRowDp, mCells,
            mCaseDown, mCaseTyping, mGridDown, mGridTyping);
    }
}
