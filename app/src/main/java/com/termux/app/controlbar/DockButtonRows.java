package com.termux.app.controlbar;

import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockDivider;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockCellLayouts;
import com.termux.app.controlbar.dock.DockGrid;
import com.termux.app.controlbar.dock.DockGroup;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.controlbar.dock.StatusItems;
import com.termux.app.tiling.PaneKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The Dock layout in front placed on its grid (ADR 0051), pure: which of the layout's rows the Dock
 * draws for each keyboard state, how tall each stands and where their cells land.
 *
 * <p>Every row shown (one holding an item) stands on the grid top to bottom, each at its own
 * height ({@link DockPlacement#rowDp}); a layout with no row shown is an empty Dock. Made once per
 * layout; every read after that is a field read, so the height policy may read it on any frame.</p>
 */
public final class DockButtonRows {

    /**
     * The space between two rows, dp: none. Rows stack edge to edge; a row's air is inside it (a
     * 38 dp plate in a 44 dp row).
     */
    public static final float ROW_GAP_DP = 0f;
    /** The space between two cells of a row, dp: none, so each button's target fills its room. */
    public static final float CELL_GAP_DP = 0f;
    /**
     * The air around every item, dp (spec {@code dock-canvas-2026-12-11}): what an item draws stands
     * this far in from each side of its room, so neighbours never touch; its target keeps the room.
     */
    public static final float ITEM_AIR_DP = 1.5f;

    /**
     * The empty line a board with pages keeps under its last row inside the card, dp: where the Dock
     * editor draws the page line ({@code DockEditorStage#show}, {@code DockEditorOverlay.PAGE_LINE_DP}).
     */
    public static final float STAGE_LINE_DP = 28f;

    /** A place for a new row between the board's rows, dp: its outline, and the air over and under it. */
    public static final float NEW_ROW_DP = 19f;
    public static final float NEW_ROW_AIR_DP = 2.5f;

    /** No layout: an empty Dock (the state before the bar receives its layouts). */
    @NonNull public static final DockButtonRows NONE = new DockButtonRows(null, ControlBarPlacement.Place.HOME);

    /** How many pages the layout's turning rows go through ({@link DockPages#pageCount}). */
    private final int mPagesDown;
    private final int mPagesTyping;
    /** How the layout is placed with the keyboard down and while typing ({@link DockPlacement}). */
    @NonNull private final DockPlacement.Case mCaseDown;
    @NonNull private final DockPlacement.Case mCaseTyping;
    /** The layout's rows shown with items, top to bottom, and each one's height, dp. */
    @NonNull private final List<DockRow> mGridDown = new ArrayList<>();
    @NonNull private final List<DockRow> mGridTyping = new ArrayList<>();
    @NonNull private final List<Float> mGridDownDp = new ArrayList<>();
    @NonNull private final List<Float> mGridTypingDp = new ArrayList<>();
    /** Each grid row's index in {@code DockLayout.rows()}, beside {@link #mGridDown} and {@link #mGridTyping}. */
    @NonNull private final List<Integer> mGridDownIndex = new ArrayList<>();
    @NonNull private final List<Integer> mGridTypingIndex = new ArrayList<>();
    /** Staged for the Dock editor ({@link #staged}): every shown row on the grid, empty ones too. */
    private final boolean mStaged;
    /**
     * Staged as the editor's board: empty rows keep their cells and the card keeps its page line.
     * Off, a staged layout stands as the Dock does outside the editor: only the rows that hold
     * something, and no line (edit mode's miniature).
     */
    private final boolean mBoard;
    /** Whether the board keeps a place for a new row over, between and under the Dock's own rows. */
    private boolean mNewRowPlaces;
    /** Whether the board keeps one under the top bar's rows, for a row more there. */
    private boolean mNewTopPlace;
    /** The room over the rows for a page's own field ({@link com.termux.app.page.PageDock}), dp; 0 for none. {@link #mFieldTypingDp}: while typing. */
    private float mFieldDp, mFieldTypingDp;

    /**
     * These rows with {@code dp} of room over them for a field a page lends the Dock. It is there with no
     * row at all too; a side Dock has none of it ({@link #railDp}).
     */
    @NonNull
    DockButtonRows withField(float dp) {
        return withField(dp, dp);
    }

    /** {@link #withField(float)}, another room while typing: a row that says the same may be hidden then. */
    @NonNull
    DockButtonRows withField(float dp, float typingDp) {
        // The one without a layout is everybody's.
        if (this == NONE) return dp <= 0f && typingDp <= 0f ? this : new DockButtonRows(null, ControlBarPlacement.Place.HOME).withField(dp, typingDp);
        mFieldDp = Math.max(0f, dp);
        mFieldTypingDp = Math.max(0f, typingDp);
        return this;
    }

    float fieldDp(boolean typing) {
        return typing ? mFieldTypingDp : mFieldDp;
    }

    /** Between the field and the first row under it, so their plates stand as far apart as two rows' do. */
    private static final float FIELD_GAP_DP = 4f;

    /** How far under the card's padding the first row starts: the field over it, dp. */
    float underFieldDp(boolean typing) {
        float field = fieldDp(typing);
        return field <= 0f || gridRows(typing).isEmpty() ? field : field + FIELD_GAP_DP;
    }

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
        mPagesDown = board ? DockPages.boardPageCount(layout) : DockPages.pageCount(layout, typing);
        mPagesTyping = mPagesDown;
        mCaseDown = DockPlacement.Case.CHANGED;
        mCaseTyping = DockPlacement.Case.CHANGED;
        if (layout == null) return;
        mNewRowPlaces = board && com.termux.app.controlbar.dock.DockLimits.takesRow(layout);
        mNewTopPlace = board && StatusItems.takesLine(layout);
        List<DockRow> rows = layout.rows();
        // The board shows the top row first, over the Dock's own rows (it is the layout's last row).
        for (int k = 0; k < rows.size() + (board ? 1 : 0); k++) {
            int top = board ? StatusItems.topIndex(layout) : -1;
            int i = !board ? k : k == 0 ? top : k - 1;
            if (i < 0 || (board && k > 0 && i == top)) continue;
            DockRow row = rows.get(i);
            boolean onBoard = board && row.isTop();
            // Off the board a row stands only if the Dock draws something in it (drawn has the same rows).
            if (!onBoard && ((board ? !layout.standsOnBoard(row) : !row.shows(typing)) || (!board && (i >= drawn.rows().size()
                || !DockPlacement.hasItems(drawn.rows().get(i)))))) continue;
            float dp = onBoard && row.lines() > 1 ? StatusPlacement.boardTopDp(row) : DockPlacement.rowDp(row, layout, place);
            // One state for both: the keyboard is neither raised nor lowered for the editor.
            mGridDown.add(row);
            mGridDownDp.add(dp);
            mGridDownIndex.add(i);
            mGridTyping.add(row);
            mGridTypingDp.add(dp);
            mGridTypingIndex.add(i);
        }
    }

    private DockButtonRows(@Nullable DockLayout layout, @NonNull ControlBarPlacement.Place place) {
        mStaged = false;
        mBoard = false;
        mPagesDown = DockPages.pageCount(layout, false);
        mPagesTyping = DockPages.pageCount(layout, true);
        mCaseDown = DockPlacement.caseOf(layout, false);
        mCaseTyping = DockPlacement.caseOf(layout, true);
        if (layout == null) return;
        if (mCaseDown == DockPlacement.Case.CHANGED) gridRows(layout, false, place, mGridDown, mGridDownDp, mGridDownIndex);
        if (mCaseTyping == DockPlacement.Case.CHANGED) gridRows(layout, true, place, mGridTyping, mGridTypingDp, mGridTypingIndex);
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

    /** How the layout in front is placed while {@code typing} or with the keyboard down. */
    @NonNull
    public DockPlacement.Case placement(boolean typing) {
        return fieldDp(typing) > 0f ? DockPlacement.Case.CHANGED : typing ? mCaseTyping : mCaseDown;
    }

    /**
     * The Dock's whole thickness while {@code typing}, dp ({@link DockPlacement#gridDp}; 0 for an
     * empty Dock). Read by {@link ControlBarPlacement#thicknessDp}.
     */
    public float layoutDp(boolean typing) {
        switch (placement(typing)) {
            case EMPTY:
                return 0f;
            case CHANGED: {
                List<Float> heights = typing ? mGridTypingDp : mGridDownDp;
                float rows = 0f;
                for (int i = 0; i < heights.size(); i++) rows += heights.get(i);
                // Staged as the editor's board, the card keeps its page line under the rows while there are
                // pages to turn, a place for a new row round each of the Dock's own rows, and the top row
                // stands apart above them (splitsTop).
                boolean apart = splitsTop(typing);
                return 2 * ControlBarPlacement.PAD_DP + underFieldDp(typing) + rows + (mBoard && pages(typing) > 1 ? STAGE_LINE_DP : 0f)
                    + (apart ? TOP_APART_DP + newTopRoomDp() : 0f) + newRowRoomDp() * (heights.size() - (apart ? 1 : 0) + 1);
            }
            default:
                throw new IllegalStateException();
        }
    }

    /**
     * How wide the side Dock stands on the screen while {@code typing}, dp: its columns and its
     * padding at {@code scale} ({@link RailSize}); at full size, {@link #layoutDp}.
     */
    public float railDp(boolean typing, float scale) {
        if (gridRows(typing).isEmpty()) return 0f;
        float columns = 0f;
        for (int i = 0; i < gridRows(typing).size(); i++) columns += railColumnDp(typing, i, scale);
        return 2 * ControlBarPlacement.PAD_DP * scale + columns;
    }

    /** How wide {@link #gridRows}' row {@code index} stands as a column of the side Dock at {@code scale}, dp on the screen. */
    float railColumnDp(boolean typing, int index, float scale) {
        return RailSize.columnDp(gridRowDp(typing, index), RailSize.onlyApps(gridRows(typing).get(index)), scale);
    }

    /**
     * Whether the board stands its top row apart, over the Dock's own rows with
     * {@link #TOP_APART_DP} between them, as the top bar stands apart from the Dock in use: the
     * board's first row is the layout's top row.
     */
    public boolean splitsTop(boolean typing) {
        List<DockRow> rows = typing ? mGridTyping : mGridDown;
        return mBoard && !rows.isEmpty() && rows.get(0).isTop();
    }

    /** The room between the board's top row and the Dock's own rows, dp: space, and the card's own padding. */
    public static final float TOP_APART_DP = 20f + ControlBarPlacement.PAD_DP;

    /** How much room each place for a new row takes on the board, dp; 0 where it keeps none (a full Dock). */
    public float newRowRoomDp() {
        return mNewRowPlaces ? NEW_ROW_DP + 2f * NEW_ROW_AIR_DP : 0f;
    }

    /** {@link #newRowRoomDp} for the place under the top bar's rows; 0 where the top bar takes none. */
    public float newTopRoomDp() {
        return mNewTopPlace ? NEW_ROW_DP + 2f * NEW_ROW_AIR_DP : 0f;
    }

    /** The layout's rows shown while {@code typing}, top to bottom; empty for an empty Dock. */
    @NonNull
    public List<DockRow> gridRows(boolean typing) {
        return Collections.unmodifiableList(typing ? mGridTyping : mGridDown);
    }

    /** The height of {@link #gridRows}' row {@code index}, dp. */
    public float gridRowDp(boolean typing, int index) {
        return (typing ? mGridTypingDp : mGridDownDp).get(index);
    }

    /**
     * {@code layout}'s rows at the heights {@code room} gives them, so a carry shows its outcome with
     * the Dock standing still; null when it does not show the same rows (one is left empty).
     */
    @Nullable
    static DockButtonRows within(@NonNull DockButtonRows room, @NonNull DockLayout layout,
                                 @NonNull ControlBarPlacement.Place place) {
        DockButtonRows rows = new DockButtonRows(layout, place);
        return rows.takeHeights(room) ? rows : null;
    }

    /** Takes {@code room}'s row heights; false, with nothing taken, when these are not the same rows. */
    boolean takeHeights(@NonNull DockButtonRows room) {
        if (!mGridTypingIndex.equals(room.mGridTypingIndex) || !mGridDownIndex.equals(room.mGridDownIndex)) return false;
        Collections.copy(mGridTypingDp, room.mGridTypingDp);
        Collections.copy(mGridDownDp, room.mGridDownDp);
        mNewRowPlaces = room.mNewRowPlaces;
        mNewTopPlace = room.mNewTopPlace;
        mFieldDp = room.mFieldDp;
        mFieldTypingDp = room.mFieldTypingDp;
        return true;
    }

    /** Whether the rows shown in the keyboard state {@code typing} are as many and as tall as {@code other}'s. */
    boolean sameHeights(@NonNull DockButtonRows other, boolean typing) {
        return fieldDp(typing) == other.fieldDp(typing)
            && (typing ? mGridTypingDp.equals(other.mGridTypingDp) : mGridDownDp.equals(other.mGridDownDp));
    }

    /** Whether a Now playing item stands in them that goes away while nothing plays. */
    boolean playerLeaves() {
        for (DockRow row : mGridDown) if (com.termux.app.controlbar.dock.PlayerAway.asked(row)) return true;
        for (DockRow row : mGridTyping) if (com.termux.app.controlbar.dock.PlayerAway.asked(row)) return true;
        return false;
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

    /** {@code layout} placed on its grid in Home's Dock; {@link #NONE} for no layout. */
    @NonNull
    public static DockButtonRows of(@Nullable DockLayout layout) {
        return of(layout, ControlBarPlacement.Place.HOME);
    }

    /**
     * {@code layout} placed on its grid in {@code place}'s Dock: a grid row holding the status
     * blocks takes that place's top row ({@link ControlBarPlacement#topRowDp}); {@link #NONE} for
     * no layout.
     */
    @NonNull
    public static DockButtonRows of(@Nullable DockLayout layout, @NonNull ControlBarPlacement.Place place) {
        return layout == null ? NONE : new DockButtonRows(layout, place);
    }

    /**
     * {@link #of(DockLayout, ControlBarPlacement.Place)} for the top bar's rows
     * ({@code StatusItems.topAsDock}): each as tall as the bar gives it
     * ({@link StatusPlacement#topRowDp}), without the Dock card's inside air.
     */
    @NonNull
    public static DockButtonRows ofTop(@Nullable DockLayout layout, @NonNull ControlBarPlacement.Place place) {
        if (layout == null) return NONE;
        DockButtonRows rows = new DockButtonRows(layout, place);
        for (int i = 0; i < rows.mGridDown.size(); i++) {
            rows.mGridDownDp.set(i, StatusPlacement.topRowDp(rows.mGridDown.get(i)) - 2f * ControlBarPlacement.INSIDE_AIR_DP);
        }
        for (int i = 0; i < rows.mGridTyping.size(); i++) {
            rows.mGridTypingDp.set(i, StatusPlacement.topRowDp(rows.mGridTyping.get(i)) - 2f * ControlBarPlacement.INSIDE_AIR_DP);
        }
        return rows;
    }

    /**
     * The layout of the pane in front: Home's on the Home page, the Assistant's on its page; Linux apps' when the focused
     * pane (else the first, as the tools take it) is a Linux app or the Display; else Terminal's.
     */
    @NonNull
    public static DockLayoutKind kindOf(@NonNull ControlBarFront front) {
        if (front.home) return DockLayoutKind.of(true, front.aiFront, false);
        PaneKind kind = null;
        for (ControlBarFront.Pane pane : front.panes) if (pane.id == front.focusedId) kind = pane.kind;
        if (kind == null && !front.panes.isEmpty()) kind = front.panes.get(0).kind;
        return DockLayoutKind.of(false, false, kind == PaneKind.LINUX_APP || kind == PaneKind.DISPLAY);
    }

    /**
     * Whether a key has a pane to go to, kept apart from which layout shows ({@link #kindOf}):
     * on Home a floating terminal holding the focus there ({@code homeFloatFocused}); in a Workspace
     * its focused pane, unless that is minimised. Keys dim exactly when this is false, and a key
     * sent goes to the same pane.
     */
    public static boolean keysHaveTarget(@NonNull ControlBarFront front, boolean homeFloatFocused) {
        if (front.home) return homeFloatFocused;
        for (ControlBarFront.Pane pane : front.panes) {
            if (pane.id == front.focusedId) return !pane.minimised;
        }
        return false;
    }

    /** How many pages the layout's turning rows go through; 1 for none. A row's height is the same on each. */
    public int pages() {
        return Math.max(mPagesDown, mPagesTyping);
    }

    /** How many pages the turning rows that show in the keyboard state {@code typing} go through; 1 for none. */
    public int pages(boolean typing) {
        return typing ? mPagesTyping : mPagesDown;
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
        place(row, page, left, right, top, bottom, cellGapPx, 0f, outItems, outCells, outPills);
    }

    /**
     * A group's air at its start: none at the line's start, where the card's own padding keeps it
     * off the side ({@link #ITEM_AIR_DP} keeps neighbours apart, not items from the card).
     */
    private static float airFrom(@NonNull com.termux.app.controlbar.dock.DockGroup group, float airPx) {
        return group.first() <= 0 ? 0f : airPx;
    }

    /** As {@link #airFrom(com.termux.app.controlbar.dock.DockGroup, float)}; none either where a part of {@code grid} starts. */
    private static float airFrom(@NonNull com.termux.app.controlbar.dock.DockGroup group, @NonNull DockGrid grid,
                                 float airPx) {
        return group.first() == grid.splitCell() ? 0f : airFrom(group, airPx);
    }

    /** A group's air at its end: none at the line's end. */
    private static float airTo(@NonNull com.termux.app.controlbar.dock.DockGroup group, float airPx) {
        return group.first() + group.width() >= DockLayout.UNITS ? 0f : airPx;
    }

    /** As {@link #airTo(com.termux.app.controlbar.dock.DockGroup, float)}; none either where a part of {@code grid} ends. */
    private static float airTo(@NonNull com.termux.app.controlbar.dock.DockGroup group, @NonNull DockGrid grid,
                               float airPx) {
        return group.first() + group.width() == grid.splitCell() ? 0f : airTo(group, airPx);
    }

    /** As {@link #place}, each group's plate {@code airPx} in from its room's ends ({@link #ITEM_AIR_DP}). */
    public void place(@NonNull DockRow row, int page, float left, float right, float top, float bottom,
                      float cellGapPx, float airPx, @NonNull List<DockItem> outItems, @NonNull List<RectF> outCells,
                      @NonNull List<RectF> outPills) {
        place(row, page, new DockGrid(left, right, cellGapPx, DockLayout.UNITS), top, bottom, cellGapPx, airPx,
            outItems, outCells, outPills);
    }

    /**
     * As {@link #place}, along {@code grid}: the row's cells as the caller lays them, a gap across
     * them included ({@link DockGrid#holed}, the top bar round the camera).
     */
    public void place(@NonNull DockRow row, int page, @NonNull DockGrid grid, float top, float bottom,
                      float cellGapPx, float airPx, @NonNull List<DockItem> outItems, @NonNull List<RectF> outCells,
                      @NonNull List<RectF> outPills) {
        DockGrid lines = lines(row, top, bottom, cellGapPx);
        List<DockItem> items = row.itemsOf(page);
        for (DockItem item : items) {
            if (item.isBlock() || item.first() < 0 || item.end() > DockLayout.UNITS || item.lineEnd() > row.lines()) continue;
            DockGrid.Span span = grid.span(item);
            outItems.add(item);
            outCells.add(new RectF(span.from, lines.from(item.line()), span.to, lines.to(item.line(), item.height())));
        }
        // A group's plate: its rectangle of cells, across the lines it covers.
        for (DockGroup group : row.trimOf(page).groups()) {
            if (group.first() < 0 || group.end() > DockLayout.UNITS || group.line() < 0 || group.bottom() > row.lines()) continue;
            DockPlate plate = new DockPlate(grid.from(group.first()) + airFrom(group, grid, airPx),
                lines.from(group.line()),
                grid.to(group.first(), group.width()) - airTo(group, grid, airPx),
                lines.to(group.line(), group.lines()), group.lines(), cellGapPx);
            plate.holdsTool = holdsTool(group, items);
            outPills.add(plate);
        }
        for (DockItem item : items) {
            DockGroup alone = playerAlone(item, row.trimOf(page));
            if (alone == null || item.first() < 0 || item.end() > DockLayout.UNITS || item.lineEnd() > row.lines()) continue;
            DockPlate plate = new DockPlate(grid.from(alone.first()) + airFrom(alone, grid, airPx), lines.from(alone.line()),
                grid.to(alone.first(), alone.width()) - airTo(alone, grid, airPx), lines.to(alone.line(), 1), 1, cellGapPx);
            plate.player = true;
            outPills.add(plate);
        }
    }

    /**
     * {@code item} as a group of one when it is Now playing with its scrolling title and stands in no
     * group: the title goes behind the ends of a pill, so it wears one of its own. Null for any other.
     */
    @Nullable
    private static DockGroup playerAlone(@NonNull DockItem item, @NonNull com.termux.app.controlbar.dock.DockTrim trim) {
        if (item.block() != DockBlock.MEDIA || item.height() > 1 || !item.media().title()) return null;
        for (DockGroup group : trim.groups()) {
            if (group.line() <= item.line() && group.bottom() > item.line() && group.first() <= item.first()
                && group.end() >= item.end()) return null;
        }
        return new DockGroup(item.line(), item.first(), 1, item.width());
    }

    /**
     * As {@link #place}, down a rail: the row is a column from {@code left} to {@code right}, its
     * lines side by side across it, and its cells run along {@code grid} ({@link #railGrid}); each
     * group's plate stands {@code airPx} in from its room's ends.
     */
    public void placeDown(@NonNull DockRow row, int page, float left, float right, @NonNull DockGrid grid,
                          float cellGapPx, float airPx, @NonNull List<DockItem> outItems,
                          @NonNull List<RectF> outCells, @NonNull List<RectF> outPills) {
        DockGrid lines = lines(row, left, right, cellGapPx);
        for (DockItem item : row.itemsOf(page)) {
            if (item.isBlock() || item.first() < 0 || item.end() > DockLayout.UNITS || item.lineEnd() > row.lines()) continue;
            DockGrid.Span span = grid.span(item);
            outItems.add(item);
            outCells.add(new RectF(lines.from(item.line()), span.from, lines.to(item.line(), item.height()), span.to));
        }
        for (DockGroup group : row.trimOf(page).groups()) {
            if (group.first() < 0 || group.end() > DockLayout.UNITS || group.line() < 0 || group.bottom() > row.lines()) continue;
            DockPlate plate = new DockPlate(lines.from(group.line()), grid.from(group.first()) + airFrom(group, airPx),
                lines.to(group.line(), group.lines()), grid.to(group.first(), group.width()) - airTo(group, airPx),
                group.lines(), cellGapPx, true);
            plate.holdsTool = holdsTool(group, row.itemsOf(page));
            outPills.add(plate);
        }
    }

    /**
     * Where {@code block}, an item that is no button, stands across {@code row}'s column from {@code left} to
     * {@code right}: in its own lanes, as every button does ({@link #placeDown}), with something beside it in
     * another lane or on the plate of a group that leaves one free; else across the whole column. A row that
     * holds such an item has one page ({@link DockPages#turns}).
     */
    @NonNull
    DockGrid.Span across(@NonNull DockRow row, @NonNull DockItem block, float left, float right, float cellGapPx) {
        DockGroup group = row.trimOf(0).groupAt(block.line(), block.first());
        boolean own = group != null && group.lines() < row.lines();
        for (DockItem item : row.itemsOf(0)) own |= !item.equals(block) && sharesCells(block, item);
        if (!own) return new DockGrid.Span(left, right);
        DockGrid lanes = lines(row, left, right, cellGapPx);
        return new DockGrid.Span(lanes.from(block.line()), lanes.to(block.line(), block.height()));
    }

    private static boolean sharesCells(@NonNull DockItem one, @NonNull DockItem other) {
        return one.first() < other.end() && other.first() < one.end();
    }

    private static boolean holdsTool(@NonNull DockGroup group, @NonNull List<DockItem> items) {
        for (DockItem item : items)
            if (!item.isBlock() && item.first() >= group.first() && item.end() <= group.end()
                && item.line() >= group.line() && item.lineEnd() <= group.bottom()
                && DockButtonLook.toolOf(item.button().tap()) != null) return true;
        return false;
    }

    /** How much of a rail shows, and what one of its cells takes down it, px. */
    static final class RailFit {
        final float room;
        /** A cell at its size on a short rail. */
        final float full;
        /** The least a short rail presses a button to: what a thumb can hit, or an App button's icon. */
        final float least;
        final float appIcon;
        /** A cell of a rail that scrolls: so long that the last one in view is cut in half, which says there is more. */
        final float scrolled;
        /** The most the A–Z letters take of a rail that scrolls: they keep every touch, so a button shows beside them to scroll by. */
        final float letters;

        RailFit(float room, float full, float least, float appIcon) {
            this.room = room;
            this.full = full;
            this.least = Math.min(full, least);
            this.appIcon = Math.min(full, appIcon);
            int whole = full > 0f ? (int) Math.floor(room / full - 0.5f) : 0;
            this.scrolled = whole > 0 ? room / (whole + 0.5f) : full;
            this.letters = Math.max(this.least, room - this.scrolled);
        }
    }

    /** How a rail column's items are measured ({@link #railNeeds}). */
    private enum RailRoom {
        /** Every button and block at its full cell; the apps and the window marks ask nothing and take what is left. */
        FULL,
        /** As {@link #FULL}, the buttons closed up as far as they go. */
        LEAST,
        /** The rail scrolls, so nothing is short: the apps, the marks and the letters ask for their cells too. */
        SCROLLED
    }

    /**
     * How long the rail's columns run, px: the room that shows while every button fits there, else as long
     * as the longest column needs with everything at its size, and the rail scrolls ({@link RailScroll}).
     * Column {@code without} is left out (-1 for none).
     */
    float railLength(boolean typing, int dockPage, int without, @NonNull RailFit fit) {
        float length = fit.room;
        List<DockRow> grid = gridRows(typing);
        for (int i = 0; i < grid.size(); i++) {
            DockRow row = grid.get(i);
            int page = DockPages.rowPage(row, dockPage);
            if (i == without || !railOverflows(row, page, fit)) continue;
            length = Math.max(length, sum(railNeeds(row, page, fit, RailRoom.SCROLLED)));
        }
        return length;
    }

    /** Whether page {@code page} of {@code row} does not fit the rail with its buttons closed up. */
    private static boolean railOverflows(@NonNull DockRow row, int page, @NonNull RailFit fit) {
        return sum(railNeeds(row, page, fit, RailRoom.LEAST)) > fit.room + 0.5f;
    }

    /**
     * Where page {@code page} of {@code row}'s units land down a rail column from {@code top} to
     * {@code bottom} ({@link DockGrid#squeezed}), {@link #railLength} apart: every button and block
     * keeps its room across its units, and the app deck, the window marks and empty room give
     * what a short rail lacks. The blocks are read as the rail draws them: the first page's, a Status
     * item as its pieces.
     */
    @NonNull
    DockGrid railGrid(@NonNull DockRow row, int page, float top, float bottom, float cellGapPx,
                      @NonNull RailFit fit) {
        RailRoom asked = railOverflows(row, page, fit) ? RailRoom.SCROLLED : RailRoom.FULL;
        return DockGrid.squeezed(top, bottom, cellGapPx, railNeeds(row, page, fit, asked),
            railNeeds(row, page, fit, RailRoom.LEAST));
    }

    /** What each unit of a rail column asks, px; 0 for one that gives. */
    @NonNull
    private static float[] railNeeds(@NonNull DockRow row, int page, @NonNull RailFit fit, @NonNull RailRoom room) {
        float full = room == RailRoom.SCROLLED ? fit.scrolled : fit.full;
        float[] needs = new float[DockLayout.UNITS];
        for (DockItem item : row.itemsOf(page)) {
            if (item.isBlock()) continue;
            need(needs, item, room != RailRoom.LEAST ? full
                : DockButtonLook.face(item.button()) == DockButtonLook.Face.APP_ICON ? fit.appIcon : fit.least);
        }
        for (DockItem item : row.itemsOf(0)) {
            if (!item.isBlock()) continue;
            boolean gives = item.block() == DockBlock.PINNED_APPS || item.block() == DockBlock.FREQUENT_APPS
                || item.block() == DockBlock.MARKS;
            if (gives && room != RailRoom.SCROLLED) continue;
            // The place chip stays whole (the marks give way first); any other block keeps a cell too.
            boolean letters = item.block() == DockBlock.AZ && room == RailRoom.SCROLLED;
            boolean whole = gives || letters || item.block() == DockBlock.PLACE;
            float asks = full * (whole ? DockCellLayouts.cellsOf(item.width()) : 1);
            need(needs, item, letters ? Math.min(asks, fit.letters) : asks);
        }
        return needs;
    }

    /** {@code item} asks {@code px} across its units; where two lines of a row share a unit, the more. */
    private static void need(@NonNull float[] needs, @NonNull DockItem item, float px) {
        if (item.first() < 0 || item.end() > DockLayout.UNITS || item.width() < 1) return;
        for (int unit = item.first(); unit < item.end(); unit++) {
            needs[unit] = Math.max(needs[unit], px / item.width());
        }
    }

    private static float sum(@NonNull float[] needs) {
        double sum = 0;
        for (float need : needs) sum += need;
        return (float) sum;
    }

    /**
     * The dividers of page {@code page} of {@code row}, placed as {@link #place} places its items:
     * each a rule {@code widthPx} wide, centred in the gap before its cell, {@code insetPx} short
     * of its line's top and bottom. Appends; allocates, so it runs on a change.
     */
    public void placeDividers(@NonNull DockRow row, int page, float left, float right, float top, float bottom,
                              float cellGapPx, float widthPx, float insetPx, @NonNull List<RectF> out) {
        if (row.trimOf(page).dividers().isEmpty()) return;
        placeDividers(row, page, new DockGrid(left, right, cellGapPx, DockLayout.UNITS), top, bottom, cellGapPx,
            widthPx, insetPx, out);
    }

    /** As {@link #placeDividers}, along {@code grid}; a divider at its gap stands in no room and is left out. */
    public void placeDividers(@NonNull DockRow row, int page, @NonNull DockGrid grid, float top, float bottom,
                              float cellGapPx, float widthPx, float insetPx, @NonNull List<RectF> out) {
        List<DockDivider> dividers = row.trimOf(page).dividers();
        if (dividers.isEmpty()) return;
        DockGrid lines = lines(row, top, bottom, cellGapPx);
        for (DockDivider divider : dividers) {
            if (divider.cell() < 1 || divider.cell() >= DockLayout.UNITS || divider.line() < 0 || divider.line() >= row.lines()) continue;
            if (divider.cell() == grid.splitCell()) continue;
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
        // The rows each state draws, not the layout.
        DockButtonRows that = (DockButtonRows) other;
        return mStaged == that.mStaged && mBoard == that.mBoard && mFieldDp == that.mFieldDp && mFieldTypingDp == that.mFieldTypingDp && mPagesDown == that.mPagesDown
            && mPagesTyping == that.mPagesTyping && mCaseDown == that.mCaseDown
            && mCaseTyping == that.mCaseTyping && mGridDown.equals(that.mGridDown)
            && mGridTyping.equals(that.mGridTyping) && mGridDownDp.equals(that.mGridDownDp)
            && mGridTypingDp.equals(that.mGridTypingDp) && mGridDownIndex.equals(that.mGridDownIndex)
            && mGridTypingIndex.equals(that.mGridTypingIndex);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mStaged, mBoard,
            mCaseDown, mCaseTyping, mGridDown, mGridTyping);
    }
}
