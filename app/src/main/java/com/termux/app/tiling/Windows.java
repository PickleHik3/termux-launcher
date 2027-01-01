package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongPredicate;
import java.util.function.LongToDoubleFunction;

/**
 * A Workspace's layout as a row of windows (spec "The tiling wall", ADR 0048), pure. A window is one
 * phone-sized group of panes that clips its own contents; the view rests on whole windows, as many
 * as fit at {@link #MIN_WINDOW_DP} each, and moves one window at a time.
 *
 * <p><b>New windows split where you are</b> ({@link WindowPlacement}, ADR 0050): the focused pane
 * splits along its longer side until its window holds {@link WindowPlacement#cap}, then the next new window
 * opens a full-screen window right of it; with the Workspace's Auto tile off every new window is a new
 * window. The tree is kept in its portrait form and turned when laid out on a window wider than tall, so
 * rotating turns a T into left, top right, bottom right and back. Manual splits go further, down to
 * a minimum pane size. Closing a window lets its neighbour take its space; an empty window goes away.
 *
 * <p><b>Trade</b> (ADR 0069). Another edge inside a part of a window, and every
 * edge of a Workspace whose Fit panes is on, moves space from one side to the other: home moves, each
 * pane keeps a least size, and nothing is ever hidden.
 *
 * <p><b>Push.</b> With Fit panes off, a window's outermost edge pushes, and so does one between
 * side-by-side panes that together are as wide as the window. Its split keeps its home (its
 * share) and how far each side is pushed past it. A drag on it changes one pane, the one behind the finger's first
 * movement, its far edge pinned: outward it grows and its window-mates slide aside at their own size,
 * clipped at the window's edge; back to home undoes that; past home it becomes smaller and its
 * neighbours grow, and home moves there. Sizes may add up to more than the window, never less.
 * What a push moves tucks under the edge of the part it is in ({@link Placed#clip}).
 *
 * <p><b>Navigation</b> follows the shape, never the current sizes: neighbours are read off the
 * layout at home. Where a move has two candidates it goes to the pane focused last in that window.
 *
 * <p>Coordinates are strip coordinates: x from the first window's left, y from the room's top.
 */
public final class Windows {

    /** Directions for {@link #neighbour}. */
    public static final int LEFT = 0;
    public static final int RIGHT = 1;
    public static final int UP = 2;
    public static final int DOWN = 3;

    /** No pane: nothing that way. */
    public static final long NONE = -1L;
    /** Past the windows: what lies there is the stack's to say ({@link Beyond}). */
    public static final long EDGE = -2L;

    /** The narrowest window a wide view shows, in dp (Proposed). */
    public static final float MIN_WINDOW_DP = 480f;
    /** How much of a pushed pane stays in view, in dp (Proposed). */
    public static final float KEEP_VISIBLE_DP = 28f;
    /** The least a drag past home leaves a window, in dp, where no minimum pane size is given. */
    public static final float LEAST_PANE_DP = 48f;
    /** Trading may leave a pane this share of the width a split needs: side by side on a phone has little to give otherwise. */
    private static final float TRADE_WIDTH = 0.5f;
    /** The most of an edge's room its two sides' least sizes may claim, so it always moves. */
    private static final float TRADE_CLAIM = 2f / 3f;

    private static final float EPS = 0.5f;

    private Windows() {}

    // ---- values ----------------------------------------------------------------------------------

    /** The room the windows stand in and the least a pane may be (0 for none), in px. */
    public static final class Metrics {
        public final float width;
        public final float height;
        public final float gap;
        public final float density;
        public final float minWidth;
        public final float minHeight;
        /**
         * How far a bare window reaches past the room on each side, in px ({@link #withBare}):
         * a window of one tile then fills the screen, with no air round it, unless {@link #framed} keeps
         * its frame. Null where windows stand side by side, a gap apart.
         */
        @Nullable final float[] bleed;
        /** Which panes keep their frame alone in a window where the others go bare; null when none does. */
        @Nullable final LongPredicate framed;
        /** One Linux app at a time: a Linux app is placed in a window of its own, and nothing is placed beside one. */
        final boolean linuxAlone;
        /** The Workspace's Fit panes switch (ADR 0069): every edge trades space, and nothing is pushed off the window. */
        final boolean fits;
        /**
         * How much of the height is room that comes and goes, in px, negative where it is taken away
         * ({@link #withPassing}): which way the trees lie is decided without it.
         */
        final float passing;
        /** The least width a pane's content can be shown in, in px, 0 for any ({@link #withLeast}); null when none says one. */
        @Nullable final LongToDoubleFunction least;
        /** How far a window's frames go on past the room at its two sides, px ({@link #withSides}). */
        final float sideLeft;
        final float sideRight;

        public Metrics(float width, float height, float gap, float density, float minWidth, float minHeight) {
            this(width, height, gap, density, minWidth, minHeight, null, null, false, false, 0f, null, 0f, 0f);
        }

        private Metrics(float width, float height, float gap, float density, float minWidth, float minHeight,
                        @Nullable float[] bleed, @Nullable LongPredicate framed, boolean linuxAlone, boolean fits,
                        float passing, @Nullable LongToDoubleFunction least, float sideLeft, float sideRight) {
            this.width = Math.max(0f, width);
            this.height = Math.max(0f, height);
            this.gap = Math.max(0f, gap);
            this.density = density > 0f ? density : 1f;
            this.minWidth = Math.max(0f, minWidth);
            this.minHeight = Math.max(0f, minHeight);
            this.bleed = bleed;
            this.framed = framed;
            this.linuxAlone = linuxAlone;
            this.fits = fits;
            this.passing = passing;
            this.least = least;
            this.sideLeft = sideLeft;
            this.sideRight = sideRight;
        }

        /**
         * The same room beside a camera at the screen's side: a window's frames go on {@code left} and
         * {@code right} px past it there, to the air the screen's other edges have, a bare one's to the
         * screen's edge, and what they hold stays in the room. Only where one window shows at a time;
         * windows then stand as much further apart, so none shows at the side of the one in front.
         */
        @NonNull
        public Metrics withSides(float left, float right) {
            if (shown() != 1 || left <= 0f && right <= 0f) return this;
            return new Metrics(width, height, gap, density, minWidth, minHeight, bleed, framed, linuxAlone, fits, passing,
                least, Math.max(0f, left), Math.max(0f, right));
        }

        /** The same room for panes of which {@code least} knows the least width (px, 0 for any) a new one is placed at. */
        @NonNull
        public Metrics withLeast(@Nullable LongToDoubleFunction least) {
            return new Metrics(width, height, gap, density, minWidth, minHeight, bleed, framed, linuxAlone, fits, passing, least, sideLeft, sideRight);
        }

        /** The least width pane {@code id} is placed at: what its content needs, as far as a window can give it. */
        float leastWidth(long id) {
            return least == null ? 0f : Math.min((float) least.applyAsDouble(id), windowWidth());
        }

        /** The same room, {@code px} of whose height is there for a moment only: it turns no window's panes. */
        @NonNull
        public Metrics withPassing(float px) {
            return new Metrics(width, height, gap, density, minWidth, minHeight, bleed, framed, linuxAlone, fits, px, least, sideLeft, sideRight);
        }

        @NonNull
        public Metrics withMinimum(float minWidth, float minHeight) {
            return new Metrics(width, height, gap, density, minWidth, minHeight, bleed, framed, linuxAlone, fits, passing, least, sideLeft, sideRight);
        }

        @NonNull
        public Metrics withLinuxAlone(boolean linuxAlone) {
            return new Metrics(width, height, gap, density, minWidth, minHeight, bleed, framed, linuxAlone, fits, passing, least, sideLeft, sideRight);
        }

        /** The same room for a Workspace whose Fit panes is {@code fits}. */
        @NonNull
        public Metrics withFits(boolean fits) {
            return fits == this.fits ? this
                : new Metrics(width, height, gap, density, minWidth, minHeight, bleed, framed, linuxAlone, fits, passing, least, sideLeft, sideRight);
        }

        /**
         * Whether {@code edge} trades space between its two sides: all when panes fit, else any inside a
         * part of a window but one between side-by-side panes as wide together as the window
         * ({@link Edge#across}), which pushes off the window's side as the outermost does.
         */
        boolean trades(@NonNull Edge edge) {
            return trades(edge.path, edge.across);
        }

        private boolean trades(@NonNull int[] path, boolean across) {
            return fits || path.length > 0 && !across;
        }

        /**
         * The same room where a window of one tile goes bare (2026-12-16): it reaches {@code left},
         * {@code top}, {@code right} and {@code bottom} px past the room, to the screen's edges.
         * Only where one window shows at a time; windows then stand a screen apart, so a bare one
         * never covers its neighbour, however far a swipe has gone.
         */
        @NonNull
        public Metrics withBare(float left, float top, float right, float bottom) {
            return withBare(left, top, right, bottom, null);
        }

        /** As {@link #withBare(float, float, float, float)}, but a pane {@code framed} answers for keeps its frame. */
        @NonNull
        public Metrics withBare(float left, float top, float right, float bottom, @Nullable LongPredicate framed) {
            if (windowsShown(width, density, gap) != 1) return this;
            return new Metrics(width, height, gap, density, minWidth, minHeight, new float[] {
                Math.max(0f, left), Math.max(0f, top), Math.max(0f, right), Math.max(0f, bottom)}, framed, linuxAlone, fits, passing, least, sideLeft, sideRight);
        }

        /** The space between two windows side by side: the tiles' gap, or a bare window's reach both ways; and the frames' past the room. */
        float windowGap() {
            return sideLeft + sideRight + (bleed == null ? gap : Math.max(gap, bleed[0] + bleed[2]));
        }

        /** Whether {@code window} goes bare here: one tile, in a room that bares single windows, whose pane keeps no frame. */
        boolean bares(@NonNull Window window) {
            return window.root instanceof Leaf && baresAlone(((Leaf) window.root).id);
        }

        /** Whether pane {@code id} goes bare here where it stands alone: in its window, or folded over the others. */
        boolean baresAlone(long id) {
            return bleed != null && (framed == null || !framed.test(id));
        }

        int shown() {
            return windowsShown(width, density, gap);
        }

        /** Whether a window is wider than tall, so its tree lays out turned. */
        boolean wide() {
            return windowWidth() > height - passing;
        }

        public float windowWidth() {
            int n = shown();
            return Math.max(0f, (width - (n - 1) * gap) / n);
        }
    }

    abstract static class Node {}

    static final class Leaf extends Node {
        final long id;

        Leaf(long id) {
            this.id = id;
        }
    }

    /**
     * Two parts side by side or one over the other. {@code rows} is the portrait form's axis
     * (first above second); a window wider than tall lays it out turned. {@code share} is the first
     * part's home share of the room less the gap; {@code grow1} and {@code grow2} how far each part
     * is pushed past home, in px; {@code anchorEnd} which end stays pinned to the view while
     * something is pushed (false: the start, so the overflow tucks under the end).
     */
    static final class Split extends Node {
        final boolean rows;
        final float share;
        final float grow1;
        final float grow2;
        final boolean anchorEnd;
        @NonNull final Node first;
        @NonNull final Node second;

        Split(boolean rows, float share, float grow1, float grow2, boolean anchorEnd,
              @NonNull Node first, @NonNull Node second) {
            this.rows = rows;
            this.share = Float.isNaN(share) ? 0.5f : Math.max(0.01f, Math.min(0.99f, share));
            this.grow1 = Math.max(0f, grow1);
            this.grow2 = Math.max(0f, grow2);
            this.anchorEnd = anchorEnd;
            this.first = first;
            this.second = second;
        }

