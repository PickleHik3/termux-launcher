package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Box;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Item;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Row;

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

    /** What is selected: some items, or one row, or nothing. Immutable. */
    public static final class Selection {
        public static final Selection NONE = new Selection(Collections.<DockEdit.Spot>emptyList(), -1);

        /** The selected items, in the order they were picked. */
        @NonNull public final List<DockEdit.Spot> items;
        /** The selected row's model index, or -1. Never set together with {@link #items}. */
        public final int row;

        private Selection(@NonNull List<DockEdit.Spot> items, int row) {
            this.items = Collections.unmodifiableList(new ArrayList<>(items));
            this.row = row;
        }

        @NonNull
        public static Selection item(@NonNull DockEdit.Spot spot) {
            return new Selection(Collections.singletonList(spot), -1);
        }

        @NonNull
        public static Selection items(@NonNull List<DockEdit.Spot> spots) {
            return spots.isEmpty() ? NONE : new Selection(spots, -1);
        }

        @NonNull
        public static Selection row(int row) {
            return row < 0 ? NONE : new Selection(Collections.<DockEdit.Spot>emptyList(), row);
        }

        public boolean isEmpty() {
            return items.isEmpty() && row < 0;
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
            return row == o.row && items.equals(o.items);
        }

        @Override
        public int hashCode() {
            return items.hashCode() * 31 + row;
        }

        @NonNull
        @Override
        public String toString() {
            return row >= 0 ? "Selection{row " + row + "}" : "Selection" + items;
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
        public final int row;
        public final int page;
        public final int first;
        public final int line;

        Drop(int row, int page, int first) {
            this(row, page, first, DockEdit.KEEP_LINE);
        }

        Drop(int row, int page, int first, int line) {
            this.row = row;
            this.page = page;
            this.first = first;
            this.line = line;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Drop)) return false;
            Drop o = (Drop) other;
            return row == o.row && page == o.page && first == o.first && line == o.line;
        }

        @Override
        public int hashCode() {
            return ((row * 31 + page) * 31 + first) * 31 + line;
        }

        @NonNull
        @Override
        public String toString() {
            return "Drop{" + row + "/" + page + "/" + first + (line > 0 ? " line " + line : "") + "}";
        }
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

    /**
     * @param handleHitPx how wide a bar handle's touch target is (centred on the item's edge)
     * @param rowHandlePx how far into a row from its left edge its handle takes the touch
     */
    public DockEditorGestures(float handleHitPx, float rowHandlePx) {
        mHandleHitPx = handleHitPx;
        mRowHandlePx = rowHandlePx;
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
            if (y >= b.top && y < b.bottom) {
                if (Math.abs(x - b.left) <= half) return new Target(Kind.HANDLE_LEFT, single.row, single.first, selected);
                if (Math.abs(x - b.right) <= half) return new Target(Kind.HANDLE_RIGHT, single.row, single.first, selected);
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
            case HANDLE_RIGHT: {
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
        if (target.kind != Kind.ITEM && target.kind != Kind.HANDLE_LEFT && target.kind != Kind.HANDLE_RIGHT) {
            return selection;
        }
        DockEdit.Spot spot = target.item.spot;
        if (selection.contains(spot)) return selection;
        List<DockEdit.Spot> next = new ArrayList<>(selection.items);
        next.add(spot);
        return Selection.items(next);
    }

    /** What a drag that starts on {@code target} does. */
    public enum Drag { NONE, MOVE, RESIZE_LEFT, RESIZE_RIGHT, MOVE_ROW }

    /** A drag moves a selected item, stretches the one selected item, or moves a row by its handle. */
    @NonNull
    public static Drag dragOf(@NonNull Selection selection, @NonNull Target target) {
        switch (target.kind) {
            case HANDLE_LEFT: return Drag.RESIZE_LEFT;
            case HANDLE_RIGHT: return Drag.RESIZE_RIGHT;
            case ROW_HANDLE: return Drag.MOVE_ROW;
            case ITEM:
                return target.item != null && selection.contains(target.item.spot) ? Drag.MOVE : Drag.NONE;
            default:
                return Drag.NONE;
        }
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
     * row's first line). Whether its lines fit there is the model's answer.
     */
    @Nullable
    public static Drop drop(@NonNull Geometry geometry, @NonNull Item item, int grabCell, int grabLine,
                            float x, float y) {
        Row row = nearestRow(geometry, y);
        if (row == null || row.cells.isEmpty()) return null;
        int cells = row.cells.size();
        int offset = Math.max(0, Math.min(item.width - 1, grabCell - item.spot.first));
        int first = nearestCell(row, x) - offset;
        first = Math.max(0, Math.min(cells - item.width, first));
        int lineOffset = Math.max(0, Math.min(item.height - 1, grabLine - item.spot.line));
        int line = Math.max(0, row.lineAt(y) - lineOffset);
        return new Drop(row.index, row.page, Math.max(0, first), line);
    }

    /**
     * Where a new button or block {@code width} cells wide, held over ({@code x}, {@code y}), would
     * be set down: the row nearest the finger, the line and the cell under it, kept inside the grid. Null
     * when the finger is outside the Dock's card (lifting there cancels) or the geometry has no
     * rows. Whether the model accepts the place is its own answer.
     */
    @Nullable
    public static Drop place(@NonNull Geometry geometry, int width, float x, float y) {
        if (geometry.isEmpty() || !geometry.card.contains(x, y)) return null;
        Row row = nearestRow(geometry, y);
        if (row == null || row.cells.isEmpty()) return null;
        int first = nearestCell(row, x);
        first = Math.max(0, Math.min(row.cells.size() - Math.max(1, width), first));
        return new Drop(row.index, row.page, first, row.lineAt(y));
    }

    /**
     * The cells {@code item} covers while a bar handle is dragged to {@code x}: the left handle
     * moves the first cell (the last stays), the right one the last (the first stays); at least
     * one cell either way. The model judges the answer (room, a block's least width).
     */
    @NonNull
    public static Span resize(@NonNull Geometry geometry, @NonNull Item item, boolean left, float x) {
        Row row = geometry.row(item.spot.row);
        int first = item.spot.first;
        int end = first + item.width;
        if (row == null || row.cells.isEmpty()) return new Span(first, item.width);
        if (left) {
            int to = Math.min(end - 1, boundaryAt(row, x));
            return new Span(Math.max(0, to), end - Math.max(0, to));
        }
        int to = Math.max(first + 1, boundaryAt(row, x));
        to = Math.min(row.cells.size(), to);
        return new Span(first, to - first);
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

    /** The cell whose rectangle holds {@code x}, or -1 between or outside the cells. */
    public static int cellAt(@NonNull Row row, float x) {
        for (int i = 0; i < row.cells.size(); i++) {
            Box cell = row.cells.get(i);
            if (x >= cell.left && x < cell.right) return i;
        }
        return -1;
    }

    /** The cell nearest {@code x}, by its centre. */
    static int nearestCell(@NonNull Row row, float x) {
        int best = 0;
        float bestDistance = Float.MAX_VALUE;
        for (int i = 0; i < row.cells.size(); i++) {
            float d = Math.abs(row.cells.get(i).centerX() - x);
            if (d < bestDistance) {
                bestDistance = d;
                best = i;
            }
        }
        return best;
    }

    /** The cell boundary nearest {@code x}: 0 before cell 0, n after cell n-1. */
    static int boundaryAt(@NonNull Row row, float x) {
        int cells = row.cells.size();
        int best = 0;
        float bestDistance = Float.MAX_VALUE;
        for (int i = 0; i <= cells; i++) {
            float edge = i < cells ? row.cells.get(i).left : row.cells.get(cells - 1).right;
            if (i > 0 && i < cells) edge = (row.cells.get(i - 1).right + row.cells.get(i).left) / 2f;
            float d = Math.abs(edge - x);
            if (d < bestDistance) {
                bestDistance = d;
                best = i;
            }
        }
        return best;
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
}
