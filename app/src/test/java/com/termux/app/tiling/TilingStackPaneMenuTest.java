package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The stack's rules behind a held mark's pane menu (#425): reorder, minimise, maximise. */
public class TilingStackPaneMenuTest {

    private static final PaneSpec SHELL = PaneSpec.shell("/home");

    /** Workspace 1 with {@code count} tiled shells in order, focused on the last. */
    private static long[] workspaceWith(TilingStack stack, int count) {
        stack.goTo(Place.workspace(1));
        long[] ids = new long[count];
        for (int i = 0; i < count; i++) ids[i] = stack.open(SHELL);
        return ids;
    }

    private static List<Long> order(TilingStack stack) {
        List<Long> ids = new ArrayList<>();
        for (TilingPane pane : stack.workspace(1).panes()) ids.add(pane.id());
        return ids;
    }

    private static List<List<Long>> groups(TilingStack stack) {
        List<List<Long>> groups = new ArrayList<>();
        for (TileGroup group : stack.workspace(1).groups()) {
            List<Long> ids = new ArrayList<>();
            for (TilingPane pane : group.panes()) ids.add(pane.id());
            groups.add(ids);
        }
        return groups;
    }

    // ---- moveWithin ------------------------------------------------------------------------------

    @Test
    public void aPaneMovesToAnotherSlotOfItsWorkspaceAndTheRestKeepTheirOrder() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 4);

        assertTrue(stack.moveWithin(w[0], 2));
        assertEquals(Arrays.asList(w[1], w[2], w[0], w[3]), order(stack));

        assertTrue(stack.moveWithin(w[3], 0));
        assertEquals(Arrays.asList(w[3], w[1], w[2], w[0]), order(stack));
    }

    @Test
    public void aSlotPastTheEndIsTheLastAndTheSameSlotChangesNothing() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 3);

        assertTrue(stack.moveWithin(w[0], 99));
        assertEquals(Arrays.asList(w[1], w[2], w[0]), order(stack));
        assertFalse(stack.moveWithin(w[0], 2));
        assertFalse(stack.moveWithin(w[0], 5));
    }

    @Test
    public void focusStaysWhereItWasWhenAWindowMoves() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 3);
        stack.focusPane(w[1]);

        stack.moveWithin(w[0], 2);

        assertEquals(w[1], stack.focusedPaneId());
    }

    @Test
    public void aPaneSharingATileLeavesItAsATileOfItsOwn() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 3);
        assertTrue(stack.stack(w[1], w[0]));
        assertEquals(Arrays.asList(Arrays.asList(w[0], w[1]), Arrays.asList(w[2])), groups(stack));

        assertTrue(stack.moveWithin(w[1], 1));

        assertEquals(Arrays.asList(Arrays.asList(w[0]), Arrays.asList(w[1]), Arrays.asList(w[2])),
            groups(stack));
    }

    @Test
    public void aFloatOrAHomeFloatHasNoSlotToMoveTo() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 2);
        stack.setFloat(w[1], true);
        assertFalse(stack.moveWithin(w[1], 0));

        long home = stack.openIn(Place.home(0), SHELL, true);
        assertFalse(stack.moveWithin(home, 0));
        assertFalse(stack.moveWithin(12345L, 0));
    }

    // ---- minimise --------------------------------------------------------------------------------

    @Test
    public void theOnlyPaneMinimisedIsNoLongerFullScreen() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 1);
        assertTrue(stack.setFullScreen(w[0], true));

        assertTrue(stack.setMinimised(w[0], true));

        assertFalse(stack.pane(w[0]).isFullScreen());
        assertEquals(null, stack.fullScreenPane(1));
    }

    @Test
    public void aMinimisedPaneKeepsItsPlaceButNoSidewaysStepLandsOnIt() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 3);
        stack.focusPane(w[0]);

        assertTrue(stack.setMinimised(w[1], true));

        assertTrue(stack.pane(w[1]).isMinimised());
        assertEquals(Arrays.asList(w[0], w[1], w[2]), order(stack));
        assertTrue(stack.focusRight());
        assertEquals(w[2], stack.focusedPaneId());
        assertTrue(stack.focusLeft());
        assertEquals(w[0], stack.focusedPaneId());
    }

    @Test
    public void minimisingTheFocusedPaneHandsFocusToTheNextShownOne() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 3);
        stack.focusPane(w[1]);

        stack.setMinimised(w[1], true);

        assertEquals(w[2], stack.focusedPaneId());
        stack.setMinimised(w[2], true);
        assertEquals(w[0], stack.focusedPaneId());
    }

    @Test
    public void theOnlyShownPaneMinimisedKeepsFocusAndItsWorkspace() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 1);

        assertTrue(stack.setMinimised(w[0], true));

        assertEquals(w[0], stack.focusedPaneId());
        assertEquals(2, stack.workspaceCount());
        assertFalse(stack.workspace(1).isEmpty());
    }

    @Test
    public void focusingAMinimisedPaneRestoresIt() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 2);
        stack.setMinimised(w[0], true);

        assertTrue(stack.focusPane(w[0]));

        assertFalse(stack.pane(w[0]).isMinimised());
        assertEquals(w[0], stack.focusedPaneId());
    }

    @Test
    public void aMinimisedPaneLeavesItsStackFirstButATabGroupGoesWhole() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 3);
        stack.joinTab(w[1], w[0]);

        assertTrue(stack.setMinimised(w[1], true));

        // The tab group minimises as one, its tabs kept together.
        assertEquals(Arrays.asList(Arrays.asList(w[0], w[1]), Arrays.asList(w[2])), groups(stack));
        assertTrue(stack.pane(w[0]).isMinimised());
        assertFalse(stack.joinTab(w[2], w[1]));
        assertFalse(stack.stack(w[2], w[1]));

        // A stacked pane leaves its column first.
        TilingStack stacked = TilingStack.empty(1);
        long[] s = workspaceWith(stacked, 2);
        assertTrue(stacked.stack(s[1], s[0]));
        assertTrue(stacked.setMinimised(s[1], true));
        assertEquals(Arrays.asList(Arrays.asList(s[0]), Arrays.asList(s[1])), groups(stacked));
        assertFalse(stacked.pane(s[0]).isMinimised());
    }

    @Test
    public void movingOrFloatingAMinimisedPaneShowsItAgain() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 2);
        stack.setMinimised(w[0], true);
        stack.setFloat(w[0], true);
        assertFalse(stack.pane(w[0]).isMinimised());

        stack.setMinimised(w[1], true);
        stack.movePane(w[1], Place.workspace(2));
        assertFalse(stack.pane(w[1]).isMinimised());
    }

    @Test
    public void minimisingTwiceOrAnUnknownPaneChangesNothing() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 2);
        assertTrue(stack.setMinimised(w[0], true));
        assertFalse(stack.setMinimised(w[0], true));
        assertFalse(stack.setMinimised(w[1], false));
        assertFalse(stack.setMinimised(999L, true));
    }

    // ---- maximise --------------------------------------------------------------------------------

    @Test
    public void aTileIsMaximisedAndBackAndAFloatIsNot() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 2);

        assertTrue(stack.setMaximised(w[0], true));
        assertTrue(stack.pane(w[0]).isMaximised());
        assertFalse(stack.setMaximised(w[0], true));
        assertTrue(stack.setMaximised(w[0], false));
        assertFalse(stack.pane(w[0]).isMaximised());

        stack.setFloat(w[1], true);
        assertFalse(stack.setMaximised(w[1], true));
    }

    @Test
    public void floatingOrMinimisingAMaximisedPaneEndsItsMaximise() {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 2);
        stack.setMaximised(w[0], true);
        stack.setMinimised(w[0], true);
        assertFalse(stack.pane(w[0]).isMaximised());

        stack.focusPane(w[0]);
        stack.setMaximised(w[0], true);
        stack.setFloat(w[0], true);
        assertFalse(stack.pane(w[0]).isMaximised());
    }

    // ---- the saved form --------------------------------------------------------------------------

    @Test
    public void minimisedAndMaximisedComeBackFromTheSavedForm() throws Exception {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 3);
        stack.setMinimised(w[0], true);
        stack.setMaximised(w[1], true);

        TilingStack back = TilingStack.fromJson(stack.toJson());

        assertTrue(back.pane(w[0]).isMinimised());
        assertFalse(back.pane(w[0]).isMaximised());
        assertTrue(back.pane(w[1]).isMaximised());
        assertFalse(back.pane(w[2]).isMinimised());
    }

    @Test
    public void whoGetsAPanesSwipesComesBackFromTheSavedForm() throws Exception {
        TilingStack stack = TilingStack.empty(1);
        long[] w = workspaceWith(stack, 2);
        assertTrue(stack.setSwipesToProgram(w[0], true));

        TilingStack back = TilingStack.fromJson(stack.toJson());

        assertTrue(back.pane(w[0]).sendsSwipesToProgram());
        assertFalse(back.pane(w[1]).sendsSwipesToProgram());
    }
}
