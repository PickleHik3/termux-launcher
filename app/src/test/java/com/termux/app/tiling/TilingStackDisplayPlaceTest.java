package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The Display place in the stack (ADR 0055, spec display-place slice 1), through the public interface. */
public class TilingStackDisplayPlaceTest {

    private static final WindowSpec SHELL = WindowSpec.shell("/home");

    /** Home (two pages), Workspaces 1 and 2 holding a shell each, the waiting one. */
    private static TilingStack twoWorkspaces() {
        TilingStack stack = TilingStack.firstStart(2, "/home");
        stack.openInNewWorkspace(SHELL);
        stack.goTo(Place.home(0));
        return stack;
    }

    @Test
    public void noInstallHasADisplayPlace() {
        TilingStack stack = twoWorkspaces();

        assertEquals(0, stack.displayPlaceNumber());
        assertEquals(1, stack.shownNumber(1));
        assertEquals(2, stack.shownNumber(2));
    }

    @Test
    public void addedBetweenWorkspacesItStandsThereAndTheWorkspacesKeepTheirShownNumbers() {
        TilingStack stack = twoWorkspaces();

        assertEquals(2, stack.addDisplayPlace(2));

        assertEquals(2, stack.displayPlaceNumber());
        assertTrue(stack.isDisplayPlace(2));
        assertTrue(stack.workspace(2).isDisplayPlace());
        assertEquals(4, stack.workspaceCount());
        assertEquals(1, stack.shownNumber(1));
        assertEquals(0, stack.shownNumber(2));
        assertEquals(2, stack.shownNumber(3));
        assertTrue(stack.workspace(4).isEmpty());
        assertFalse(stack.workspace(4).isDisplayPlace());
    }

    @Test
    public void aShownNumberNamesTheWorkspaceThatShowsIt() {
        TilingStack stack = twoWorkspaces();
        stack.addDisplayPlace(2);

        assertEquals(1, stack.numberShownAs(1));
        assertEquals(3, stack.numberShownAs(2));
        assertEquals(0, stack.numberShownAs(0));
        for (int number = 1; number <= 4; number++) {
            if (stack.isDisplayPlace(number)) continue;
            assertEquals(number, stack.numberShownAs(stack.shownNumber(number)));
        }
    }

    @Test
    public void thereIsOneDisplayPlaceAtMost() {
        TilingStack stack = twoWorkspaces();
        stack.addDisplayPlace(1);

        assertEquals(0, stack.addDisplayPlace(3));
        assertEquals(1, stack.displayPlaceNumber());
    }

    @Test
    public void aPlacePastTheLastWorkspaceStandsJustBeforeTheWaitingOne() {
        TilingStack stack = twoWorkspaces();

        assertEquals(3, stack.addDisplayPlace(99));
        assertTrue(stack.workspace(4).isEmpty());
        assertFalse(stack.workspace(4).isDisplayPlace());
    }

    @Test
    public void theEmptyDisplayPlaceStaysAsWindowsComeAndGo() {
        TilingStack stack = twoWorkspaces();
        stack.addDisplayPlace(3);
        long shell = stack.workspace(2).windows().get(0).id();

        stack.close(shell);

        assertEquals(2, stack.displayPlaceNumber());
        assertEquals(3, stack.workspaceCount());
        assertFalse(stack.workspace(3).isDisplayPlace());
        assertTrue(stack.workspace(3).isEmpty());
    }

    @Test
    public void upAndDownPassItAsOneMoreStop() {
        TilingStack stack = twoWorkspaces();
        stack.addDisplayPlace(2);
        stack.goTo(Place.workspace(1));

        assertTrue(stack.focusDown());
        assertEquals(Place.workspace(2), stack.current());
        assertTrue(stack.focusDown());
        assertEquals(Place.workspace(3), stack.current());
        assertFalse(stack.focusDown());
        assertTrue(stack.focusUp());
        assertEquals(Place.workspace(2), stack.current());
    }

    @Test
    public void withNoWindowsTheDisplayAndTheEmptyWorkspaceOneAreBothReachable() {
        TilingStack stack = TilingStack.empty(1);
        stack.addDisplayPlace(1);

        assertEquals(2, stack.reachableCount());
        assertTrue(stack.goTo(Place.workspace(2)));
        assertEquals(1, stack.shownNumber(2));
        assertEquals(2, stack.workspaceOneNumber());
    }

    @Test
    public void openingAWindowWithTheDisplayInFrontOpensANewWorkspaceAndGoesThere() {
        TilingStack stack = twoWorkspaces();
        stack.addDisplayPlace(1);
        stack.goTo(Place.workspace(1));

        long id = stack.open(SHELL);

        assertTrue(stack.workspace(1).isEmpty());
        assertEquals(Place.workspace(4), stack.placeOf(id));
        assertEquals(Place.workspace(4), stack.current());
    }

