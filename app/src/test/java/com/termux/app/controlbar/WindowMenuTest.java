package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.WindowMenu.Action;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.WindowSpec;
import com.termux.app.tiling.WorkspaceLayout;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Which rows a window's menu holds (spec "The tiling wall", The window menu), from the stack as it stands. */
public class WindowMenuTest {

    private static final WindowSpec SHELL = WindowSpec.shell("/home");
    private static final WindowSpec APP = WindowSpec.linuxApp("org.example.app", "App");
    private static final WindowSpec DISPLAY = WindowSpec.display();

    private static List<Action> actions(List<WindowMenu.Row> rows) {
        List<Action> actions = new ArrayList<>();
        for (WindowMenu.Row row : rows) actions.add(row.action);
        return actions;
    }

    private static TilingStack stack() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        return stack;
    }

    @Test
    public void aTilesMenuIsWhatDraggingCannotDoWindowSizeFirst() {
        // Spec "The tiling wall", The window menu: Window size, Split both ways, Send to another
        // Workspace, Float above tiles, Rename. Minimize, maximize and close are the pill's.
        TilingStack stack = stack();
        long shell = stack.open(SHELL);
        stack.open(SHELL);

        assertEquals(Arrays.asList(Action.WIDTH, Action.SPLIT_BESIDE, Action.SPLIT_STACKED, Action.MOVE_LIST,
            Action.FLOAT, Action.RENAME), actions(WindowMenu.subjectOf(stack, shell, true).rows));
    }

    @Test
    public void aLinuxAppKeepsItsOwnScale() {
        TilingStack stack = stack();
        long app = stack.open(APP);
        stack.open(SHELL);

        assertEquals(Arrays.asList(Action.WIDTH, Action.SPLIT_BESIDE, Action.SPLIT_STACKED, Action.MOVE_LIST,
            Action.FLOAT, Action.RENAME, Action.SCALE), actions(WindowMenu.subjectOf(stack, app, true).rows));
        assertFalse(actions(WindowMenu.subjectOf(stack, app, false).rows).contains(Action.SCALE));
    }

    @Test
    public void movingAndGroupingAreLeftToTheDrag() {
        TilingStack stack = stack();
        long a = stack.open(SHELL);
        long b = stack.open(SHELL);
        stack.joinTab(b, a);

        List<Action> rows = actions(WindowMenu.subjectOf(stack, b, false).rows);

        for (Action gone : Arrays.asList(Action.TAB_LIST, Action.STACK_LIST, Action.SEPARATE, Action.CLOSE,
            Action.MINIMISE, Action.MAXIMISE, Action.FULL_SCREEN, Action.EDIT_LOOK)) {
            assertFalse(gone + " is not in the menu", rows.contains(gone));
        }
    }

    @Test
    public void aFloatTilesAgainAndPins() {
        TilingStack stack = stack();
        long app = stack.open(APP);
        stack.open(SHELL);
        stack.setFloat(app, true);

        assertEquals(Arrays.asList(Action.MOVE_LIST, Action.TILE, Action.PIN, Action.RENAME),
            actions(WindowMenu.subjectOf(stack, app, false).rows));
        stack.setPinned(app, true);
        assertTrue(actions(WindowMenu.subjectOf(stack, app, false).rows).contains(Action.UNPIN));
    }

    @Test
    public void aFullScreenWindowOffersToLeaveIt() {
        TilingStack stack = stack();
        long shell = stack.open(SHELL);
        stack.setFullScreen(shell, true);

        assertEquals(Action.LEAVE_FULL_SCREEN, WindowMenu.subjectOf(stack, shell, false).rows.get(0).action);
    }

    @Test
    public void aMinimisedWindowOffersRestoreAndNothingThatLaysItOut() {
        TilingStack stack = stack();
        long app = stack.open(APP);
        stack.open(SHELL);
        stack.setMinimised(app, true);

        assertEquals(Arrays.asList(Action.RESTORE, Action.MOVE_LIST, Action.RENAME),
            actions(WindowMenu.subjectOf(stack, app, true).rows));
    }

    @Test
    public void moveListsEveryOtherWorkspaceTheNewOneAndHome() {
        TilingStack stack = stack();
        long a = stack.open(SHELL);
        stack.open(SHELL);
        stack.moveWindow(stack.open(SHELL), Place.workspace(2));

        WindowMenu.Subject menu = WindowMenu.subjectOf(stack, a, false);

        List<WindowMenu.Row> rows = menu.moveRows;
        assertEquals(3, rows.size());
        assertEquals(Place.workspace(2), rows.get(0).place);
        assertEquals(false, rows.get(0).newWorkspace);
        assertEquals(Place.workspace(3), rows.get(1).place);
        assertEquals(true, rows.get(1).newWorkspace);
        assertEquals(Place.home(0), rows.get(2).place);
    }

    @Test
    public void aWindowAloneInItsWorkspaceHasNoNewWorkspaceToMoveTo() {
        TilingStack stack = TilingStack.empty(0);
        long a = stack.open(SHELL);

        assertEquals(Arrays.asList(Action.WIDTH, Action.SPLIT_BESIDE, Action.SPLIT_STACKED, Action.FLOAT,
            Action.RENAME), actions(WindowMenu.subjectOf(stack, a, false).rows));
    }

    @Test
    public void theFlatRowsPutEachListsRowsInItsPlace() {
        TilingStack stack = stack();
        long a = stack.open(SHELL);
        stack.open(SHELL);

        List<Action> flat = actions(WindowMenu.subjectOf(stack, a, false).flat());

        assertEquals(Arrays.asList(Action.SET_WIDTH, Action.SET_WIDTH, Action.SET_WIDTH, Action.SET_WIDTH,
            Action.SPLIT_BESIDE, Action.SPLIT_STACKED, Action.MOVE, Action.MOVE, Action.FLOAT, Action.RENAME), flat);
    }

    @Test
    public void aScrollingTilesWidthRowOffersAThirdAHalfTwoThirdsAndFull() {
        // Round 3: the prototype's four widths in either orientation (round 2 had 1/2 and Full in portrait).
        TilingStack stack = stack();
        long a = stack.open(SHELL);

        List<Float> widths = new ArrayList<>();
        for (WindowMenu.Row row : WindowMenu.subjectOf(stack, a, false).widthRows) widths.add(row.width);

        assertEquals(Arrays.asList(1f / 3f, 0.5f, 2f / 3f, 1f), widths);
    }

    private static com.termux.app.tiling.Bays.Shape shape(long[] ids, float... panes) {
        return new com.termux.app.tiling.Bays.Shape(ids, panes, 0.6f);
    }

    @Test
    public void aPaneTakingAThirdOfItsBayStandsAtAThird() {
        // The gap between panes takes a little: a third is a touch under a third.
        List<com.termux.app.tiling.Bays.Shape> bays = Arrays.asList(
            shape(new long[] {1, 2}, 0f, 0f, 0.32f, 1f, 0.34f, 0f, 1f, 1f));

        assertEquals(1f / 3f, WindowMenu.sizeOf(bays, 1), 0f);
        assertEquals(2f / 3f, WindowMenu.sizeOf(bays, 2), 0f);
    }

    @Test
    public void aStackedPaneStandsAtItsShareOfTheHeight() {
        List<com.termux.app.tiling.Bays.Shape> bays = Arrays.asList(
            shape(new long[] {1, 2}, 0f, 0f, 1f, 0.49f, 0f, 0.51f, 1f, 1f));

        assertEquals(0.5f, WindowMenu.sizeOf(bays, 2), 0f);
    }

    @Test
    public void aWholeBayIsFull() {
        assertEquals(1f, WindowMenu.sizeOf(Arrays.asList(shape(new long[] {1}, 0f, 0f, 1f, 1f)), 1), 0f);
    }

    @Test
    public void aSizeThatMatchesNoPresetIsNone() {
        List<com.termux.app.tiling.Bays.Shape> bays = Arrays.asList(
            shape(new long[] {1, 2}, 0f, 0f, 0.4f, 1f, 0.42f, 0f, 1f, 1f));

        assertEquals(WindowMenu.NO_SIZE, WindowMenu.sizeOf(bays, 1), 0f);
    }

    @Test
    public void aPaneSplitBothWaysIsNone() {
        List<com.termux.app.tiling.Bays.Shape> bays = Arrays.asList(
            shape(new long[] {1, 2, 3}, 0f, 0f, 0.5f, 1f, 0.5f, 0f, 1f, 0.5f, 0.5f, 0.5f, 1f, 1f));

        assertEquals(WindowMenu.NO_SIZE, WindowMenu.sizeOf(bays, 2), 0f);
    }

    @Test
    public void aWindowInNoBayIsNone() {
        assertEquals(WindowMenu.NO_SIZE, WindowMenu.sizeOf(Arrays.asList(shape(new long[] {1}, 0f, 0f, 1f, 1f)), 9),
            0f);
    }

    @Test
    public void theMenuCarriesTheSizeOfATileAndNoneForAFloat() {
        TilingStack stack = stack();
        long a = stack.open(SHELL);
        stack.open(SHELL);
        List<com.termux.app.tiling.Bays.Shape> bays = Arrays.asList(
            shape(new long[] {a, a + 1}, 0f, 0f, 0.49f, 1f, 0.51f, 0f, 1f, 1f));

        assertEquals(0.5f, WindowMenu.subjectOf(stack, a, false, null, bays).size, 0f);
        stack.setFloat(a, true);
        assertEquals(WindowMenu.NO_SIZE, WindowMenu.subjectOf(stack, a, false, null, bays).size, 0f);
    }

    @Test
    public void anUnknownWindowHasNoMenu() {
        assertNull(WindowMenu.subjectOf(stack(), 42L, false));
    }
}
