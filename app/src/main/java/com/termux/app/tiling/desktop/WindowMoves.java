package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

import com.termux.app.tiling.Bays;
import com.termux.app.tiling.FloatGeometry;
import com.termux.app.tiling.TileGroup;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingWindow;
import com.termux.app.tiling.TilingWorkspace;

import java.util.List;

/**
 * Where each {@link WindowMove} takes a window, worked out without touching anything, so the
 * desktop offers a move only where its answer differs from now and runs exactly that answer. Pure.
 */
final class WindowMoves {
    /** The share of the Floats' room one step moves or sizes a Float by. */
    static final float FLOAT_STEP = 0.1f;
    /** Two boxes closer than this, in dp, stand in the same spot. */
    private static final float SAME_DP = 0.5f;

    private WindowMoves() {}

    /**
     * The window a tile's move {@code step} (-1 left, 1 right) is dropped onto: the active window of
     * the tile group beside {@code windowId}'s, as a mark dragged onto its neighbour's
     * ({@link TilingDesktop#reorderWindow}); {@link TilingStack#NO_WINDOW} at either end or for a Float.
     */
    static long reorderTarget(@NonNull TilingWorkspace workspace, long windowId, int step) {
        List<TileGroup> groups = workspace.groups();
        int from = -1;
        for (int i = 0; i < groups.size() && from < 0; i++) {
            for (TilingWindow window : groups.get(i).windows()) if (window.id() == windowId) from = i;
        }
        int to = from + step;
        if (from < 0 || to < 0 || to >= groups.size()) return TilingStack.NO_WINDOW;
        TilingWindow target = groups.get(to).active();
        return target == null ? TilingStack.NO_WINDOW : target.id();
    }

    /** {@code state} with {@code windowId} traded for its neighbour {@code direction} ({@link Bays#LEFT} …); {@code state} itself where there is none. */
    @NonNull
    static Bays.State swapped(@NonNull Bays.State state, long windowId, int direction, @NonNull Bays.Metrics metrics) {
        long other = Bays.neighbour(state, windowId, direction, metrics);
        return other < 0 ? state : Bays.swap(state, windowId, other);
    }

    /**
     * {@code state} with {@code windowId}'s own edge moved one step for {@code kind} (WIDER …
     * SHORTER), {@code acrossPx} or {@code downPx}: the drag a gap handle makes ({@link Bays#nudge});
     * {@code state} itself where the edge cannot move.
     */
    @NonNull
    static Bays.State resized(@NonNull Bays.State state, long windowId, @NonNull WindowMove.Kind kind,
                              float acrossPx, float downPx, @NonNull Bays.Metrics metrics) {
        switch (kind) {
            case WIDER: return Bays.nudge(state, windowId, true, acrossPx, metrics);
            case NARROWER: return Bays.nudge(state, windowId, true, -acrossPx, metrics);
            case TALLER: return Bays.nudge(state, windowId, false, downPx, metrics);
            case SHORTER: return Bays.nudge(state, windowId, false, -downPx, metrics);
            default: return state;
        }
    }

    /** The bays' direction a swap goes, or -1 for a move that is no swap. */
    static int swapDirection(@NonNull WindowMove.Kind kind) {
        switch (kind) {
            case SWAP_LEFT: return Bays.LEFT;
            case SWAP_RIGHT: return Bays.RIGHT;
            case SWAP_UP: return Bays.UP;
            case SWAP_DOWN: return Bays.DOWN;
            default: return -1;
        }
    }

    /**
     * A Float's box after {@code kind}: moved a step that way, or grown or shrunk a step by its
     * bottom-right corner, as its own drags do, stopping at the room's edges and the smallest Float.
     * {@code box} itself for a move a Float does not make.
     */
    @NonNull
    static FloatGeometry.Box floatBox(@NonNull FloatGeometry.Box box, @NonNull WindowMove.Kind kind,
                                      @NonNull FloatGeometry.Room room) {
        float dx = FLOAT_STEP * room.width;
        float dy = FLOAT_STEP * room.height;
        switch (kind) {
            case MOVE_LEFT: return FloatGeometry.moved(box, -dx, 0f, room);
            case MOVE_RIGHT: return FloatGeometry.moved(box, dx, 0f, room);
            case MOVE_UP: return FloatGeometry.moved(box, 0f, -dy, room);
            case MOVE_DOWN: return FloatGeometry.moved(box, 0f, dy, room);
            case WIDER: return FloatGeometry.resized(box, dx, 0f, room);
            case NARROWER: return FloatGeometry.resized(box, -dx, 0f, room);
            case TALLER: return FloatGeometry.resized(box, 0f, dy, room);
            case SHORTER: return FloatGeometry.resized(box, 0f, -dy, room);
            default: return box;
        }
    }

    /** Whether two boxes stand in the same spot at the same size. */
    static boolean sameBox(@NonNull FloatGeometry.Box a, @NonNull FloatGeometry.Box b) {
        return Math.abs(a.left - b.left) < SAME_DP && Math.abs(a.top - b.top) < SAME_DP
            && Math.abs(a.width - b.width) < SAME_DP && Math.abs(a.height - b.height) < SAME_DP;
    }
}
