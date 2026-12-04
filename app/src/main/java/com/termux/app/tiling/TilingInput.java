package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.BorderDrag;
import com.termux.launcherctl.LauncherToolRegistry;

import java.util.List;

/**
 * The tracer's ways into the stack's moves (#418), before the control bar (#424), the leader
 * (#438) and the four-edge border hold (#432) replace them:
 *
 * <ul>
 *   <li>v1's own window and session tools, wherever they come from (a key binding, the space
 *       bar's swipes, the palette, launcherctl): New window and New session open a terminal,
 *       Next and Previous window move sideways, Next and Previous session move down and up, Close
 *       window closes the focused one;</li>
 *   <li>on Home, a two-finger swipe up while that gesture is set to nothing, or any Home gesture
 *       set to the Terminal, goes down to the Workspace below;</li>
 *   <li>a still finger on an edge band of a Workspace or on an edge between the windows
 *       of a bay ({@link #edgeZoneAt}), the border hold; a finger that drags on such an edge
 *       pushes it ({@link Bays}).</li>
 * </ul>
 *
 * <p>Pure: no Android views.
 */
public final class TilingInput {

    /** A move of the stack, or nothing for input that stays where it was going. */
    public enum Command { NONE, LEFT, RIGHT, UP, DOWN, NEW_TERMINAL, NEW_TERMINAL_BAY, SPLIT, CLOSE,
        FLOAT, PIN, TOGGLE_FULLSCREEN, MOVE_LEFT, MOVE_RIGHT, MOVE_UP, MOVE_DOWN, TAB,
        // Round 3's chord table (K1-K10).
        SPLIT_OTHER, CONSUME_LEFT, CONSUME_RIGHT, WIDTH_NEXT, WIDTH_PREVIOUS, NARROWER, WIDER, SHORTER, TALLER,
        WORKSPACE_UP, WORKSPACE_DOWN, POP_OUT, FULL_WIDTH, CENTRE, FOCUS_FIRST, FOCUS_LAST,
        // ADR 0050: the Workspace in front's Auto tile on or off.
        AUTO_TILE,
        // Explicit place navigation, apart from directional focus: the next and previous Workspace
        // (Home before the first), along whichever axis the stack moves ({@link StackAxis}).
        PLACE_PREVIOUS, PLACE_NEXT }

    private TilingInput() {}

    /**
     * The command v1's tool {@code tool} is while the tiling desktop is on. On Home the stack takes
     * only the new terminal and the step down; the rest stay Home's.
     */
    @NonNull
    public static Command forTool(@Nullable String tool, boolean workspaceInFront) {
        return forTool(tool, workspaceInFront, StackAxis.BELOW);
    }

