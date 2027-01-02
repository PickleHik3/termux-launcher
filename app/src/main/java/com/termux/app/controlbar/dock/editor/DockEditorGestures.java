package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Box;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Item;
import com.termux.app.controlbar.dock.editor.DockEditorStage.NewRow;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Row;
import com.termux.app.controlbar.dock.model.DockLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What a touch on the Dock means while the Dock editor is open, from the stage's geometry and the
 * selection: which thing a finger came down on, what a tap does to the selection, where a dragged
 * item would land, which cells a dragged bar handle gives, where a dragged row goes. Pure; the
 * overlay applies the answers and the controller turns them into editing steps.
 */
public final class DockEditorGestures {

    /** What is selected: some items, or one row, or one group, or nothing. Immutable. */
    public static final class Selection {
        public static final Selection NONE = new Selection(Collections.<DockEdit.Spot>emptyList(), -1, null);

        /** The selected items, in the order they were picked. */
        @NonNull public final List<DockEdit.Spot> items;
        /** The selected row's model index, or -1. Never set together with {@link #items}. */
        public final int row;
        /** The selected group's first cell on its first line, or null. Never set together with the others. */
        @Nullable public final DockEdit.Spot group;

        private Selection(@NonNull List<DockEdit.Spot> items, int row, @Nullable DockEdit.Spot group) {
            this.items = Collections.unmodifiableList(new ArrayList<>(items));
            this.row = row;
            this.group = group;
        }

        @NonNull
        public static Selection item(@NonNull DockEdit.Spot spot) {
            return new Selection(Collections.singletonList(spot), -1, null);
        }

        @NonNull
        public static Selection items(@NonNull List<DockEdit.Spot> spots) {
            return spots.isEmpty() ? NONE : new Selection(spots, -1, null);
        }

        @NonNull
        public static Selection row(int row) {
            return row < 0 ? NONE : new Selection(Collections.<DockEdit.Spot>emptyList(), row, null);
        }

        @NonNull
        public static Selection group(@NonNull DockEdit.Spot first) {
            return new Selection(Collections.<DockEdit.Spot>emptyList(), -1, first);
        }

        public boolean isEmpty() {
            return items.isEmpty() && row < 0 && group == null;
        }

        /** Exactly one item. */
        @Nullable
        public DockEdit.Spot single() {
            return items.size() == 1 ? items.get(0) : null;
        }

