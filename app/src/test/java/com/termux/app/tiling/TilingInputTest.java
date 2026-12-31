package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import com.termux.launcherctl.LauncherToolRegistry;

import org.junit.Test;

import java.util.List;

/** The ways into the tracer's moves (#418): chords, v1's tools, Home's gesture and the gaps. */
public class TilingInputTest {

    @Test
    public void newPaneAndNewPaneOpenEverywhereAndTheirOldIdsStillDo() {
        for (boolean workspace : new boolean[] {true, false}) {
            assertEquals(TilingInput.Command.NEW_PANE,
                TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_NEW, workspace));
            assertEquals(TilingInput.Command.NEW_PANE, TilingInput.forTool("session.new", workspace));
            assertEquals(TilingInput.Command.NEW_WINDOW,
                TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_NEW, workspace));
            assertEquals(TilingInput.Command.NEW_WINDOW, TilingInput.forTool("window.new_bay", workspace));
            assertEquals(TilingInput.Command.NEW_WINDOW, TilingInput.forTool("window.new_left", workspace));
        }
    }

    @Test
    public void paneStepsWalkPanesAndWorkspaceStepsWalkWorkspaces() {
        assertEquals(TilingInput.Command.WINDOW_NEXT, TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_NEXT, true));
        assertEquals(TilingInput.Command.WINDOW_PREVIOUS, TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_PREVIOUS, true));
        assertEquals(TilingInput.Command.WORKSPACE_DOWN, TilingInput.forTool(LauncherToolRegistry.TOOL_WORKSPACE_NEXT, true));
        assertEquals(TilingInput.Command.WORKSPACE_UP, TilingInput.forTool(LauncherToolRegistry.TOOL_WORKSPACE_PREVIOUS, true));
        assertEquals("session.next was the step down", TilingInput.Command.WORKSPACE_DOWN,
            TilingInput.forTool("session.next", true));
        assertEquals(TilingInput.Command.CLOSE, TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_CLOSE_FOCUSED, true));
        assertEquals("window.close closed the pane", TilingInput.Command.CLOSE, TilingInput.forTool("window.close", true));
    }

    @Test
    public void onHomeOnlyTheStepDownIsTheStacks() {
        assertEquals(TilingInput.Command.WORKSPACE_DOWN, TilingInput.forTool(LauncherToolRegistry.TOOL_WORKSPACE_NEXT, false));
        assertEquals(TilingInput.Command.NONE, TilingInput.forTool(LauncherToolRegistry.TOOL_WORKSPACE_PREVIOUS, false));
        assertEquals(TilingInput.Command.NONE, TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_NEXT, false));
    }

    /** The steps go on from the Assistant beside a Workspace; what needs a pane in front does not run on a hidden one. */
    @Test
    public void onTheAssistantBesideAWorkspaceTheStepsGoOn() {
        String[] steps = {LauncherToolRegistry.TOOL_WINDOW_NEXT, LauncherToolRegistry.TOOL_PANE_FOCUS_RIGHT,
            LauncherToolRegistry.TOOL_PANE_FOCUS_UP, LauncherToolRegistry.TOOL_PANE_FOCUS_DOWN,
            LauncherToolRegistry.TOOL_WORKSPACE_PREVIOUS, LauncherToolRegistry.TOOL_WORKSPACE_NEXT};
        TilingInput.Command[] go = {TilingInput.Command.RIGHT, TilingInput.Command.RIGHT, TilingInput.Command.UP,
            TilingInput.Command.DOWN, TilingInput.Command.WORKSPACE_UP, TilingInput.Command.WORKSPACE_DOWN};
        for (int i = 0; i < steps.length; i++)
            assertEquals(steps[i], go[i], TilingInput.forToolBesideWorkspace(steps[i]));
        for (String needsAPane : new String[] {LauncherToolRegistry.TOOL_PANE_CLOSE_FOCUSED,
                LauncherToolRegistry.TOOL_PANE_FULLSCREEN, LauncherToolRegistry.TOOL_PANE_SIZE_NEXT,
                LauncherToolRegistry.TOOL_PANE_POP_OUT, LauncherToolRegistry.TOOL_PANE_MOVE_LEFT,
                LauncherToolRegistry.TOOL_WINDOW_PREVIOUS, LauncherToolRegistry.TOOL_PANE_FOCUS_LEFT})
            assertEquals(needsAPane, TilingInput.Command.NONE, TilingInput.forToolBesideWorkspace(needsAPane));
        assertEquals(TilingInput.Command.NEW_PANE,
            TilingInput.forToolBesideWorkspace(LauncherToolRegistry.TOOL_PANE_NEW));
        assertEquals(TilingInput.Command.NONE, TilingInput.forToolBesideWorkspace(null));
    }

    @Test
    public void theFullScreenToolIsTheDesktopsOnlyOnAWorkspace() {
        assertEquals(TilingInput.Command.TOGGLE_FULLSCREEN,
            TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_FULLSCREEN, true));
        assertEquals(TilingInput.Command.NONE,
            TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_FULLSCREEN, false));
    }


    @Test
    public void theChordTablesToolsAreCommandsAndWorkspaceTenIsOne() {
        assertEquals("window.consume_left is retired", TilingInput.Command.NONE,
            TilingInput.forTool("window.consume_left", true));
        assertEquals(TilingInput.Command.SIZE_NEXT,
            TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_SIZE_NEXT, true));
        assertEquals(TilingInput.Command.NONE,
            TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_SIZE_NEXT, false));
        assertEquals(TilingInput.Command.WORKSPACE_DOWN,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WORKSPACE_NEXT, false));
        assertEquals(TilingInput.Command.UP,
            TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_FOCUS_UP, true));
        assertEquals(10, TilingInput.workspaceToGo(LauncherToolRegistry.TOOL_WORKSPACE_GO_PREFIX + "10"));
        assertEquals(15, TilingInput.workspaceToGo(LauncherToolRegistry.TOOL_WORKSPACE_GO_PREFIX + "15"));
        assertEquals(0, TilingInput.workspaceToGo(LauncherToolRegistry.TOOL_WORKSPACE_GO_PREFIX + "16"));
        assertEquals(0, TilingInput.workspaceToGo(LauncherToolRegistry.TOOL_WORKSPACE_GO_PREFIX + "01"));
        assertEquals(0, TilingInput.workspaceToSendTo(LauncherToolRegistry.TOOL_PANE_SEND_PREFIX + "0"));
    }

    @Test
    public void newPaneAndSplitAreTheirOwnCommandsFromHomeToo() {
        assertEquals(TilingInput.Command.NEW_WINDOW,
            TilingInput.forTool(LauncherToolRegistry.TOOL_WINDOW_NEW, false));
        // The retired window.new_left still opens a pane to the right.
        assertEquals(TilingInput.Command.NEW_WINDOW,
            TilingInput.forTool("window.new_left", false));
        assertEquals(TilingInput.Command.SPLIT,
            TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_SPLIT, true));
    }

    @Test
    public void theLeadersMovesAndTabGroupAreTheWorkspacesOnly() {
        assertEquals(TilingInput.Command.MOVE_LEFT,
            TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_MOVE_LEFT, true));
        assertEquals(TilingInput.Command.MOVE_RIGHT,
            TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_MOVE_RIGHT, true));
        assertEquals(TilingInput.Command.MOVE_UP,
            TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_MOVE_UP, true));
        assertEquals(TilingInput.Command.MOVE_DOWN,
            TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_MOVE_DOWN, true));
        assertEquals(TilingInput.Command.TAB, TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_TAB, true));
        assertEquals(TilingInput.Command.NONE, TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_TAB, false));
        assertEquals(TilingInput.Command.NONE,
            TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_MOVE_UP, false));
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

    private static Windows.Edge edgeAt(boolean horizontal, float l, float t, float r, float b) {
        return new Windows.Edge(0, new int[0], horizontal, l, t, r, b, true, new long[] {1}, new long[] {2}, 0f, 0f, 0f, false,
            new Windows.Box(-1e6f, -1e6f, 1e6f, 1e6f, 0f));
    }

    private static TilingInput.Zone zoneWithPills(List<Windows.Edge> edges, float x, float y, float[] pills) {
        return TilingInput.edgeZoneAt(x, y, 50f, 1960f, 31f, 81f, 969f, 1929f, edges, 0f, 24f, pills,
            pills.length / 4);
    }

    @Test
    public void aPillUnderAGapIsThePillsNotTheGapsAndTheGapKeepsTheRestOfItsStrip() {
        // A T: a gap of 8 across the room at 900..908 (room coordinates), a pane under it from 908.
        List<Windows.Edge> edges = java.util.Collections.singletonList(edgeAt(true, 0f, 900f, 938f, 908f));
        // The pill's touch rectangle: 96 wide, 22 deep, centred on the pane under the gap.
        float[] pill = {421f, 908f, 517f, 930f};
        float x = 31f + 469f;
        float y = 81f + 910f;
        assertEquals(TilingInput.Zone.Kind.EDGE, TilingInput.edgeZoneAt(x, y, 50f, 1960f, 31f, 81f, 969f,
            1929f, edges, 0f, 24f).kind);
        assertEquals("on the pill the window wins", TilingInput.Zone.Kind.CONTENT, zoneWithPills(edges, x, y, pill).kind);
        assertEquals("above the pill the gap still holds", TilingInput.Zone.Kind.EDGE,
            zoneWithPills(edges, x, 81f + 903f, pill).kind);
        assertEquals("beside the pill the gap still holds", TilingInput.Zone.Kind.EDGE,
            zoneWithPills(edges, 31f + 100f, y, pill).kind);
    }

    @Test
    public void aNarrowPillOverAVerticalGapIsThePillsToo() {
        List<Windows.Edge> edges = java.util.Collections.singletonList(edgeAt(false, 300f, 0f, 308f, 1800f));
        float[] pill = {250f, 0f, 346f, 22f};
        assertEquals(TilingInput.Zone.Kind.CONTENT, zoneWithPills(edges, 31f + 304f, 81f + 10f, pill).kind);
        assertEquals(TilingInput.Zone.Kind.EDGE, zoneWithPills(edges, 31f + 304f, 81f + 200f, pill).kind);
        assertEquals("no pills, no change", TilingInput.Zone.Kind.EDGE,
            TilingInput.edgeZoneAt(31f + 304f, 81f + 10f, 50f, 1960f, 31f, 81f, 969f, 1929f, edges, 0f, 24f,
                null, 0).kind);
    }

    @Test
    public void besideTerminalGestureEntersWorkspace() {
        // The Terminal gesture on Home is the next place, not down; Below keeps down.
        assertTrue(TilingInput.homeGestureGoesDown(false, false, true));
    }

    @Test
    public void theResizeWordsAreIncreaseAndDecreaseAndTheOldOnesStillResize() {
        assertEquals(TilingInput.Command.WIDTH_INCREASE, TilingInput.forTool(LauncherToolRegistry.TOOL_PANE_WIDTH_INCREASE, true));
        assertEquals(TilingInput.Command.WIDTH_INCREASE, TilingInput.forTool("window.wider", true));
        assertEquals(TilingInput.Command.WIDTH_DECREASE, TilingInput.forTool("window.narrower", true));
        assertEquals(TilingInput.Command.HEIGHT_INCREASE, TilingInput.forTool("window.taller", true));
        assertEquals(TilingInput.Command.HEIGHT_DECREASE, TilingInput.forTool("window.shorter", true));
        assertEquals(TilingInput.Command.MAXIMISE, TilingInput.forTool("window.full_width", true));
        assertEquals(3, TilingInput.paneToGo("window.go.3"));
        assertEquals(4, TilingInput.workspaceToSendTo("window.send.4"));
    }
}