    /**
     * {@link #forTool(String, boolean)} for a stack on {@code axis}: Next and Previous session are
     * the next and previous place ({@link Command#PLACE_NEXT}, {@link Command#PLACE_PREVIOUS}) when
     * the stack is {@link StackAxis#BESIDE}, rather than down and up, which have nothing to do there.
     */
    @NonNull
    public static Command forTool(@Nullable String tool, boolean workspaceInFront, @NonNull StackAxis axis) {
        if (tool == null) return Command.NONE;
        switch (tool) {
            case LauncherToolRegistry.TOOL_WINDOW_NEW:
            case LauncherToolRegistry.TOOL_SESSION_NEW:
                return Command.NEW_TERMINAL;
            // A new full-screen bay right of the one in front (ADR 0050), and Split (from Home both
            // open the waiting Workspace, as a new window does).
            case LauncherToolRegistry.TOOL_WINDOW_NEW_BAY:
            case LauncherToolRegistry.TOOL_WINDOW_NEW_LEFT:
                return Command.NEW_TERMINAL_BAY;
            case LauncherToolRegistry.TOOL_WINDOW_SPLIT:
                return Command.SPLIT;
            case LauncherToolRegistry.TOOL_SESSION_NEXT:
                return axis.sideways() ? Command.PLACE_NEXT : Command.DOWN;
            case LauncherToolRegistry.TOOL_SESSION_PREVIOUS:
                if (!workspaceInFront) return Command.NONE;
                return axis.sideways() ? Command.PLACE_PREVIOUS : Command.UP;
            case LauncherToolRegistry.TOOL_WINDOW_NEXT:
                return workspaceInFront ? Command.RIGHT : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_PREVIOUS:
                return workspaceInFront ? Command.LEFT : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_CLOSE:
                return workspaceInFront ? Command.CLOSE : Command.NONE;
            // The focused window floats or tiles, and a Float pins or unpins (#421): on Home too,
            // where the focused window is a Home page's Float. Only the desktop runs them.
            case LauncherToolRegistry.TOOL_WINDOW_FLOAT:
                return Command.FLOAT;
            case LauncherToolRegistry.TOOL_WINDOW_PIN:
                return Command.PIN;
            case LauncherToolRegistry.TOOL_WINDOW_FULLSCREEN:
                return workspaceInFront ? Command.TOGGLE_FULLSCREEN : Command.NONE;
            // The leader's window moves and tab group (#439): a Workspace's tiles only.
            case LauncherToolRegistry.TOOL_WINDOW_MOVE_LEFT:
                return workspaceInFront ? Command.MOVE_LEFT : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_MOVE_RIGHT:
                return workspaceInFront ? Command.MOVE_RIGHT : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_MOVE_UP:
                return workspaceInFront ? Command.MOVE_UP : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_MOVE_DOWN:
                return workspaceInFront ? Command.MOVE_DOWN : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_TAB:
                return workspaceInFront ? Command.TAB : Command.NONE;
            // Round 3's chord table (K1-K10): a Workspace's windows, except that Split the other
            // way opens from Home as a new window does, and the Workspace steps work from Home.
            case LauncherToolRegistry.TOOL_WINDOW_SPLIT_OTHER:
                return Command.SPLIT_OTHER;
            case LauncherToolRegistry.TOOL_WINDOW_FOCUS_UP:
                return workspaceInFront ? Command.UP : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_FOCUS_DOWN:
                return Command.DOWN;
            case LauncherToolRegistry.TOOL_WORKSPACE_PREVIOUS:
                return workspaceInFront ? Command.WORKSPACE_UP : Command.NONE;
            case LauncherToolRegistry.TOOL_WORKSPACE_NEXT:
                return Command.WORKSPACE_DOWN;
            case LauncherToolRegistry.TOOL_WINDOW_CONSUME_LEFT:
                return workspaceInFront ? Command.CONSUME_LEFT : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_CONSUME_RIGHT:
                return workspaceInFront ? Command.CONSUME_RIGHT : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_WIDTH_NEXT:
                return workspaceInFront ? Command.WIDTH_NEXT : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_WIDTH_PREVIOUS:
                return workspaceInFront ? Command.WIDTH_PREVIOUS : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_NARROWER:
                return workspaceInFront ? Command.NARROWER : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_WIDER:
                return workspaceInFront ? Command.WIDER : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_SHORTER:
                return workspaceInFront ? Command.SHORTER : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_TALLER:
                return workspaceInFront ? Command.TALLER : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_POP_OUT:
                return workspaceInFront ? Command.POP_OUT : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_FULL_WIDTH:
                return workspaceInFront ? Command.FULL_WIDTH : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_CENTRE:
                return workspaceInFront ? Command.CENTRE : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_FOCUS_FIRST:
                return workspaceInFront ? Command.FOCUS_FIRST : Command.NONE;
            case LauncherToolRegistry.TOOL_WINDOW_FOCUS_LAST:
                return workspaceInFront ? Command.FOCUS_LAST : Command.NONE;
            // Auto tile on or off for the Workspace in front (ADR 0050, leader+T).
            case LauncherToolRegistry.TOOL_WORKSPACE_LAYOUT_TOGGLE:
                return workspaceInFront ? Command.AUTO_TILE : Command.NONE;
            default:
                return Command.NONE;
        }
    }

    /** The Workspace number 1…10 that {@code tool} ({@code workspace.go.N}) goes to, or 0 for another tool. */
    public static int workspaceToGo(@Nullable String tool) {
        return numbered(tool, LauncherToolRegistry.TOOL_WORKSPACE_GO_PREFIX);
    }

