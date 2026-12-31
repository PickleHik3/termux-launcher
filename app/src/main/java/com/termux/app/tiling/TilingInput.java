package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.shared.termux.tools.ToolAliases;

import java.util.List;

/**
 * The ways into the stack's moves:
 *
 * <ul>
 *   <li>the actions ({@link #forTool}), wherever they come from (a key binding, the space bar's
 *       swipes, an extra key, the palette, launcherctl);</li>
 *   <li>on Home, a two-finger swipe up while that gesture is set to nothing, or any Home gesture
 *       set to the Terminal, goes down to the Workspace below;</li>
 *   <li>a finger that drags on an edge between the panes of a window ({@link #edgeZoneAt})
 *       pushes it ({@link Windows}).</li>
 * </ul>
 *
 * <p>Pure: no Android views.
 */
public final class TilingInput {

    /**
     * A move of the stack, or nothing for input that stays where it was going. Named as the
     * actions are (action-set-2026-12-08.md): LEFT … DOWN move the focus a pane.
     */
    public enum Command { NONE, LEFT, RIGHT, UP, DOWN, NEW_PANE, NEW_WINDOW, SPLIT, SPLIT_OTHER, CLOSE,
        WINDOW_NEXT, WINDOW_PREVIOUS, FLOAT, PIN, POP_OUT, TOGGLE_FULLSCREEN, MAXIMISE,
        MOVE_LEFT, MOVE_RIGHT, MOVE_UP, MOVE_DOWN, TAB,
        WIDTH_INCREASE, WIDTH_DECREASE, HEIGHT_INCREASE, HEIGHT_DECREASE, SIZE_NEXT, SIZE_PREVIOUS, FIT,
        WORKSPACE_UP, WORKSPACE_DOWN, FOCUS_FIRST, FOCUS_LAST,
        // ADR 0050: the Workspace in front's Auto tile on or off.
        AUTO_TILE }

    private TilingInput() {}

    /**
     * The desktop's command for action {@code tool}; NONE for one the desktop
     * leaves to the rest of the app. A retired id runs as its successor ({@link ToolAliases}). On
     * Home the stack takes only what has a meaning there: a new pane or window (each opens a
     * Workspace), Split, the steps down, and a Home Float's float and pin.
     */
    @NonNull
    public static Command forTool(@Nullable String tool, boolean workspaceInFront) {
        tool = ToolAliases.canonical(tool);
        if (tool == null) return Command.NONE;
        switch (tool) {
            case LauncherToolRegistry.TOOL_PANE_NEW:
                return Command.NEW_PANE;
            case LauncherToolRegistry.TOOL_WINDOW_NEW:
                return Command.NEW_WINDOW;
            case LauncherToolRegistry.TOOL_PANE_SPLIT:
                return Command.SPLIT;
            case LauncherToolRegistry.TOOL_PANE_SPLIT_OTHER:
                return Command.SPLIT_OTHER;
            case LauncherToolRegistry.TOOL_PANE_CLOSE_FOCUSED:
                return workspaceInFront ? Command.CLOSE : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_NEXT:
                return workspaceInFront ? Command.WINDOW_NEXT : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_PREVIOUS:
                return workspaceInFront ? Command.WINDOW_PREVIOUS : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_FOCUS_LEFT:
                return workspaceInFront ? Command.LEFT : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_FOCUS_RIGHT:
                return workspaceInFront ? Command.RIGHT : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_FOCUS_UP:
                return workspaceInFront ? Command.UP : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_FOCUS_DOWN:
                return Command.DOWN;
            case LauncherToolRegistry.TOOL_PANE_FOCUS_FIRST:
                return workspaceInFront ? Command.FOCUS_FIRST : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_FOCUS_LAST:
                return workspaceInFront ? Command.FOCUS_LAST : Command.NONE;
            case LauncherToolRegistry.TOOL_WORKSPACE_PREVIOUS:
                return workspaceInFront ? Command.WORKSPACE_UP : Command.NONE;
            case LauncherToolRegistry.TOOL_WORKSPACE_NEXT:
                return Command.WORKSPACE_DOWN;
            // The focused pane floats or tiles, and a Float pins or unpins (#421): on Home too,
            // where the focused pane is a Home page's Float.
            case LauncherToolRegistry.TOOL_PANE_FLOAT:
                return Command.FLOAT;
            case LauncherToolRegistry.TOOL_PANE_PIN:
                return Command.PIN;
            case LauncherToolRegistry.TOOL_PANE_POP_OUT:
                return workspaceInFront ? Command.POP_OUT : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_FULLSCREEN:
                return workspaceInFront ? Command.TOGGLE_FULLSCREEN : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_MAXIMISE:
                return workspaceInFront ? Command.MAXIMISE : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_MOVE_LEFT:
                return workspaceInFront ? Command.MOVE_LEFT : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_MOVE_RIGHT:
                return workspaceInFront ? Command.MOVE_RIGHT : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_MOVE_UP:
                return workspaceInFront ? Command.MOVE_UP : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_MOVE_DOWN:
                return workspaceInFront ? Command.MOVE_DOWN : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_TAB:
                return workspaceInFront ? Command.TAB : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_WIDTH_INCREASE:
                return workspaceInFront ? Command.WIDTH_INCREASE : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_WIDTH_DECREASE:
                return workspaceInFront ? Command.WIDTH_DECREASE : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_HEIGHT_INCREASE:
                return workspaceInFront ? Command.HEIGHT_INCREASE : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_HEIGHT_DECREASE:
                return workspaceInFront ? Command.HEIGHT_DECREASE : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_SIZE_NEXT:
                return workspaceInFront ? Command.SIZE_NEXT : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_SIZE_PREVIOUS:
                return workspaceInFront ? Command.SIZE_PREVIOUS : Command.NONE;
            case LauncherToolRegistry.TOOL_PANE_FIT:
                return workspaceInFront ? Command.FIT : Command.NONE;
            case LauncherToolRegistry.TOOL_WORKSPACE_AUTO_TILE:
                return workspaceInFront ? Command.AUTO_TILE : Command.NONE;
            default:
                return Command.NONE;
        }
    }

