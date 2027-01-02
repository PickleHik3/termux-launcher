package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.edit.DockEdit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The live Dock as the Dock editor uses it (ADR 0051): the editor never draws a Dock of its own, it
 * asks the real one to stand in the layout and keyboard state being arranged and reads back where
 * everything stands, then draws its outlines, rings and handles over that from its own overlay.
 *
 * <p>The control bar implements it. Every call comes on the main thread. Between {@link #show} and
 * {@link #clear} the Dock:
 * <ul>
 *   <li>places the asked kind's layout from the Dock layout store (not the layout of the pane in
 *   front), in the asked keyboard state, on the asked page, and keeps doing so when the store
 *   changes under it (each editor step saves through the store);</li>
 *   <li>lays every shown row on its grid, so every cell has a rectangle even where nothing sits;
 *   a layout with no rows still shows its card, empty;</li>
 *   <li>takes no ordinary touch: no key is sent, no app opens, no tool runs, no page turns. The
 *   editor's overlay stands over the card and takes the touches itself.</li>
 * </ul>
 * {@link #clear} puts back the layout of the pane in front and its ordinary touch. Calling it
 * when nothing is shown does nothing. The editor always calls it when it closes, including when
 * the activity stops while it is open.
 */
public interface DockEditorStage {

    /** Told when {@link #geometry()} would answer differently. */
    interface Listener {
        /**
         * The geometry changed: a saved step laid the rows out again, the screen rotated, the room
         * above the keyboard settled, the page turned. Called after the Dock's layout pass, on the
         * main thread; the editor reads {@link #geometry()} again and redraws.
         */
        void onGeometryChanged();

        /**
         * {@link #picture} would answer differently: a first value or an icon arrived. Not told of
         * each new value, so nothing is drawn again and again while the editor stands.
         */
        default void onPicturesChanged() {
        }
    }

    /**
     * Places {@code kind}'s layout in the keyboard state {@code typing} (true: the rows marked
     * typing or always; false: keyboard down or always) with {@code page} in front (0-based,
     * clamped to the layout's pages; a row marked every page shows its only page). Takes the Dock's
     * touch away until {@link #clear}. Calling it again while shown changes what is placed.
     *
     * <p>While shown with pages to turn, the card keeps an empty line under the last row, 28 dp tall
     * ({@code DockEditorOverlay.PAGE_LINE_DP}), where the editor draws "Page 1 of 2" and the page
     * dots; {@link Geometry#card} includes it, and the places for a new row round the Dock's own rows.
     */
    void show(@NonNull DockLayoutKind kind, boolean typing, int page);

    /** Back to the layout of the pane in front and its ordinary touch; the next {@link #show} is a board again. */
    void clear();

    /**
     * Whether the shown Dock stands as the editor's board (the default): every shown row with its
     * cells and the page line under them. Off, it stands as the Dock does outside the editor, only
     * the rows that hold something and no line: edit mode's miniature, where nothing is dropped.
     * Kept from before {@link #show} until {@link #clear}.
     */
    default void setBoard(boolean board) {
    }

    /**
     * Where everything stands now, or {@link Geometry#EMPTY} while nothing is shown or the Dock
     * is not laid out yet. A new immutable snapshot each time it changes; cheap to call again.
     */
    @NonNull
    Geometry geometry();

    /**
     * Draws the part of the Dock inside {@code box} (the geometry's coordinates) into {@code canvas},
     * the box's corner at the canvas's origin, as the Dock draws it now: an item's own picture for the
     * carried ghost. False where the Dock cannot.
     */
    default boolean drawPart(@NonNull Box box, @NonNull android.graphics.Canvas canvas) {
        return false;
    }

    /**
     * {@code block} as the Dock would draw it {@code width} units wide on a line of its own, whether
     * or not it stands on the Dock: how the editor's sheet offers it. Null where the Dock cannot.
     */
    @Nullable
    default android.graphics.Picture picture(@NonNull com.termux.app.controlbar.dock.DockBlock block, int width) {
        return null;
    }

    /** {@link #picture} {@code widthPx} px wide, or as near as {@code block}'s least and the whole line allow. */
    @Nullable
    default android.graphics.Picture pictureWide(@NonNull com.termux.app.controlbar.dock.DockBlock block, int widthPx) {
        return null;
    }

    /**
     * Shows {@code layout} in place of the stored one while something is carried over it, the items
     * sliding to their places; null shows the stored one again. {@link #geometry()} stays as it was
     * until then: a drop is read against the Dock as it stood when the carry began.
     */
    default void preview(@Nullable com.termux.app.controlbar.dock.DockLayout layout) {
    }

    /**
     * {@code item} was let go over the Dock, drawn from ({@code left}, {@code top}) to ({@code right},
     * {@code bottom}) of the geometry's coordinates: when the preview ends it slides in from there.
     */
    default void landFrom(@NonNull com.termux.app.controlbar.dock.DockItem item, float left, float top,
                          float right, float bottom) {
    }

    /** The one listener, or null to stop listening. */
    void setListener(@Nullable Listener listener);

    /**
     * Told when the layout of the pane in front changes (Home, Terminal, Linux apps) while
     * staged: edit mode edits the Dock of the page in front. Null stops.
     */
    default void setFrontListener(@Nullable Runnable listener) {
    }

    /**
     * A rectangle in pixels, in the coordinates of the window layers' host (the frame every layer
     * is measured in, {@code WindowLayers.windowRoot}): left and top inside, right and bottom
     * outside, as {@code android.graphics.Rect}. Plain so the editor's policy runs without Android.
     */
    final class Box {
        public static final Box NONE = new Box(0, 0, 0, 0);

        public final int left;
        public final int top;
        public final int right;
        public final int bottom;

        public Box(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public boolean isEmpty() {
            return right <= left || bottom <= top;
        }

        public int width() {
            return right - left;
        }

        public int height() {
            return bottom - top;
        }

        public float centerX() {
            return (left + right) / 2f;
        }

        public float centerY() {
            return (top + bottom) / 2f;
        }

        public boolean contains(float x, float y) {
            return x >= left && x < right && y >= top && y < bottom;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Box)) return false;
            Box o = (Box) other;
            return left == o.left && top == o.top && right == o.right && bottom == o.bottom;
        }

        @Override
        public int hashCode() {
            return ((left * 31 + top) * 31 + right) * 31 + bottom;
        }

        @NonNull
        @Override
        public String toString() {
            return "Box[" + left + "," + top + "," + right + "," + bottom + "]";
        }
    }

    /** A placed button or block: where it is in the layout, where it is on screen, its units. */
    final class Item {
        /** Its address in the layout: model row index, page, first unit. */
        @NonNull public final DockEdit.Spot spot;
        /** The room it is given: from the left edge of its first unit to the right edge of its last. */
        @NonNull public final Box bounds;
        /** How many units it covers ({@link com.termux.app.controlbar.dock.DockLayout#UNITS} a line). */
        public final int width;
        /** How many lines of its row it covers, down from {@code spot.line}. */
        public final int height;

        public Item(@NonNull DockEdit.Spot spot, @NonNull Box bounds, int width) {
            this(spot, bounds, width, 1);
        }

        /**
         * The shape the Dock draws for it at rest (its cap, or its pill's part), the rect the selection
         * ring takes; its room's rect where the Dock names none.
         */
        @NonNull public final Box drawn;
        /** That shape's corner radius, px; -1 where the Dock names none. */
        public final float drawnRadius;
        /** The least width it may be resized to, in units ({@code DockEdit.leastWidth}). */
        public final int least;

        public Item(@NonNull DockEdit.Spot spot, @NonNull Box bounds, int width, int height) {
            this(spot, bounds, width, height, bounds, -1f);
        }

        public Item(@NonNull DockEdit.Spot spot, @NonNull Box bounds, int width, int height, @NonNull Box drawn,
                    float drawnRadius) {
            this(spot, bounds, width, height, drawn, drawnRadius, com.termux.app.controlbar.dock.DockLayout.LEAST_WIDTH);
        }

        /** The Dock draws its kind once, and in another row: nothing of this one shows. */
        public final boolean elsewhere;

        public Item(@NonNull DockEdit.Spot spot, @NonNull Box bounds, int width, int height, @NonNull Box drawn,
                    float drawnRadius, int least) {
            this(spot, bounds, width, height, drawn, drawnRadius, least, false);
        }

        public Item(@NonNull DockEdit.Spot spot, @NonNull Box bounds, int width, int height, @NonNull Box drawn,
                    float drawnRadius, int least, boolean elsewhere) {
            this.elsewhere = elsewhere;
            this.least = Math.max(1, least);
            this.spot = spot;
            this.bounds = bounds;
            this.width = width;
            this.height = height;
            this.drawn = drawn;
            this.drawnRadius = drawnRadius;
        }

        /** Whether it covers unit {@code unit} on line {@code line}. */
        public boolean covers(int line, int unit) {
            return unit >= spot.first && unit < spot.first + width && line >= spot.line && line < spot.line + height;
        }

        /** The unit just past its last. */
        public int end() {
            return spot.first + width;
        }
    }

    /** One shown row of the layout, top to bottom. */
    final class Row {
        /** The row's index in {@code DockLayout.rows()} (not its place among the shown rows). */
        public final int index;
        /** The whole row, from the left edge of its line to the right edge. */
        @NonNull public final Box bounds;
        /** The page in front for this row (0 for a row marked every page). */
        public final int page;
        /** How many pages the row has. */
        public final int pageCount;
        /** The items on the page in front, in line, then unit order. */
        @NonNull public final List<Item> items;
        /** How many lines the row is: each a row of the grid the user sees, sharing the row's height. */
        public final int lines;

        public Row(int index, @NonNull Box bounds, int page, int pageCount, @NonNull List<Item> items) {
            this(index, bounds, page, pageCount, items, 1);
        }

        public Row(int index, @NonNull Box bounds, int page, int pageCount, @NonNull List<Item> items, int lines) {
            this.lines = Math.max(1, lines);
            this.index = index;
            this.bounds = bounds;
            this.page = page;
            this.pageCount = pageCount;
            this.items = Collections.unmodifiableList(new ArrayList<>(items));
        }

        /**
         * The item covering {@code unit} on {@code line}, or null for empty room: a tall item covers
         * the room under it and a one-line item none of the line above or below it.
         */
        @Nullable
        public Item itemAt(int line, int unit) {
            for (Item item : items) if (item.covers(line, unit)) return item;
            return null;
        }

        /** Where unit edge {@code unit} stands across the row, px. */
        public float xOf(int unit) {
            return bounds.left + (float) unit * (bounds.right - bounds.left) / com.termux.app.controlbar.dock.DockLayout.UNITS;
        }

        /** The unit edge nearest {@code x}, held inside the line. */
        public int unitAt(float x) {
            int width = bounds.right - bounds.left;
            if (width <= 0) return 0;
            int unit = Math.round((x - bounds.left) * com.termux.app.controlbar.dock.DockLayout.UNITS / width);
            return Math.max(0, Math.min(com.termux.app.controlbar.dock.DockLayout.UNITS, unit));
        }

        /** One unit's length, px. */
        public float unitPx() {
            return (float) (bounds.right - bounds.left) / com.termux.app.controlbar.dock.DockLayout.UNITS;
        }

        /** The middle of {@code line}: the row's height shared evenly among its lines, as {@link #lineAt} reads them. */
        public float lineCenterY(int line) {
            return bounds.top + (line + 0.5f) * (bounds.bottom - bounds.top) / lines;
        }

        /** The line under {@code y}: the row's height shared evenly among its lines, held inside it. */
        public int lineAt(float y) {
            int height = bounds.bottom - bounds.top;
            if (lines <= 1 || height <= 0) return 0;
            int line = (int) Math.floor((y - bounds.top) * lines / height);
            return Math.max(0, Math.min(lines - 1, line));
        }
    }

    /** A place for a new row: over, between or under the Dock's own rows. */
    final class NewRow {
        /** The index in {@code DockLayout.rows()} the row made here gets. */
        public final int before;
        /** Its outline. */
        @NonNull public final Box bounds;

        public NewRow(int before, @NonNull Box bounds) {
            this.before = before;
            this.bounds = bounds;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof NewRow && ((NewRow) other).before == before && ((NewRow) other).bounds.equals(bounds);
        }

        @Override
        public int hashCode() {
            return before * 31 + bounds.hashCode();
        }
    }

    /** Where the Dock stands while the editor is open. */
    final class Geometry {
        /** Nothing shown, or not laid out yet: the editor draws nothing on the Dock. */
        public static final Geometry EMPTY = new Geometry(Box.NONE, Collections.<Row>emptyList());

        /** The Dock's card, the rows and whatever the card holds below them, a top row standing apart included. */
        @NonNull public final Box card;
        /**
         * The Dock's own card: {@link #card} but for a top row standing apart above it on the board,
         * whose grip and edges are the Dock's.
         */
        @NonNull public final Box dock;
        /** The shown rows, top to bottom. */
        @NonNull public final List<Row> rows;
        /** The places for a new row, top to bottom; none on a Dock with no room for one. */
        @NonNull public final List<NewRow> newRows;

        public Geometry(@NonNull Box card, @NonNull List<Row> rows) {
            this(card, card, rows);
        }

        public Geometry(@NonNull Box card, @NonNull Box dock, @NonNull List<Row> rows) {
            this(card, dock, rows, Collections.<NewRow>emptyList());
        }

        public Geometry(@NonNull Box card, @NonNull Box dock, @NonNull List<Row> rows, @NonNull List<NewRow> newRows) {
            this.newRows = Collections.unmodifiableList(new ArrayList<>(newRows));
            this.card = card;
            this.dock = dock;
            this.rows = Collections.unmodifiableList(new ArrayList<>(rows));
        }

        public boolean isEmpty() {
            return card.isEmpty();
        }

        /** The shown row with model index {@code index}, or null. */
        @Nullable
        public Row row(int index) {
            for (Row row : rows) if (row.index == index) return row;
            return null;
        }

        /** The placed item at {@code spot} (covering its cell on its row and page), or null. */
        @Nullable
        public Item item(@Nullable DockEdit.Spot spot) {
            if (spot == null) return null;
            Row row = row(spot.row);
            if (row == null || row.page != spot.page) return null;
            return row.itemAt(spot.line, spot.first);
        }
    }
}