    /** The window number 1…10 that {@code tool} ({@code window.go.N}) focuses in the row, or 0 for another tool. */
    public static int windowToGo(@Nullable String tool) {
        return numbered(tool, LauncherToolRegistry.TOOL_WINDOW_GO_PREFIX);
    }

    /**
     * The id of window {@code number} (from 1) of {@code workspace}, counted in mark order: every
     * tiled window group by group, a tab group's tabs and a column's stacked windows included,
     * then the Floats (2026-11-29). {@link TilingStack#NO_WINDOW} past the last one.
     */
    public static long windowNumbered(@Nullable TilingWorkspace workspace, int number) {
        if (workspace == null || number < 1) return TilingStack.NO_WINDOW;
        List<TilingWindow> windows = workspace.windows();
        return number <= windows.size() ? windows.get(number - 1).id() : TilingStack.NO_WINDOW;
    }

    /** The Workspace number 1…10 that {@code tool} ({@code window.send.N}) sends the window to, or 0. */
    public static int workspaceToSendTo(@Nullable String tool) {
        return numbered(tool, LauncherToolRegistry.TOOL_WINDOW_SEND_PREFIX);
    }

    private static int numbered(@Nullable String tool, @NonNull String prefix) {
        if (tool == null || !tool.startsWith(prefix)) return 0;
        String number = tool.substring(prefix.length());
        // 1 to 9, and 10 (leader+0, K7).
        if (number.equals("10")) return 10;
        if (number.length() != 1) return 0;
        char digit = number.charAt(0);
        return digit >= '1' && digit <= '9' ? digit - '0' : 0;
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
     * the air around the windows' room ({@code roomLeft} … {@code roomBottom}, the very bounds the
     * windows are laid out in, so no window's pixel is ever a hold), between Android's bars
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
     * The border a press at ({@code x}, {@code y}) holds on a full-screen window standing in the
     * room {@code roomLeft} … {@code roomBottom} (the full room: no air round it, so {@link #holdAt}
     * finds nothing): the window's own outer band {@code bandPx} deep, the depth of the air round a
     * tiled room, so the hold sits in the same place in both. The corners, Android's bars and the
     * rest of the window are CONTENT. At the screen's sides the band lies inside the phone's
     * back-swipe edge: a still finger is not a back swipe, so the hold keeps it, and a finger that
     * swipes is the back gesture's (the hold sees a cancel and does nothing).
     */
    @NonNull
    public static Zone windowEdgeAt(float x, float y, float width, float top, float bottom,
                                    float roomLeft, float roomTop, float roomRight, float roomBottom,
                                    float bandPx) {
        if (bandPx <= 0f || roomRight - roomLeft <= 2f * bandPx || roomBottom - roomTop <= 2f * bandPx) {
            return Zone.NONE;
        }
        BorderDrag.Border border = holdAt(x, y, width, top, bottom, roomLeft + bandPx, roomTop + bandPx,
            roomRight - bandPx, roomBottom - bandPx);
        return border == BorderDrag.Border.NONE ? Zone.NONE
            : new Zone(Zone.Kind.WINDOW_EDGE, border, -1, 0f, 0f);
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

    /** Whether {@code zone} is on the desktop's outer edge: the air round the windows or a full-screen window's band. */
    public static boolean isOuterEdge(@NonNull Zone zone) {
        return zone.kind == Zone.Kind.OUTER || zone.kind == Zone.Kind.WINDOW_EDGE;
    }

    /** The zone of nothing held: CONTENT. */
    @NonNull
    public static Zone zoneNone() {
        return Zone.NONE;
    }

    /** What lies under a press on a Workspace: see {@link #edgeZoneAt}. */
    public static final class Zone {
        public enum Kind {
            /** The air around the windows' room: a border hold. */
            OUTER,
            /**
             * The edge between two windows of a bay ({@link Bays.Edge}, {@code column} its index in
             * the page's edges): a hold steps across it, a drag pushes, a double tap undoes pushes.
             */
            EDGE,
            /**
             * The outer band of a full-screen window, which leaves no air round it
             * ({@link #windowEdgeAt}): a border hold, like OUTER, but never a tap on the wallpaper.
             */
            WINDOW_EDGE,
            /** Anything else, a window's body above all: the touch belongs to it. */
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

        /** Whether a drag here resizes: a gap between windows, never the air round them (round 3). */
        public boolean resizes() {
            return kind == Kind.EDGE;
        }

        /** Whether a drag here moves sideways (a column gap, an edge between side-by-side windows). */
        public boolean dragsSideways() {
            return kind == Kind.EDGE && (side == BorderDrag.Border.LEFT || side == BorderDrag.Border.RIGHT);
        }
    }



    /**
     * The zone a press at ({@code x}, {@code y}) lands in on a Workspace of bays: the air round the
     * room (as {@link #holdAt}, corners excluded), or the edge between two windows of a bay ({@link Zone.Kind#EDGE}),
     * each taking a strip {@code stripPx} across centred on it; the gap between two bays is no edge
     * (a push never crosses a bay). {@code edges} are in strip coordinates, scrolled by {@code scroll}.
     */
    @NonNull
    public static Zone edgeZoneAt(float x, float y, float width, float top, float bottom,
                                  float roomLeft, float roomTop, float roomRight, float roomBottom,
                                  @NonNull List<Bays.Edge> edges, float scroll, float stripPx) {
        return edgeZoneAt(x, y, width, top, bottom, roomLeft, roomTop, roomRight, roomBottom, edges, scroll,
            stripPx, null, 0);
    }

    /**
     * As {@link #edgeZoneAt} with the windows' pills: {@code pills} holds {@code pillCount} touch
     * rectangles (left, top, right, bottom each, in the edges' coordinates). A press inside one is
     * the pill's, never an edge's: the gap keeps the rest of its strip. Null-tolerant.
     */
    @NonNull
    public static Zone edgeZoneAt(float x, float y, float width, float top, float bottom,
                                  float roomLeft, float roomTop, float roomRight, float roomBottom,
                                  @NonNull List<Bays.Edge> edges, float scroll, float stripPx,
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
            Bays.Edge e = edges.get(i);
            if (e.horizontal) {
                float mid = (e.top + e.bottom) / 2f;
                float reach = edgeReach(e, stripPx);
                if (px >= e.left && px < e.right && py >= mid - reach && py < mid + reach) {
                    return new Zone(Zone.Kind.EDGE, py < mid ? BorderDrag.Border.TOP : BorderDrag.Border.BOTTOM, i,
                        x, roomTop + mid);
                }
            } else {
                float mid = (e.left + e.right) / 2f;
                float reach = edgeReach(e, stripPx);
                if (py >= e.top && py < e.bottom && px >= mid - reach && px < mid + reach) {
                    return new Zone(Zone.Kind.EDGE, px < mid ? BorderDrag.Border.LEFT : BorderDrag.Border.RIGHT, i,
                        roomLeft + mid - scroll, y);
                }
            }
        }
        return Zone.NONE;
    }

    /** How far either side of edge {@code e}'s middle its touch strip reaches: half the strip, or the whole gap. */
    private static float edgeReach(@NonNull Bays.Edge e, float stripPx) {
        float half = Math.max(0f, stripPx) / 2f;
        return Math.max(half, (e.horizontal ? e.bottom - e.top : e.right - e.left) / 2f);
    }

    /**
     * The touch strip {@link #edgeZoneAt} gives edge {@code e}, in the edges' coordinates, into
     * {@code out} as {left, top, right, bottom}: what the Workspace cursor shows as a resize.
     */
    public static void edgeStrip(@NonNull Bays.Edge e, float stripPx, @NonNull float[] out) {
        float reach = edgeReach(e, stripPx);
        if (e.horizontal) {
            float mid = (e.top + e.bottom) / 2f;
            out[0] = e.left;
            out[1] = mid - reach;
            out[2] = e.right;
            out[3] = mid + reach;
        } else {
            float mid = (e.left + e.right) / 2f;
            out[0] = mid - reach;
            out[1] = e.top;
            out[2] = mid + reach;
            out[3] = e.bottom;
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

    /** The touch strip every gap between windows takes, in dp, centred on the gap (round 3). */
    public static final float GAP_STRIP_DP = 24f;
}
