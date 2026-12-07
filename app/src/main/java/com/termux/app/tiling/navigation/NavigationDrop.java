package com.termux.app.tiling.navigation;

import androidx.annotation.NonNull;

import com.termux.app.tiling.TilingStack;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Where a window carried in navigation mode lands (#433; spec "Moving around", ADR 0045 §2 with
 * ADR 0048's bays): dropped on another window's left, right, top or bottom half it takes that side
 * (that window's pane splits); in its centre it joins it as a tab; in a gap between bays it becomes
 * a bay of its own there. A place with no windows takes it as its first.
 *
 * <p>Read from the page under the finger: its windows where they stand on its strip
 * ({@link Tile}, {@code column} being the bay), in the strip's coordinates, and the room it shows.
 * The band along each bay's edge, {@code catchPx} into the windows beside it, is the gap. Each
 * answer carries what glows while the finger is
 * there: the whole target window for its centre, a band {@link #EDGE_BAND} of the window deep
 * along an edge, the gap's band for a gap. A drop that would leave everything as it stands is {@link Type#NONE}.
 *
 * <p>Pure: no Android views.
 */
public final class NavigationDrop {

    private NavigationDrop() {}

    /** No window: a drop into a place with none. */
    public static final long NO_WINDOW = -1L;

    /** The share of a window's half-width and half-height around its middle that is its centre. */
    public static final float CENTRE = 0.4f;

    /** How deep an edge's glow reaches into the target window: a third of its width or height. */
    public static final float EDGE_BAND = 1f / 3f;

    /** What a drop does. */
    public enum Type {
        /** Nothing changes. */
        NONE,
        /** It takes {@link Drop#side} of {@link Drop#targetId}. */
        SIDE,
        /** It joins {@link Drop#targetId}'s tile as a tab. */
        TAB,
        /**
         * It becomes a bay of its own on {@link Drop#side} (left or right) of {@link Drop#targetId}'s
         * bay; with {@link #NO_WINDOW} the place's first.
         */
        COLUMN
    }

    /** A side of a window. */
    public enum Side { LEFT, TOP, RIGHT, BOTTOM }

    /** One window where it stands on its page's strip. */
    public static final class Tile {
        public final long windowId;
        /** Its bay in the row. */
        public final int column;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;

        public Tile(long windowId, int column, float left, float top, float right, float bottom) {
            this.windowId = windowId;
            this.column = column;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
    }

    /** What a drop does, and what is lit while the finger is there, in the strip's coordinates. */
    public static final class Drop {
        @NonNull public final Type type;
        public final long targetId;
        @NonNull public final Side side;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;

        Drop(@NonNull Type type, long targetId, @NonNull Side side, float left, float top, float right,
             float bottom) {
            this.type = type;
            this.targetId = targetId;
            this.side = side;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        static final Drop NOTHING = new Drop(Type.NONE, NO_WINDOW, Side.LEFT, 0f, 0f, 0f, 0f);
    }

    /**
     * What letting go of {@code carried} at ({@code x}, {@code y}) on a page does: its windows
     * {@code tiles}, the room it shows {@code span}
     * ({left, top, right, bottom}), and gaps that catch {@code catchPx} into the windows beside them.
     */
    @NonNull
    public static Drop at(@NonNull List<Tile> tiles, long carried, float x, float y,
                          float catchPx, @NonNull float[] span) {
        return index(tiles, carried, catchPx, span).at(x, y);
    }

    /**
     * {@code tiles} sorted into bays once for {@code carried}, so the points the sticky borders
     * probe around the finger ({@link StickyDrop}) share one index instead of each building its own.
     */
    @NonNull
    public static Index index(@NonNull List<Tile> tiles, long carried, float catchPx, @NonNull float[] span) {
        return new Index(tiles, carried, catchPx, span);
    }

    /** A page's windows sorted into bays for one carried window: {@link #at} answers a point. */
    public static final class Index {
        @NonNull private final List<List<Tile>> mOrdered;
        private final long mCarried;
        private final float mCatchPx;
        @NonNull private final float[] mSpan;
        private final int mCarriedColumn;
        private final boolean mCarriedAlone;

        Index(@NonNull List<Tile> tiles, long carried, float catchPx, @NonNull float[] span) {
            mCarried = carried;
            mCatchPx = catchPx;
            mSpan = span.clone();
            // The columns left to right; each one's windows top to bottom.
            TreeMap<Integer, List<Tile>> columns = new TreeMap<>();
            for (Tile tile : tiles) {
                List<Tile> column = columns.get(tile.column);
                if (column == null) columns.put(tile.column, column = new ArrayList<>());
                column.add(tile);
            }
            mOrdered = new ArrayList<>(columns.values());
            int carriedColumn = -1;
            boolean carriedAlone = false;
            for (int c = 0; c < mOrdered.size(); c++) {
                for (Tile tile : mOrdered.get(c)) {
                    if (tile.windowId != carried) continue;
                    carriedColumn = c;
                    carriedAlone = mOrdered.get(c).size() == 1;
                }
            }
            mCarriedColumn = carriedColumn;
            mCarriedAlone = carriedAlone;
        }

        /** Whether this index was built for {@code carried} over {@code span}. */
        public boolean isFor(long carried, float catchPx, @NonNull float[] span) {
            return carried == mCarried && catchPx == mCatchPx && java.util.Arrays.equals(span, mSpan);
        }

        /** What letting go at ({@code x}, {@code y}) does, as {@link NavigationDrop#at} answers it. */
        @NonNull
        public Drop at(float x, float y) {
            List<List<Tile>> ordered = mOrdered;
            float catchPx = mCatchPx;
            float[] span = mSpan;
            long carried = mCarried;
            int n = ordered.size();
            if (n == 0) return new Drop(Type.COLUMN, NO_WINDOW, Side.LEFT, span[0], span[1], span[2], span[3]);
            // The gaps: before each bay, and after the last.
            for (int slot = 0; slot <= n; slot++) {
                float from = slot == 0 ? -Float.MAX_VALUE : rightOf(ordered.get(slot - 1)) - catchPx;
                float to = slot == n ? Float.MAX_VALUE : leftOf(ordered.get(slot)) + catchPx;
                if (x < from || x > to) continue;
                float centre = slot == 0 ? leftOf(ordered.get(0))
                    : slot == n ? rightOf(ordered.get(n - 1))
                    : (rightOf(ordered.get(slot - 1)) + leftOf(ordered.get(slot))) / 2f;
                if (mCarriedAlone && (slot == mCarriedColumn || slot == mCarriedColumn + 1)) return Drop.NOTHING;
                // Named by the column before the gap; the first gap by the column after it. The window
                // naming it is one that stays there, never the carried one leaving its stack.
                boolean before = slot == 0;
                Tile neighbour = staying(before ? ordered.get(0) : ordered.get(slot - 1), carried);
                return new Drop(Type.COLUMN, neighbour.windowId, before ? Side.LEFT : Side.RIGHT,
                    centre - catchPx / 2f, span[1], centre + catchPx / 2f, span[3]);
            }
            // Inside a bay: the window there, else the nearest of its windows. Any side splits its pane.
            int c = 0;
            while (c < n - 1 && x > rightOf(ordered.get(c))) c++;
            Tile target = nearest(ordered.get(c), x, y);
            if (target.windowId == carried) return Drop.NOTHING;
            return onWindow(target, x, y);
        }
    }

    /**
     * What letting go does when the carry has been held at the right end of a row with no bay beyond:
     * a bay of its own past the last one, its band lit {@code catchPx} deep along the row's end; NONE
     * when {@code carried} is already alone in the last bay. No windows: the place's first bay.
     */
    @NonNull
    public static Drop pastEnd(@NonNull List<Tile> tiles, long carried, boolean leavesNothing, float catchPx,
                               @NonNull float[] span) {
        if (tiles.isEmpty()) return new Drop(Type.COLUMN, NO_WINDOW, Side.LEFT, span[0], span[1], span[2], span[3]);
        TreeMap<Integer, List<Tile>> columns = new TreeMap<>();
        for (Tile tile : tiles) {
            List<Tile> column = columns.get(tile.column);
            if (column == null) columns.put(tile.column, column = new ArrayList<>());
            column.add(tile);
        }
        List<Tile> last = columns.lastEntry().getValue();
        if (leavesNothing && last.size() == 1 && last.get(0).windowId == carried) return Drop.NOTHING;
        float right = rightOf(last);
        return new Drop(Type.COLUMN, staying(last, carried).windowId, Side.RIGHT, right - catchPx, span[1], right,
            span[3]);
    }

    /** A bay's left and right edges: its windows' outermost. */
    private static float leftOf(@NonNull List<Tile> bay) {
        float left = Float.MAX_VALUE;
        for (Tile tile : bay) left = Math.min(left, tile.left);
        return left;
    }

    private static float rightOf(@NonNull List<Tile> bay) {
        float right = -Float.MAX_VALUE;
        for (Tile tile : bay) right = Math.max(right, tile.right);
        return right;
    }

    /** A drop that joins window {@code targetId} as a tab, the window ({@code left}..{@code bottom}) lit: a header under the finger. */
    @NonNull
    public static Drop tabOn(long targetId, float left, float top, float right, float bottom) {
        return new Drop(Type.TAB, targetId, Side.LEFT, left, top, right, bottom);
    }

    /** What a drop on {@code target} does: its centre a tab, else the half the finger is in, its edge band lit. */
    @NonNull
    private static Drop onWindow(@NonNull Tile target, float x, float y) {
        float cx = (target.left + target.right) / 2f;
        float cy = (target.top + target.bottom) / 2f;
        float halfW = Math.max(1f, (target.right - target.left) / 2f);
        float halfH = Math.max(1f, (target.bottom - target.top) / 2f);
        float u = (x - cx) / halfW;
        float v = (y - cy) / halfH;
        if (Math.abs(u) < CENTRE && Math.abs(v) < CENTRE) {
            return new Drop(Type.TAB, target.windowId, Side.LEFT, target.left, target.top, target.right,
                target.bottom);
        }
        Side side = Math.abs(u) >= Math.abs(v) ? (u < 0f ? Side.LEFT : Side.RIGHT)
            : (v < 0f ? Side.TOP : Side.BOTTOM);
        float l = target.left;
        float t = target.top;
        float r = target.right;
        float b = target.bottom;
        float bandW = (r - l) * EDGE_BAND;
        float bandH = (b - t) * EDGE_BAND;
        switch (side) {
            case LEFT: r = l + bandW; break;
            case RIGHT: l = r - bandW; break;
            case TOP: b = t + bandH; break;
            default: t = b - bandH; break;
        }
        return new Drop(Type.SIDE, target.windowId, side, l, t, r, b);
    }

    /** The first of {@code column}'s windows other than {@code carried}; a gap beside a lone carried one is NONE before this. */
    @NonNull
    private static Tile staying(@NonNull List<Tile> column, long carried) {
        for (Tile tile : column) if (tile.windowId != carried) return tile;
        return column.get(0);
    }

    /** The tile holding ({@code x}, {@code y}), else the one whose edge is nearest. */
    @NonNull
    private static Tile nearest(@NonNull List<Tile> tiles, float x, float y) {
        Tile best = tiles.get(0);
        float bestDistance = Float.MAX_VALUE;
        for (Tile tile : tiles) {
            float dx = Math.max(0f, Math.max(tile.left - x, x - tile.right));
            float dy = Math.max(0f, Math.max(tile.top - y, y - tile.bottom));
            float distance = dx * dx + dy * dy;
            if (distance < bestDistance) {
                best = tile;
                bestDistance = distance;
            }
        }
        return best;
    }
}
