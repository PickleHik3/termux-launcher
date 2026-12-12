package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.PaneMenu.Action;
import com.termux.app.controlbar.PaneMenu.State;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.PaneSpec;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** What a window's card holds (#496), from the stack as it stands: its states, actions and Send to chips. */
public class PaneMenuTest {

    private static final PaneSpec SHELL = PaneSpec.shell("/home");
    private static final PaneSpec APP = PaneSpec.linuxApp("org.example.app", "App");

    private static List<Action> actions(List<PaneMenu.Row> rows) {
        List<Action> actions = new ArrayList<>();
        for (PaneMenu.Row row : rows) actions.add(row.action);
        return actions;
    }

    /** The lit state tiles' states: exactly one, always. */
    private static List<State> lit(PaneMenu.Subject card) {
        List<State> lit = new ArrayList<>();
        for (PaneMenu.Row row : card.states) if (row.lit) lit.add(row.state);
        return lit;
    }

    private static TilingStack stack() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        return stack;
    }

    // ---- the state tiles ---------------------------------------------------------------------------

    @Test
    public void theStateTilesAreTheFourStatesInOrder() {
        TilingStack stack = stack();
        long shell = stack.open(SHELL);

        PaneMenu.Subject card = PaneMenu.subjectOf(stack, shell, false);

        List<State> states = new ArrayList<>();
        for (PaneMenu.Row row : card.states) {
            assertEquals(Action.STATE, row.action);
            states.add(row.state);
        }
        assertEquals(Arrays.asList(State.TILED, State.MAXIMISED, State.FLOATING, State.FULL_SCREEN), states);
    }

    @Test
    public void exactlyOneTileIsLitAndItIsThePanesState() {
        TilingStack stack = stack();
        long shell = stack.open(SHELL);
        stack.open(SHELL);
        assertEquals(Collections.singletonList(State.TILED), lit(PaneMenu.subjectOf(stack, shell, false)));

        stack.setMaximised(shell, true);
        assertEquals(Collections.singletonList(State.MAXIMISED), lit(PaneMenu.subjectOf(stack, shell, false)));

        stack.setFullScreen(shell, true);
        assertEquals("full screen wins over maximised", Collections.singletonList(State.FULL_SCREEN),
            lit(PaneMenu.subjectOf(stack, shell, false)));

        stack.setFullScreen(shell, false);
        stack.setFloat(shell, true);
        assertEquals(Collections.singletonList(State.FLOATING), lit(PaneMenu.subjectOf(stack, shell, false)));
        assertEquals(State.FLOATING, PaneMenu.subjectOf(stack, shell, false).state);
    }

    @Test
    public void theStateMapping() {
        assertEquals(State.TILED, PaneMenu.stateOf(false, false, false));
        assertEquals(State.MAXIMISED, PaneMenu.stateOf(false, true, false));
        assertEquals(State.FLOATING, PaneMenu.stateOf(true, false, false));
        assertEquals(State.FULL_SCREEN, PaneMenu.stateOf(true, false, true));
        assertEquals(State.FULL_SCREEN, PaneMenu.stateOf(false, true, true));
    }

    @Test
    public void aMinimisedPaneStillLightsTheStateItComesBackIn() {
        TilingStack stack = stack();
        long shell = stack.open(SHELL);
        stack.open(SHELL);
        stack.setMinimised(shell, true);

        assertEquals(Collections.singletonList(State.TILED), lit(PaneMenu.subjectOf(stack, shell, false)));
    }

    @Test
    public void aHomePaneCanOnlyFloat() {
        TilingStack stack = TilingStack.empty(1);
        long app = stack.open(APP);
        stack.movePane(app, Place.home(0));
        assertTrue(stack.placeOf(app).isHome());

        PaneMenu.Subject card = PaneMenu.subjectOf(stack, app, false);

        assertEquals(Collections.singletonList(State.FLOATING), lit(card));
        for (PaneMenu.Row row : card.states)
            assertEquals(row.state + " needs a Workspace", row.state == State.FLOATING, row.enabled);
    }

    // ---- the steps a state tile takes -----------------------------------------------------------

    @Test
    public void aTileTapTakesTheStepsBetweenTheStates() {
        // Tiled to each.
        assertEquals(Collections.emptyList(), PaneMenu.stepsTo(State.TILED, false, false, false, false));
        assertEquals(Collections.singletonList(Action.MAXIMISE),
            PaneMenu.stepsTo(State.MAXIMISED, false, false, false, false));
        assertEquals(Collections.singletonList(Action.FLOAT),
            PaneMenu.stepsTo(State.FLOATING, false, false, false, false));
        assertEquals(Collections.singletonList(Action.FULL_SCREEN),
            PaneMenu.stepsTo(State.FULL_SCREEN, false, false, false, false));
        // Back to Tiled.
        assertEquals(Collections.singletonList(Action.UNMAXIMISE),
            PaneMenu.stepsTo(State.TILED, false, false, true, false));
        assertEquals(Collections.singletonList(Action.TILE),
            PaneMenu.stepsTo(State.TILED, false, true, false, false));
        assertEquals(Collections.singletonList(Action.LEAVE_FULL_SCREEN),
            PaneMenu.stepsTo(State.TILED, false, false, false, true));
        assertEquals(Arrays.asList(Action.LEAVE_FULL_SCREEN, Action.UNMAXIMISE),
            PaneMenu.stepsTo(State.TILED, false, false, true, true));
        // A Float tiles before it maximises; a maximised tile floats in one step (floating drops it).
        assertEquals(Arrays.asList(Action.TILE, Action.MAXIMISE),
            PaneMenu.stepsTo(State.MAXIMISED, false, true, false, false));
        assertEquals(Collections.singletonList(Action.FLOAT),
            PaneMenu.stepsTo(State.FLOATING, false, false, true, false));
        // A minimised window is shown first.
        assertEquals(Arrays.asList(Action.RESTORE, Action.FLOAT),
            PaneMenu.stepsTo(State.FLOATING, true, false, false, false));
        assertEquals(Collections.singletonList(Action.RESTORE),
            PaneMenu.stepsTo(State.TILED, true, false, false, false));
    }

    @Test
    public void theSubjectsStepsReadThePaneAsItStands() {
        TilingStack stack = stack();
        long shell = stack.open(SHELL);
        stack.open(SHELL);
        stack.setFloat(shell, true);

        assertEquals(Arrays.asList(Action.TILE, Action.MAXIMISE),
            PaneMenu.subjectOf(stack, shell, false).stepsTo(State.MAXIMISED));
    }

    // ---- the actions ----------------------------------------------------------------------------

    @Test
    public void aTilesActionsAreSplitBesideSplitBelowMinimiseAndPinToAll() {
        TilingStack stack = stack();
        long shell = stack.open(SHELL);
        stack.open(SHELL);

        PaneMenu.Subject card = PaneMenu.subjectOf(stack, shell, true);

        assertEquals(Arrays.asList(Action.SPLIT_BESIDE, Action.SPLIT_STACKED, Action.MINIMISE, Action.FLOAT_AND_PIN),
            actions(card.actions));
        for (PaneMenu.Row row : card.actions) assertTrue(row + " acts", row.enabled);
    }

    @Test
    public void aLinuxAppKeepsItsOwnScale() {
        TilingStack stack = stack();
        long app = stack.open(APP);
        stack.open(SHELL);

        assertEquals(Action.SCALE, PaneMenu.subjectOf(stack, app, true).actions.get(4).action);
        assertFalse(actions(PaneMenu.subjectOf(stack, app, false).actions).contains(Action.SCALE));
    }

    @Test
    public void aFloatCannotSplitAndItsPinIsLitWhilePinned() {
        TilingStack stack = stack();
        long app = stack.open(APP);
        stack.open(SHELL);
        stack.setFloat(app, true);

        PaneMenu.Subject card = PaneMenu.subjectOf(stack, app, false);
        assertFalse(card.actions.get(0).enabled);
        assertFalse(card.actions.get(1).enabled);
        assertEquals(Action.PIN, card.actions.get(3).action);
        assertFalse(card.actions.get(3).lit);

        stack.setPinned(app, true);
        PaneMenu.Row pin = PaneMenu.subjectOf(stack, app, false).actions.get(3);
        assertEquals(Action.UNPIN, pin.action);
        assertTrue(pin.lit);
    }

    @Test
    public void aMinimisedPaneOffersRestoreAndNothingThatLaysItOut() {
        TilingStack stack = stack();
        long app = stack.open(APP);
        stack.open(SHELL);
        stack.setMinimised(app, true);

        PaneMenu.Subject card = PaneMenu.subjectOf(stack, app, true);
        assertEquals(Arrays.asList(Action.SPLIT_BESIDE, Action.SPLIT_STACKED, Action.RESTORE, Action.FLOAT_AND_PIN,
            Action.SCALE), actions(card.actions));
        List<Boolean> enabled = new ArrayList<>();
        for (PaneMenu.Row row : card.actions) enabled.add(row.enabled);
        assertEquals(Arrays.asList(false, false, true, false, false), enabled);
    }

    @Test
    public void aFullScreenPaneCannotSplitOrPin() {
        TilingStack stack = stack();
        long shell = stack.open(SHELL);
        stack.setFullScreen(shell, true);

        PaneMenu.Subject card = PaneMenu.subjectOf(stack, shell, false);
        assertFalse(card.actions.get(0).enabled);
        assertFalse(card.actions.get(3).enabled);
        assertTrue(card.actions.get(2).enabled);
    }

    @Test
    public void thereIsNoEditLookAndNoList() {
        TilingStack stack = stack();
        long a = stack.open(SHELL);
        long b = stack.open(SHELL);
        stack.joinTab(b, a);

        for (Action action : Action.values()) {
            assertFalse(action.name().contains("EDIT") || action.name().contains("LIST")
                || action.name().contains("WIDTH"));
        }
        assertTrue(PaneMenu.subjectOf(stack, b, false).flat().size() > 0);
    }

    // ---- Send to --------------------------------------------------------------------------------

    @Test
    public void sendToHasAChipPerWorkspaceTheOwnOneDimmedThenHomeAndNew() {
        TilingStack stack = stack();
        long a = stack.open(SHELL);
        stack.open(SHELL);
        stack.movePane(stack.open(SHELL), Place.workspace(2));

        List<PaneMenu.Row> chips = PaneMenu.subjectOf(stack, a, false).sendTo;

        assertEquals(4, chips.size());
        assertEquals(Place.workspace(1), chips.get(0).place);
        assertTrue("the window is in 1", chips.get(0).here);
        assertFalse("its own chip takes no tap", chips.get(0).enabled);
        assertEquals(Place.workspace(2), chips.get(1).place);
        assertTrue(chips.get(1).enabled);
        assertFalse(chips.get(1).here);
        assertEquals(Place.home(0), chips.get(2).place);
        assertEquals(Place.workspace(3), chips.get(3).place);
        assertTrue(chips.get(3).newWorkspace);
        assertTrue(chips.get(3).enabled);
    }

    @Test
    public void aPaneAloneInItsWorkspaceHasNoNewWorkspaceToGoTo() {
        TilingStack stack = TilingStack.empty(0);
        long a = stack.open(SHELL);

        List<PaneMenu.Row> chips = PaneMenu.subjectOf(stack, a, false).sendTo;
        PaneMenu.Row last = chips.get(chips.size() - 1);
        assertTrue(last.newWorkspace);
        assertFalse(last.enabled);
        assertFalse(last.here);
    }

    @Test
    public void aWorkspacesNameRidesOnItsChip() {
        TilingStack stack = stack();
        long a = stack.open(SHELL);
        stack.renameWorkspace(1, "Work");

        assertEquals("Work", PaneMenu.subjectOf(stack, a, false).sendTo.get(0).name);
    }

    // ---- what a screen reader offers ------------------------------------------------------------

    @Test
    public void theFlatPartsAreRenameTheOtherStatesTheActionsTheChipsAndClose() {
        TilingStack stack = stack();
        long a = stack.open(SHELL);
        stack.open(SHELL);

        List<PaneMenu.Row> flat = PaneMenu.subjectOf(stack, a, false).flat();

        List<String> words = new ArrayList<>();
        for (PaneMenu.Row row : flat) words.add(row.toString());
        assertEquals(Arrays.asList("RENAME", "STATE MAXIMISED", "STATE FLOATING", "STATE FULL_SCREEN",
            "SPLIT_BESIDE", "SPLIT_STACKED", "MINIMISE", "FLOAT_AND_PIN", "MOVE Home page 1", "MOVE Workspace 2",
            "CLOSE"), words);
    }

    @Test
    public void aCardIsTheSameOnlyWhileItsPartsAre() {
        TilingStack stack = stack();
        long a = stack.open(SHELL);
        long b = stack.open(SHELL);
        PaneMenu.Subject before = PaneMenu.subjectOf(stack, a, false);
        assertTrue(before.sameAs(PaneMenu.subjectOf(stack, a, false)));

        stack.movePane(b, Place.workspace(2));
        assertFalse(before.sameAs(PaneMenu.subjectOf(stack, a, false)));
    }

    @Test
    public void anUnknownPaneHasNoCard() {
        assertNull(PaneMenu.subjectOf(stack(), 99L, false));
    }

    @Test
    public void theDisplayPlacesPaneIsNeitherSplitFloatedNorPutAwayButCanBeSentToANewWorkspace() {
        TilingStack stack = stack();
        stack.open(SHELL);
        stack.addDisplayPlace(2);
        long app = stack.openInDisplayPlace(APP);

        PaneMenu.Subject card = PaneMenu.subjectOf(stack, app, false);

        for (PaneMenu.Row row : card.actions) {
            boolean refused = row.action == Action.SPLIT_BESIDE || row.action == Action.SPLIT_STACKED
                || row.action == Action.MINIMISE || row.action == Action.FLOAT_AND_PIN;
            if (refused) assertFalse(row.action.toString(), row.enabled);
        }
        for (PaneMenu.Row row : card.states) {
            assertEquals(row.state.toString(), row.state == State.TILED || row.state == State.FULL_SCREEN, row.enabled);
        }
        PaneMenu.Row fresh = card.sendTo.get(card.sendTo.size() - 1);
        assertTrue(fresh.newWorkspace);
        assertTrue(fresh.enabled);
    }
}