        public boolean contains(@NonNull DockEdit.Spot spot) {
            return items.contains(spot);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Selection)) return false;
            Selection o = (Selection) other;
            return row == o.row && items.equals(o.items) && java.util.Objects.equals(group, o.group);
        }

        @Override
        public int hashCode() {
            return (items.hashCode() * 31 + row) * 31 + (group == null ? 0 : group.hashCode());
        }

        @NonNull
        @Override
        public String toString() {
            return group != null ? "Selection{group " + group + "}" : row >= 0 ? "Selection{row " + row + "}" : "Selection" + items;
        }
    }

    /** What a finger came down on. */
    public enum Kind {
        /** Outside the Dock's card: not the editor's touch. */
        OUTSIDE,
        /** Inside the card on nothing: no row, no item, no handle. */
        CARD,
        /** An empty cell of a row. */
        EMPTY_CELL,
        /** A placed button or block. */
        ITEM,
        /** The left bar handle of the one selected item. */
        HANDLE_LEFT,
        /** The right bar handle of the one selected item. */
        HANDLE_RIGHT,
        /** The corner handle of the one selected item: its bottom-right (bottom-left in RTL). */
        HANDLE_CORNER,
        /** A row's handle at its left edge. */
        ROW_HANDLE
    }

    /** The answer to "what is under the finger". */
    public static final class Target {
        @NonNull public final Kind kind;
        /** The row's model index, or -1. */
        public final int row;
        /** The cell under the finger in that row, or -1. */
        public final int cell;
        /** The item, for {@link Kind#ITEM} and the handles. */
        @Nullable public final Item item;
        /** The line of the row under the finger (0 for a one-line row). */
        public final int line;

        Target(@NonNull Kind kind, int row, int cell, @Nullable Item item) {
            this(kind, row, cell, item, 0);
        }

        Target(@NonNull Kind kind, int row, int cell, @Nullable Item item, int line) {
            this.kind = kind;
            this.row = row;
            this.cell = cell;
            this.item = item;
            this.line = line;
        }

        @NonNull
        @Override
        public String toString() {
            return kind + "{row " + row + ", cell " + cell + (item != null ? ", " + item.spot : "") + "}";
        }
    }

    /**
     * Where a dragged item lands: a row, the page in front there, its new first cell and the line
     * its top stands on ({@link DockEdit#KEEP_LINE} for a place that names none).
     */
    public static final class Drop {
        /** {@link #row} of a drop on a place for a new row; {@link #line} is then the index that row gets. */
        public static final int NEW_ROW = -2;

        public final int row;
        public final int page;
        public final int first;
        public final int line;
        /** Into the Apps item that stands there, as its last page, not beside it. */
        public final boolean into;

        Drop(int row, int page, int first) {
            this(row, page, first, DockEdit.KEEP_LINE);
        }

        Drop(int row, int page, int first, int line) {
            this(row, page, first, line, false);
        }

        private Drop(int row, int page, int first, int line, boolean into) {
            this.row = row;
            this.page = page;
            this.first = first;
            this.line = line;
            this.into = into;
        }

        /** Into the item at {@code spot}. */
        @NonNull
        static Drop into(@NonNull DockEdit.Spot spot) {
            return new Drop(spot.row, spot.page, spot.first, spot.line, true);
        }

        /** The item let go into, for a drop {@link #into} one. */
        @NonNull
        public DockEdit.Spot spot() {
            return DockEdit.Spot.of(row, page, first, line);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Drop)) return false;
            Drop o = (Drop) other;
            return row == o.row && page == o.page && first == o.first && line == o.line && into == o.into;
        }

        @Override
        public int hashCode() {
            return (((row * 31 + page) * 31 + first) * 31 + line) * 31 + (into ? 1 : 0);
        }

        @NonNull
        @Override
        public String toString() {
            return "Drop{" + (into ? "into " : "") + row + "/" + page + "/" + first + (line > 0 ? " line " + line : "") + "}";
        }
    }

    /**
     * The share of an Apps item's width, at each end, that lets a carried item go beside it: between them
     * the Frequent apps go into it.
     */
    static final float BESIDE_SHARE = 0.25f;

    /** Whether ({@code x}, {@code y}) is over the middle of {@code item}, where the Frequent apps go into it. */
    static boolean overMiddle(@NonNull Item item, float x, float y) {
        float edge = item.bounds.width() * BESIDE_SHARE;
        return x >= item.bounds.left + edge && x < item.bounds.right - edge && y >= item.bounds.top && y < item.bounds.bottom;
    }

    /** A bar handle's answer: the item's cells after the drag. */
    public static final class Span {
        public final int first;
        public final int width;

        Span(int first, int width) {
            this.first = first;
            this.width = width;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Span)) return false;
            Span o = (Span) other;
            return first == o.first && width == o.width;
        }

        @Override
        public int hashCode() {
            return first * 31 + width;
        }

        @NonNull
        @Override
        public String toString() {
            return "Span{" + first + "+" + width + "}";
        }
    }

    /** How far a finger may reach for a thin target (a bar handle, a row handle), px. */
    private final float mHandleHitPx;
    /** The row handle's width at the row's left edge, px. */
    private final float mRowHandlePx;
    /** The corner handle's touch box (a square, centred on the corner), px; 0 gives the item no corner handle. */
    private final float mCornerHitPx;
    /** Whether the corner stands bottom-left (right-to-left layouts). */
    private final boolean mRtl;
    /** Whether the selected item has bar handles at its sides; Arrange's board has only the corner. */
    private final boolean mEdges;

    /**
     * @param handleHitPx how wide a bar handle's touch target is (centred on the item's edge)
     * @param rowHandlePx how far into a row from its left edge its handle takes the touch
     */
    public DockEditorGestures(float handleHitPx, float rowHandlePx) {
        this(handleHitPx, rowHandlePx, 0f, false);
    }

    /**
     * @param cornerHitPx the corner handle's touch box, a square centred on the selected item's
     *                    bottom corner (it wins over the bar handles and the item where they meet)
     * @param rtl         the corner is the bottom-left one
     */
    public DockEditorGestures(float handleHitPx, float rowHandlePx, float cornerHitPx, boolean rtl) {
        this(handleHitPx, rowHandlePx, cornerHitPx, rtl, true);
    }

    private DockEditorGestures(float handleHitPx, float rowHandlePx, float cornerHitPx, boolean rtl, boolean edges) {
        mEdges = edges;
        mHandleHitPx = handleHitPx;
        mRowHandlePx = rowHandlePx;
        mCornerHitPx = cornerHitPx;
        mRtl = rtl;
    }

    /**
     * The same policy with no row grip inside the card: Arrange's board, where a row is reached
     * through a tap on one of its free cells, so cell 0 is all the item's.
     */
    @NonNull
    public DockEditorGestures withoutRowGrips() {
        return new DockEditorGestures(mHandleHitPx, 0f, mCornerHitPx, mRtl, mEdges);
    }

    /** Whether the corner handle stands at the bottom-left. */
    public boolean rtl() {
        return mRtl;
    }

    /**
     * What is under ({@code x}, {@code y}). The selected item's bar handles come first (they reach
     * a little past the item), then a row's handle, then items and empty cells.
     */
    @NonNull
    public Target hit(@NonNull Geometry geometry, @NonNull Selection selection, float x, float y) {
        if (geometry.isEmpty()) return new Target(Kind.OUTSIDE, -1, -1, null);
        DockEdit.Spot single = selection.single();
        Item selected = geometry.item(single);
        if (selected != null) {
            float half = mHandleHitPx / 2f;
            Box b = selected.bounds;
            if (mCornerHitPx > 0f) {
                float corner = mCornerHitPx / 2f;
                float cx = mRtl ? b.left : b.right;
                // Out from the corner the box is full size; in over the item it reaches a third of the
                // item's own size, so a small item keeps its body.
                float outX = mRtl ? cx - x : x - cx;
                float outY = y - b.bottom;
                if (outX <= corner && outX >= -Math.min(corner, b.width() / 3f)
                    && outY <= corner && outY >= -Math.min(corner, b.height() / 3f)) {
                    return new Target(Kind.HANDLE_CORNER, single.row, single.first, selected);
                }
            }
            if (mEdges && y >= b.top && y < b.bottom) {
                // A box reaches its full size outside the item but only a third of the item's width in:
                // a narrow item keeps a body between its edges, which a hold carries.
                float inside = Math.min(half, b.width() / 3f);
                if (x >= b.left - half && x <= b.left + inside) {
                    return new Target(Kind.HANDLE_LEFT, single.row, single.first, selected);
                }
                if (x >= b.right - inside && x <= b.right + half) {
                    return new Target(Kind.HANDLE_RIGHT, single.row, single.first, selected);
                }
            }
        }
        if (!geometry.card.contains(x, y)) return new Target(Kind.OUTSIDE, -1, -1, null);
        for (Row row : geometry.rows) {
            Box b = row.bounds;
            if (y < b.top || y >= b.bottom) continue;
            if (x < rowHandleRight(geometry, row)) return new Target(Kind.ROW_HANDLE, row.index, -1, null);
            int cell = cellAt(row, x);
            if (cell < 0) return new Target(Kind.CARD, row.index, -1, null);
            int line = row.lineAt(y);
            Item item = row.itemAt(line, cell);
            return item != null ? new Target(Kind.ITEM, row.index, cell, item, line)
                : new Target(Kind.EMPTY_CELL, row.index, cell, null, line);
        }
        return new Target(Kind.CARD, -1, -1, null);
    }

    /**
     * The selection after a tap on {@code target}: an item joins the selection (or leaves it when
     * it was in it); a row handle selects that row alone; anything else clears it.
     */
    @NonNull
    public static Selection tap(@NonNull Selection selection, @NonNull Target target) {
        switch (target.kind) {
            case ITEM:
            case HANDLE_LEFT:
            case HANDLE_RIGHT:
            case HANDLE_CORNER: {
                if (target.item == null) return Selection.NONE;
                DockEdit.Spot spot = target.item.spot;
                // The item alone, as in widget editing; the one already alone goes off.
                if (selection.items.size() == 1 && selection.items.get(0).equals(spot)) return Selection.NONE;
                return Selection.item(spot);
            }
            case ROW_HANDLE:
                return selection.row == target.row ? Selection.NONE : Selection.row(target.row);
            case OUTSIDE:
                return selection;
            default:
                return Selection.NONE;
        }
    }

    /**
     * A long press on {@code target} while items are selected: that item joins the selection, for
     * grouping. Anything else leaves it as it is.
     */
    @NonNull
    public static Selection addTo(@NonNull Selection selection, @NonNull Target target) {
        if (selection.items.isEmpty() || target.item == null) return selection;
        if (target.kind != Kind.ITEM && target.kind != Kind.HANDLE_LEFT && target.kind != Kind.HANDLE_RIGHT
            && target.kind != Kind.HANDLE_CORNER) {
            return selection;
        }
        DockEdit.Spot spot = target.item.spot;
        if (selection.contains(spot)) return selection;
        List<DockEdit.Spot> next = new ArrayList<>(selection.items);
        next.add(spot);
        return Selection.items(next);
    }

    /** What a drag that starts on {@code target} does. */
    public enum Drag { NONE, MOVE, RESIZE_LEFT, RESIZE_RIGHT, RESIZE_CORNER, RESIZE_TOP, MOVE_ROW }

    /**
     * A drag carries an item (selected or not) only after its hold has fired ({@code held}), stretches
     * the one selected item by a handle, or moves a row by its handle. A drag on an item before the
     * hold moves nothing.
     */
    @NonNull
    public static Drag dragOf(@NonNull Target target, boolean held) {
        switch (target.kind) {
            case HANDLE_LEFT: return Drag.RESIZE_LEFT;
            case HANDLE_RIGHT: return Drag.RESIZE_RIGHT;
            case HANDLE_CORNER: return Drag.RESIZE_CORNER;
            case ROW_HANDLE: return Drag.MOVE_ROW;
            case ITEM:
                return held && target.item != null ? Drag.MOVE : Drag.NONE;
            default:
                return Drag.NONE;
        }
    }

    /**
     * What a hold that fired on {@code target} lifts: an empty cell its row, to move among the
     * Dock's rows or into the top row's place (the developer, 2026-12-12); anything else nothing
     * here (an item's hold is its own carry).
     */
    @NonNull
    public static Drag heldDragOf(@NonNull Target target) {
        return target.kind == Kind.EMPTY_CELL && target.row >= 0 ? Drag.MOVE_ROW : Drag.NONE;
    }

    /** Where a press on an item stands between its first touch and a carry. */
    public enum Hold {
        /** Down, the hold not fired, no travel yet. */
        PRESSED,
        /** The hold fired with the finger still: a release adds to the selection, travel carries. */
        HELD,
        /** Held, then travelled past slop: the item is carried. */
        CARRYING,
        /** Travelled before the hold: a swipe or a slip, it carries nothing for the rest of the touch. */
        SPENT
    }

    /** The hold timeout passed. */
    @NonNull
    public static Hold holdFired(@NonNull Hold hold) {
        return hold == Hold.PRESSED ? Hold.HELD : hold;
    }

    /** The finger moved; {@code pastSlop}: it is further than touch slop from where it came down. */
    @NonNull
    public static Hold holdMoved(@NonNull Hold hold, boolean pastSlop) {
        if (!pastSlop) return hold;
        if (hold == Hold.PRESSED) return Hold.SPENT;
        if (hold == Hold.HELD) return Hold.CARRYING;
        return hold;
    }

    /** Whether lifting in {@code hold} is a hold released with no movement: the item joins the selection. */
    public static boolean releaseAdds(@NonNull Hold hold) {
        return hold == Hold.HELD;
    }

    /** The cells an item covers after the corner handle is dragged: first cell, width, lines. */
    public static final class Size {
        public final int first;
        public final int width;
        public final int height;

        Size(int first, int width, int height) {
            this.first = first;
            this.width = width;
            this.height = height;
        }

        /** Whether this is the size {@code f} + {@code w} × {@code h}. */
        public boolean is(int f, int w, int h) {
            return first == f && width == w && height == h;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Size)) return false;
            Size o = (Size) other;
            return first == o.first && width == o.width && height == o.height;
        }

        @Override
        public int hashCode() {
            return (first * 31 + width) * 31 + height;
        }

        @NonNull
        @Override
        public String toString() {
            return "Size{" + first + "+" + width + "x" + height + "}";
        }
    }

    /**
     * What the corner handle gives {@code item} with the finger at ({@code x}, {@code y}): the width
     * by the cell boundary under the finger (the side edge the corner stands on moves, as that edge's
     * bar handle does), the height by the line under it, in whole lines, counting on through the rows
     * below. {@code tall} false (a kind one line tall) keeps the height. At least one cell and one
     * line; the model judges the answer.
     */
    @NonNull
    public static Size corner(@NonNull Geometry geometry, @NonNull Item item, boolean left, boolean tall,
                              float x, float y) {
        return new Size(spanFirst(geometry, item, left, x), spanWidth(geometry, item, left, x),
            cornerHeight(geometry, item, tall, y));
    }

    /** The height {@link #corner} gives, without allocating. */
    public static int cornerHeight(@NonNull Geometry geometry, @NonNull Item item, boolean tall, float y) {
        return tall ? heightAt(geometry, item, y) : item.height;
    }

    /**
     * The lift of a carried item, px: the part of it below the grab point plus {@code gapPx}, so its
     * bottom edge rides {@code gapPx} above the finger and never over the outline it reveals.
     */
    public static float carryLift(float itemHeightPx, float grabYPx, float gapPx) {
        return Math.max(0f, itemHeightPx - grabYPx) + gapPx;
    }

    /**
     * How many lines tall {@code item} is with its top edge pulled up by {@code upPx} (down when
     * negative): the Dock grows upwards, so the edge stays under the finger. At least one.
     */
    public static int pulledHeight(@NonNull Geometry geometry, @NonNull Item item, float upPx) {
        float line = linePx(geometry, item);
        return line <= 0f ? item.height : Math.max(1, item.height + Math.round(upPx / line));
    }

    /** One line of the row {@code item} stands in, px. */
    public static float linePx(@NonNull Geometry geometry, @NonNull Item item) {
        Row row = geometry.row(item.spot.row);
        return row == null ? 0f : (float) (row.bounds.bottom - row.bounds.top) / Math.max(1, row.lines);
    }

    /** How many lines tall {@code item} is when its bottom reaches the line under {@code y}; at least one. */
    public static int heightAt(@NonNull Geometry geometry, @NonNull Item item, float y) {
        Row first = geometry.row(item.spot.row);
        if (first == null) return item.height;
        if (y < first.bounds.bottom) return Math.max(1, first.lineAt(y) - item.spot.line + 1);
        int height = first.lines - item.spot.line;
        for (int i = geometry.rows.indexOf(first) + 1; i < geometry.rows.size(); i++) {
            Row row = geometry.rows.get(i);
            if (y < row.bounds.bottom) {
                if (y >= row.bounds.top) height += row.lineAt(y) + 1;
                return Math.max(1, height);
            }
            height += row.lines;
        }
        return Math.max(1, height);
    }

    /** The screen y where {@code item}, {@code height} lines tall, ends: through the rows below when it passes its own. */
    public static float bottomOf(@NonNull Geometry geometry, @NonNull Item item, int height) {
        Row row = geometry.row(item.spot.row);
        if (row == null) return item.bounds.bottom;
        int remaining = item.spot.line + Math.max(1, height);
        int index = geometry.rows.indexOf(row);
        while (true) {
            if (remaining <= row.lines || index + 1 >= geometry.rows.size()) {
                int lines = Math.min(row.lines, remaining);
                return row.bounds.top + (float) row.bounds.height() * lines / row.lines;
            }
            remaining -= row.lines;
            row = geometry.rows.get(++index);
        }
    }

    /**
     * Where the bin stands while something is carried: centred over the Dock's card, {@code gapPx}
     * above it, kept inside a view that starts at y = 0 (below the card when there is no room above),
     * and inside the view's width.
     */
    @NonNull
    public static Box binBox(@NonNull Geometry geometry, int widthPx, int heightPx, int gapPx, int viewWidthPx) {
        Box card = geometry.card;
        int left = Math.round(card.centerX() - widthPx / 2f);
        left = Math.max(0, Math.min(Math.max(0, viewWidthPx - widthPx), left));
        int top = card.top - gapPx - heightPx;
        if (top < 0) top = card.bottom + gapPx;
        return new Box(left, top, left + widthPx, top + heightPx);
    }

    /** Whether a carried item let go at ({@code x}, {@code y}) is dropped on {@code bin}. */
    public static boolean overBin(@Nullable Box bin, float x, float y) {
        return bin != null && bin.contains(x, y);
    }

    /** The place for a new row whose outline ({@code x}, {@code y}) is on, or null. */
    @Nullable
    public static NewRow newRowAt(@NonNull Geometry geometry, float x, float y) {
        for (NewRow place : geometry.newRows) if (place.bounds.contains(x, y)) return place;
        return null;
    }

    /** How far past its outline a place for a new row takes a carry, over and under it, in its own heights. */
    private static final float NEW_ROW_REACH = 0.4f;

    /**
     * Where something {@code width} units wide, held {@code offset} units in, lands in a row of its own;
     * null when the finger is over no place for one. A carry has more to aim at than what is drawn: a little
     * of the rows beside it, and for the first place the room up to the top bar.
     */
    @Nullable
    public static Drop newRowDrop(@NonNull Geometry geometry, int page, int width, int offset, float x, float y) {
        for (int i = 0; i < geometry.newRows.size(); i++) {
            NewRow place = geometry.newRows.get(i);
            float reach = place.bounds.height() * NEW_ROW_REACH;
            float top = place.bounds.top - reach;
            // The Dock's own first place; the one under the top bar, asked before it, keeps its own reach.
            if (place.before != DockEdit.UNDER_TOP && (i == 0 || geometry.newRows.get(i - 1).before == DockEdit.UNDER_TOP)) {
                for (Row row : geometry.rows) if (row.bounds.bottom <= geometry.dock.top) top = row.bounds.bottom;
            }
            if (y < top || y >= place.bounds.bottom + reach || x < geometry.card.left || x >= geometry.card.right) continue;
            int most = Math.max(0, DockLayout.UNITS - width);
            int under = Math.round((x - place.bounds.left) * DockLayout.UNITS / Math.max(1, place.bounds.width()));
            return new Drop(Drop.NEW_ROW, page, cellAt(Math.max(0, Math.min(most, under - offset)), most), place.before);
        }
        return null;
    }

    /**
     * Where a carried item let go at ({@code x}, {@code y}) lands: as {@link #drop} while the finger is
     * on the Dock's card, null off it (a refused drop: the item goes back, nothing is removed).
     */
    @Nullable
    public static Drop carryDrop(@NonNull Geometry geometry, @NonNull Item item, int grabCell, int grabLine,
                                 float x, float y) {
        if (geometry.isEmpty() || !geometry.card.contains(x, y)) return null;
        return drop(geometry, item, grabCell, grabLine, x, y);
    }

    /**
     * Where {@code item}, grabbed at cell {@code grabCell} and now under ({@code x}, {@code y}),
     * would land: the row nearest the finger, the cell under it less the grab's offset into the
     * item, kept inside the grid. Null when the geometry has no rows.
     */
    @Nullable
    public static Drop drop(@NonNull Geometry geometry, @NonNull Item item, int grabCell, float x, float y) {
        return drop(geometry, item, grabCell, item.spot.line, x, y);
    }

    /**
     * As above, held by line {@code grabLine} of its row: the line it was grabbed on lands on the
     * line under the finger, so a tall item keeps its height and its top follows (never above the
     * row's first line). Across, its edges click flush to a neighbour's or the line's end within
     * {@link #SNAP_UNITS}, else to the cells ({@link #settle}). What the others there do, and
     * whether its lines fit, is the model's answer.
     */
    @Nullable
    public static Drop drop(@NonNull Geometry geometry, @NonNull Item item, int grabCell, int grabLine,
                            float x, float y) {
        Row row = nearestRow(geometry, y);
        if (row == null) return null;
        int offset = Math.max(0, Math.min(item.width - 1, grabCell - item.spot.first));
        int lineOffset = Math.max(0, Math.min(item.height - 1, grabLine - item.spot.line));
        int line = Math.max(0, row.lineAt(y) - lineOffset);
        int first = settle(geometry, row, line, item.height, row.unitAt(x) - offset, item.width, item);
        return new Drop(row.index, row.page, first, line);
    }

    /**
     * Where a new button or block {@code width} units wide, held over ({@code x}, {@code y}), would
     * be set down: the row nearest the finger, the line under it, centred on the finger and settled
     * as a carried item is ({@link #settle}). Null when the finger is outside the Dock's card (lifting
     * there cancels) or the geometry has no rows. Whether the model accepts the place is its own answer.
     */
    @Nullable
    public static Drop place(@NonNull Geometry geometry, int width, float x, float y) {
        if (geometry.isEmpty() || !geometry.card.contains(x, y)) return null;
        Row row = nearestRow(geometry, y);
        if (row == null) return null;
        int line = row.lineAt(y);
        int first = settle(geometry, row, line, 1, row.unitAt(x) - width / 2, width, null);
        return new Drop(row.index, row.page, first, line);
    }

    /**
     * How near an edge comes before it clicks to another, in units: about 8 dp on a phone's line, so
     * two items sit flush without precise dragging.
     */
    public static final int SNAP_UNITS = DockLayout.UNITS / 48;

    /** The cells a line shows while something is held over the Dock, and one's units. */
    public static final int CELLS = 12;
    public static final int CELL_UNITS = DockLayout.UNITS / CELLS;

    /** The cell nearest {@code first}, no further than {@code most}. */
    private static int cellAt(int first, int most) {
        return Math.min(most, Math.round(first / (float) CELL_UNITS) * CELL_UNITS);
    }

    /**
     * Where an item {@code width} units wide and {@code height} lines tall lands across line
     * {@code line} of {@code row} when the finger puts its first unit at {@code first}: held inside
     * the line; an edge within {@link #SNAP_UNITS} of a neighbour's edge, the line's ends or an
     * edge in another row clicks to it, as does {@code self}'s own place (the item carried, or null)
     * so it can be put back; anywhere else it takes the nearest of the cells shown. Over others the
     * model parts them.
     */
    static int settle(@NonNull Geometry geometry, @NonNull Row row, int line, int height, int first, int width,
                      @Nullable Item self) {
        int most = Math.max(0, DockLayout.UNITS - width);
        first = Math.max(0, Math.min(most, first));
        // The edges the item's two ends click to.
        int best = first;
        int nearest = SNAP_UNITS + 1;
        for (int edge : edges(geometry, row, line, height, self)) {
            int left = Math.abs(edge - first);
            if (left < nearest && edge <= most) {
                nearest = left;
                best = edge;
            }
            int right = Math.abs(edge - (first + width));
            if (right < nearest && edge - width >= 0) {
                nearest = right;
                best = edge - width;
            }
        }
        if (self != null && row.items.contains(self) && self.width == width
            && Math.abs(self.spot.first - first) < nearest) return self.spot.first;
        return nearest > SNAP_UNITS ? cellAt(first, most) : best;
    }

    /** The items of {@code row} standing on any of lines {@code line} to {@code line + height - 1}, but {@code self}. */
    @NonNull
    private static List<Item> othersOn(@NonNull Row row, int line, int height, @Nullable Item self) {
        List<Item> others = new java.util.ArrayList<>();
        for (Item other : row.items) {
            if (self != null && other.spot.equals(self.spot)) continue;
            if (other.spot.line < line + height && line < other.spot.line + other.height) others.add(other);
        }
        return others;
    }

    /**
     * The edges an item's ends click to on line {@code line} of {@code row}: the line's ends, the
     * edges of its neighbours there and every item's edges in the other rows, so items line up
     * down the Dock. {@code self} lends none.
     */
    @NonNull
    private static int[] edges(@NonNull Geometry geometry, @NonNull Row row, int line, int height,
                               @Nullable Item self) {
        List<Integer> out = new java.util.ArrayList<>();
        out.add(0);
        out.add(DockLayout.UNITS);
        for (Item other : othersOn(row, line, height, self)) {
            out.add(other.spot.first);
            out.add(other.end());
        }
        for (Row each : geometry.rows) {
            if (each == row) continue;
            for (Item other : each.items) {
                out.add(other.spot.first);
                out.add(other.end());
            }
        }
        int[] edges = new int[out.size()];
        for (int i = 0; i < edges.length; i++) edges[i] = out.get(i);
        return edges;
    }

    /**
     * The units {@code item} covers while a bar handle is dragged to {@code x}: the left handle
     * moves the first unit (the last stays), the right one the end (the first stays). The edge
     * follows the finger, clicks flush to an edge or a cell within {@link #SNAP_UNITS} and stops at the
     * neighbour beside it, the line's end and the item's least width.
     */
    @NonNull
    public static Span resize(@NonNull Geometry geometry, @NonNull Item item, boolean left, float x) {
        return new Span(spanFirst(geometry, item, left, x), spanWidth(geometry, item, left, x));
    }

    /** The first unit {@link #resize} gives, without allocating a span. */
    public static int spanFirst(@NonNull Geometry geometry, @NonNull Item item, boolean left, float x) {
        Row row = geometry.row(item.spot.row);
        if (row == null || !left) return item.spot.first;
        return movedEdge(geometry, row, item, true, row.unitAt(x));
    }

    /** The width {@link #resize} gives, without allocating a span. */
    public static int spanWidth(@NonNull Geometry geometry, @NonNull Item item, boolean left, float x) {
        Row row = geometry.row(item.spot.row);
        if (row == null) return item.width;
        int end = item.end();
        if (left) return end - movedEdge(geometry, row, item, true, row.unitAt(x));
        return movedEdge(geometry, row, item, false, row.unitAt(x)) - item.spot.first;
    }

    /** Where {@code item}'s left (or right) edge lands when dragged to unit {@code to}: snapped, then held. */
    private static int movedEdge(@NonNull Geometry geometry, @NonNull Row row, @NonNull Item item, boolean left, int to) {
        // How far the edge may go: the neighbour beside it on its lines, else the line's end; never past its least.
        int stop = left ? 0 : DockLayout.UNITS;
        for (Item other : othersOn(row, item.spot.line, item.height, item)) {
            if (left && other.end() <= item.spot.first) stop = Math.max(stop, other.end());
            if (!left && other.spot.first >= item.end()) stop = Math.min(stop, other.spot.first);
        }
        int nearest = SNAP_UNITS + 1;
        int snapped = to;
        for (int edge : edges(geometry, row, item.spot.line, item.height, item)) {
            int d = Math.abs(edge - to);
            if (d < nearest) {
                nearest = d;
                snapped = edge;
            }
        }
        int cell = cellAt(to, DockLayout.UNITS);
        if (Math.abs(cell - to) < nearest) snapped = cell;
        if (left) return Math.max(stop, Math.min(item.end() - item.least, snapped));
        return Math.min(stop, Math.max(item.spot.first + item.least, snapped));
    }

    /** The model index of the shown row a dragged row handle is over: the nearest row. */
    public static int rowAt(@NonNull Geometry geometry, int from, float y) {
        Row row = nearestRow(geometry, y);
        return row == null ? from : row.index;
    }

    /**
     * The right edge of a row's handle zone: the card's room left of the row, and at least the
     * handle's width from the card's left edge (a row flush with the card gives its first sliver).
     * The overlay draws the handle centred between the card's left edge and this.
     */
    public float rowHandleRight(@NonNull Geometry geometry, @NonNull Row row) {
        return Math.max(row.bounds.left, geometry.card.left + mRowHandlePx);
    }

    /** The unit under {@code x}, or -1 outside the row. */
    public static int cellAt(@NonNull Row row, float x) {
        if (x < row.bounds.left || x >= row.bounds.right) return -1;
        return Math.min(DockLayout.UNITS - 1, (int) ((x - row.bounds.left) / Math.max(1e-6f, row.unitPx())));
    }

    @Nullable
    private static Row nearestRow(@NonNull Geometry geometry, float y) {
        Row best = null;
        float bestDistance = Float.MAX_VALUE;
        for (Row row : geometry.rows) {
            if (y >= row.bounds.top && y < row.bounds.bottom) return row;
            float d = Math.abs(row.bounds.centerY() - y);
            if (d < bestDistance) {
                bestDistance = d;
                best = row;
            }
        }
        return best;
    }

    /**
     * The place of line {@code line} of row {@code row} (a model index) among the lines of the rows
     * shown, counted from the top, or -1 when that row is not shown.
     */
    public static int lineIndex(@NonNull Geometry geometry, int row, int line) {
        int index = 0;
        for (Row shown : geometry.rows) {
            if (shown.index == row) return line >= 0 && line < shown.lines ? index + line : -1;
            index += shown.lines;
        }
        return -1;
    }

    /** The shown row holding the line {@code index} lines from the top; {@code outLine[0]} its line there. Null past the rows. */
    @Nullable
    public static Row rowOfLine(@NonNull Geometry geometry, int index, @NonNull int[] outLine) {
        if (index < 0) return null;
        for (Row shown : geometry.rows) {
            if (index < shown.lines) {
                outLine[0] = index;
                return shown;
            }
            index -= shown.lines;
        }
        return null;
    }

    /**
     * The rectangle on screen of {@code lines} lines by {@code width} units whose first unit is
     * {@code first} on line {@code line} of row {@code row}: a group's plate, through the rows
     * under its own when it is taller than what is left of it. Null when a part is not shown.
     */
    @Nullable
    public static Box cellsBox(@NonNull Geometry geometry, int row, int line, int first, int lines, int width) {
        int from = lineIndex(geometry, row, line);
        if (from < 0 || lines < 1 || width < 1 || first < 0) return null;
        int[] at = new int[1];
        Row top = rowOfLine(geometry, from, at);
        int topLine = at[0];
        Row bottom = rowOfLine(geometry, from + lines - 1, at);
        if (top == null || bottom == null || first + width > DockLayout.UNITS) return null;
        return new Box(Math.round(top.xOf(first)), lineTop(top, topLine), Math.round(top.xOf(first + width)),
            lineTop(bottom, at[0] + 1));
    }

    /** Where line {@code line} of {@code row} starts: the row's height shared evenly, as {@link Row#lineAt} reads it. */
    private static int lineTop(@NonNull Row row, int line) {
        return row.bounds.top + Math.round(line * (row.bounds.bottom - row.bounds.top) / (float) row.lines);
    }

    /** The unit, item or not, as a target on the row nearest the finger, wherever on the Dock's card it is; null off the card. */
    @Nullable
    public static Target nearestCell(@NonNull Geometry geometry, float x, float y) {
        Row row = geometry.isEmpty() || !geometry.card.contains(x, y) ? null : nearestRow(geometry, y);
        if (row == null) return null;
        int unit = Math.max(0, Math.min(DockLayout.UNITS - 1, row.unitAt(x)));
        int line = row.lineAt(y);
        return new Target(Kind.EMPTY_CELL, row.index, unit, row.itemAt(line, unit), line);
    }

}
