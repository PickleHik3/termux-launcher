package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.BorderDrag;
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
 *   <li>a still finger on an edge band of a Workspace or on an edge between the panes
 *       of a window ({@link #edgeZoneAt}), the border hold; a finger that drags on such an edge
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
     * The command action {@code tool} is while the tiling desktop is on; NONE for one the desktop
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

    /**
     * The border a press at ({@code x}, {@code y}) holds on a Workspace view {@code width} wide:
     * the air around the panes' room ({@code roomLeft} … {@code roomBottom}, the very bounds the
     * panes are laid out in, so no pane's pixel is ever a hold), between Android's bars
     * ({@code top} … {@code bottom}). The corners, where two bands meet, under the bars, and
     * everything inside the room are {@link BorderDrag.Border#NONE}.
     */
    @NonNull
    public static BorderDrag.Border holdAt(float x, float y, float width, float top, float bottom,
                                           float roomLeft, float roomTop, float roomRight, float roomBottom) {
        if (width <= 0f || bottom <= top || x < 0f || x >= width || y < top || y >= bottom) {
            return BorderDrag.Border.NONE;
        }
        boolean left = x < roomLeft;
        boolean right = x >= roomRight;
        boolean above = y < roomTop;
        boolean below = y >= roomBottom;
        if ((left || right) && (above || below)) return BorderDrag.Border.NONE;
        if (above) return BorderDrag.Border.TOP;
        if (below) return BorderDrag.Border.BOTTOM;
        if (left) return BorderDrag.Border.LEFT;
        if (right) return BorderDrag.Border.RIGHT;
        return BorderDrag.Border.NONE;
    }

    /**
     * The border a press at ({@code x}, {@code y}) holds on a full-screen pane standing in the
     * room {@code roomLeft} … {@code roomBottom} (the full room: no air round it, so {@link #holdAt}
     * finds nothing): the pane's own outer band {@code bandPx} deep, the depth of the air round a
     * tiled room, so the hold sits in the same place in both. The corners, Android's bars and the
     * rest of the pane are CONTENT. At the screen's sides the band lies inside the phone's
     * back-swipe edge: a still finger is not a back swipe, so the hold keeps it, and a finger that
     * swipes is the back gesture's (the hold sees a cancel and does nothing).
     */
    @NonNull
    public static Zone paneEdgeAt(float x, float y, float width, float top, float bottom,
                                    float roomLeft, float roomTop, float roomRight, float roomBottom,
                                    float bandPx) {
        if (bandPx <= 0f || roomRight - roomLeft <= 2f * bandPx || roomBottom - roomTop <= 2f * bandPx) {
            return Zone.NONE;
        }
        BorderDrag.Border border = holdAt(x, y, width, top, bottom, roomLeft + bandPx, roomTop + bandPx,
            roomRight - bandPx, roomBottom - bandPx);
        return border == BorderDrag.Border.NONE ? Zone.NONE
            : new Zone(Zone.Kind.PANE_EDGE, border, -1, 0f, 0f);
    }

    /** What a finger moving from an outer-edge hold decides ({@link #swipe}). */
    public enum Swipe {
        /** Still within the slop: the hold goes on. */
        WAIT,
        /** Outward or along the edge: the hold is given up. */
        CANCEL,
        /** Inward or the way the desktop drags: it steps now, toward {@link #swipeSide}. */
        STEP
    }

    /**
     * A finger held on the desktop's outer edge {@code held} has moved ({@code dx}, {@code dy}) px
     * from where it went down. Left and right: inward (away from the edge) steps, outward or along
     * cancels. Top and bottom: either vertical direction steps, sideways cancels.
     */
    @NonNull
    public static Swipe swipe(@NonNull BorderDrag.Border held, float dx, float dy, float slopPx) {
        if (dx * dx + dy * dy <= slopPx * slopPx) return Swipe.WAIT;
        boolean sideEdge = held == BorderDrag.Border.LEFT || held == BorderDrag.Border.RIGHT;
        boolean endEdge = held == BorderDrag.Border.TOP || held == BorderDrag.Border.BOTTOM;
        if (sideEdge) {
            boolean inward = held == BorderDrag.Border.LEFT ? dx > 0f : dx < 0f;
            return inward && Math.abs(dx) > Math.abs(dy) ? Swipe.STEP : Swipe.CANCEL;
        }
        if (endEdge) return Math.abs(dy) > Math.abs(dx) ? Swipe.STEP : Swipe.CANCEL;
        return Swipe.CANCEL;
    }

    /**
     * The side a stepping swipe steps toward: the held side itself for left and right (the
     * neighbour on that side), and for top and bottom the page's way: swiping down shows the place
     * above (TOP), swiping up the place below (BOTTOM).
     */
    @NonNull
    public static BorderDrag.Border swipeSide(@NonNull BorderDrag.Border held, float dy) {
        if (held == BorderDrag.Border.TOP || held == BorderDrag.Border.BOTTOM) {
            return dy > 0f ? BorderDrag.Border.TOP : BorderDrag.Border.BOTTOM;
        }
        return held;
    }

    /** {@code zone} stepping toward {@code side} instead: the same zone for the step path. */
    @NonNull
    public static Zone withSide(@NonNull Zone zone, @NonNull BorderDrag.Border side) {
        if (zone.side == side) return zone;
        return new Zone(zone.kind, side, zone.column, zone.centreX, zone.centreY);
    }

    /** Whether {@code zone} is on the desktop's outer edge: the air round the panes or a full-screen pane's band. */
    public static boolean isOuterEdge(@NonNull Zone zone) {
        return zone.kind == Zone.Kind.OUTER || zone.kind == Zone.Kind.PANE_EDGE;
    }

    /** The zone of nothing held: CONTENT. */
    @NonNull
    public static Zone zoneNone() {
        return Zone.NONE;
    }

    /** What lies under a press on a Workspace: see {@link #edgeZoneAt}. */
    public static final class Zone {
        public enum Kind {
            /** The air around the panes' room: a border hold. */
            OUTER,
            /**
             * The edge between two panes of a window ({@link Windows.Edge}, {@code column} its index in
             * the page's edges): a hold steps across it, a drag pushes, a double tap undoes pushes.
             */
            EDGE,
            /**
             * The outer band of a full-screen pane, which leaves no air round it
             * ({@link #paneEdgeAt}): a border hold, like OUTER, but never a tap on the wallpaper.
             */
            PANE_EDGE,
            /** Anything else, a pane's body above all: the touch belongs to it. */
            CONTENT
        }

        static final Zone NONE = new Zone(Kind.CONTENT, BorderDrag.Border.NONE, -1, 0f, 0f);

        @NonNull public final Kind kind;
        /** The way a hold steps: the border for OUTER, the nearer side for a gap, NONE for CONTENT. */
        @NonNull public final BorderDrag.Border side;
        /** An EDGE's index in the page's edges, else -1. */
        public final int column;
        /** The middle of a gap in the view's coordinates; 0 elsewhere. */
        public final float centreX;
        public final float centreY;

        Zone(@NonNull Kind kind, @NonNull BorderDrag.Border side, int column, float centreX, float centreY) {
            this.kind = kind;
            this.side = side;
            this.column = column;
            this.centreX = centreX;
            this.centreY = centreY;
        }

        /** Whether a drag here resizes: a gap between panes, never the air round them (round 3). */
        public boolean resizes() {
            return kind == Kind.EDGE;
        }

        /** Whether a drag here moves sideways (a column gap, an edge between side-by-side panes). */
        public boolean dragsSideways() {
            return kind == Kind.EDGE && (side == BorderDrag.Border.LEFT || side == BorderDrag.Border.RIGHT);
        }
    }



    /**
     * The zone a press at ({@code x}, {@code y}) lands in on a Workspace of windows: the air round the
     * room (as {@link #holdAt}, corners excluded), or the edge between two panes of a window ({@link Zone.Kind#EDGE}),
     * each taking a strip {@code stripPx} across centred on it; the gap between two windows is no edge
     * (a push never crosses a window). Only what shows of an edge takes a press: a push can carry a gap
     * under the part beyond it. {@code edges} are in strip coordinates, scrolled by {@code scroll}.
     */
    @NonNull
    public static Zone edgeZoneAt(float x, float y, float width, float top, float bottom,
                                  float roomLeft, float roomTop, float roomRight, float roomBottom,
                                  @NonNull List<Windows.Edge> edges, float scroll, float stripPx) {
        return edgeZoneAt(x, y, width, top, bottom, roomLeft, roomTop, roomRight, roomBottom, edges, scroll,
            stripPx, null, 0);
    }

    /**
     * As {@link #edgeZoneAt} with the panes' pills: {@code pills} holds {@code pillCount} touch
     * rectangles (left, top, right, bottom each, in the edges' coordinates). A press inside one is
     * the pill's, never an edge's: the gap keeps the rest of its strip. Null-tolerant.
     */
    @NonNull
    public static Zone edgeZoneAt(float x, float y, float width, float top, float bottom,
                                  float roomLeft, float roomTop, float roomRight, float roomBottom,
                                  @NonNull List<Windows.Edge> edges, float scroll, float stripPx,
                                  @Nullable float[] pills, int pillCount) {
        BorderDrag.Border border = holdAt(x, y, width, top, bottom, roomLeft, roomTop, roomRight, roomBottom);
        if (border != BorderDrag.Border.NONE) return new Zone(Zone.Kind.OUTER, border, -1, 0f, 0f);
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
                    return new Zone(Zone.Kind.EDGE, py < mid ? BorderDrag.Border.TOP : BorderDrag.Border.BOTTOM, i,
                        x, roomTop + mid);
                }
            } else {
                float mid = (e.left + e.right) / 2f;
                float reach = edgeReach(e, stripPx);
                if (py >= e.shownFrom() && py < e.shownTo() && px >= mid - reach && px < mid + reach) {
                    return new Zone(Zone.Kind.EDGE, px < mid ? BorderDrag.Border.LEFT : BorderDrag.Border.RIGHT, i,
                        roomLeft + mid - scroll, y);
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

    /** A press on edge {@code index} of the page's edges, on its {@code side}, as a drag or a double tap reaches the desktop. */
    @NonNull
    public static Zone edge(int index, @NonNull BorderDrag.Border side) {
        return new Zone(Zone.Kind.EDGE, side, index, 0f, 0f);
    }

    /** The touch strip every gap between panes takes, in dp, centred on the gap (round 3). */
    public static final float GAP_STRIP_DP = 24f;
}
