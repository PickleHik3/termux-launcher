package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

import com.termux.app.tiling.Windows;
import com.termux.app.tiling.FloatGeometry;
import com.termux.app.tiling.TileGroup;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.TilingWorkspace;

import java.util.List;

/**
 * Where each {@link WindowMove} takes a window, worked out without touching anything, so the
 * desktop offers a move only where its answer differs from now and runs exactly that answer. Pure.
 */
final class PaneMoves {
    /** The share of the Floats' room one step moves or sizes a Float by. */
    static final float FLOAT_STEP = 0.1f;
    /** Two boxes closer than this, in dp, stand in the same spot. */
    private static final float SAME_DP = 0.5f;

    private PaneMoves() {}

    /**
     * The window a tile's move {@code step} (-1 left, 1 right) is dropped onto: the active window of
     * the tile group beside {@code windowId}'s, as a mark dragged onto its neighbour's
     * ({@link TilingDesktop#reorderWindow}); {@link TilingStack#NO_WINDOW} at either end or for a Float.
     */
    static long reorderTarget(@NonNull TilingWorkspace workspace, long paneId, int step) {
        List<TileGroup> groups = workspace.groups();
        int from = -1;
        for (int i = 0; i < groups.size() && from < 0; i++) {
            for (TilingPane pane : groups.get(i).panes()) if (pane.id() == paneId) from = i;
        }
        int to = from + step;
        if (from < 0 || to < 0 || to >= groups.size()) return TilingStack.NO_PANE;
        TilingPane target = groups.get(to).active();
        return target == null ? TilingStack.NO_PANE : target.id();
    }

    /** {@code state} with {@code windowId} traded for its neighbour {@code direction} ({@link Bays#LEFT} …); {@code state} itself where there is none. */
    @NonNull
    static Windows.State swapped(@NonNull Windows.State state, long paneId, int direction, @NonNull Windows.Metrics metrics) {
        long other = Windows.neighbour(state, paneId, direction, metrics);
        return other < 0 ? state : Windows.swap(state, paneId, other);
    }

    /**
     * {@code state} with {@code windowId}'s own edge moved one step for {@code kind} (WIDER …
     * SHORTER), {@code acrossPx} or {@code downPx}: the drag a gap handle makes ({@link Bays#nudge});
     * {@code state} itself where the edge cannot move.
     */
    @NonNull
    static Windows.State resized(@NonNull Windows.State state, long paneId, @NonNull PaneMove.Kind kind,
                              float acrossPx, float downPx, @NonNull Windows.Metrics metrics) {
        switch (kind) {
            case WIDER: return Windows.nudge(state, paneId, true, acrossPx, metrics);
            case NARROWER: return Windows.nudge(state, paneId, true, -acrossPx, metrics);
            case TALLER: return Windows.nudge(state, paneId, false, downPx, metrics);
            case SHORTER: return Windows.nudge(state, paneId, false, -downPx, metrics);
            default: return state;
        }
    }

    /** The bays' direction a swap goes, or -1 for a move that is no swap. */
    static int swapDirection(@NonNull PaneMove.Kind kind) {
        switch (kind) {
            case SWAP_LEFT: return Windows.LEFT;
            case SWAP_RIGHT: return Windows.RIGHT;
            case SWAP_UP: return Windows.UP;
            case SWAP_DOWN: return Windows.DOWN;
            default: return -1;
        }
    }

    /**
     * A Float's box after {@code kind}: moved a step that way, or grown or shrunk a step by its
     * bottom-right corner, as its own drags do, stopping at the room's edges and the smallest Float.
     * {@code box} itself for a move a Float does not make.
     */
    @NonNull
    static FloatGeometry.Box floatBox(@NonNull FloatGeometry.Box box, @NonNull PaneMove.Kind kind,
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