    /**
     * {@link #forTool} on the Assistant beside a Workspace. No pane is in front, but the steps go on from there, as
     * the swipes do: the next window is that Workspace, on the pane it was left on; up and down are the places above
     * and below it.
     */
    @NonNull
    public static Command forToolBesideWorkspace(@Nullable String tool) {
        Command inWorkspace = forTool(tool, true);
        switch (inWorkspace) {
            case WINDOW_NEXT:
                return Command.RIGHT;
            case RIGHT:
            case UP:
            case DOWN:
            case WORKSPACE_UP:
            case WORKSPACE_DOWN:
                return inWorkspace;
            default:
                return forTool(tool, false);
        }
    }

    /** The Workspace number 1…15 that {@code tool} ({@code workspace.go.N}) goes to, or 0 for another tool. */
    public static int workspaceToGo(@Nullable String tool) {
        return numbered(ToolAliases.canonical(tool), LauncherToolRegistry.TOOL_WORKSPACE_GO_PREFIX);
    }

    /** The pane number 1…15 that {@code tool} ({@code pane.go.N}) focuses in the row, or 0 for another tool. */
    public static int paneToGo(@Nullable String tool) {
        return numbered(ToolAliases.canonical(tool), LauncherToolRegistry.TOOL_PANE_GO_PREFIX);
    }

    /**
     * The id of pane {@code number} (from 1) of {@code workspace}, counted in mark order: every
     * tiled pane group by group, a tab group's tabs and a column's stacked panes included,
     * then the Floats (2026-11-29). {@link TilingStack#NO_PANE} past the last one.
     */
    public static long paneNumbered(@Nullable TilingWorkspace workspace, int number) {
        if (workspace == null || number < 1) return TilingStack.NO_PANE;
        List<TilingPane> panes = workspace.panes();
        return number <= panes.size() ? panes.get(number - 1).id() : TilingStack.NO_PANE;
    }

    /** The Workspace number 1…15 that {@code tool} ({@code window.send.N}) sends the pane to, or 0. */
    public static int workspaceToSendTo(@Nullable String tool) {
        return numbered(ToolAliases.canonical(tool), LauncherToolRegistry.TOOL_PANE_SEND_PREFIX);
    }

    private static int numbered(@Nullable String tool, @NonNull String prefix) {
        if (tool == null || !tool.startsWith(prefix)) return 0;
        String number = tool.substring(prefix.length());
        // 1 to MAX_NUMBERED, written without a sign or a leading zero.
        if (number.isEmpty() || number.length() > 2 || number.charAt(0) == '0') return 0;
        int value = 0;
        for (int i = 0; i < number.length(); i++) {
            char digit = number.charAt(i);
            if (digit < '0' || digit > '9') return 0;
            value = value * 10 + (digit - '0');
        }
        return value <= LauncherToolRegistry.MAX_NUMBERED ? value : 0;
    }

    /**
     * Whether a gesture on Home's free area goes down to the Workspace below: a two-finger swipe
     * up set to nothing ({@code twoFingerUp}, {@code setToNothing}), or any gesture set to the
     * Terminal ({@code setToTerminal}). Anything else runs what it is set to.
     */
    public static boolean homeGestureGoesDown(boolean twoFingerUp, boolean setToNothing,
                                              boolean setToTerminal) {
        return setToTerminal || (twoFingerUp && setToNothing);
    }

    /** The zone of no gap: CONTENT. */
    @NonNull
    public static Zone zoneNone() {
        return Zone.NONE;
    }

    /** What lies under a press on a Workspace: see {@link #edgeZoneAt}. */
    public static final class Zone {
        public enum Kind {
            /**
             * The edge between two panes of a window ({@link Windows.Edge}, {@code column} its index in
             * the page's edges): a drag pushes, a double tap undoes pushes.
             */
            EDGE,
            /** Anything else, a pane's body above all: the touch belongs to it. */
            CONTENT
        }

        static final Zone NONE = new Zone(Kind.CONTENT, false, -1);

        @NonNull public final Kind kind;
        /** An EDGE's index in the page's edges, else -1. */
        public final int column;
        private final boolean mSideways;

