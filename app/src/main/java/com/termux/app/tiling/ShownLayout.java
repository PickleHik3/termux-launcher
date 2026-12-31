package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a Workspace's page shows, worked out from its windows as laid out for the room with the
 * keyboard down: the row (or a full-screen pane alone), the focused pane maximised over the
 * room (#425), then the keyboard's fold or shortening (#487), with the bare windows at their reach
 * and what cuts each pane. The render places this, and the landing frame's plan ({@link LandingPlan})
 * reads it, so the frame a carried pane is shown landing in is the frame the drop renders: one owner
 * for all of it.
 *
 * <p>Pure: no Android views.
 */
public final class ShownLayout {

    private ShownLayout() {}

    /** The room the page shows its panes in, as the render reads it. */
    public static final class Room {
        @NonNull public final KeyboardFold.Mode keyboardMode;
        /** The view's width, which shows the strip from its scroll. */
        public final float viewWidth;
        /** The viewport the windows are laid out for, keyboard down. */
        public final float viewportWidth;
        public final float viewportHeight;
        /** How far down the room stays visible above the keyboard; {@link #viewportHeight} or more with it down. */
        public final float visibleBottom;
        public final float gap;
        public final float density;
        public final boolean barAtBottom;
        /** A full-screen pane's room. */
        public final float fullWidth;
        public final float fullHeight;
        /** The capsules' room a folded page keeps ({@link KeyboardFold.Reserve}). */
        @NonNull public final KeyboardFold.Reserve foldReserve;
        /** How far past the keyboard's room a title bar at the bottom ends, px ({@link KeyboardFold.Arranged#bareBelow}). */
        public final float lineBelow;
        /** How far a pane over the whole room goes on past it at that side ({@link Windows.Metrics#withSides}). */
        final float sideLeft;
        final float sideRight;

        public Room(@NonNull KeyboardFold.Mode keyboardMode, float viewWidth, float viewportWidth, float viewportHeight,
                    float visibleBottom, float gap, float density, boolean barAtBottom, float fullWidth,
                    float fullHeight) {
            this(keyboardMode, viewWidth, viewportWidth, viewportHeight, visibleBottom, gap, density, barAtBottom,
                fullWidth, fullHeight, KeyboardFold.Reserve.NONE, 0f);
        }

        public Room(@NonNull KeyboardFold.Mode keyboardMode, float viewWidth, float viewportWidth, float viewportHeight,
                    float visibleBottom, float gap, float density, boolean barAtBottom, float fullWidth,
                    float fullHeight, @NonNull KeyboardFold.Reserve foldReserve, float lineBelow) {
            this(keyboardMode, viewWidth, viewportWidth, viewportHeight, visibleBottom, gap, density, barAtBottom,
                fullWidth, fullHeight, foldReserve, lineBelow, 0f, 0f);
        }

        private Room(@NonNull KeyboardFold.Mode keyboardMode, float viewWidth, float viewportWidth, float viewportHeight,
                     float visibleBottom, float gap, float density, boolean barAtBottom, float fullWidth,
                     float fullHeight, @NonNull KeyboardFold.Reserve foldReserve, float lineBelow, float sideLeft,
                     float sideRight) {
            this.sideLeft = sideLeft;
            this.sideRight = sideRight;
            this.foldReserve = foldReserve;
            this.lineBelow = lineBelow;
            this.keyboardMode = keyboardMode;
            this.viewWidth = viewWidth;
            this.viewportWidth = viewportWidth;
            this.viewportHeight = viewportHeight;
            this.visibleBottom = visibleBottom;
            this.gap = gap;
            this.density = density;
            this.barAtBottom = barAtBottom;
            this.fullWidth = fullWidth;
            this.fullHeight = fullHeight;
        }

        /** This room, a pane over all of it going on {@code left} and {@code right} px past its sides. */
        @NonNull
        public Room withSides(float left, float right) {
            return new Room(keyboardMode, viewWidth, viewportWidth, viewportHeight, visibleBottom, gap, density,
                barAtBottom, fullWidth, fullHeight, foldReserve, lineBelow, left, right);
        }

        /**
         * How far a bare pane folded reaches down under the capsules, px: their
         * row's room, where its lines pass under them while the transcript is scrolled back. None
         * with the title bar at the bottom, which stands there.
         */
        public float bareBelow() {
            return barAtBottom ? 0f : foldReserve.bottom;
        }

        /** The room {@code metrics} describe with the keyboard down. */
        @NonNull
        public static Room down(@NonNull Windows.Metrics metrics) {
            return new Room(KeyboardFold.Mode.SHORTEN, metrics.width, metrics.width, metrics.height, metrics.height,
                metrics.gap, metrics.density, false, metrics.width, metrics.height)
                .withSides(metrics.sideLeft, metrics.sideRight);
        }
    }

    /** The row shows its windows side by side. */
    public static final int ROW = 0;
    /** The pane in front takes the room, the others are capsules ({@link KeyboardFold.Mode#FOLD}). */
    public static final int FOLDED = 1;
    /** The focused pane stands maximised over the row. */
    public static final int MAXIMISED = 2;
    /** One pane has the whole screen. */
    public static final int FULL_SCREEN = 3;

    /** A page's panes as shown. */
    public static final class Shown {
        /** What the page places, every bare pane at its reach. A tab group's strip is left out: that is the page's to lay on. */
        @NonNull public final ScrollingLayoutPolicy.Layout layout;
        /** The row as laid out, or the full-screen pane alone. */
        @NonNull public final ScrollingLayoutPolicy.Layout row;
        /** {@link #row} with the maximised pane over the room; {@link #row} itself when none is. */
        @NonNull public final ScrollingLayoutPolicy.Layout maxed;
        /** {@link #ROW}, {@link #FOLDED}, {@link #MAXIMISED} or {@link #FULL_SCREEN}: but for the first, one pane stands for all. */
        public final int mode;
        /** Where the strip is shown from. */
        public final float scroll;
        /** The pane in front: folded, one stands there with a Float in focus too. */
        public final long front;
        /**
         * The panes that stand bare: no rim, no corners. Each alone in its window, and folded each whatever its
         * window holds. Maximised over the room a pane is framed, and full screen is a look of its own.
         */
        @NonNull public final Set<Long> bare;
        /** Whether a window of the row is bare, in front or not. */
        public final boolean anyBare;
        /** How far a bare pane reaches under the capsules folded ({@link Room#bareBelow}); 0 unfolded. */
        public final float bareBelow;
        /** The windows as they stand, shortened with their panes, so a pushed pane still dissolves at the edge. */
        @NonNull public final List<Windows.Box> windows;
        /** Where each pane may show; empty where one pane stands over every window, and shows whole. */
        @NonNull public final Map<Long, Windows.Box> clips;
        /** The gaps that can be dragged, as laid out with the keyboard down; none where none shows whole. */
        @NonNull public final List<Windows.Edge> edges;
        /** What {@link #edges} are shortened by over the keyboard. */
        public final float edgeScaleY;
        /** The keyboard's fold or shortening; null with the keyboard down or full screen. */
        @Nullable private final KeyboardFold.Arranged covered;
        @NonNull private final Windows.Arranged arranged;
        @NonNull private final Room room;

        private Shown(@NonNull Windows.Arranged arranged, float scroll, @NonNull Windows.State state,
                      @NonNull ScrollingLayoutPolicy.Layout row, @NonNull ScrollingLayoutPolicy.Layout maxed,
                      boolean fullScreen, @Nullable KeyboardFold.Arranged covered, @NonNull Windows.Metrics metrics,
                      @NonNull Room room) {
            this.arranged = arranged;
            this.room = room;
            this.scroll = scroll;
            this.row = row;
            this.maxed = maxed;
            this.covered = covered;
            boolean folded = covered != null && covered.folded();
            mode = fullScreen ? FULL_SCREEN : maxed != row ? MAXIMISED : folded ? FOLDED : ROW;
            front = folded ? state.front(metrics) : state.focused;
            bareBelow = folded ? Math.max(0f, room.bareBelow()) : 0f;
            // Full screen is a look of its own.
            boolean[] bareWindows = fullScreen ? new boolean[0] : Windows.bareWindows(state, metrics);
            boolean any = false;
            for (boolean each : bareWindows) any |= each;
            ScrollingLayoutPolicy.Layout placed = covered == null ? maxed : covered.layout;
            bare = maxed == row ? barePanes(placed, bareWindows, folded, metrics) : Collections.<Long>emptySet();
            anyBare = any || !bare.isEmpty();
            layout = overBare(placed, bareWindows, any, metrics);
            boolean shortened = covered != null && covered.shortened();
            windows = covered == null ? arranged.windows : covered.windows(arranged.windows);
            clips = mode != ROW ? Collections.<Long, Windows.Box>emptyMap()
                : covered == null ? arranged.clips() : covered.clips(arranged.clips());
            edges = mode == ROW && (covered == null || shortened) ? arranged.edges : Collections.<Windows.Edge>emptyList();
            edgeScaleY = shortened ? covered.scaleY : 1f;
        }

        /**
         * {@code placed} as the page stands it when some windows are bare: folded, every pane that keeps
         * no frame stands edge to edge, reaching down under the capsules ({@link #bareBelow}); over the
         * keyboard a shortened bare window keeps its reach under the top row, and a lone pane lifted clear
         * of the keyboard has it already: both reach their title line on the Dock
         * ({@link KeyboardFold.Arranged#bareBelow}). Not a maximised one, which wears its frame.
         */
        @NonNull
        private ScrollingLayoutPolicy.Layout overBare(@NonNull ScrollingLayoutPolicy.Layout placed, @NonNull boolean[] bare,
                                                      boolean any, @NonNull Windows.Metrics metrics) {
            if (covered == null) return placed;
            if (covered.folded()) return Windows.bareOverFold(placed, metrics, bareBelow);
            if (!any || !covered.shortened() || maxed != row) return placed;
            return covered.scaleY < 1f
                ? Windows.bareOverShorten(placed, bare, metrics, covered.scaleY, covered.bareBelow)
                : Windows.bareOverLift(placed, bare, metrics, covered.bareBelow);
        }

        @NonNull
        private static Set<Long> barePanes(@NonNull ScrollingLayoutPolicy.Layout placed, @NonNull boolean[] bare,
                                           boolean folded, @NonNull Windows.Metrics metrics) {
            Set<Long> out = new HashSet<>();
            for (ScrollingLayoutPolicy.Placement p : placed.placements) {
                if (p.column < 0) continue;
                if (folded ? metrics.baresAlone(p.paneId) : p.column < bare.length && bare[p.column]) out.add(p.paneId);
            }
            return out;
        }

        /** Whether the panes stand as laid out for the room with the keyboard down: neither folded nor shortened. */
        public boolean asLaidOut() {
            return covered == null;
        }

        /** Each covered pane's move and clip, by its id ({@link KeyboardFold.Arranged#covers}). */
        @NonNull
        public Map<Long, KeyboardRoom.Shown> covers() {
            return covered == null ? Collections.<Long, KeyboardRoom.Shown>emptyMap() : covered.covers;
        }

        /** Every pane's capsule, the front one's too; empty unless folded. */
        @NonNull
        public List<KeyboardFold.Tab> tabs() {
            return covered == null ? Collections.<KeyboardFold.Tab>emptyList() : covered.tabs;
        }

        /** Every pane of the row and its place there, in the room as it shows, those behind a maximised or full-screen one too. */
        @NonNull
        public ScrollingLayoutPolicy.Layout wholeRow() {
            return KeyboardFold.shortened(arranged.layout(), room.viewportHeight, room.visibleBottom);
        }

        /** Whether pane {@code id} is placed and not folded away under the keyboard. */
        public boolean shows(long id) {
            KeyboardRoom.Shown cover = covers().get(id);
            if (cover != null && (cover.clipRight <= cover.clipLeft || cover.clipBottom <= cover.clipTop)) return false;
            for (ScrollingLayoutPolicy.Placement p : layout.placements) if (p.paneId == id) return true;
            return false;
        }
    }

    /**
     * The page of {@code workspace}, whose windows are {@code state}, with {@code fullScreen} full screen
     * ({@link TilingStack#NO_PANE} for none), in {@code room}. {@code slid}: where its strip was slid to, NaN
     * for where the row rests.
     */
    @NonNull
    public static Shown of(@NonNull TilingWorkspace workspace, @NonNull Windows.State state, long fullScreen, float slid,
                           @NonNull Windows.Metrics metrics, @NonNull Room room) {
        Windows.Arranged arranged = Windows.arrange(state, metrics);
        float scroll = Float.isNaN(slid) ? arranged.scroll : slid;
        boolean full = fullScreen != TilingStack.NO_PANE;
        ScrollingLayoutPolicy.Layout row = full
            ? ScrollingLayoutPolicy.single(fullScreen, room.fullWidth, room.fullHeight, room.sideLeft, room.sideRight)
            : arranged.layout();
        long max = full ? TilingStack.NO_PANE : maximisedOf(workspace);
        ScrollingLayoutPolicy.Layout maxed = max == TilingStack.NO_PANE ? row
            : MaximisedLayout.over(row, max, scroll, room.viewportWidth, room.viewportHeight,
                room.sideLeft, room.sideRight);
        boolean folds = room.keyboardMode == KeyboardFold.Mode.FOLD && maxed.placements.size() > 1;
        KeyboardFold.Arranged covered = full ? null
            // A Float in focus does not unfold them.
            : KeyboardFold.arrange(room.keyboardMode, maxed, folds ? state.front(metrics) : state.focused, scroll,
                room.viewWidth, room.viewportHeight, room.visibleBottom, room.gap, room.density, room.barAtBottom,
                room.foldReserve);
        // Not at a side the capsules stand on.
        if (covered != null) covered = covered.reaching(room.lineBelow).withSides(
            room.foldReserve.left > 0f ? 0f : room.sideLeft, room.foldReserve.right > 0f ? 0f : room.sideRight);
        return new Shown(arranged, scroll, state, row, maxed, full, covered, metrics, room);
    }

    /**
     * {@code workspace}'s focused pane when it is maximised (#425): it alone fills the room; the
     * Display place's one pane always does (ADR 0055). {@link TilingStack#NO_PANE} otherwise;
     * a maximised pane not in focus stands in its tile.
     */
    public static long maximisedOf(@NonNull TilingWorkspace workspace) {
        TilingPane focused = workspace.focusedPane();
        if (workspace.isDisplayPlace()) return focused == null ? TilingStack.NO_PANE : focused.id();
        return focused != null && focused.isMaximised() && !focused.isMinimised() && !focused.isFloat()
            ? focused.id() : TilingStack.NO_PANE;
    }
}