        static Split even(boolean rows, @NonNull Node first, @NonNull Node second) {
            return new Split(rows, 0.5f, 0f, 0f, false, first, second);
        }

        Split with(@NonNull Node first, @NonNull Node second) {
            return new Split(rows, share, grow1, grow2, anchorEnd, first, second);
        }

        Split withPush(float share, float grow1, float grow2, boolean anchorEnd) {
            return new Split(rows, share, grow1, grow2, anchorEnd, first, second);
        }
    }

    /** One window: its tree, the panes focused in it, most recent first, and the name the user gave it. */
    public static final class Window {
        @NonNull final Node root;
        @NonNull final long[] recent;
        /** What the user named this window, or null for none. */
        @Nullable public final String name;

        Window(@NonNull Node root, @NonNull long[] recent) {
            this(root, recent, null);
        }

        Window(@NonNull Node root, @NonNull long[] recent, @Nullable String name) {
            this.root = root;
            this.recent = recent;
            this.name = name == null || name.trim().isEmpty() ? null : name.trim();
        }

        /** The same window with another tree and focus order: its name goes with it. */
        @NonNull
        Window derive(@NonNull Node root, @NonNull long[] recent) {
            return new Window(root, recent, name);
        }

        /** The window's panes in fill order: top before bottom, left before right. */
        @NonNull
        public long[] panes() {
            List<Long> ids = new ArrayList<>();
            leaves(root, ids);
            long[] out = new long[ids.size()];
            for (int i = 0; i < out.length; i++) out[i] = ids.get(i);
            return out;
        }

        public int size() {
            return countLeaves(root);
        }
    }

    /** The windows left to right, the focused pane, and the first window the view shows. */
    public static final class State {
        public static final State EMPTY = new State(Collections.<Window>emptyList(), NONE, 0);

        @NonNull public final List<Window> windows;
        public final long focused;
        public final int first;
        /**
         * One pane of each window the focus has been in, the window most recently left first: the
         * windows' visit order, by identity of a pane rather than a window's place. Not saved.
         */
        @NonNull final long[] trail;
        /** How many windows the view showed when {@link #first} was settled ({@link #withFirst}), 0 before that. */
        private final int shown;
        /**
         * By how many windows a view showed, a pane of the one that came first when the view last showed that many: a
         * device turned and turned back shows the same windows. Not saved.
         */
        @NonNull private final Map<Integer, Long> leads;

        State(@NonNull List<Window> windows, long focused, int first) {
            this(windows, focused, first, new long[0], 0, Collections.<Integer, Long>emptyMap());
        }

        private State(@NonNull List<Window> windows, long focused, int first, @NonNull long[] trail, int shown,
                      @NonNull Map<Integer, Long> leads) {
            this.windows = Collections.unmodifiableList(new ArrayList<>(windows));
            this.focused = focused;
            this.first = Math.max(0, first);
            this.trail = trail;
            this.shown = shown;
            this.leads = leads;
        }

        /** This state with other windows, focus and first window; what it knows of the windows before is carried over. */
        @NonNull
        State derive(@NonNull List<Window> windows, long focused, int first) {
            return new State(windows, focused, first, trail, shown, leads);
        }

        /** {@link #derive} where panes went or changed places: each remembered one is now the one {@code now} says, {@link #NONE} for none. */
        @NonNull
        private State derive(@NonNull List<Window> windows, long focused, @NonNull java.util.function.LongUnaryOperator now) {
            List<Long> visited = new ArrayList<>();
            for (long id : trail) {
                long stands = now.applyAsLong(id);
                if (stands != NONE && !visited.contains(stands)) visited.add(stands);
            }
            Map<Integer, Long> led = new HashMap<>();
            for (Map.Entry<Integer, Long> lead : leads.entrySet()) led.put(lead.getKey(), now.applyAsLong(lead.getValue()));
            return new State(windows, focused, first, toArray(visited), shown, led);
        }

        /**
         * The pane in front where one stands for all (folded, {@link KeyboardFold}): the focused one, or
         * with a Float in focus the one focused last in the windows on the view.
         * {@link #NONE} with no window.
         */
        public long front(@NonNull Metrics metrics) {
            if (focused != NONE) return focused;
            // The trail names the window alone: which of its panes was used last is the window's to say.
            int window = usedLast(metrics.shown());
            if (window < 0) window = first;
            return window < windows.size() ? paneOf(windows.get(window)) : NONE;
        }

        /** The window used last among the {@code shown} in view from {@link #first} on; -1 when none of them was. */
        private int usedLast(int shown) {
            for (long id : trail) {
                int window = windowOf(id);
                if (window >= first && window < first + shown) return window;
            }
            return -1;
        }

        /** The window holding {@code id}, or -1. */
        public int windowOf(long id) {
            for (int i = 0; i < windows.size(); i++) if (find(windows.get(i).root, id)) return i;
            return -1;
        }

        /** Whether the window holding {@code id} is one of those a view of {@code metrics} shows. */
        public boolean shows(long id, @NonNull Metrics metrics) {
            int window = windowOf(id);
            return window >= first && window < first + metrics.shown();
        }

        /** The panes of the window holding {@code id}, itself among them; none when no window holds it. */
        public List<Long> panesWith(long id) {
            List<Long> ids = new ArrayList<>();
            int window = windowOf(id);
            if (window >= 0) leaves(windows.get(window).root, ids);
            return ids;
        }

        /** Every pane, window by window in fill order. */
        @NonNull
        public long[] panes() {
            List<Long> ids = new ArrayList<>();
            for (Window window : windows) leaves(window.root, ids);
            long[] out = new long[ids.size()];
            for (int i = 0; i < out.length; i++) out[i] = ids.get(i);
            return out;
        }
    }

    /** A box in strip coordinates. */
    public static final class Box {
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;
        /**
         * Where the row rests on this window: its left edge before a bare window's reach past the
         * room ({@link Metrics#withBare}) widens the box; {@link #left} otherwise.
         */
        public final float stop;

        Box(float left, float top, float right, float bottom) {
            this(left, top, right, bottom, left);
        }

        Box(float left, float top, float right, float bottom, float stop) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.stop = stop;
        }

        /** What of {@code left..right} x {@code top..bottom} lies in this box; none wide or tall where nothing does. */
        @NonNull
        Box meet(float left, float top, float right, float bottom) {
            if (left <= this.left && top <= this.top && right >= this.right && bottom >= this.bottom) return this;
            float l = Math.min(Math.max(left, this.left), this.right);
            float t = Math.min(Math.max(top, this.top), this.bottom);
            return new Box(l, t, Math.max(l, Math.min(right, this.right)), Math.max(t, Math.min(bottom, this.bottom)));
        }

