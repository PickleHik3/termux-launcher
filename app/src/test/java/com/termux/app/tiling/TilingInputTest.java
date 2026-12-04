package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import com.termux.app.wall.BorderDrag;
import com.termux.launcherctl.LauncherToolRegistry;

import org.junit.Test;

import java.util.List;

/** The ways into the tracer's moves (#418): chords, v1's tools, Home's gesture and the edges. */
public class TilingInputTest {

    @Test
    public void newWindowAndNewSessionOpenATerminalEverywhere() {
        for (boolean workspace : new boolean[] {true, false}) {
            assertEquals(TilingInput.Command.NEW_TERMINAL,
                TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_NEW, workspace));
            assertEquals(TilingInput.Command.NEW_TERMINAL,
                TilingInput.forTool(LauncherToolRegistry.TOOL_SESSION_NEW, workspace));
        }
    }

    @Test
    public void windowAndSessionStepsMoveSidewaysAndUpAndDownOnAWorkspace() {
        assertEquals(TilingInput.Command.RIGHT, TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_NEXT, true));
        assertEquals(TilingInput.Command.LEFT, TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_PREVIOUS, true));
        assertEquals(TilingInput.Command.DOWN, TilingInput.forTool(LauncherToolRegistry.TOOL_SESSION_NEXT, true));
        assertEquals(TilingInput.Command.UP, TilingInput.forTool(LauncherToolRegistry.TOOL_SESSION_PREVIOUS, true));
        assertEquals(TilingInput.Command.CLOSE, TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_CLOSE, true));
    }

    @Test
    public void onHomeOnlyTheStepDownIsTheStacks() {
        assertEquals(TilingInput.Command.DOWN, TilingInput.forTool(LauncherToolRegistry.TOOL_SESSION_NEXT, false));
        assertEquals(TilingInput.Command.NONE, TilingInput.forTool(LauncherToolRegistry.TOOL_SESSION_PREVIOUS, false));
        assertEquals(TilingInput.Command.NONE, TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_NEXT, false));
        assertEquals(TilingInput.Command.NONE, TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_PREVIOUS, false));
        assertEquals(TilingInput.Command.NONE, TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_CLOSE, false));
    }

    @Test
    public void anyOtherToolIsNotTheStacks() {
        assertEquals(TilingInput.Command.NONE, TilingInput.forTool("pane.split.vertical", true));
        assertEquals(TilingInput.Command.NONE, TilingInput.forTool("", true));
    }

    @Test
    public void aTwoFingerSwipeUpOnHomeGoesDownWhenItIsSetToNothing() {
        assertTrue(TilingInput.homeGestureGoesDown(true, true, false));
        assertFalse("set to something else, it does that", TilingInput.homeGestureGoesDown(true, false, false));
        assertFalse("another gesture", TilingInput.homeGestureGoesDown(false, true, false));
        assertTrue("any gesture set to the Terminal", TilingInput.homeGestureGoesDown(false, false, true));
    }

    @Test
    public void theAirAroundTheRoomIsTheBordersAndTheCornersAreNone() {
        // A 1000 by 2000 view with Android's bars over its top 50 and bottom 40, windows in 31..969 by 81..1929.
        float w = 1000f, top = 50f, bottom = 1960f;
        float l = 31f, t = 81f, r = 969f, b = 1929f;
        assertEquals(BorderDrag.Border.LEFT, TilingInput.holdAt(30.9f, 1000f, w, top, bottom, l, t, r, b));
        assertEquals(BorderDrag.Border.RIGHT, TilingInput.holdAt(969f, 1000f, w, top, bottom, l, t, r, b));
        assertEquals(BorderDrag.Border.TOP, TilingInput.holdAt(500f, 60f, w, top, bottom, l, t, r, b));
        assertEquals(BorderDrag.Border.BOTTOM, TilingInput.holdAt(500f, 1929f, w, top, bottom, l, t, r, b));
        assertEquals(BorderDrag.Border.NONE, TilingInput.holdAt(500f, 1000f, w, top, bottom, l, t, r, b));
        assertEquals(BorderDrag.Border.NONE, TilingInput.holdAt(5f, 60f, w, top, bottom, l, t, r, b));
        assertEquals(BorderDrag.Border.NONE, TilingInput.holdAt(995f, 1950f, w, top, bottom, l, t, r, b));
        assertEquals(BorderDrag.Border.NONE, TilingInput.holdAt(-1f, 1000f, w, top, bottom, l, t, r, b));
        assertEquals("under Android's bars", BorderDrag.Border.NONE,
            TilingInput.holdAt(500f, 20f, w, top, bottom, l, t, r, b));
        assertEquals(BorderDrag.Border.NONE, TilingInput.holdAt(500f, 1990f, w, top, bottom, l, t, r, b));
        assertEquals(BorderDrag.Border.NONE, TilingInput.holdAt(5f, 1000f, 0f, top, bottom, l, t, r, b));
    }

    @Test
    public void aFullScreenRoomHasNoAirSoTheWindowsOwnBandHolds() {
        // The full room: 0..1000 by 50..1960 (only Android's bars clear), a 31 px band.
        float w = 1000f, top = 50f, bottom = 1960f, band = 31f;
        float l = 0f, t = 50f, r = 1000f, b = 1960f;
        assertEquals("no air round a full-screen room", BorderDrag.Border.NONE,
            TilingInput.holdAt(5f, 1000f, w, top, bottom, l, t, r, b));
        assertEquals(BorderDrag.Border.LEFT, TilingInput.windowEdgeAt(5f, 1000f, w, top, bottom, l, t, r, b, band).side);
        assertEquals(TilingInput.Zone.Kind.WINDOW_EDGE,
            TilingInput.windowEdgeAt(5f, 1000f, w, top, bottom, l, t, r, b, band).kind);
        assertEquals(BorderDrag.Border.LEFT, TilingInput.windowEdgeAt(30.9f, 1000f, w, top, bottom, l, t, r, b, band).side);
        assertEquals(BorderDrag.Border.RIGHT, TilingInput.windowEdgeAt(969f, 1000f, w, top, bottom, l, t, r, b, band).side);
        assertEquals(BorderDrag.Border.TOP, TilingInput.windowEdgeAt(500f, 60f, w, top, bottom, l, t, r, b, band).side);
        assertEquals(BorderDrag.Border.BOTTOM, TilingInput.windowEdgeAt(500f, 1950f, w, top, bottom, l, t, r, b, band).side);
        assertEquals("the window's body", TilingInput.Zone.Kind.CONTENT,
            TilingInput.windowEdgeAt(31f, 1000f, w, top, bottom, l, t, r, b, band).kind);
        assertEquals("a corner", TilingInput.Zone.Kind.CONTENT,
            TilingInput.windowEdgeAt(5f, 60f, w, top, bottom, l, t, r, b, band).kind);
        assertEquals("under Android's bars", TilingInput.Zone.Kind.CONTENT,
            TilingInput.windowEdgeAt(500f, 20f, w, top, bottom, l, t, r, b, band).kind);
        assertEquals("no band", TilingInput.Zone.Kind.CONTENT,
            TilingInput.windowEdgeAt(5f, 1000f, w, top, bottom, l, t, r, b, 0f).kind);
    }

    @Test
    public void aWindowsOuterPixelIsNeverAHold() {
        float l = 31f, t = 81f, r = 969f, b = 1929f;
        assertEquals(BorderDrag.Border.NONE, TilingInput.holdAt(l, 1000f, 1000f, 50f, 1960f, l, t, r, b));
        assertEquals(BorderDrag.Border.NONE, TilingInput.holdAt(r - 0.5f, 1000f, 1000f, 50f, 1960f, l, t, r, b));
        assertEquals(BorderDrag.Border.NONE, TilingInput.holdAt(500f, t, 1000f, 50f, 1960f, l, t, r, b));
        assertEquals(BorderDrag.Border.NONE, TilingInput.holdAt(500f, b - 0.5f, 1000f, 50f, 1960f, l, t, r, b));
    }

    // ---- the zone under a press (#432; bays, ADR 0048) ---------------------------------------------

    /** The room 938 x 1848 at density 1, gap 20: a phone's one bay. */
    private static final Bays.Metrics ROOM = new Bays.Metrics(938f, 1848f, 20f, 1f, 0f, 0f);

    /** Windows 1, 2, 3 by the loop (a T), then 4 in a second bay when {@code four}. */
    private static List<Bays.Edge> edges(boolean four) {
        List<long[]> tiles = new java.util.ArrayList<>();
        Bays.State state = null;
        for (long id = 1; id <= (four ? 4 : 3); id++) {
            tiles.add(new long[] {id});
            state = Bays.sync(tiles, state, id, ROOM);
        }
        return Bays.arrange(state, ROOM).edges;
    }

    private static TilingInput.Zone zone(List<Bays.Edge> edges, float x, float y, float scroll) {
        // The view is 1000 by 2000; the room starts at 31, 81 as in the border tests; bars 50 and 40.
        return TilingInput.edgeZoneAt(x, y, 1000f, 50f, 1960f, 31f, 81f, 969f, 1929f, edges, scroll, 24f);
    }

    @Test
    public void theOuterAirIsAnOuterZoneWithItsBorderAndNeverResizes() {
        List<Bays.Edge> e = edges(false);
        TilingInput.Zone left = zone(e, 10f, 1000f, 0f);
        assertEquals(TilingInput.Zone.Kind.OUTER, left.kind);
        assertEquals(BorderDrag.Border.LEFT, left.side);
        assertFalse(left.resizes());
        assertEquals(BorderDrag.Border.TOP, zone(e, 500f, 60f, 0f).side);
        assertEquals(BorderDrag.Border.BOTTOM, zone(e, 500f, 1940f, 0f).side);
        assertEquals(BorderDrag.Border.RIGHT, zone(e, 990f, 1000f, 0f).side);
    }

    @Test
    public void theEdgeBetweenTheRowsStepsUpOrDownAndDragsUpAndDown() {
        // The T's rows part at 914 .. 934 in the room, 81 below the view's top.
        TilingInput.Zone upper = zone(edges(false), 300f, 81f + 920f, 0f);
        assertEquals(TilingInput.Zone.Kind.EDGE, upper.kind);
        assertEquals(BorderDrag.Border.TOP, upper.side);
        assertTrue(upper.resizes());
        assertFalse(upper.dragsSideways());
        assertEquals(BorderDrag.Border.BOTTOM, zone(edges(false), 300f, 81f + 930f, 0f).side);
    }

    @Test
    public void theEdgeBetweenSideBySidePanesDragsSideways() {
        // The bottom row parts at 459 .. 479.
        TilingInput.Zone z = zone(edges(false), 31f + 462f, 81f + 1400f, 0f);
        assertEquals(TilingInput.Zone.Kind.EDGE, z.kind);
        assertEquals(BorderDrag.Border.LEFT, z.side);
        assertTrue(z.dragsSideways());
        assertEquals(31f + 469f, z.centreX, 0.01f);
        // The top row has no such edge.
        assertEquals(TilingInput.Zone.Kind.CONTENT, zone(edges(false), 31f + 469f, 81f + 400f, 0f).kind);
    }

    @Test
    public void aWindowsBodyIsContentAndTheGapBetweenBaysIsNoEdge() {
        List<Bays.Edge> e = edges(true);
        assertEquals(TilingInput.Zone.Kind.CONTENT, zone(e, 300f, 81f + 400f, 0f).kind);
        // Scrolled to the second bay, the gap before it is no edge: a push never crosses a bay.
        assertEquals(TilingInput.Zone.Kind.CONTENT, zone(e, 31f + 2f, 81f + 400f, 958f).kind);
    }

    @Test
    public void theRowsScrollMovesTheEdges() {
        List<Bays.Edge> e = edges(true);
        assertEquals(TilingInput.Zone.Kind.EDGE, zone(e, 31f + 462f, 81f + 1400f, 0f).kind);
        assertEquals(TilingInput.Zone.Kind.CONTENT, zone(e, 31f + 462f, 81f + 1400f, 958f).kind);
    }

    @Test
    public void theLayoutToggleIsAutoTileOnAWorkspaceOnly() {
        // ADR 0050: the Workspace in front's Auto tile; nothing on Home.
        assertEquals(TilingInput.Command.AUTO_TILE,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WORKSPACE_LAYOUT_TOGGLE, true));
        assertEquals(TilingInput.Command.NONE,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WORKSPACE_LAYOUT_TOGGLE, false));
    }

    @Test
    public void windowNIsCountedInMarkOrderTabsAndStackedIncluded() {
        // 2026-11-29: leader+N counts every window the bar's marks show, a hidden tab included.
        TilingStack stack = TilingStack.empty(1);
        long a = stack.open(WindowSpec.shell("/home"));
        long b = stack.open(WindowSpec.shell("/home"));
        long c = stack.open(WindowSpec.shell("/home"));
        long d = stack.open(WindowSpec.shell("/home"));
        // b and c share a tile as tabs, b shown: c is hidden and still counted.
        assertTrue(stack.joinTab(c, b));
        stack.focusWindow(b);
        TilingWorkspace workspace = stack.workspace(stack.placeOf(a).workspaceNumber());
        assertEquals(a, TilingInput.windowNumbered(workspace, 1));
        assertEquals(b, TilingInput.windowNumbered(workspace, 2));
        assertEquals(c, TilingInput.windowNumbered(workspace, 3));
        assertEquals(d, TilingInput.windowNumbered(workspace, 4));
        assertEquals(TilingStack.NO_WINDOW, TilingInput.windowNumbered(workspace, 5));
        assertEquals(TilingStack.NO_WINDOW, TilingInput.windowNumbered(null, 1));
        assertEquals(3, TilingInput.windowToGo(LauncherToolRegistry.TOOL_WINDOW_GO_PREFIX + "3"));
        assertEquals(10, TilingInput.windowToGo(LauncherToolRegistry.TOOL_WINDOW_GO_PREFIX + "10"));
        assertEquals(0, TilingInput.windowToGo(LauncherToolRegistry.TOOL_WORKSPACE_GO_PREFIX + "3"));
    }

    @Test
    public void floatAndPinAreTheStacksWhereverTheyComeFrom() {
        // On Home the focused window is a Home page's Float: Pin applies, and Float has nothing to tile.
        for (boolean workspace : new boolean[] {true, false}) {
            assertEquals(TilingInput.Command.FLOAT,
                TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_FLOAT, workspace));
            assertEquals(TilingInput.Command.PIN,
                TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_PIN, workspace));
        }
    }

    @Test
    public void theFullScreenToolIsTheDesktopsOnlyOnAWorkspace() {
        assertEquals(TilingInput.Command.TOGGLE_FULLSCREEN,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_FULLSCREEN, true));
        assertEquals(TilingInput.Command.NONE,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_FULLSCREEN, false));
    }


    @Test
    public void theChordTablesToolsAreCommandsAndWorkspaceTenIsOne() {
        assertEquals(TilingInput.Command.CONSUME_LEFT,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_CONSUME_LEFT, true));
        assertEquals(TilingInput.Command.WIDTH_NEXT,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_WIDTH_NEXT, true));
        assertEquals(TilingInput.Command.NONE,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_WIDTH_NEXT, false));
        assertEquals(TilingInput.Command.WORKSPACE_DOWN,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WORKSPACE_NEXT, false));
        assertEquals(TilingInput.Command.UP,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_FOCUS_UP, true));
        assertEquals(10, TilingInput.workspaceToGo(LauncherToolRegistry.TOOL_WORKSPACE_GO_PREFIX + "10"));
        assertEquals(0, TilingInput.workspaceToGo(LauncherToolRegistry.TOOL_WORKSPACE_GO_PREFIX + "11"));
        assertEquals(0, TilingInput.workspaceToSendTo(LauncherToolRegistry.TOOL_WINDOW_SEND_PREFIX + "0"));
    }

    @Test
    public void newBayAndSplitAreTheirOwnCommandsFromHomeToo() {
        assertEquals(TilingInput.Command.NEW_TERMINAL_BAY,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_NEW_BAY, false));
        // The retired window.new_left still opens a bay to the right.
        assertEquals(TilingInput.Command.NEW_TERMINAL_BAY,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_NEW_LEFT, false));
        assertEquals(TilingInput.Command.SPLIT,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_SPLIT, true));
    }

    @Test
    public void theLeadersMovesAndTabGroupAreTheWorkspacesOnly() {
        assertEquals(TilingInput.Command.MOVE_LEFT,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_MOVE_LEFT, true));
        assertEquals(TilingInput.Command.MOVE_RIGHT,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_MOVE_RIGHT, true));
        assertEquals(TilingInput.Command.MOVE_UP,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_MOVE_UP, true));
        assertEquals(TilingInput.Command.MOVE_DOWN,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_MOVE_DOWN, true));
        assertEquals(TilingInput.Command.TAB, TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_TAB, true));
        assertEquals(TilingInput.Command.NONE, TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_TAB, false));
        assertEquals(TilingInput.Command.NONE,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_MOVE_UP, false));
    }

    @Test
    public void workspaceNumbersComeOutOfTheNumberedTools() {
        assertEquals(1, TilingInput.workspaceToGo("workspace.go.1"));
        assertEquals(9, TilingInput.workspaceToGo("workspace.go.9"));
        assertEquals(0, TilingInput.workspaceToGo("workspace.go.0"));
        assertEquals("leader+0 (K7)", 10, TilingInput.workspaceToGo("workspace.go.10"));
        assertEquals(0, TilingInput.workspaceToGo("window.send.2"));
        assertEquals(0, TilingInput.workspaceToGo(null));
        assertEquals(3, TilingInput.workspaceToSendTo("window.send.3"));
        assertEquals(0, TilingInput.workspaceToSendTo("workspace.go.3"));
    }

    private static final float SLOP = 8f;

    @Test
    public void aSwipeInwardFromASideEdgeStepsAndOutwardOrAlongCancels() {
        BorderDrag.Border r = BorderDrag.Border.RIGHT;
        BorderDrag.Border l = BorderDrag.Border.LEFT;
        assertEquals(TilingInput.Swipe.WAIT, TilingInput.swipe(r, -3f, 2f, SLOP));
        assertEquals(TilingInput.Swipe.STEP, TilingInput.swipe(r, -20f, 4f, SLOP));
        assertEquals(TilingInput.Swipe.CANCEL, TilingInput.swipe(r, 20f, 0f, SLOP));
        assertEquals(TilingInput.Swipe.CANCEL, TilingInput.swipe(r, -4f, 30f, SLOP));
        assertEquals(TilingInput.Swipe.STEP, TilingInput.swipe(l, 20f, -4f, SLOP));
        assertEquals(TilingInput.Swipe.CANCEL, TilingInput.swipe(l, -20f, 0f, SLOP));
        assertEquals("the step goes toward the held edge's side", r, TilingInput.swipeSide(r, 0f));
        assertEquals(l, TilingInput.swipeSide(l, 5f));
    }

    @Test
    public void aSwipeFromTheTopOrBottomEdgeDragsThePageEitherWayAndSidewaysCancels() {
        for (BorderDrag.Border held : new BorderDrag.Border[] {BorderDrag.Border.TOP, BorderDrag.Border.BOTTOM}) {
            assertEquals(TilingInput.Swipe.STEP, TilingInput.swipe(held, 2f, 30f, SLOP));
            assertEquals(TilingInput.Swipe.STEP, TilingInput.swipe(held, 2f, -30f, SLOP));
            assertEquals(TilingInput.Swipe.CANCEL, TilingInput.swipe(held, 30f, 3f, SLOP));
            assertEquals("down shows the place above", BorderDrag.Border.TOP, TilingInput.swipeSide(held, 30f));
            assertEquals("up shows the place below", BorderDrag.Border.BOTTOM, TilingInput.swipeSide(held, -30f));
        }
    }

    @Test
    public void aStepZoneKeepsItsKindAndTakesTheSwipesSide() {
        TilingInput.Zone zone = TilingInput.windowEdgeAt(500f, 5f, 1000f, 0f, 2000f, 0f, 0f, 1000f, 2000f, 40f);
        assertEquals(TilingInput.Zone.Kind.WINDOW_EDGE, zone.kind);
        assertTrue(TilingInput.isOuterEdge(zone));
        TilingInput.Zone other = TilingInput.withSide(zone, BorderDrag.Border.BOTTOM);
        assertEquals(TilingInput.Zone.Kind.WINDOW_EDGE, other.kind);
        assertEquals(BorderDrag.Border.BOTTOM, other.side);
        assertFalse(TilingInput.isOuterEdge(TilingInput.zoneNone()));
    }

    private static Bays.Edge edgeAt(boolean horizontal, float l, float t, float r, float b) {
        return new Bays.Edge(0, new int[0], horizontal, l, t, r, b, true, new long[] {1}, new long[] {2}, 0f, 0f, 0f);
    }

    private static TilingInput.Zone zoneWithPills(List<Bays.Edge> edges, float x, float y, float[] pills) {
        return TilingInput.edgeZoneAt(x, y, 1000f, 50f, 1960f, 31f, 81f, 969f, 1929f, edges, 0f, 24f, pills,
            pills.length / 4);
    }

    @Test
    public void aPillUnderAGapIsThePillsNotTheGapsAndTheGapKeepsTheRestOfItsStrip() {
        // A T: a gap of 8 across the room at 900..908 (room coordinates), a window under it from 908.
        List<Bays.Edge> edges = java.util.Collections.singletonList(edgeAt(true, 0f, 900f, 938f, 908f));
        // The pill's touch rectangle: 96 wide, 22 deep, centred on the window under the gap.
        float[] pill = {421f, 908f, 517f, 930f};
        float x = 31f + 469f;
        float y = 81f + 910f;
        assertEquals(TilingInput.Zone.Kind.EDGE, TilingInput.edgeZoneAt(x, y, 1000f, 50f, 1960f, 31f, 81f, 969f,
            1929f, edges, 0f, 24f).kind);
        assertEquals("on the pill the window wins", TilingInput.Zone.Kind.CONTENT, zoneWithPills(edges, x, y, pill).kind);
        assertEquals("above the pill the gap still holds", TilingInput.Zone.Kind.EDGE,
            zoneWithPills(edges, x, 81f + 903f, pill).kind);
        assertEquals("beside the pill the gap still holds", TilingInput.Zone.Kind.EDGE,
            zoneWithPills(edges, 31f + 100f, y, pill).kind);
    }

    @Test
    public void aNarrowPillOverAVerticalGapIsThePillsToo() {
        List<Bays.Edge> edges = java.util.Collections.singletonList(edgeAt(false, 300f, 0f, 308f, 1800f));
        float[] pill = {250f, 0f, 346f, 22f};
        assertEquals(TilingInput.Zone.Kind.CONTENT, zoneWithPills(edges, 31f + 304f, 81f + 10f, pill).kind);
        assertEquals(TilingInput.Zone.Kind.EDGE, zoneWithPills(edges, 31f + 304f, 81f + 200f, pill).kind);
        assertEquals("no pills, no change", TilingInput.Zone.Kind.EDGE,
            TilingInput.edgeZoneAt(31f + 304f, 81f + 10f, 1000f, 50f, 1960f, 31f, 81f, 969f, 1929f, edges, 0f, 24f,
                null, 0).kind);
    }

    @Test
    public void besideTerminalGestureEntersWorkspace() {
        // The Terminal gesture on Home is the next place, not down; Below keeps down.
        assertTrue(TilingInput.homeGestureGoesDown(false, false, true));
        assertEquals(TilingInput.Command.PLACE_NEXT,
            TilingInput.forTool(LauncherToolRegistry.TOOL_SESSION_NEXT, false, StackAxis.BESIDE));
        assertEquals(TilingInput.Command.DOWN,
            TilingInput.forTool(LauncherToolRegistry.TOOL_SESSION_NEXT, false, StackAxis.BELOW));
    }

    @Test
    public void besideSessionToolsMapToPlaces() {
        assertEquals(TilingInput.Command.PLACE_PREVIOUS,
            TilingInput.forTool(LauncherToolRegistry.TOOL_SESSION_PREVIOUS, true, StackAxis.BESIDE));
        assertEquals("Home has no place before it", TilingInput.Command.NONE,
            TilingInput.forTool(LauncherToolRegistry.TOOL_SESSION_PREVIOUS, false, StackAxis.BESIDE));
        assertEquals(TilingInput.Command.UP,
            TilingInput.forTool(LauncherToolRegistry.TOOL_SESSION_PREVIOUS, true, StackAxis.BELOW));
    }
}