        Zone(@NonNull Kind kind, boolean sideways, int column) {
            this.kind = kind;
            this.column = column;
            mSideways = sideways;
        }

        /** Whether a drag here resizes: a gap between panes, never the air round them (round 3). */
        public boolean resizes() {
            return kind == Kind.EDGE;
        }

        /** Whether a drag here moves sideways (a column gap, an edge between side-by-side panes). */
        public boolean dragsSideways() {
            return mSideways;
        }
    }

    /**
     * The zone a press at ({@code x}, {@code y}) lands in on a Workspace of windows: the edge between two
     * panes of a window ({@link Zone.Kind#EDGE}), taking a strip {@code stripPx} across centred on it, or
     * CONTENT; the gap between two windows is no edge (a push never crosses a window). Only what shows of
     * an edge takes a press: a push can carry a gap under the part beyond it. {@code edges} are in strip coordinates, scrolled by {@code scroll}.
     */
    @NonNull
    public static Zone edgeZoneAt(float x, float y, float top, float bottom,
                                  float roomLeft, float roomTop, float roomRight, float roomBottom,
                                  @NonNull List<Windows.Edge> edges, float scroll, float stripPx) {
        return edgeZoneAt(x, y, top, bottom, roomLeft, roomTop, roomRight, roomBottom, edges, scroll,
            stripPx, null, 0);
    }

    /**
     * As {@link #edgeZoneAt} with the panes' pills: {@code pills} holds {@code pillCount} touch
     * rectangles (left, top, right, bottom each, in the edges' coordinates). A press inside one is
     * the pill's, never an edge's: the gap keeps the rest of its strip. Null-tolerant.
     */
    @NonNull
    public static Zone edgeZoneAt(float x, float y, float top, float bottom,
                                  float roomLeft, float roomTop, float roomRight, float roomBottom,
                                  @NonNull List<Windows.Edge> edges, float scroll, float stripPx,
                                  @Nullable float[] pills, int pillCount) {
        if (x < roomLeft || x >= roomRight || y < roomTop || y >= roomBottom || y < top || y >= bottom) {
            return Zone.NONE;
        }
        float px = x - roomLeft + scroll;
        float py = y - roomTop;
        if (inAnyRect(px, py, pills, pillCount)) return Zone.NONE;
        for (int i = 0; i < edges.size(); i++) {
            Windows.Edge e = edges.get(i);
            if (e.horizontal) {
                float mid = (e.top + e.bottom) / 2f;
                float reach = edgeReach(e, stripPx);
                if (px >= e.shownFrom() && px < e.shownTo() && py >= mid - reach && py < mid + reach) {
                    return new Zone(Zone.Kind.EDGE, false, i);
                }
            } else {
                float mid = (e.left + e.right) / 2f;
                float reach = edgeReach(e, stripPx);
                if (py >= e.shownFrom() && py < e.shownTo() && px >= mid - reach && px < mid + reach) {
                    return new Zone(Zone.Kind.EDGE, true, i);
                }
            }
        }
        return Zone.NONE;
    }

    /** How far either side of edge {@code e}'s middle its touch strip reaches: half the strip, or the whole gap. */
    private static float edgeReach(@NonNull Windows.Edge e, float stripPx) {
        float half = Math.max(0f, stripPx) / 2f;
        return Math.max(half, (e.horizontal ? e.bottom - e.top : e.right - e.left) / 2f);
    }

    /**
     * The touch strip {@link #edgeZoneAt} gives edge {@code e}, in the edges' coordinates, into
     * {@code out} as {left, top, right, bottom}: what the Workspace cursor shows as a resize.
     */
    public static void edgeStrip(@NonNull Windows.Edge e, float stripPx, @NonNull float[] out) {
        float reach = edgeReach(e, stripPx);
        if (e.horizontal) {
            float mid = (e.top + e.bottom) / 2f;
            out[0] = e.shownFrom();
            out[1] = mid - reach;
            out[2] = e.shownTo();
            out[3] = mid + reach;
        } else {
            float mid = (e.left + e.right) / 2f;
            out[0] = mid - reach;
            out[1] = e.shownFrom();
            out[2] = mid + reach;
            out[3] = e.shownTo();
        }
    }

    private static boolean inAnyRect(float x, float y, @Nullable float[] rects, int count) {
        if (rects == null) return false;
        int n = Math.min(count, rects.length / 4);
        for (int i = 0; i < n; i++) {
            if (x >= rects[i * 4] && x < rects[i * 4 + 2] && y >= rects[i * 4 + 1] && y < rects[i * 4 + 3]) return true;
        }
        return false;
    }

    /**
     * A press on edge {@code index} of the page's edges, {@code sideways} when the panes stand side by
     * side, as a drag or a double tap reaches the desktop.
     */
    @NonNull
    public static Zone edge(int index, boolean sideways) {
        return new Zone(Zone.Kind.EDGE, sideways, index);
    }

    /** The touch strip every gap between panes takes, in dp, centred on the gap (round 3). */
    public static final float GAP_STRIP_DP = 24f;
}