        /** This box with its top and bottom multiplied by {@code k}. */
        @NonNull
        Box scaledY(float k) {
            return k == 1f ? this : new Box(left, top * k, right, bottom * k, stop);
        }
    }

    /** A pane as laid out: its window and its rectangle, which may reach past the window's edge. */
    public static final class Placed {
        public final long id;
        public final int window;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;
        /**
         * Where the pane may show: its window, less what the parts of the window it lies in leave
         * outside them. A pane pushed inside one part is cut at that part's edge.
         */
        @NonNull public final Box clip;
        /** How far its frame goes on past it at that side ({@link Metrics#withSides}); {@link #clip} has room for it. */
        public final float reachLeft;
        public final float reachRight;

        Placed(long id, int window, float left, float top, float right, float bottom, @NonNull Box clip) {
            this(id, window, left, top, right, bottom, clip, 0f, 0f);
        }

        private Placed(long id, int window, float left, float top, float right, float bottom, @NonNull Box clip,
                       float reachLeft, float reachRight) {
            this.id = id;
            this.window = window;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.clip = clip;
            this.reachLeft = reachLeft;
            this.reachRight = reachRight;
        }

        /**
         * This pane of a window from {@code from} to {@code to}, whose frames go on {@code left} and
         * {@code right} px past it: its own where it stands at that side, as far as ever where a push has
         * taken it past.
         */
        @NonNull
        private Placed reaching(float from, float to, float left, float right) {
            boolean first = clip.left <= from + PushedEdge.EPS;
            boolean last = clip.right >= to - PushedEdge.EPS;
            Box wide = new Box(first ? from - left : clip.left, clip.top, last ? to + right : clip.right, clip.bottom);
            return new Placed(id, window, this.left, top, this.right, bottom, wide,
                first && this.left <= from + PushedEdge.EPS ? left : 0f,
                last && this.right >= to - PushedEdge.EPS ? right : 0f);
        }
    }

    /**
     * The edge between the two parts of a split, as laid out: where its handle stands, which way it
     * runs ({@code horizontal}: a line between a top and a bottom part), and whether it sits at home.
     */
    public static final class Edge {
        public final int window;
        @NonNull final int[] path;
        public final boolean horizontal;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;
        public final boolean atHome;
        @NonNull final long[] firstIds;
        @NonNull final long[] secondIds;
        /** The split's extent along its axis, its parts' sizes now and at home, in px. */
        final float extent;
        final float size1;
        final float size2;
        /** Whether it parts side-by-side panes that together are as wide as their window. */
        final boolean across;
        /** Where the edge may show, as {@link Placed#clip} for a pane. */
        @NonNull final Box clip;

        Edge(int window, @NonNull int[] path, boolean horizontal, float left, float top, float right, float bottom,
             boolean atHome, @NonNull long[] firstIds, @NonNull long[] secondIds, float extent, float size1,
             float size2, boolean across, @NonNull Box clip) {
            this.window = window;
            this.path = path;
            this.horizontal = horizontal;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.atHome = atHome;
            this.firstIds = firstIds;
            this.secondIds = secondIds;
            this.extent = extent;
            this.size1 = size1;
            this.size2 = size2;
            this.across = across;
            this.clip = clip;
        }

        /** Whether {@code other} is the gap between the same two parts of the same window. */
        public boolean sameGap(@NonNull Edge other) {
            return window == other.window && horizontal == other.horizontal && Arrays.equals(path, other.path)
                && Arrays.equals(firstIds, other.firstIds) && Arrays.equals(secondIds, other.secondIds);
        }

        /**
         * The middle of what shows of the edge along it, and of the gap across it, as its panes are laid out: on
         * whole pixels. The edge's one handle stands there: all of the edge moves together.
         */
        public float middleX() {
            return horizontal ? (shownFrom() + shownTo()) / 2f : (Math.round(left) + Math.round(right)) / 2f;
        }

        public float middleY() {
            return horizontal ? (Math.round(top) + Math.round(bottom)) / 2f : (shownFrom() + shownTo()) / 2f;
        }

        /** The stretch of the edge that shows, along it; none ({@code from} to {@code from}) when it does not. */
        float shownFrom() {
            return horizontal ? Math.max(left, clip.left) : Math.max(top, clip.top);
        }

        float shownTo() {
            float across = horizontal ? (top + bottom) / 2f : (left + right) / 2f;
            boolean in = horizontal ? across >= clip.top && across <= clip.bottom
                : across >= clip.left && across <= clip.right;
            if (!in) return shownFrom();
            return Math.max(shownFrom(), horizontal ? Math.min(right, clip.right) : Math.min(bottom, clip.bottom));
        }

        /** How long a stretch of the edge shows, px: 0 when a push carried the gap out of its part. */
        public float shownLength() {
            return shownTo() - shownFrom();
        }

        /**
         * This edge where panes shortened by {@code k} ({@link KeyboardFold.Arranged#scaleY}) meet:
         * its top and bottom multiplied by {@code k}, the same split. For touch and handles only; a
         * drag works on the edge as laid out.
         */
        @NonNull
        public Edge scaledY(float k) {
            if (k == 1f) return this;
            return new Edge(window, path, horizontal, left, top * k, right, bottom * k, atHome, firstIds, secondIds,
                extent, size1, size2, across, clip.scaledY(k));
        }

        /** Whether {@code id} lies on this edge's first (left or top) side. */
        public boolean onFirstSide(long id) {
            for (long w : firstIds) if (w == id) return true;
            return false;
        }

        /** Whether {@code id} lies on either side of this edge. */
        public boolean touches(long id) {
            if (onFirstSide(id)) return true;
            for (long w : secondIds) if (w == id) return true;
            return false;
        }
    }

    /** The windows laid out: each pane, each window's box (its clip), each edge, and the view's scroll. */
    public static final class Arranged {
        @NonNull public final List<Placed> placed;
        @NonNull public final List<Box> windows;
        @NonNull public final List<Edge> edges;
        public final float scroll;
        public final float stripWidth;
        public final int shown;

        Arranged(@NonNull List<Placed> placed, @NonNull List<Box> windows, @NonNull List<Edge> edges, float scroll,
                 float stripWidth, int shown) {
            this.placed = Collections.unmodifiableList(placed);
            this.windows = Collections.unmodifiableList(windows);
            this.edges = Collections.unmodifiableList(edges);
            this.scroll = scroll;
            this.stripWidth = stripWidth;
            this.shown = shown;
        }

        /** The same placements as the desktop's frames take them: a window is a column, a leaf a row. */
        @NonNull
        public ScrollingLayoutPolicy.Layout layout() {
            List<ScrollingLayoutPolicy.Placement> out = new ArrayList<>(placed.size());
            int[] rows = new int[windows.size()];
            for (Placed p : placed) {
                int row = p.window < rows.length ? rows[p.window]++ : 0;
                out.add(new ScrollingLayoutPolicy.Placement(p.id, p.window, row, p.left, p.top, p.right, p.bottom,
                    p.reachLeft, p.reachRight));
            }
            return new ScrollingLayoutPolicy.Layout(out, stripWidth);
        }

        /** Where each pane may show ({@link Placed#clip}), by its id. */
        @NonNull
        public Map<Long, Box> clips() {
            Map<Long, Box> out = new HashMap<>();
            for (Placed p : placed) out.put(p.id, p.clip);
            return out;
        }
    }

    // ---- how many windows a view shows ---------------------------------------------------------------

    /** How many whole windows a view {@code width} px wide shows, each at least {@link #MIN_WINDOW_DP}: at least one. */
    public static int windowsShown(float width, float density, float gap) {
        float window = MIN_WINDOW_DP * (density > 0f ? density : 1f);
        return Math.max(1, (int) Math.floor((width + gap) / (window + gap)));
    }

    // ---- sync: the stack's tiles into windows ----------------------------------------------------------

    /**
     * The windows for {@code tiles} (each the ids of one tile: its shown pane first, then the rest
     * of its tab group), built on {@code previous}: a pane gone leaves its neighbour its space,
     * a tab group stays one leaf whichever tab shows, and a pane new since goes where
     * {@link WindowPlacement} says: it splits the pane focused before it (each further new one the
     * one placed just before it), or opens a new window right of that pane's window. {@code focused}
     * (or the tile holding it) takes focus; the view moves to show its window. Focus that moved brings
     * a pushed pane into view ({@link #focus}); focus that stayed leaves every push as it is.
     * {@code autoTile} is the Workspace's switch: off, every new window is a window of its own.
     *
     * <p>A window already holding {@link WindowPlacement#cap} panes or more (manual splits go past it, a
     * landscape window of 4 turned to portrait has a cap of 3) is never split further by new windows:
     * the next one opens a window right of it. Unmeasured {@code metrics} (zero size) place by the cap
     * alone.
     *
     * <p>This 4-arg overload assumes Auto tile is on: a caller previewing a Workspace must use the
     * 5-arg overload with that Workspace's own switch, or the preview disagrees with the real layout.
     */
    @NonNull
    public static State sync(@NonNull List<long[]> tiles, @Nullable State previous, long focused,
                             @NonNull Metrics metrics) {
        return sync(tiles, previous, focused, metrics, true);
    }

    /** {@link #sync} for a Workspace whose Auto tile is {@code autoTile}. */
    @NonNull
    public static State sync(@NonNull List<long[]> tiles, @Nullable State previous, long focused,
                             @NonNull Metrics metrics, boolean autoTile) {
        return sync(tiles, previous, focused, metrics, autoTile, java.util.Collections.<Long>emptySet());
    }

    /**
     * {@link #sync} for a Workspace whose Linux apps are {@code linux}: with One Linux app at a time
     * on, each opens a window of its own and a new pane opens beside its window, not in it. Panes
     * already placed stay where they are, so a split or a drop by hand holds.
     */
    @NonNull
    static State sync(@NonNull List<long[]> tiles, @Nullable State previous, long focused,
                      @NonNull Metrics metrics, boolean autoTile, @NonNull java.util.Set<Long> linux) {
        Map<Long, Long> shownOf = new HashMap<>();
        for (long[] tile : tiles) {
            if (tile.length == 0) continue;
            for (long id : tile) shownOf.put(id, tile[0]);
        }
        State before = previous == null ? State.EMPTY : previous;
        java.util.Set<Long> placed = new java.util.HashSet<>();
        List<Window> windows = new ArrayList<>();
        int target = -1;
        long previousFocus = before.focused != NONE && shownOf.containsKey(before.focused)
            ? shownOf.get(before.focused) : NONE;
        for (Window window : before.windows) {
            Node root = remap(window.root, shownOf, placed);
            if (root == null) continue;
            List<Long> recent = new ArrayList<>();
            for (long id : window.recent) {
                Long now = shownOf.get(id);
                if (now != null && !recent.contains(now) && find(root, now)) recent.add(now);
            }
            if (previousFocus != NONE && find(root, previousFocus)) target = windows.size();
            windows.add(window.derive(root, toArray(recent)));
        }
        if (target < 0) target = windows.size() - 1;
        long splitting = previousFocus;
        for (long[] tile : tiles) {
            if (tile.length == 0 || placed.contains(tile[0])) continue;
            long id = tile[0];
            placed.add(id);
            Window window = target >= 0 && target < windows.size() ? windows.get(target) : null;
            long at = window == null ? NONE : splitting != NONE && find(window.root, splitting) ? splitting : lastLeaf(window.root);
            boolean alone = metrics.linuxAlone && (linux.contains(id) || window != null && holdsAny(window, linux));
            WindowPlacement.Kind kind = alone ? WindowPlacement.Kind.NEW_WINDOW
                : placementIn(window, at, id, autoTile, metrics);
            if (kind == WindowPlacement.Kind.NEW_WINDOW) {
                target = target < 0 ? 0 : target + 1;
                windows.add(Math.min(target, windows.size()), new Window(new Leaf(id), new long[0]));
            } else {
                boolean beside = kind == WindowPlacement.Kind.SPLIT_BESIDE;
                Node halves = Split.even(!beside ^ metrics.wide(), new Leaf(at), new Leaf(id));
                windows.set(target, window.derive(replaceLeaf(window.root, at, halves), window.recent));
            }
            splitting = id;
        }
        Long shownFocus = shownOf.get(focused);
        State state = before.derive(windows, NONE, t -> {
            Long now = shownOf.get(t);
            int own = before.windowOf(t);
            if (own >= 0 && (now == null || !find(before.windows.get(own).root, now))) {
                // Its pane went, or joined a tab group shown in another window: the window it left, if it
                // stands, is remembered by a pane that stayed in it.
                for (long w : before.windows.get(own).panes()) {
                    Long there = shownOf.get(w);
                    if (there != null && (now == null || find(before.windows.get(own).root, there))) return there;
                }
            }
            return now == null ? NONE : now;
        });
        if (shownFocus != null) {
            // Focus that moved brings its pane into view; focus that stayed leaves pushes as they are. Either is the
            // one used last: a pane that traded places or joined tabs may stand behind another in the visits.
            state = used(state, shownFocus, shownFocus != previousFocus);
        }
        // Before the view is laid out nothing shows: the saved first window waits for it.
        return metrics.width > 0f ? withFirst(state, metrics.shown()) : state;
    }

    /**
     * The tiles of {@code workspace} as the windows hold them, in the stack's order: each shown pane
     * on its own (a stack's panes each a tile), a tab group as one tile, its shown tab first.
     * Minimised panes and Floats hold no tile.
     */
    @NonNull
    public static List<long[]> tilesOf(@NonNull TilingWorkspace workspace) {
        List<long[]> tiles = new ArrayList<>();
        for (TileGroup group : workspace.groups()) {
            List<TilingPane> panes = group.panes();
            if (panes.isEmpty()) continue;
            if (group.mode() == TileGroup.Mode.TABS && panes.size() > 1) {
                if (group.active().isMinimised()) continue;
                long[] tile = new long[panes.size()];
                tile[0] = group.active().id();
                int i = 1;
                for (TilingPane w : panes) if (w.id() != tile[0]) tile[i++] = w.id();
                tiles.add(tile);
            } else {
                for (TilingPane w : panes) if (!w.isMinimised() && !w.isFloat()) tiles.add(new long[] {w.id()});
            }
        }
        return tiles;
    }

    /** {@code node} with its leaves renamed to their tiles' shown panes; gone and repeated ones taken out. */
    @Nullable
    private static Node remap(@NonNull Node node, @NonNull Map<Long, Long> shownOf, @NonNull java.util.Set<Long> placed) {
        if (node instanceof Leaf) {
            Long now = shownOf.get(((Leaf) node).id);
            if (now == null || placed.contains(now)) return null;
            placed.add(now);
            return now == ((Leaf) node).id ? node : new Leaf(now);
        }
        Split split = (Split) node;
        Node first = remap(split.first, shownOf, placed);
        Node second = remap(split.second, shownOf, placed);
        if (first == null) return second;
        if (second == null) return first;
        return split.with(first, second);
    }

    private static boolean holdsAny(@NonNull Window window, @NonNull java.util.Set<Long> ids) {
        for (long id : window.panes()) if (ids.contains(id)) return true;
        return false;
    }

    /** Where new pane {@code id} goes when pane {@code at} of {@code window} (null for none) is the one it would split. */
    @NonNull
    private static WindowPlacement.Kind placementIn(@Nullable Window window, long at, long id, boolean autoTile,
                                                 @NonNull Metrics metrics) {
        if (window == null) return WindowPlacement.Kind.NEW_WINDOW;
        boolean wide = metrics.wide();
        float[] box = new float[4];
        boolean found = homeBox(window.root, at, 0f, 0f, metrics.windowWidth(), metrics.height, wide, metrics.gap, box);
        float width = found ? box[2] - box[0] : 0f;
        float least = metrics.leastWidth(id);
        // Side by side both halves need their width; one over the other the new one takes the width there is.
        WindowPlacement.Kind kind = WindowPlacement.place(autoTile, window.size(), wide, width,
            found ? box[3] - box[1] : 0f, metrics.gap,
            Math.max(metrics.minWidth, Math.max(least, metrics.leastWidth(at))), metrics.minHeight);
        return kind == WindowPlacement.Kind.SPLIT_BELOW && width > 0f && width < least - EPS
            ? WindowPlacement.Kind.NEW_WINDOW : kind;
    }

    /** Pane {@code id}'s box at home in a window {@code l}…{@code b}, into {@code out}; false when it is not there. */
    private static boolean homeBox(@NonNull Node node, long id, float l, float t, float r, float b, boolean turned,
                                   float gap, @NonNull float[] out) {
        if (node instanceof Leaf) {
            if (((Leaf) node).id != id) return false;
            out[0] = l;
            out[1] = t;
            out[2] = r;
            out[3] = b;
            return true;
        }
        Split split = (Split) node;
        boolean screenRows = split.rows ^ turned;
        float avail = Math.max(0f, (screenRows ? b - t : r - l) - gap);
        float cut = split.share * avail;
        if (screenRows) {
            return homeBox(split.first, id, l, t, r, t + cut, turned, gap, out)
                || homeBox(split.second, id, l, t + cut + gap, r, b, turned, gap, out);
        }
        return homeBox(split.first, id, l, t, l + cut, b, turned, gap, out)
            || homeBox(split.second, id, l + cut + gap, t, r, b, turned, gap, out);
    }

    /** The last pane of {@code node} in fill order. */
    private static long lastLeaf(@NonNull Node node) {
        while (node instanceof Split) node = ((Split) node).second;
        return ((Leaf) node).id;
    }

    /**
     * {@code state} with its first shown window moved only as far as needed to show the focused one. A view that shows
     * more windows than it did, or fewer (the device turned), goes back to the ones it showed at that size, as far as
     * it can with those in view now.
     */
    @NonNull
    private static State withFirst(@NonNull State state, int shown) {
        int n = state.windows.size();
        int first = state.first;
        Map<Integer, Long> leads = state.leads;
        int window = state.focused == NONE ? -1 : state.windowOf(state.focused);
        if (state.shown != 0 && state.shown != shown) {
            // Under a Float the window used last stays in view.
            if (window < 0) window = state.usedLast(state.shown);
            int lead = leads.containsKey(shown) ? state.windowOf(leads.get(shown)) : -1;
            leads = new HashMap<>(leads);
            leads.put(state.shown, first < n ? paneOf(state.windows.get(first)) : NONE);
            // From here to there the wider view holds the narrower one.
            int other = first + state.shown - shown;
            if (lead >= 0) first = Math.max(Math.min(first, other), Math.min(lead, Math.max(first, other)));
        }
        first = Math.max(0, Math.min(first, Math.max(0, n - shown)));
        if (window >= 0) {
            if (window < first) first = window;
            if (window >= first + shown) first = window - shown + 1;
        }
        return first == state.first && shown == state.shown ? state
            : new State(state.windows, state.focused, first, state.trail, shown, leads);
    }

    // ---- focus, splits and new windows ------------------------------------------------------------------

    /**
     * Focus on {@code id}: it is its window's most recent, and every split above it pins the side
     * holding it, so a pane pushed out of view comes fully in at its own size and the one before
     * it slides off the other side.
     */
    @NonNull
    public static State focus(@NonNull State state, long id) {
        return used(state, id, true);
    }

    /** Focus on {@code id}, first in its window and in the trail; brought fully into view with {@code pins}. */
    @NonNull
    private static State used(@NonNull State state, long id, boolean pins) {
        int b = state.windowOf(id);
        if (b < 0) return state.derive(state.windows, NONE, state.first);
        Window window = state.windows.get(b);
        List<Long> recent = new ArrayList<>();
        recent.add(id);
        for (long r : window.recent) if (r != id) recent.add(r);
        List<Window> windows = new ArrayList<>(state.windows);
        windows.set(b, window.derive(pins ? pinToward(window.root, id) : window.root, toArray(recent)));
        // The window's visit comes first; each other window keeps its order, once.
        List<Long> trail = new ArrayList<>();
        trail.add(id);
        List<Integer> seen = new ArrayList<>();
        seen.add(b);
        for (long t : state.trail) {
            int at = state.windowOf(t);
            if (at < 0 || seen.contains(at)) continue;
            seen.add(at);
            trail.add(t);
        }
        return new State(windows, id, state.first, toArray(trail), state.shown, state.leads);
    }

    @NonNull
    private static Node pinToward(@NonNull Node node, long id) {
        if (node instanceof Leaf) return node;
        Split split = (Split) node;
        boolean inFirst = find(split.first, id);
        boolean inSecond = !inFirst && find(split.second, id);
        if (!inFirst && !inSecond) return node;
        Node first = inFirst ? pinToward(split.first, id) : split.first;
        Node second = inSecond ? pinToward(split.second, id) : split.second;
        boolean end = split.grow1 + split.grow2 > 0f ? inSecond : split.anchorEnd;
        return new Split(split.rows, split.share, split.grow1, split.grow2, end, first, second);
    }

    /**
     * A manual split of {@code id} with {@code newId}, side by side ({@code beside}, as the screen
     * shows it) or stacked; null when either half would be smaller than the metrics' minimum pane.
     * The new window takes focus.
     */
    @Nullable
    public static State split(@NonNull State state, long id, long newId, boolean beside, @NonNull Metrics metrics) {
        int b = state.windowOf(id);
        if (b < 0) return null;
        Placed at = null;
        for (Placed p : arrange(state, metrics).placed) if (p.id == id) at = p;
        if (at == null) return null;
        if (!WindowPlacement.fitsHalf(beside ? at.right - at.left : at.bottom - at.top, metrics.gap,
            beside ? metrics.minWidth : metrics.minHeight)) return null;
        boolean turned = metrics.wide();
        Window window = state.windows.get(b);
        Node root = replaceLeaf(window.root, id, Split.even(!beside ^ turned, new Leaf(id), new Leaf(newId)));
        List<Window> windows = new ArrayList<>(state.windows);
        windows.set(b, window.derive(root, window.recent));
        return withFirst(focus(state.derive(windows, state.focused, state.first), newId), metrics.shown());
    }

    /** Screen sides for {@link #placeBeside}. */
    public static final int SIDE_LEFT = 0;
    public static final int SIDE_TOP = 1;
    public static final int SIDE_RIGHT = 2;
    public static final int SIDE_BOTTOM = 3;

    /**
     * A dropped pane {@code id} takes {@code side} of pane {@code target} (ADR 0045 §2): it
     * leaves wherever it stood and {@code target}'s pane splits in two, the dropped window on that
     * side as the screen shows it. A drop is deliberate, so no minimum refuses it. It takes focus.
     */
    @NonNull
    public static State placeBeside(@NonNull State state, long target, long id, int side, @NonNull Metrics metrics) {
        State without = remove(state, id);
        int b = without.windowOf(target);
        if (b < 0 || target == id) return state;
        boolean turned = metrics.wide();
        boolean across = side == SIDE_LEFT || side == SIDE_RIGHT;
        boolean first = side == SIDE_LEFT || side == SIDE_TOP;
        Leaf moved = new Leaf(id);
        Leaf kept = new Leaf(target);
        Split split = Split.even(!across ^ turned, first ? moved : kept, first ? kept : moved);
        Window window = without.windows.get(b);
        List<Window> windows = new ArrayList<>(without.windows);
        windows.set(b, window.derive(replaceLeaf(window.root, target, split), window.recent));
        return withFirst(focus(without.derive(windows, without.focused, without.first), id), metrics.shown());
    }

    /**
     * {@link #split} as a script asks for it: {@code newId} takes {@code side} of {@code target} and
     * {@code share} of its room (0: half). Neither part gets smaller than the least pane, so a share
     * past that stops there; null where not even two halves have room.
     */
    @Nullable
    public static State splitToward(@NonNull State state, long target, long newId, int side, float share,
                                    @NonNull Metrics metrics) {
        boolean across = side == SIDE_LEFT || side == SIDE_RIGHT;
        if (split(state, target, newId, across, metrics) == null) return null;
        State placed = placeBeside(state, target, newId, side, metrics);
        return share <= 0f ? placed : sized(placed, newId, share, metrics);
    }

    /** {@link #withSize}, but neither part of the split gets smaller than the least pane. */
    @NonNull
    public static State sized(@NonNull State state, long id, float share, @NonNull Metrics metrics) {
        Edge edge = ownEdge(state, id, metrics, -1);
        if (edge == null) return state;
        float room = edge.extent - metrics.gap;
        float least = room <= 0f ? 0.5f : Math.min(0.5f, (edge.horizontal ? metrics.minHeight : metrics.minWidth) / room);
        return withSize(state, id, Math.max(least, Math.min(1f - least, share)), metrics);
    }

    /** How wide ({@code across}) or tall pane {@code id} is laid out, px; 0 when it is in no window. */
    public static float extentOf(@NonNull State state, long id, boolean across, @NonNull Metrics metrics) {
        for (Placed p : arrange(state, metrics).placed) {
            if (p.id == id) return across ? p.right - p.left : p.bottom - p.top;
        }
        return 0f;
    }

    /** Whether pane {@code id} shares an edge with another in its window: one it can be sized by. */
    public static boolean hasNeighbour(@NonNull State state, long id, @NonNull Metrics metrics) {
        return ownEdge(state, id, metrics, -1) != null;
    }

    /** {@link #hasNeighbour}, of those beside it ({@code sideways}) or those above and below it. */
    public static boolean hasNeighbour(@NonNull State state, long id, boolean sideways, @NonNull Metrics metrics) {
        return ownEdge(state, id, metrics, sideways ? 0 : 1) != null;
    }

    /** A dropped pane {@code id} becomes a window of its own left ({@code left}) or right of {@code target}'s window. */
    @NonNull
    public static State newWindowBeside(@NonNull State state, long target, long id, boolean left,
                                     @NonNull Metrics metrics) {
        State without = remove(state, id);
        int b = without.windowOf(target);
        int at = b < 0 ? (left ? 0 : without.windows.size()) : left ? b : b + 1;
        List<Window> windows = new ArrayList<>(without.windows);
        windows.add(at, new Window(new Leaf(id), new long[0]));
        return withFirst(focus(without.derive(windows, without.focused, without.first), id), metrics.shown());
    }

    /**
     * Where a pane stood: its window's place in the row and how many windows there were, and either
     * nothing more (it was a window of its own) or the pane it shared its space with and the side it
     * took of it. Kept when a tile becomes a Float so {@link #restore} can put it back.
     */
    public static final class Slot {
        final int windowIndex;
        final int windowCount;
        /** The panes of the whole area it split, or empty when it filled a window alone. */
        @NonNull final List<Long> siblings;
        final int side;

        Slot(int windowIndex, int windowCount, @NonNull List<Long> siblings, int side) {
            this.windowIndex = windowIndex;
            this.windowCount = windowCount;
            this.siblings = siblings;
            this.side = side;
        }
    }

    /** Where {@code id} stands in {@code state}; null when it is in no window. */
    @Nullable
    public static Slot slotOf(@NonNull State state, long id, @NonNull Metrics metrics) {
        int b = state.windowOf(id);
        if (b < 0) return null;
        Split parent = parentOfLeaf(state.windows.get(b).root, id);
        if (parent == null) return new Slot(b, state.windows.size(), Collections.<Long>emptyList(), SIDE_LEFT);
        boolean first = parent.first instanceof Leaf && ((Leaf) parent.first).id == id;
        boolean across = !(parent.rows ^ metrics.wide());
        List<Long> near = new ArrayList<>();
        leaves(first ? parent.second : parent.first, near);
        int side = across ? (first ? SIDE_LEFT : SIDE_RIGHT) : (first ? SIDE_TOP : SIDE_BOTTOM);
        return new Slot(b, state.windows.size(), near, side);
    }

    @Nullable
    private static Split parentOfLeaf(@NonNull Node node, long id) {
        if (!(node instanceof Split)) return null;
        Split split = (Split) node;
        if ((split.first instanceof Leaf && ((Leaf) split.first).id == id)
            || (split.second instanceof Leaf && ((Leaf) split.second).id == id)) return split;
        Split in = parentOfLeaf(split.first, id);
        return in != null ? in : parentOfLeaf(split.second, id);
    }

    /** The subtree of {@code node} holding exactly the panes {@code ids}, or null. */
    @Nullable
    private static Node subtreeOf(@NonNull Node node, @NonNull List<Long> ids) {
        List<Long> here = new ArrayList<>();
        leaves(node, here);
        if (here.size() == ids.size() && here.containsAll(ids)) return node;
        if (!(node instanceof Split)) return null;
        Split split = (Split) node;
        Node in = subtreeOf(split.first, ids);
        return in != null ? in : subtreeOf(split.second, ids);
    }

    @NonNull
    private static Node replaceNode(@NonNull Node node, @NonNull Node target, @NonNull Node with) {
        if (node == target) return with;
        if (!(node instanceof Split)) return node;
        Split split = (Split) node;
        return split.with(replaceNode(split.first, target, with), replaceNode(split.second, target, with));
    }

    /**
     * {@code id}, which {@code state} now holds wherever a returning tile lands, back at {@code slot}:
     * its own window at the same place in the row, or its side of the whole pane it shared.
     * {@code state} unchanged when the layout has changed since (another window count, the pane it
     * shared split up, gone or moved to another window).
     */
    @NonNull
    public static State restore(@NonNull State state, long id, @Nullable Slot slot, @NonNull Metrics metrics) {
        if (slot == null || state.windowOf(id) < 0) return state;
        State without = remove(state, id);
        if (slot.siblings.isEmpty()) {
            if (without.windows.size() != slot.windowCount - 1) return state;
            if (slot.windowIndex < without.windows.size()) {
                return newWindowBeside(without, without.windows.get(slot.windowIndex).panes()[0], id, true, metrics);
            }
            return newWindowBeside(without, NONE, id, false, metrics);
        }
        if (without.windows.size() != slot.windowCount || without.windowOf(slot.siblings.get(0)) != slot.windowIndex) return state;
        Window window = without.windows.get(slot.windowIndex);
        Node pane = subtreeOf(window.root, slot.siblings);
        if (pane == null) return state;
        boolean across = slot.side == SIDE_LEFT || slot.side == SIDE_RIGHT;
        boolean first = slot.side == SIDE_LEFT || slot.side == SIDE_TOP;
        Leaf moved = new Leaf(id);
        Split split = Split.even(!across ^ metrics.wide(), first ? moved : pane, first ? pane : moved);
        List<Window> windows = new ArrayList<>(without.windows);
        windows.set(slot.windowIndex, window.derive(replaceNode(window.root, pane, split), window.recent));
        return withFirst(focus(without.derive(windows, without.focused, without.first), id), metrics.shown());
    }

    /** A new full-screen window holding {@code newId}, right of the focused one (leader+Shift+Return); it takes focus. */
    @NonNull
    public static State newWindow(@NonNull State state, long newId) {
        int b = state.focused == NONE ? -1 : state.windowOf(state.focused);
        int at = b < 0 ? state.windows.size() : b + 1;
        List<Window> windows = new ArrayList<>(state.windows);
        windows.add(at, new Window(new Leaf(newId), new long[0]));
        return focus(state.derive(windows, state.focused, state.first), newId);
    }

    @NonNull
    private static Node replaceLeaf(@NonNull Node node, long id, @NonNull Node with) {
        if (node instanceof Leaf) return ((Leaf) node).id == id ? with : node;
        Split split = (Split) node;
        return split.with(replaceLeaf(split.first, id, with), replaceLeaf(split.second, id, with));
    }

    /**
     * {@code state} with window {@code index} taken out whole, its tree and name intact (a window moving
     * to another Workspace, {@link #withWindow}); {@code state} when there is no such window.
     */
    @NonNull
    public static State withoutWindow(@NonNull State state, int index) {
        if (index < 0 || index >= state.windows.size()) return state;
        List<Window> windows = new ArrayList<>(state.windows);
        Window gone = windows.remove(index);
        long focused = state.focused;
        for (long id : gone.panes()) if (id == focused) focused = NONE;
        return state.derive(windows, focused, Math.min(state.first, Math.max(0, windows.size() - 1)));
    }

    /** {@code state} with {@code window} added last, as it stood elsewhere; it takes the focus. */
    @NonNull
    public static State withWindow(@NonNull State state, @NonNull Window window) {
        List<Window> windows = new ArrayList<>(state.windows);
        windows.add(window);
        long[] ids = window.panes();
        long lead = window.recent.length > 0 ? window.recent[0] : ids.length > 0 ? ids[0] : NONE;
        State next = state.derive(windows, state.focused, state.first);
        return lead == NONE ? next : focus(next, lead);
    }

    /** {@code state} without pane {@code id}: its neighbour takes its space; an empty window goes. */
    @NonNull
    public static State remove(@NonNull State state, long id) {
        if (state.windowOf(id) < 0) return state;
        List<Window> windows = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        Map<Long, Long> keep = new HashMap<>();
        for (long w : state.panes()) if (w != id) keep.put(w, w);
        for (Window window : state.windows) {
            Node root = remap(window.root, keep, seen);
            if (root == null) continue;
            List<Long> recent = new ArrayList<>();
            for (long r : window.recent) if (r != id) recent.add(r);
            windows.add(window.derive(root, toArray(recent)));
        }
        // A pane of the window it stood in is remembered in its place.
        long other = NONE;
        for (long w : state.windows.get(state.windowOf(id)).panes()) if (w != id) { other = w; break; }
        long stand = other;
        return state.derive(windows, state.focused == id ? NONE : state.focused, t -> t == id ? stand : t);
    }

    /**
     * The pane that takes focus when pane {@code id} goes. While its window holds another, the next
     * one in it, else the one before: the window in front stays in front. The only one in its window
     * leaves it to the window visited last (the trail), else the one left of its own, else the one
     * right; there, the pane focused last in it, else its first. {@link #NONE} when {@code id} is in
     * no window, or no other pane is.
     */
    public static long landingAfterClose(@NonNull State state, long id) {
        int b = state.windowOf(id);
        if (b < 0) return NONE;
        long[] own = state.windows.get(b).panes();
        for (int i = 0; own.length > 1 && i < own.length; i++) {
            if (own[i] == id) return own[i + 1 < own.length ? i + 1 : i - 1];
        }
        for (long t : state.trail) {
            int at = state.windowOf(t);
            if (at >= 0 && at != b) return paneOf(state.windows.get(at));
        }
        if (b > 0) return paneOf(state.windows.get(b - 1));
        if (b + 1 < state.windows.size()) return paneOf(state.windows.get(b + 1));
        return NONE;
    }

    /** The pane focused last in {@code window}, else its first in fill order; {@link #NONE} for an empty one. */
    private static long paneOf(@Nullable Window window) {
        if (window == null || window.root == null) return NONE;
        for (long recent : window.recent) if (find(window.root, recent)) return recent;
        Node node = window.root;
        while (node instanceof Split) node = ((Split) node).first;
        return node instanceof Leaf ? ((Leaf) node).id : NONE;
    }

    /** Panes {@code a} and {@code b} trade places, each keeping the other's size. */
    @NonNull
    public static State swap(@NonNull State state, long a, long b) {
        if (a == b || state.windowOf(a) < 0 || state.windowOf(b) < 0) return state;
        List<Window> windows = new ArrayList<>();
        for (Window window : state.windows) {
            long[] recent = window.recent.clone();
            for (int i = 0; i < recent.length; i++) recent[i] = recent[i] == a ? b : recent[i] == b ? a : recent[i];
            windows.add(window.derive(swapLeaves(window.root, a, b), recent));
        }
        // What is remembered of the windows moves with the panes.
        return state.derive(windows, state.focused, t -> t == a ? b : t == b ? a : t);
    }

    @NonNull
    private static Node swapLeaves(@NonNull Node node, long a, long b) {
        if (node instanceof Leaf) {
            long id = ((Leaf) node).id;
            return id == a ? new Leaf(b) : id == b ? new Leaf(a) : node;
        }
        Split split = (Split) node;
        return split.with(swapLeaves(split.first, a, b), swapLeaves(split.second, a, b));
    }

    /** The edge of the split right above pane {@code id} (its own part's edge), or null for a window of one. */
    @Nullable
    private static Edge ownEdge(@NonNull State state, long id, @NonNull Metrics metrics, int axis) {
        Edge best = null;
        for (Edge e : arrange(state, metrics).edges) {
            if (!e.touches(id)) continue;
            if (axis >= 0 && e.horizontal != (axis == 1)) continue;
            if (best == null || e.path.length > best.path.length) best = e;
        }
        return best;
    }

    /**
     * The pane menu's Pane size: pane {@code id} takes {@code fraction} of its split (a third,
     * a half, two thirds), home moving there and pushes undone; full ({@code fraction} 1 or more)
     * takes all its neighbour can give, or pushes it aside, keeping {@link #KEEP_VISIBLE_DP} of it in view.
     */
    @NonNull
    public static State withSize(@NonNull State state, long id, float fraction, @NonNull Metrics metrics) {
        Edge edge = ownEdge(state, id, metrics, -1);
        if (edge == null) return state;
        boolean first = edge.onFirstSide(id);
        if (fraction >= 1f) {
            Drag drag = new Drag(state, edge, first, metrics);
            return drag.to(first ? drag.maxTravel() : drag.minTravel());
        }
        Split split = splitAt(state.windows.get(edge.window).root, edge.path);
        if (split == null) return state;
        float f = Math.max(0.05f, Math.min(0.95f, fraction));
        return withSplit(state, edge, split.withPush(first ? f : 1f - f, 0f, 0f, false));
    }

    /**
     * A resize key: pane {@code id}'s own edge across {@code sideways} (its width) or not (its
     * height) moves {@code growPx}, trading or pushing as a drag does, or smaller when negative. The
     * same state when it has no such edge.
     */
    @NonNull
    public static State nudge(@NonNull State state, long id, boolean sideways, float growPx, @NonNull Metrics metrics) {
        Edge edge = ownEdge(state, id, metrics, sideways ? 0 : 1);
        if (edge == null) return state;
        boolean first = edge.onFirstSide(id);
        return new Drag(state, edge, first, metrics).to(first ? growPx : -growPx);
    }

    // ---- layout --------------------------------------------------------------------------------------

    /** {@code state} laid out in {@code metrics}' room: the view rests on whole windows, the focused one shown. */
    @NonNull
    public static Arranged arrange(@NonNull State state, @NonNull Metrics metrics) {
        int shown = metrics.shown();
        State s = withFirst(state, shown);
        float windowWidth = metrics.windowWidth();
        float windowGap = metrics.windowGap();
        boolean turned = metrics.wide();
        List<Placed> placed = new ArrayList<>();
        List<Box> boxes = new ArrayList<>();
        List<Edge> edges = new ArrayList<>();
        for (int i = 0; i < s.windows.size(); i++) {
            float left = i * (windowWidth + windowGap);
            float l = left;
            float t = 0f;
            float r = left + windowWidth;
            float b = metrics.height;
            if (metrics.bares(s.windows.get(i))) {
                float[] bleed = metrics.bleed;
                l -= bleed[0];
                t -= bleed[1];
                r += bleed[2];
                b += bleed[3];
            }
            Box box = new Box(l, t, r, b, left);
            int from = placed.size();
            lay(s.windows.get(i).root, i, new int[0], l, t, r, b, box, true, turned, false, metrics, placed, edges);
            float sideLeft = metrics.sideLeft;
            float sideRight = metrics.sideRight;
            if (sideLeft + sideRight > 0f) {
                for (int k = from; k < placed.size(); k++) placed.set(k, placed.get(k).reaching(l, r, sideLeft, sideRight));
                box = new Box(l - sideLeft, t, r + sideRight, b, left);
            }
            boxes.add(box);
        }
        int n = s.windows.size();
        float strip = n == 0 ? 0f : n * windowWidth + (n - 1) * windowGap;
        return new Arranged(placed, boxes, edges, s.first * (windowWidth + windowGap), strip, shown);
    }

    /**
     * Which of {@code state}'s windows go bare in {@code metrics} ({@link Metrics#withBare}), by
     * index: those of one tile (a tab group alone is one, and goes by its shown tab) while single
     * windows are bare, less the panes that keep their frame.
     */
    @NonNull
    public static boolean[] bareWindows(@NonNull State state, @NonNull Metrics metrics) {
        boolean[] out = new boolean[state.windows.size()];
        for (int i = 0; i < out.length; i++) out[i] = metrics.bares(state.windows.get(i));
        return out;
    }

    /**
     * {@code layout} folded ({@link KeyboardFold}): each pane has the room to itself, whatever
     * its window holds. A bare one ({@link Metrics#baresAlone}) reaches the screen's sides and up
     * under the top row, as one alone in its window does, and {@code below} further down, under the
     * capsules' row. One that keeps its frame stands as it is.
     */
    @NonNull
    public static ScrollingLayoutPolicy.Layout bareOverFold(@NonNull ScrollingLayoutPolicy.Layout layout,
                                                            @NonNull Metrics metrics, float below) {
        float[] bleed = metrics.bleed;
        if (bleed == null) return layout;
        List<ScrollingLayoutPolicy.Placement> placements = new ArrayList<>(layout.placements.size());
        boolean changed = false;
        for (ScrollingLayoutPolicy.Placement p : layout.placements) {
            if (p.column >= 0 && metrics.baresAlone(p.paneId)) {
                placements.add(p.at(p.left - bleed[0], p.top - bleed[1], p.right + bleed[2],
                    p.bottom + Math.max(0f, below)));
                changed = true;
            } else {
                placements.add(p);
            }
        }
        return changed ? new ScrollingLayoutPolicy.Layout(placements, layout.stripWidth) : layout;
    }

    /**
     * {@code layout} shortened over the keyboard ({@link KeyboardFold}, each top and bottom times
     * {@code k}) with each bare window's pane ({@code bare}, by window index) reaching up under the
     * top row as at rest: shortening scaled its reach above the room with the room, which took its
     * grid and title line down from the top. Its bottom ends where the keyboard's room ends, as
     * folded ({@link #bareOverFold}), or {@code below} further down, no further than at rest. A bare
     * window holds one tile, so no pane in it is pushed.
     */
    @NonNull
    public static ScrollingLayoutPolicy.Layout bareOverShorten(@NonNull ScrollingLayoutPolicy.Layout layout,
                                                               @NonNull boolean[] bare, @NonNull Metrics metrics,
                                                               float k, float below) {
        float[] bleed = metrics.bleed;
        if (bleed == null) return layout;
        List<ScrollingLayoutPolicy.Placement> placements = new ArrayList<>(layout.placements.size());
        boolean changed = false;
        for (ScrollingLayoutPolicy.Placement p : layout.placements) {
            if (p.column >= 0 && p.column < bare.length && bare[p.column]) {
                placements.add(p.at(p.left,
                    p.top + bleed[1] * k - bleed[1], p.right,
                    p.bottom - bleed[3] * k + Math.min(bleed[3], Math.max(0f, below))));
                changed = true;
            } else {
                placements.add(p);
            }
        }
        return changed ? new ScrollingLayoutPolicy.Layout(placements, layout.stripWidth) : layout;
    }

    /**
     * {@code layout}, a lone pane lifted clear of the keyboard ({@link KeyboardRoom}), with its bottom
     * {@code below} further down when its window is bare ({@code bare}, by window index), no further
     * than at rest.
     */
    @NonNull
    static ScrollingLayoutPolicy.Layout bareOverLift(@NonNull ScrollingLayoutPolicy.Layout layout,
                                                     @NonNull boolean[] bare, @NonNull Metrics metrics, float below) {
        float[] bleed = metrics.bleed;
        if (bleed == null || below <= 0f) return layout;
        List<ScrollingLayoutPolicy.Placement> placements = new ArrayList<>(layout.placements.size());
        for (ScrollingLayoutPolicy.Placement p : layout.placements) {
            boolean reaches = p.column >= 0 && p.column < bare.length && bare[p.column];
            placements.add(!reaches ? p : p.at(p.left, p.top, p.right,
                p.bottom + Math.min(bleed[3], below)));
        }
        return new ScrollingLayoutPolicy.Layout(placements, layout.stripWidth);
    }

    private static void lay(@NonNull Node node, int window, @NonNull int[] path, float l, float t, float r, float b,
                            @NonNull Box outer, boolean whole, boolean turned, boolean atHome, @NonNull Metrics m, @NonNull List<Placed> placed,
                            @NonNull List<Edge> edges) {
        if (node instanceof Leaf) {
            placed.add(new Placed(((Leaf) node).id, window, l, t, r, b, outer));
            return;
        }
        Split split = (Split) node;
        // What is pushed inside this part stays in it: its panes and gaps are cut at its edges.
        Box clip = outer.meet(l, t, r, b);
        boolean screenRows = split.rows ^ turned;
        float extent = screenRows ? b - t : r - l;
        float avail = Math.max(0f, extent - m.gap);
        float home1 = split.share * avail;
        float home2 = avail - home1;
        float keep = KEEP_VISIBLE_DP * m.density;
        float grow1 = atHome ? 0f : Math.min(split.grow1, Math.max(0f, home2 - keep));
        float grow2 = atHome ? 0f : Math.min(split.grow2, Math.max(0f, home1 - keep));
        // With the phone turned the edge may trade: what is pushed is fitted while it does, and stands again after.
        if (!m.fits && grow1 + grow2 > 0f && m.trades(path, whole && !screenRows)) {
            home1 = avail * (home1 + grow1) / (avail + grow1 + grow2);
            home2 = avail - home1;
            grow1 = 0f;
            grow2 = 0f;
        }
        float s1 = home1 + grow1;
        float s2 = home2 + grow2;
        float start = (screenRows ? t : l) - (split.anchorEnd ? grow1 + grow2 : 0f);
        int[] p1 = append(path, 0);
        int[] p2 = append(path, 1);
        if (screenRows) {
            lay(split.first, window, p1, l, start, r, start + s1, clip, whole, turned, atHome, m, placed, edges);
            lay(split.second, window, p2, l, start + s1 + m.gap, r, start + s1 + m.gap + s2, clip, whole, turned, atHome, m, placed,
                edges);
            edges.add(new Edge(window, path, true, l, start + s1, r, start + s1 + m.gap, grow1 + grow2 == 0f,
                idsOf(split.first), idsOf(split.second), extent, s1, s2, false, clip));
        } else {
            lay(split.first, window, p1, start, t, start + s1, b, clip, false, turned, atHome, m, placed, edges);
            lay(split.second, window, p2, start + s1 + m.gap, t, start + s1 + m.gap + s2, b, clip, false, turned, atHome, m, placed,
                edges);
            edges.add(new Edge(window, path, false, start + s1, t, start + s1 + m.gap, b, grow1 + grow2 == 0f,
                idsOf(split.first), idsOf(split.second), extent, s1, s2, whole, clip));
        }
    }

    // ---- push --------------------------------------------------------------------------------------

    /** The edge between panes {@code a} and {@code b} of one window (the split that parts them); null if none. */
    @Nullable
    public static Edge edgeBetween(@NonNull State state, long a, long b, @NonNull Metrics metrics) {
        Edge best = null;
        for (Edge e : arrange(state, metrics).edges) {
            boolean parts = e.onFirstSide(a) && contains(e.secondIds, b) || e.onFirstSide(b) && contains(e.secondIds, a);
            if (parts && (best == null || e.path.length > best.path.length)) best = e;
        }
        return best;
    }

    /** A drag on an edge, under way: {@link #to} gives the state for the finger's travel so far. */
    public static final class Drag {
        @NonNull private final State mStart;
        @NonNull private final Edge mEdge;
        private final boolean mFirst;
        @NonNull private final Metrics mMetrics;

        Drag(@NonNull State start, @NonNull Edge edge, boolean first, @NonNull Metrics metrics) {
            mStart = start;
            mEdge = edge;
            mFirst = first;
            mMetrics = metrics;
        }

        /** Whether the pane that changes is the first (left or top) part. */
        public boolean anchorsFirst() {
            return mFirst;
        }

        private boolean trades() {
            return mMetrics.trades(mEdge);
        }

        /** The least travel (back, zero or negative) and the most (on) the drag can make. */
        public float minTravel() {
            float[] r = range();
            return Math.min(0f, mFirst ? r[0] - mEdge.size1 : mEdge.size2 - r[1]);
        }

        public float maxTravel() {
            float[] r = range();
            return Math.max(0f, mFirst ? r[1] - mEdge.size1 : mEdge.size2 - r[0]);
        }

        /** The travel at which the anchored part stands at its home. */
        public float homeTravel() {
            Split split = splitAt(mStart.windows.get(mEdge.window).root, mEdge.path);
            if (split == null) return 0f;
            // A trade has no home to go back to but where it began.
            if (trades()) return 0f;
            float avail = Math.max(0f, mEdge.extent - mMetrics.gap);
            float home1 = split.share * avail;
            return mFirst ? home1 - mEdge.size1 : mEdge.size2 - (avail - home1);
        }

        /** The anchored part's least and most size, px. */
        @NonNull
        private float[] range() {
            float avail = Math.max(0f, mEdge.extent - mMetrics.gap);
            if (trades()) {
                float[] first = tradeRange(avail);
                return mFirst ? first : new float[] {avail - first[1], avail - first[0]};
            }
            float keep = KEEP_VISIBLE_DP * mMetrics.density;
            float least = Math.min(Math.max(mEdge.horizontal ? mMetrics.minHeight : mMetrics.minWidth,
                LEAST_PANE_DP * mMetrics.density), avail / 2f);
            return new float[] {least, Math.max(least, avail - keep)};
        }

        /** The first side's least and most size in a trade: each side keeps room for its panes, or what it has when that is less. */
        @NonNull
        private float[] tradeRange(float avail) {
            Split split = splitAt(mStart.windows.get(mEdge.window).root, mEdge.path);
            if (split == null) return new float[] {mEdge.size1, mEdge.size1};
            boolean turned = split.rows ^ mEdge.horizontal;
            float least1 = leastOf(split.first, turned, mEdge.horizontal, mMetrics);
            float least2 = leastOf(split.second, turned, mEdge.horizontal, mMetrics);
            float claim = least1 + least2 <= 0f ? 1f : Math.min(1f, TRADE_CLAIM * avail / (least1 + least2));
            float now = mEdge.size1;
            return new float[] {Math.min(now, least1 * claim), Math.max(now, avail - least2 * claim)};
        }

        @NonNull
        public Edge edge() {
            return mEdge;
        }

        /**
         * The state for a finger {@code travel} px along the edge's axis from where it went down
         * (right or down positive). A trade moves the space from one side to the other. A push: the
         * anchored part grows outward, comes back to home, or past
         * home shrinks while its neighbours grow and home moves.
         */
        @NonNull
        public State to(float travel) {
            Split split = splitAt(mStart.windows.get(mEdge.window).root, mEdge.path);
            if (split == null) return mStart;
            float avail = Math.max(0f, mEdge.extent - mMetrics.gap);
            float home1 = split.share * avail;
            if (trades()) {
                if (avail <= 0f) return mStart;
                float[] r = tradeRange(avail);
                // From what shows: a push held while the phone is turned is fitted there ({@link #lay}).
                float size = Math.max(r[0], Math.min(r[1], mEdge.size1 + travel));
                // At its stop, or not moved: nothing changes, and a size step that would do nothing is not offered.
                if (Math.abs(size - mEdge.size1) < 0.01f) return mStart;
                return withSplit(mStart, mEdge, split.withPush(size / avail, 0f, 0f, false));
            }
            float home2 = avail - home1;
            float keep = KEEP_VISIBLE_DP * mMetrics.density;
            float least = Math.max(mEdge.horizontal ? mMetrics.minHeight : mMetrics.minWidth,
                LEAST_PANE_DP * mMetrics.density);
            least = Math.min(least, avail / 2f);
            Split moved;
            if (mFirst) {
                float s1 = Math.max(least, Math.min(avail - keep, mEdge.size1 + travel));
                moved = s1 >= home1 - EPS
                    ? split.withPush(split.share, s1 - home1, split.grow2, false)
                    : split.withPush(avail <= 0f ? split.share : s1 / avail, 0f, 0f, false);
            } else {
                float s2 = Math.max(least, Math.min(avail - keep, mEdge.size2 - travel));
                moved = s2 >= home2 - EPS
                    ? split.withPush(split.share, split.grow1, s2 - home2, true)
                    : split.withPush(avail <= 0f ? split.share : 1f - s2 / avail, 0f, 0f, true);
            }
            return withSplit(mStart, mEdge, moved);
        }
    }

    /**
     * A drag beginning on {@code edge}: {@code firstMove} is the sign of the finger's first
     * movement along the edge's axis (positive right or down), so the part behind the finger, the
     * one the finger moves away from, is the one that changes for the whole drag. An edge whose
     * split already carries a push is the exception: a later drag carries on with the pushed
     * pane whichever way the finger first moves, so it undoes the push, reaches home and then
     * shrinks that pane, as one long drag would.
     */
    @NonNull
    public static Drag beginDrag(@NonNull State state, @NonNull Edge edge, int firstMove, @NonNull Metrics metrics) {
        boolean first = firstMove > 0;
        Split split = edge.window < state.windows.size() ? splitAt(state.windows.get(edge.window).root, edge.path) : null;
        if (split != null && split.grow1 + split.grow2 > 0f) {
            first = split.grow1 > 0f && (split.grow2 <= 0f || !split.anchorEnd);
        }
        return new Drag(state, edge, first, metrics);
    }

    /**
     * The least {@code node} may be along an axis ({@code rows}: its height) in a trade: its panes'
     * least sizes, those one after another along it keeping their shares.
     */
    private static float leastOf(@NonNull Node node, boolean turned, boolean rows, @NonNull Metrics m) {
        if (node instanceof Leaf) {
            return Math.max(rows ? m.minHeight : m.minWidth * TRADE_WIDTH, LEAST_PANE_DP * m.density);
        }
        Split split = (Split) node;
        float first = leastOf(split.first, turned, rows, m);
        float second = leastOf(split.second, turned, rows, m);
        if ((split.rows ^ turned) != rows) return Math.max(first, second);
        return Math.max(first / split.share, second / (1f - split.share)) + m.gap;
    }

    /** A double tap on {@code edge}'s handle: its pushes are undone, home stays where it is. */
    @NonNull
    public static State unpush(@NonNull State state, @Nullable Edge edge) {
        if (edge == null || edge.window >= state.windows.size()) return state;
        Split split = splitAt(state.windows.get(edge.window).root, edge.path);
        if (split == null) return state;
        return withSplit(state, edge, split.withPush(split.share, 0f, 0f, false));
    }

    /**
     * {@code state} with no push left, for a Workspace whose Fit panes is on: each pushed split
     * takes its parts' sizes as they stand and scales them to the room it has, home moving there, so
     * nothing reaches past its part and a pane made bigger stays the bigger one. {@code state} itself
     * when there is nothing to fit, and with the switch off, where {@link #lay} fits a push only for
     * as long as its edge trades.
     */
    @NonNull
    public static State fit(@NonNull State state, @NonNull Metrics metrics) {
        if (!metrics.fits) return state;
        boolean pushed = false;
        for (Window window : state.windows) pushed |= pushed(window.root);
        if (!pushed) return state;
        State out = state;
        for (Edge edge : arrange(state, metrics).edges) {
            if (edge.atHome) continue;
            Split split = splitAt(out.windows.get(edge.window).root, edge.path);
            float sizes = edge.size1 + edge.size2;
            if (split == null || sizes <= 0f) continue;
            out = withSplit(out, edge, split.withPush(edge.size1 / sizes, 0f, 0f, false));
        }
        return out;
    }

    private static boolean pushed(@NonNull Node node) {
        if (node instanceof Leaf) return false;
        Split split = (Split) node;
        return split.grow1 + split.grow2 > 0f || pushed(split.first) || pushed(split.second);
    }

    @NonNull
    private static State withSplit(@NonNull State state, @NonNull Edge edge, @NonNull Split split) {
        Window window = state.windows.get(edge.window);
        List<Window> windows = new ArrayList<>(state.windows);
        windows.set(edge.window, window.derive(replaceAt(window.root, edge.path, 0, split), window.recent));
        return state.derive(windows, state.focused, state.first);
    }

    @Nullable
    private static Split splitAt(@NonNull Node node, @NonNull int[] path) {
        Node at = node;
        for (int step : path) {
            if (!(at instanceof Split)) return null;
            at = step == 0 ? ((Split) at).first : ((Split) at).second;
        }
        return at instanceof Split ? (Split) at : null;
    }

    @NonNull
    private static Node replaceAt(@NonNull Node node, @NonNull int[] path, int depth, @NonNull Node with) {
        if (depth == path.length) return with;
        if (!(node instanceof Split)) return node;
        Split split = (Split) node;
        return path[depth] == 0 ? split.with(replaceAt(split.first, path, depth + 1, with), split.second)
            : split.with(split.first, replaceAt(split.second, path, depth + 1, with));
    }

    // ---- navigation ----------------------------------------------------------------------------------

    /**
     * The pane a move {@code direction} from {@code id} goes to, read off the layout at home (its
     * shape, never the current sizes): the neighbour inside the window; left or right at the window's edge,
     * the next window's pane on that side; {@link #EDGE} past the window's top or bottom and past the
     * first and last window ({@link Beyond} says what lies there); {@link #NONE} for a pane outside the
     * windows (a Float). Of two candidates, the one focused last in that window; on a first visit, the top
     * one entering from the side and the bottom left one going down.
     */
    public static long neighbour(@NonNull State state, long id, int direction, @NonNull Metrics metrics) {
        int b = state.windowOf(id);
        if (b < 0) return NONE;
        Map<Long, Placed> home = homeOf(state, metrics);
        Placed from = home.get(id);
        List<Placed> candidates = new ArrayList<>();
        for (Placed p : home.values()) {
            if (p.window != b || p.id == id) continue;
            if (adjacent(from, p, direction, metrics.gap)) candidates.add(p);
        }
        if (!candidates.isEmpty()) return pick(state.windows.get(b), candidates, direction == DOWN);
        if (direction == UP || direction == DOWN) return EDGE;
        int next = direction == RIGHT ? b + 1 : b - 1;
        if (next < 0 || next >= state.windows.size()) return EDGE;
        Box box = null;
        List<Placed> side = new ArrayList<>();
        for (Placed p : home.values()) if (p.window == next) side.add(p);
        float edge = Float.NaN;
        for (Placed p : side) {
            float x = direction == RIGHT ? p.left : p.right;
            if (Float.isNaN(edge) || (direction == RIGHT ? x < edge : x > edge)) edge = x;
        }
        candidates.clear();
        for (Placed p : side) if (Math.abs((direction == RIGHT ? p.left : p.right) - edge) <= EPS) candidates.add(p);
        return pick(state.windows.get(next), candidates, false);
    }

    /**
     * The pane a row swipe from {@code id} lands on: in the window {@code step} places from its own
     * (-1 left, 1 right), the one focused last there, else its first in fill order. {@link #EDGE}
     * past the first or last window (no wrap), {@link #NONE} for a pane outside the windows (a Float). The view
     * rests on whole windows, so one window is the whole step; focus there scrolls the row as any focus
     * does ({@link #focus}, the shown windows following it). Allocation-free.
     */
    public static long windowStep(@NonNull State state, long id, int step) {
        int b = state.windowOf(id);
        if (b < 0 || step == 0) return NONE;
        int next = b + (step < 0 ? -1 : 1);
        if (next < 0 || next >= state.windows.size()) return EDGE;
        Window window = state.windows.get(next);
        // A window caught empty mid-change steps nowhere rather than failing under the finger.
        return paneOf(window);
    }

    private static long pick(@NonNull Window window, @NonNull List<Placed> candidates, boolean bottomLeft) {
        for (long recent : window.recent) for (Placed p : candidates) if (p.id == recent) return p.id;
        Placed best = null;
        for (Placed p : candidates) {
            if (best == null) best = p;
            else if (bottomLeft ? p.left < best.left - EPS || Math.abs(p.left - best.left) <= EPS && p.top < best.top
                : p.top < best.top - EPS || Math.abs(p.top - best.top) <= EPS && p.left < best.left) best = p;
        }
        return best == null ? NONE : best.id;
    }

    private static boolean adjacent(@NonNull Placed from, @NonNull Placed p, int direction, float gap) {
        float reach = gap + 2f * EPS;
        boolean overlapX = p.left < from.right - EPS && p.right > from.left + EPS;
        boolean overlapY = p.top < from.bottom - EPS && p.bottom > from.top + EPS;
        switch (direction) {
            case RIGHT: return overlapY && p.left >= from.right - EPS && p.left - from.right <= reach;
            case LEFT: return overlapY && p.right <= from.left + EPS && from.left - p.right <= reach;
            case DOWN: return overlapX && p.top >= from.bottom - EPS && p.top - from.bottom <= reach;
            case UP: return overlapX && p.bottom <= from.top + EPS && from.top - p.bottom <= reach;
            default: return false;
        }
    }

    /** Every pane's rectangle at home: the layout with no push anywhere. */
    @NonNull
    private static Map<Long, Placed> homeOf(@NonNull State state, @NonNull Metrics metrics) {
        float windowWidth = metrics.windowWidth();
        boolean turned = metrics.wide();
        List<Placed> placed = new ArrayList<>();
        List<Edge> edges = new ArrayList<>();
        for (int i = 0; i < state.windows.size(); i++) {
            float left = i * (windowWidth + metrics.windowGap());
            lay(state.windows.get(i).root, i, new int[0], left, 0f, left + windowWidth, metrics.height,
                new Box(left, 0f, left + windowWidth, metrics.height), true, turned, true, metrics, placed, edges);
        }
        Map<Long, Placed> out = new HashMap<>();
        for (Placed p : placed) out.put(p.id, p);
        return out;
    }

    // ---- the bar's miniatures ------------------------------------------------------------------------

    /**
     * One window as the Workspace bar draws its miniature: its panes in fill order and each one's
     * pane at home, as fractions of the window ({@code panes}: left, top, right, bottom per window),
     * and the window's width over its height.
     */
    public static final class Shape {
        @NonNull public final long[] ids;
        @NonNull public final float[] panes;
        public final float aspect;
        /** The pane a move into the window lands on: the one focused there last, else its first. */
        public final long lead;
        /**
         * Per pane, its part of the split it sits in (the one {@link #withSize} sets), at home; 1
         * for a window of one. Empty when unknown (a miniature drawn without a tree).
         */
        @NonNull public final float[] shares;
        /** The name the user gave this window, or null for none. */
        @Nullable public final String name;

        public Shape(@NonNull long[] ids, @NonNull float[] panes, float aspect) {
            this(ids, panes, aspect, ids.length == 0 ? NONE : ids[0]);
        }

        public Shape(@NonNull long[] ids, @NonNull float[] panes, float aspect, long lead) {
            this(ids, panes, aspect, lead, new float[0]);
        }

        public Shape(@NonNull long[] ids, @NonNull float[] panes, float aspect, long lead, @NonNull float[] shares) {
            this(ids, panes, aspect, lead, shares, null);
        }

        public Shape(@NonNull long[] ids, @NonNull float[] panes, float aspect, long lead, @NonNull float[] shares,
                     @Nullable String name) {
            this.name = name;
            this.shares = shares;
            this.ids = ids;
            this.panes = panes;
            this.aspect = aspect;
            this.lead = lead;
        }

        /** Whether window {@code id} has a pane in this window. */
        public boolean holds(long id) {
            for (long w : ids) if (w == id) return true;
            return false;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Shape)) return false;
            Shape that = (Shape) o;
            return java.util.Arrays.equals(ids, that.ids) && java.util.Arrays.equals(panes, that.panes)
                && aspect == that.aspect && lead == that.lead && java.util.Arrays.equals(shares, that.shares)
                && java.util.Objects.equals(name, that.name);
        }

        @Override
        public int hashCode() {
            return 31 * java.util.Arrays.hashCode(ids) + java.util.Arrays.hashCode(panes);
        }
    }

    /**
     * {@code state} with window {@code window} named {@code name} (blank for none): a window's name in
     * user words, which its Dock mark and Overview card say. The state itself when no window is there.
     */
    @NonNull
    public static State named(@NonNull State state, int window, @Nullable String name) {
        if (window < 0 || window >= state.windows.size()) return state;
        List<Window> windows = new ArrayList<>(state.windows);
        Window old = windows.get(window);
        windows.set(window, new Window(old.root, old.recent, name));
        return state.derive(windows, state.focused, state.first);
    }

    /** Every window's miniature: its real shape at home, never its pushes (spec "The Workspace bar"). */
    @NonNull
    public static List<Shape> shapes(@NonNull State state, @NonNull Metrics metrics) {
        Map<Long, Placed> home = homeOf(state, metrics);
        float windowWidth = Math.max(1f, metrics.windowWidth());
        float height = Math.max(1f, metrics.height);
        List<Shape> out = new ArrayList<>(state.windows.size());
        for (int b = 0; b < state.windows.size(); b++) {
            long[] ids = state.windows.get(b).panes();
            float left = b * (windowWidth + metrics.windowGap());
            float[] panes = new float[ids.length * 4];
            for (int i = 0; i < ids.length; i++) {
                Placed p = home.get(ids[i]);
                if (p == null) continue;
                panes[i * 4] = (p.left - left) / windowWidth;
                panes[i * 4 + 1] = p.top / height;
                panes[i * 4 + 2] = (p.right - left) / windowWidth;
                panes[i * 4 + 3] = p.bottom / height;
            }
            long[] recent = state.windows.get(b).recent;
            float[] shares = new float[ids.length];
            java.util.Arrays.fill(shares, 1f);
            sharesInto(state.windows.get(b).root, ids, shares);
            out.add(new Shape(ids, panes, windowWidth / height,
                recent.length > 0 ? recent[0] : ids.length > 0 ? ids[0] : NONE, shares, state.windows.get(b).name));
        }
        return out;
    }

    /** Writes each leaf's share of its own split (first part {@code share}, second the rest) into {@code out} by {@code ids}' order. */
    private static void sharesInto(@NonNull Node node, @NonNull long[] ids, @NonNull float[] out) {
        if (!(node instanceof Split)) return;
        Split split = (Split) node;
        if (split.first instanceof Leaf) setShare(ids, out, ((Leaf) split.first).id, split.share);
        if (split.second instanceof Leaf) setShare(ids, out, ((Leaf) split.second).id, 1f - split.share);
        sharesInto(split.first, ids, out);
        sharesInto(split.second, ids, out);
    }

    private static void setShare(@NonNull long[] ids, @NonNull float[] out, long id, float share) {
        for (int i = 0; i < ids.length; i++) if (ids[i] == id) out[i] = share;
    }

    /** Builds a picture of a window from its tree: a leaf per pane, a split per pair of parts. */
    public interface Folder<T> {
        @NonNull T leaf(long id);

        /** {@code sideBySide} parts (first on the left) or stacked (first on top), at home {@code share} for the first. */
        @NonNull T split(boolean sideBySide, float share, @NonNull T first, @NonNull T second);
    }

    /** Each window of {@code state}, left to right, folded by {@code folder} in its portrait form at home. */
    @NonNull
    public static <T> List<T> fold(@NonNull State state, @NonNull Folder<T> folder) {
        List<T> out = new ArrayList<>(state.windows.size());
        for (Window window : state.windows) out.add(fold(window.root, folder));
        return out;
    }

    @NonNull
    private static <T> T fold(@NonNull Node node, @NonNull Folder<T> folder) {
        if (node instanceof Leaf) return folder.leaf(((Leaf) node).id);
        Split split = (Split) node;
        return folder.split(!split.rows, split.share, fold(split.first, folder), fold(split.second, folder));
    }

    // ---- the saved form ------------------------------------------------------------------------------

    /** {@code state}'s windows, splits, homes and pushes as the Workspace's saved layout state. */
    @NonNull
    public static String encode(@NonNull State state) {
        try {
            JSONObject json = new JSONObject();
            JSONArray windows = new JSONArray();
            for (Window window : state.windows) {
                JSONObject tree = (JSONObject) encode(window.root);
                if (window.name != null) tree.put("name", window.name);
                if (window.recent.length > 0) {
                    // Which of its panes each window had focused last, most recent first.
                    JSONArray seen = new JSONArray();
                    for (long id : window.recent) seen.put(id);
                    tree.put("seen", seen);
                }
                windows.put(tree);
            }
            json.put("bays", windows); // the stored key keeps the old word
            json.put("first", state.first);
            return json.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    @NonNull
    private static Object encode(@NonNull Node node) throws JSONException {
        JSONObject json = new JSONObject();
        if (node instanceof Leaf) {
            json.put("w", ((Leaf) node).id);
            return json;
        }
        Split split = (Split) node;
        json.put("rows", split.rows);
        json.put("share", (double) split.share);
        if (split.grow1 > 0f) json.put("grow1", (double) split.grow1);
        if (split.grow2 > 0f) json.put("grow2", (double) split.grow2);
        if (split.anchorEnd) json.put("end", true);
        json.put("a", encode(split.first));
        json.put("b", encode(split.second));
        return json;
    }

    /**
     * A state read back from {@link #encode}'s form, or from the columns form before windows (each
     * column becomes a window, a stacked column two rows), to pass to {@link #sync} as the state
     * before, each window with the panes it had focused last. No focus is kept. Null for anything
     * unreadable.
     */
    @Nullable
    public static State decode(@Nullable String saved) {
        if (saved == null || saved.isEmpty()) return null;
        try {
            JSONObject json = new JSONObject(saved);
            List<Window> windows = new ArrayList<>();
            JSONArray array = json.optJSONArray("bays");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    JSONObject tree = array.optJSONObject(i);
                    Node root = decode(tree);
                    if (root == null) continue;
                    JSONArray seen = tree.optJSONArray("seen");
                    long[] recent = new long[seen == null ? 0 : seen.length()];
                    for (int k = 0; k < recent.length; k++) recent[k] = seen.optLong(k, NONE);
                    windows.add(new Window(root, recent, tree.optString("name", null)));
                }
                return new State(windows, NONE, json.optInt("first", 0));
            }
            JSONArray columns = json.optJSONArray("columns");
            if (columns == null) return null;
            for (int i = 0; i < columns.length(); i++) {
                JSONObject c = columns.optJSONObject(i);
                JSONArray panes = c == null ? null : c.optJSONArray("windows");
                if (panes == null || panes.length() == 0) continue;
                Node root = new Leaf(panes.optLong(0, NONE));
                if (panes.length() > 1) {
                    float top = (float) c.optDouble("top", 0.5d);
                    root = new Split(true, top, 0f, 0f, false, root, new Leaf(panes.optLong(1, NONE)));
                }
                windows.add(new Window(root, new long[0]));
            }
            return new State(windows, NONE, 0);
        } catch (JSONException e) {
            return null;
        }
    }

    @Nullable
    private static Node decode(@Nullable JSONObject json) {
        if (json == null) return null;
        if (json.has("w")) return new Leaf(json.optLong("w", NONE));
        Node first = decode(json.optJSONObject("a"));
        Node second = decode(json.optJSONObject("b"));
        if (first == null) return second;
        if (second == null) return first;
        return new Split(json.optBoolean("rows", true), (float) json.optDouble("share", 0.5d),
            (float) json.optDouble("grow1", 0d), (float) json.optDouble("grow2", 0d), json.optBoolean("end", false),
            first, second);
    }

    // ---- tree helpers --------------------------------------------------------------------------------

    static boolean find(@NonNull Node node, long id) {
        if (node instanceof Leaf) return ((Leaf) node).id == id;
        Split split = (Split) node;
        return find(split.first, id) || find(split.second, id);
    }

    static int countLeaves(@NonNull Node node) {
        if (node instanceof Leaf) return 1;
        Split split = (Split) node;
        return countLeaves(split.first) + countLeaves(split.second);
    }

    private static void leaves(@NonNull Node node, @NonNull List<Long> out) {
        if (node instanceof Leaf) {
            out.add(((Leaf) node).id);
            return;
        }
        Split split = (Split) node;
        leaves(split.first, out);
        leaves(split.second, out);
    }

    @NonNull
    private static long[] idsOf(@NonNull Node node) {
        List<Long> ids = new ArrayList<>();
        leaves(node, ids);
        return toArray(ids);
    }

    @NonNull
    private static long[] toArray(@NonNull List<Long> ids) {
        long[] out = new long[ids.size()];
        for (int i = 0; i < out.length; i++) out[i] = ids.get(i);
        return out;
    }

    private static boolean contains(@NonNull long[] ids, long id) {
        for (long w : ids) if (w == id) return true;
        return false;
    }

    @NonNull
    private static int[] append(@NonNull int[] path, int step) {
        int[] out = java.util.Arrays.copyOf(path, path.length + 1);
        out[path.length] = step;
        return out;
    }
}
