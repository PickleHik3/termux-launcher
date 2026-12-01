package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Bays;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TileGroup;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingWindow;
import com.termux.app.tiling.TilingWorkspace;
import com.termux.app.tiling.WindowKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The window menu the window pill's chevron opens (spec "The tiling wall", The window menu), pure:
 * a short list of what dragging cannot do. A tile's is Window size (a third, half, two thirds,
 * full), Split side by side and stacked, Send to Workspace, Float above tiles and Rename; a
 * Float's Send, Tile, Pin and Rename; a Linux app keeps its Scale. Minimize, maximize and close are
 * the pill's own glyphs; moving and grouping are its drag.
 *
 * <p>A full-screen window's menu starts with Leave full screen; a minimised window's with Restore,
 * and nothing that lays it out until it is shown again.
 */
public final class WindowMenu {

    /** What a row does to the window the menu was opened for. */
    public enum Action {
        FLOAT, TILE, PIN, UNPIN,
        /** A tile floats and is pinned to every Workspace in one step. */
        FLOAT_AND_PIN,
        FULL_SCREEN, LEAVE_FULL_SCREEN, MINIMISE, RESTORE, MAXIMISE, UNMAXIMISE, SCALE,
        /** A new terminal splits the tile side by side. */
        SPLIT_BESIDE,
        /** A new terminal splits the tile top over bottom. */
        SPLIT_STACKED,
        /** Names the window: its tab, its pill's menu and its miniature say it. */
        RENAME,
        /** Opens the list of places to move to; its rows are {@link #MOVE}. */
        MOVE_LIST,
        /** Opens the list of tiles to join as a tab; its rows are {@link #TAB}. */
        TAB_LIST,
        /** Opens the list of columns to stack into; its rows are {@link #STACK}. */
        STACK_LIST,
        MOVE, TAB, STACK,
        /** Takes the window out of its tabs or its stack, as a tile of its own. */
        SEPARATE,
        /** A Scrolling tile's column width: a row of the orientation's presets ({@link #SET_WIDTH} each). */
        WIDTH,
        /** Sets the tile's column to {@link Row#width}. */
        SET_WIDTH,
        /** Opens edit mode (#442), on the Windows card once it exists (#451). */
        EDIT_LOOK,
        CLOSE;

        /** Whether the row opens a list of rows instead of acting. */
        public boolean opensList() {
            return this == MOVE_LIST || this == TAB_LIST || this == STACK_LIST;
        }
    }

    /** One row: what it does, and for a list's row where to (a place) or with whom (a window). */
    public static final class Row {
        @NonNull public final Action action;
        /** The window a Tab or Stack row joins; {@link TilingStack#NO_WINDOW} for the others. */
        public final long window;
        /** The window's kind, for its name when it has none; null for the others. */
        @Nullable public final WindowKind kind;
        /** The window's or the Workspace's own name; null for none. */
        @Nullable public final String name;
        /** The place a Move row goes to; null for the others. */
        @Nullable public final Place place;
        /** On a Move row: the waiting Workspace, a new one at the end. */
        public final boolean newWorkspace;
        /** Under Take out: the window shares a tile as a tab (else it is stacked). */
        public final boolean tabs;
        /** A Set width row's column width, a fraction of the viewport; 0 for the others. */
        public final float width;
        /** On a Tab or Stack row: the window's mark number in its Workspace, from 1; 0 for the others. */
        public final int mark;

        private Row(@NonNull Action action, long window, @Nullable WindowKind kind, @Nullable String name,
                    @Nullable Place place, boolean newWorkspace, boolean tabs, float width, int mark) {
            this.action = action;
            this.window = window;
            this.kind = kind;
            this.name = name;
            this.place = place;
            this.newWorkspace = newWorkspace;
            this.tabs = tabs;
            this.width = width;
            this.mark = mark;
        }

        @NonNull
        static Row of(@NonNull Action action) {
            return new Row(action, TilingStack.NO_WINDOW, null, null, null, false, false, 0f, 0);
        }

        @NonNull
        static Row separate(boolean tabs) {
            return new Row(Action.SEPARATE, TilingStack.NO_WINDOW, null, null, null, false, tabs, 0f, 0);
        }

        @NonNull
        static Row join(@NonNull Action action, @NonNull TilingWindow with, @Nullable String name, int mark) {
            return new Row(action, with.id(), with.kind(), name, null, false, false, 0f, mark);
        }

        @NonNull
        static Row move(@NonNull Place place, @Nullable String name, boolean newWorkspace) {
            return new Row(Action.MOVE, TilingStack.NO_WINDOW, null, name, place, newWorkspace, false, 0f, 0);
        }