    @Test
    public void aWindowSentToTheDisplayGoesToANewWorkspaceInstead() {
        TilingStack stack = twoWorkspaces();
        stack.addDisplayPlace(1);

        long id = stack.openIn(Place.workspace(1), SHELL, false);

        assertTrue(stack.workspace(1).isEmpty());
        assertEquals(Place.workspace(4), stack.placeOf(id));
        long shell = stack.workspace(2).windows().get(0).id();
        assertFalse(stack.moveWindow(shell, Place.workspace(1)));
        assertEquals(Place.workspace(2), stack.placeOf(shell));
    }

    @Test
    public void itMovesAmongTheWorkspacesLikeOne() {
        TilingStack stack = twoWorkspaces();
        stack.addDisplayPlace(1);

        assertTrue(stack.moveWorkspace(1, 3));

        assertEquals(3, stack.displayPlaceNumber());
        assertEquals(1, stack.shownNumber(1));
        assertEquals(2, stack.shownNumber(2));
    }

    @Test
    public void removingItInFrontLandsOnAWorkspaceThatHoldsWindows() {
        TilingStack stack = twoWorkspaces();
        stack.addDisplayPlace(2);
        stack.goTo(Place.workspace(2));

        assertTrue(stack.removeDisplayPlace());

        assertEquals(0, stack.displayPlaceNumber());
        assertEquals(3, stack.workspaceCount());
        assertEquals(Place.workspace(2), stack.current());
        assertFalse(stack.removeDisplayPlace());
    }

    @Test
    public void removingItBehindLeavesThePlaceInFront() {
        TilingStack stack = twoWorkspaces();
        stack.addDisplayPlace(1);
        stack.goTo(Place.workspace(3));
        long uid = stack.workspace(3).uid();

        stack.removeDisplayPlace();

        assertEquals(uid, stack.workspace(stack.current().workspaceNumber()).uid());
    }

    @Test
    public void itCannotBeRenamed() {
        TilingStack stack = twoWorkspaces();
        stack.addDisplayPlace(1);

        assertFalse(stack.renameWorkspace(1, "Games"));
    }

    @Test
    public void homeIsTheFirstWorkspaceNeverTheDisplay() {
        TilingStack stack = TilingStack.firstStart(0, "/home");
        stack.addDisplayPlace(1);
        stack.goTo(Place.workspace(1));

        assertTrue(stack.home());
        assertEquals(Place.workspace(2), stack.current());

        TilingStack withHome = twoWorkspaces();
        withHome.addDisplayPlace(1);
        withHome.goTo(Place.workspace(1));
        assertTrue(withHome.homePress(HomePlacePolicy.StartIn.WORKSPACE));
        assertEquals(Place.workspace(2), withHome.current());
    }

    @Test
    public void theSavedFormKeepsItWhereItStood() throws Exception {
        TilingStack stack = twoWorkspaces();
        stack.addDisplayPlace(2);
        long uid = stack.workspace(2).uid();
        stack.goTo(Place.workspace(2));

        TilingStack read = TilingStack.fromJson(stack.toJson());

        assertEquals(2, read.displayPlaceNumber());
        assertEquals(uid, read.workspace(2).uid());
        assertEquals(Place.workspace(2), read.current());
        assertEquals(2, read.shownNumber(3));
    }

    @Test
    public void aSavedFormWithTwoDisplayPlacesComesBackWithTheFirst() throws Exception {
        TilingStack stack = twoWorkspaces();
        stack.addDisplayPlace(1);
        org.json.JSONObject json = stack.toJson();
        org.json.JSONArray workspaces = json.getJSONArray("workspaces");
        org.json.JSONObject second = new org.json.JSONObject(workspaces.getJSONObject(0).toString());
        second.put("uid", 9_000_001L);
        org.json.JSONArray more = new org.json.JSONArray();
        for (int i = 0; i < workspaces.length(); i++) {
            more.put(workspaces.get(i));
            if (i == 1) more.put(second);
        }
        json.put("workspaces", more);

        TilingStack read = TilingStack.fromJson(json);

        assertEquals(1, read.displayPlaceNumber());
        int displays = 0;
        for (int n = 1; n <= read.workspaceCount(); n++) if (read.isDisplayPlace(n)) displays++;
        assertEquals(1, displays);
    }

    @Test
    public void aSavedWorkspaceCopyIsNeverTheDisplay() {
        TilingStack stack = twoWorkspaces();
        stack.addDisplayPlace(1);

        assertEquals(null, stack.workspaceToJson(1));
        assertNotEquals(0, stack.workspace(2).uid());
    }

    @Test
    public void closingTheLastWindowLandsOnWorkspaceOneNotTheDisplay() {
        TilingStack first = TilingStack.firstStart(0, "/home");
        first.addDisplayPlace(1);
        first.goTo(Place.workspace(2));
        first.close(first.workspace(2).windows().get(0).id());
        assertEquals(Place.workspace(2), first.current());
        assertFalse(first.isDisplayPlace(2));

        TilingStack last = TilingStack.firstStart(0, "/home");
        last.addDisplayPlace(2);
        last.goTo(Place.workspace(1));
        last.close(last.workspace(1).windows().get(0).id());
        assertEquals(Place.workspace(2), last.current());
        assertFalse(last.isDisplayPlace(last.current().workspaceNumber()));
    }
}