        @NonNull
        static Row width(float fraction) {
            return new Row(Action.SET_WIDTH, TilingStack.NO_WINDOW, null, null, null, false, false, fraction, 0);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Row)) return false;
            Row that = (Row) other;
            return action == that.action && window == that.window && kind == that.kind
                && java.util.Objects.equals(name, that.name) && java.util.Objects.equals(place, that.place)
                && newWorkspace == that.newWorkspace && tabs == that.tabs && width == that.width && mark == that.mark;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(action, window, kind, name, place, newWorkspace, tabs, width, mark);
        }

        @Override
        public String toString() {
            return action + (place != null ? " " + place : "") + (window != TilingStack.NO_WINDOW ? " " + window : "");
        }
    }

    /** The window a menu is for, and every row it can hold, read once at the hold. */
    public static final class Subject {
        public final long window;
        @NonNull public final WindowKind kind;
        @NonNull public final List<Row> rows;
        @NonNull public final List<Row> moveRows;
        @NonNull public final List<Row> tabRows;
        @NonNull public final List<Row> stackRows;
        /** The Width row's choices, narrowest first; none without a Width row. */
        @NonNull public final List<Row> widthRows;
        /**
         * The Width preset the window stands at (one of {@link #WIDTHS}), or {@link #NO_SIZE} when
         * a pushed, free or shared size matches none. Not part of {@link #sameAs}: the card's rows
         * mean the same whatever the size.
         */
        public final float size;

        Subject(long window, @NonNull WindowKind kind, @NonNull List<Row> rows, @NonNull List<Row> moveRows,
                @NonNull List<Row> tabRows, @NonNull List<Row> stackRows, @NonNull List<Row> widthRows,
                float size) {
            this.size = size;
            this.window = window;
            this.kind = kind;
            this.rows = Collections.unmodifiableList(rows);
            this.moveRows = Collections.unmodifiableList(moveRows);
            this.tabRows = Collections.unmodifiableList(tabRows);
            this.stackRows = Collections.unmodifiableList(stackRows);
            this.widthRows = Collections.unmodifiableList(widthRows);
        }

        /** Whether {@code other} holds the same rows, so a row read from one means the same in the other. */
        public boolean sameAs(@Nullable Subject other) {
            return other != null && window == other.window && rows.equals(other.rows)
                && moveRows.equals(other.moveRows) && tabRows.equals(other.tabRows)
                && stackRows.equals(other.stackRows) && widthRows.equals(other.widthRows);
        }

        /** The rows {@code list} (a row that {@link Action#opensList}) opens. */
        @NonNull
        public List<Row> listOf(@NonNull Action list) {
            switch (list) {
                case MOVE_LIST: return moveRows;
                case TAB_LIST: return tabRows;
                case STACK_LIST: return stackRows;
                default: return Collections.emptyList();
            }
        }

        /** Every row that acts, the lists' rows in their list's place: what a screen reader offers. */
        @NonNull
        public List<Row> flat() {
            List<Row> flat = new ArrayList<>();
            for (Row row : rows) {
                if (row.action.opensList()) flat.addAll(listOf(row.action));
                else if (row.action == Action.WIDTH) flat.addAll(widthRows);
                else flat.add(row);
            }
            return flat;
        }
    }

    private WindowMenu() {}

    @Nullable
    private static String nameOf(@NonNull TilingWindow window,
                                 @Nullable java.util.function.Function<TilingWindow, String> namer) {
        return namer == null ? window.name() : namer.apply(window);
    }

    /** {@code window}'s mark number in {@code workspace}, from 1, counted in mark order; 0 when it is not there. */
    static int markOf(@NonNull TilingWorkspace workspace, @NonNull TilingWindow window) {
        return workspace.windows().indexOf(window) + 1;
    }

    /**
     * The Width row's column widths, narrowest first: the same in both orientations, as the
     * prototype has them (round 3; round 2 offered only a half and Full in portrait).
     */
    static final float[] WIDTHS = {1f / 3f, 0.5f, 2f / 3f, 1f};

    /** {@link Subject#size} of a window that stands at none of the {@link #WIDTHS}. */
    public static final float NO_SIZE = 0f;

    /**
     * How far a pane's share of its bay may sit from a preset and still be it: the gap between
     * panes takes a little of the share (a third is a little under a third).
     */
    static final float SIZE_TOLERANCE = 0.03f;

    /**
     * The preset window {@code id} stands at, read from its pane in the bays' miniatures (home
     * shapes, never pushes): its share of the bay across the one axis it is split on. A pane split
     * on both axes, or one whose share matches no preset, is {@link #NO_SIZE}.
     */
    static float sizeOf(@NonNull List<Bays.Shape> bays, long id) {
        for (Bays.Shape bay : bays) {
            for (int i = 0; i < bay.ids.length; i++) {
                if (bay.ids[i] != id || bay.panes.length < i * 4 + 4) continue;
                float wide = bay.panes[i * 4 + 2] - bay.panes[i * 4];
                float tall = bay.panes[i * 4 + 3] - bay.panes[i * 4 + 1];
                boolean wholeWide = wide >= 1f - SIZE_TOLERANCE;
                boolean wholeTall = tall >= 1f - SIZE_TOLERANCE;
                if (!wholeWide && !wholeTall) return NO_SIZE;
                float share = wholeWide ? tall : wide;
                for (float preset : WIDTHS) if (Math.abs(share - preset) <= SIZE_TOLERANCE) return preset;
                return NO_SIZE;
            }
        }
        return NO_SIZE;
    }

    /**
     * The menu of window {@code windowId} in {@code stack}; {@code scales} whether its content takes
     * a scale of its own. Null when the stack has no such window.
     */
    @Nullable
    public static Subject subjectOf(@NonNull TilingStack stack, long windowId, boolean scales) {
        return subjectOf(stack, windowId, scales, null);
    }

    /**
     * As above; {@code namer} names the windows of the Tab with and Stack with lists as their
     * marks and tabs do (a shell's title, a Linux app's name), else the window's own name.
     */
    @Nullable
    public static Subject subjectOf(@NonNull TilingStack stack, long windowId, boolean scales,
                                    @Nullable java.util.function.Function<TilingWindow, String> namer) {
        return subjectOf(stack, windowId, scales, namer, Collections.<Bays.Shape>emptyList());
    }

    /** As above; {@code bays} (the front Workspace's miniatures) say which Width the window stands at. */
    @Nullable
    public static Subject subjectOf(@NonNull TilingStack stack, long windowId, boolean scales,
                                    @Nullable java.util.function.Function<TilingWindow, String> namer,
                                    @NonNull List<Bays.Shape> bays) {
        TilingWindow window = stack.window(windowId);
        Place place = stack.placeOf(windowId);
        if (window == null || place == null) return null;
        TilingWorkspace workspace = place.isHome() ? null : stack.workspace(place.workspaceNumber());
        WindowKind kind = window.kind();
        boolean minimised = window.isMinimised();
        boolean floating = window.isFloat();
        boolean fullScreen = window.isFullScreen();
        boolean tile = workspace != null && !floating && !minimised && !fullScreen;

        // What dragging cannot do (spec "The tiling wall", The window menu): moving and grouping
        // are the pill's drag, minimize, maximize and close its glyphs.
        List<Row> rows = new ArrayList<>();
        List<Row> widthRows = new ArrayList<>();
        if (minimised) rows.add(Row.of(Action.RESTORE));
        else if (fullScreen && workspace != null) rows.add(Row.of(Action.LEAVE_FULL_SCREEN));
        if (tile) {
            rows.add(Row.of(Action.WIDTH));
            for (float width : WIDTHS) widthRows.add(Row.width(width));
            rows.add(Row.of(Action.SPLIT_BESIDE));
            rows.add(Row.of(Action.SPLIT_STACKED));
        }
        List<Row> moveRows = moveRows(stack, place, workspace);
        if (!moveRows.isEmpty()) rows.add(Row.of(Action.MOVE_LIST));
        if (workspace != null && !minimised && !fullScreen) rows.add(Row.of(floating ? Action.TILE : Action.FLOAT));
        if (floating && !minimised) rows.add(Row.of(window.isPinned() ? Action.UNPIN : Action.PIN));
        rows.add(Row.of(Action.RENAME));
        // A Linux app keeps its own scale (its DPI slider), as before the pill.
        if (kind == WindowKind.LINUX_APP && scales && !minimised) rows.add(Row.of(Action.SCALE));
        List<Row> none = new ArrayList<>();
        return new Subject(windowId, kind, rows, moveRows, none, none, widthRows,
            tile ? sizeOf(bays, windowId) : NO_SIZE);
    }

    /**
     * Where the window can move: every other Workspace, the waiting one as a new Workspace (not
     * for a window alone in its Workspace, which would only renumber it), and Home's page in front
     * when there is Home and the window is not on it.
     */
    @NonNull
    private static List<Row> moveRows(@NonNull TilingStack stack, @NonNull Place place,
                                      @Nullable TilingWorkspace own) {
        List<Row> rows = new ArrayList<>();
        int count = stack.workspaceCount();
        for (int number = 1; number <= count; number++) {
            TilingWorkspace workspace = stack.workspace(number);
            if (workspace == null || workspace == own) continue;
            boolean waiting = number == count && workspace.isEmpty();
            if (waiting && own != null && own.windows().size() <= 1) continue;
            rows.add(Row.move(Place.workspace(number), waiting ? null : workspace.name(), waiting));
        }
        if (stack.homePageCount() > 0 && !place.isHome())
            rows.add(Row.move(Place.home(stack.homePage()), null, false));
        return rows;
    }
}
