package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** The tiling desktop's stack (#415), through its public interface only. */
public class TilingStackTest {

    private static final WindowSpec SHELL = WindowSpec.shell("/home");

    // ---- places and the waiting Workspace -------------------------------------------------------

    @Test
    public void openInNewWorkspaceFromAWorkspaceLeavesOneWindowInANewWorkspaceInFront() {
        TilingStack stack = TilingStack.firstStart(2, "/data/home");
        stack.goTo(Place.workspace(1));

        stack.openInNewWorkspace(WindowSpec.shell("/tmp"));

        assertEquals(Place.workspace(2), stack.current());
        assertEquals(1, stack.workspace(2).windows().size());
        assertEquals(1, stack.workspace(1).windows().size());
        assertEquals(3, stack.workspaceCount());
        assertTrue(stack.workspace(3).isEmpty());
    }

    @Test
    public void openInNewWorkspaceFromHomeGoesToTheNewWorkspace() {
        TilingStack stack = TilingStack.firstStart(2, "/data/home");

        stack.openInNewWorkspace(WindowSpec.shell("/tmp"));

        assertEquals(Place.workspace(2), stack.current());
        assertEquals(1, stack.workspace(2).windows().size());
    }

    @Test
    public void firstStartIsHomeThenWorkspaceOneWithOneTerminalAndTheWaitingOne() {
        TilingStack stack = TilingStack.firstStart(2, "/data/home");

        assertEquals(Arrays.asList(Place.home(0), Place.home(1), Place.workspace(1), Place.workspace(2)),
            stack.places());
        assertEquals(Place.home(0), stack.current());
        assertEquals(2, stack.workspaceCount());
        TilingWorkspace one = stack.workspace(1);
        assertEquals(1, one.windows().size());
        TilingWindow shell = one.windows().get(0);
        assertEquals(WindowKind.SHELL, shell.kind());
        assertEquals("/data/home", shell.workingDirectory());
        assertTrue(stack.workspace(2).isEmpty());
    }

    @Test
    public void withoutHomeTheStackStartsAtOne() {
        TilingStack stack = TilingStack.firstStart(0, "/home");

        assertEquals(Arrays.asList(Place.workspace(1), Place.workspace(2)), stack.places());
        assertEquals(Place.workspace(1), stack.current());
        assertFalse(stack.home());
        assertEquals(Place.workspace(1), stack.current());
    }

    @Test
    public void exactlyOneEmptyWorkspaceWaitsAtTheEndAsWindowsComeAndGo() {
        TilingStack stack = TilingStack.empty(1);
        assertWaitingAtEndOnly(stack);
        assertEquals(1, stack.workspaceCount());

        stack.goTo(Place.workspace(1));
        long a = stack.open(SHELL);
        assertWaitingAtEndOnly(stack);
        assertEquals(2, stack.workspaceCount());

        long b = stack.openIn(Place.workspace(2), SHELL, false);
        stack.goTo(Place.workspace(2));
        stack.open(SHELL);
        assertWaitingAtEndOnly(stack);
        assertEquals(3, stack.workspaceCount());

        stack.close(a);
        assertWaitingAtEndOnly(stack);
        assertEquals(2, stack.workspaceCount());
        assertEquals(2, stack.workspace(1).windows().size());

        stack.close(b);
        stack.close(stack.workspace(1).windows().get(0).id());
        assertWaitingAtEndOnly(stack);
        assertEquals(1, stack.workspaceCount());
    }

    @Test
    public void aWorkspaceThatEmptiesInTheMiddleGoesAndTheOnesBelowRenumber() {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);
        long b = openInto(stack, 2);
        long c = openInto(stack, 3);
        stack.renameWorkspace(3, "mail");

        stack.close(b);

        assertEquals(3, stack.workspaceCount());
        assertEquals(Place.workspace(1), stack.placeOf(a));
        assertEquals(Place.workspace(2), stack.placeOf(c));
        assertEquals("mail", stack.workspace(2).name());
        assertEquals(2, stack.workspace(2).number());
    }

    @Test
    public void closingInAnotherWorkspaceKeepsTheCurrentOneInFront() {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);
        long b = openInto(stack, 2);
        stack.goTo(Place.workspace(2));

        stack.close(a);

        assertEquals(Place.workspace(1), stack.current());
        assertEquals(b, stack.focusedWindowId());
    }

    // ---- windows ---------------------------------------------------------------------------------

    @Test
    public void eachWindowHasAKindAndOneOwningPlace() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long shell = stack.open(WindowSpec.shell("/tmp"));
        long app = stack.open(WindowSpec.linuxApp("org.mozilla.firefox", "Firefox"));
        long display = stack.open(WindowSpec.display());
        long assistant = stack.open(WindowSpec.assistant());

        assertEquals(WindowKind.SHELL, stack.window(shell).kind());
        assertEquals(WindowKind.LINUX_APP, stack.window(app).kind());
        assertEquals("org.mozilla.firefox", stack.window(app).appId());
        assertEquals(WindowKind.DISPLAY, stack.window(display).kind());
        assertEquals(WindowKind.ASSISTANT, stack.window(assistant).kind());
        for (long id : new long[] {shell, app, display, assistant})
            assertEquals(Place.workspace(1), stack.placeOf(id));
        assertNull(stack.window(9999));
        assertNull(stack.placeOf(9999));
    }

    @Test
    public void aWindowOpensAfterTheFocusedOneAndTakesFocus() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(SHELL);
        long c = stack.open(SHELL);
        stack.focusWindow(a);

        long b = stack.open(SHELL);

        assertEquals(Arrays.asList(a, b, c), idsOf(stack.workspace(1).windows()));
        assertEquals(b, stack.focusedWindowId());
    }

    @Test
    public void openingFromHomeLandsInTheWaitingWorkspaceAndGoesThere() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        assertEquals(Place.home(0), stack.current());

        long id = stack.open(SHELL);

        assertEquals(Place.workspace(2), stack.placeOf(id));
        assertEquals(Place.workspace(2), stack.current());
        assertWaitingAtEndOnly(stack);
    }

    @Test
    public void aFloatOnAHomePageBelongsToThatPage() {
        TilingStack stack = TilingStack.empty(2);

        long id = stack.openIn(Place.home(1), WindowSpec.assistant(), true);

        assertEquals(Place.home(1), stack.placeOf(id));
        assertTrue(stack.window(id).isFloat());
        assertEquals(Arrays.asList(id), idsOf(stack.homeFloats(1)));
        assertTrue(stack.homeFloats(0).isEmpty());
        assertWaitingAtEndOnly(stack);
    }

    @Test
    public void aHomePageOnlyHoldsFloats() {
        TilingStack stack = TilingStack.empty(1);
        long id = stack.openIn(Place.home(0), SHELL, false);
        assertTrue(stack.window(id).isFloat());
    }

    @Test
    public void floatsOnAHomePageThatGoesMoveToTheLastPageLeft() {
        TilingStack stack = TilingStack.empty(3);
        long id = stack.openIn(Place.home(2), WindowSpec.assistant(), true);
        stack.goTo(Place.home(2));

        stack.setHomePageCount(2);
        assertEquals(Place.home(1), stack.placeOf(id));
        assertEquals(Place.home(1), stack.current());

        stack.setHomePageCount(0);
        assertEquals(Place.workspace(1), stack.placeOf(id));
        assertTrue(stack.window(id).isFloat());
        assertEquals(Place.workspace(1), stack.current());
        assertWaitingAtEndOnly(stack);
    }

    @Test
    public void homeGoingAndComingBackKeepsTheWorkspacesAndTheirWindows() {
        TilingStack stack = TilingStack.firstStart(1, null);
        long shell = stack.workspace(1).windows().get(0).id();
        long extra = openInto(stack, 2);
        long floating = stack.openIn(Place.home(0), WindowSpec.assistant(), true);
        assertEquals(Place.home(0), stack.current());

        stack.setHomePageCount(0);
        int workspaces = stack.workspaceCount();
        Place landed = stack.placeOf(floating);
        assertFalse(landed.isHome());
        assertEquals(Place.workspace(1), stack.current());
        assertEquals(Place.workspace(1), stack.placeOf(shell));
        assertEquals(Place.workspace(2), stack.placeOf(extra));
        assertTrue(stack.window(floating).isFloat());
        assertEquals(workspaces, stack.workspaceCount());

        stack.setHomePageCount(1);
        assertEquals(Place.workspace(1), stack.current());
        assertEquals(Place.workspace(1), stack.placeOf(shell));
        assertEquals(Place.workspace(2), stack.placeOf(extra));
        assertEquals(workspaces, stack.workspaceCount());
        assertEquals(landed, stack.placeOf(floating));
        assertEquals(0, stack.homeFloats(0).size());
    }

    @Test
    public void aWindowMovesToAnotherPlace() {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);
        long b = openInto(stack, 1);

        stack.moveWindow(b, Place.workspace(2));

        assertEquals(Place.workspace(2), stack.placeOf(b));
        assertEquals(Arrays.asList(a), idsOf(stack.workspace(1).windows()));
        assertWaitingAtEndOnly(stack);
        assertEquals(3, stack.workspaceCount());

        stack.moveWindow(a, Place.home(0));
        assertEquals(Place.home(0), stack.placeOf(a));
        assertTrue(stack.window(a).isFloat());
        assertEquals(Place.workspace(1), stack.placeOf(b));
        assertWaitingAtEndOnly(stack);
    }

    @Test
    public void floatsSitInTheirWorkspaceAndPinIsAFlag() {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);
        long b = openInto(stack, 1);

        stack.setFloat(b, true);
        stack.setPinned(b, true);

        TilingWorkspace one = stack.workspace(1);
        assertEquals(Arrays.asList(a), idsOf(one.tiledWindows()));
        assertEquals(Arrays.asList(b), idsOf(one.floats()));
        assertTrue(stack.window(b).isPinned());
        assertEquals(Arrays.asList(b), idsOf(stack.pinnedFloats()));

        stack.setFloat(b, false);
        assertFalse(stack.window(b).isPinned());
        assertEquals(Arrays.asList(a, b), idsOf(stack.workspace(1).tiledWindows()));
    }

    // ---- focus -----------------------------------------------------------------------------------

    @Test
    public void focusMovesSidewaysWithinAWorkspace() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(SHELL);
        long b = stack.open(SHELL);
        long c = stack.open(SHELL);

        assertFalse(stack.focusRight());
        assertTrue(stack.focusLeft());
        assertEquals(b, stack.focusedWindowId());
        assertTrue(stack.focusLeft());
        assertEquals(a, stack.focusedWindowId());
        assertFalse(stack.focusLeft());
        assertEquals(a, stack.focusedWindowId());
        assertTrue(stack.focusRight());
        assertEquals(b, stack.focusedWindowId());
        assertEquals(Place.workspace(1), stack.current());
        assertNotNull(stack.window(c));
    }

    @Test
    public void focusMovesUpAndDownBetweenPlacesAndRemembersEachWorkspacesWindow() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        long one = stack.workspace(1).windows().get(0).id();
        long two = openInto(stack, 2);
        long twoB = openInto(stack, 2);
        stack.focusWindow(two);

        stack.goTo(Place.home(0));
        assertTrue(stack.focusDown());
        assertEquals(Place.workspace(1), stack.current());
        assertEquals(one, stack.focusedWindowId());
        assertTrue(stack.focusDown());
        assertEquals(Place.workspace(2), stack.current());
        assertEquals(two, stack.focusedWindowId());
        assertFalse("the waiting Workspace is out of reach", stack.focusDown());
        assertTrue(stack.focusUp());
        assertTrue(stack.focusUp());
        assertEquals(Place.home(0), stack.current());
        assertFalse(stack.focusUp());
        assertNotNull(stack.window(twoB));
    }

    @Test
    public void upFromAWorkspaceReturnsToTheHomePageLastShown() {
        TilingStack stack = TilingStack.firstStart(3, "/home");
        assertTrue(stack.focusRight());
        assertTrue(stack.focusRight());
        assertEquals(Place.home(2), stack.current());
        assertFalse(stack.focusRight());

        stack.focusDown();
        stack.focusUp();

        assertEquals(Place.home(2), stack.current());
        assertTrue(stack.focusLeft());
        assertEquals(Place.home(1), stack.current());
    }

    @Test
    public void theHomePressGoesToHome() {
        TilingStack stack = TilingStack.firstStart(2, "/home");
        stack.goTo(Place.home(1));
        stack.goTo(Place.workspace(1));

        assertTrue(stack.home());

        assertEquals(Place.home(1), stack.current());
    }

    @Test
    public void upAndDownWalkAStackedColumnBeforeLeavingTheWorkspace() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        long top = stack.workspace(1).windows().get(0).id();
        long bottom = openInto(stack, 1);
        stack.stack(bottom, top);
        stack.focusWindow(top);

        assertTrue(stack.focusDown());
        assertEquals(bottom, stack.focusedWindowId());
        assertEquals(Place.workspace(1), stack.current());
        assertTrue(stack.focusUp());
        assertEquals(top, stack.focusedWindowId());
        assertTrue(stack.focusUp());
        assertEquals(Place.home(0), stack.current());
    }

    @Test
    public void sidewaysLandsOnAGroupsActiveWindow() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(SHELL);
        long b = stack.open(SHELL);
        long c = stack.open(SHELL);
        stack.joinTab(c, b);
        assertEquals(c, stack.focusedWindowId());

        stack.focusLeft();
        assertEquals(a, stack.focusedWindowId());
        stack.focusRight();
        assertEquals(c, stack.focusedWindowId());
    }

    @Test
    public void aTabMovedWithinItsGroupLandsAtItsSlotAndTheShownTabStays() {
        // The window header's reorder (spec section 05): join before or after a tab of the same
        // group, then the shown tab takes the focus back.
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(SHELL);
        long b = stack.open(SHELL);
        long c = stack.open(SHELL);
        stack.joinTab(b, a);
        stack.joinTab(c, b);
        stack.focusWindow(b);

        assertTrue(stack.joinTab(c, a, true));
        stack.focusWindow(b);

        java.util.List<TilingWindow> tabs = stack.workspace(1).groups().get(0).windows();
        assertEquals(c, tabs.get(0).id());
        assertEquals(a, tabs.get(1).id());
        assertEquals(b, tabs.get(2).id());
        assertEquals(b, stack.focusedWindowId());
        assertEquals(b, stack.workspace(1).groups().get(0).active().id());
    }

    @Test
    public void aMinimisedTabGroupGoesAsOneAndComesBackWhole() {
        // Three tabs (b shown) beside d: Minimize on the header hides the whole group; a tap on
        // any of its marks brings back the same tabs, in order, b shown, and minimises nothing else.
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(SHELL);
        long b = stack.open(SHELL);
        long c = stack.open(SHELL);
        long d = stack.open(SHELL);
        stack.joinTab(b, a);
        stack.joinTab(c, b);
        stack.focusWindow(b);

        for (int round = 0; round < 3; round++) {
            assertTrue(stack.setMinimised(b, true));
            TilingWorkspace workspace = stack.workspace(1);
            assertEquals(2, workspace.groups().size());
            TileGroup group = workspace.groups().get(0);
            assertEquals(3, group.windows().size());
            for (TilingWindow tab : group.windows()) assertTrue(tab.isMinimised());
            assertFalse(stack.window(d).isMinimised());
            assertEquals(d, stack.focusedWindowId());

            // The mark of a tab that was not shown.
            assertTrue(stack.focusWindow(round == 1 ? c : a));
            group = stack.workspace(1).groups().get(0);
            assertEquals(2, stack.workspace(1).groups().size());
            assertEquals(Arrays.asList(a, b, c), idsOf(group.windows()));
            assertEquals(b, group.active().id());
            assertEquals(b, stack.focusedWindowId());
            for (TilingWindow window : stack.workspace(1).windows()) assertFalse(window.isMinimised());
        }

        assertTrue(stack.setMinimised(c, true));
        assertTrue(stack.setMinimised(a, false));
        assertEquals(3, stack.workspace(1).groups().get(0).windows().size());
        for (TilingWindow window : stack.workspace(1).windows()) assertFalse(window.isMinimised());
    }

    @Test
    public void floatsComeAfterTheTilesSideways() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(SHELL);
        long f = stack.open(SHELL);
        stack.setFloat(f, true);
        stack.focusWindow(a);

        assertTrue(stack.focusRight());
        assertEquals(f, stack.focusedWindowId());
    }

    @Test
    public void closingTheFocusedWindowFocusesTheOneToItsRightElseLeft() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(SHELL);
        long b = stack.open(SHELL);
        long c = stack.open(SHELL);
        stack.focusWindow(b);

        stack.close(b);
        assertEquals(c, stack.focusedWindowId());
        stack.close(c);
        assertEquals(a, stack.focusedWindowId());
    }

    @Test
    public void closingATabFocusesTheNextTabInItsGroup() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(SHELL);
        long b = stack.open(SHELL);
        long c = stack.open(SHELL);
        stack.joinTab(b, a);
        stack.joinTab(c, a);
        assertEquals(1, stack.workspace(1).groups().size());
        stack.focusWindow(b);

        stack.close(b);

        assertEquals(c, stack.focusedWindowId());
        TileGroup group = stack.workspace(1).groups().get(0);
        assertEquals(TileGroup.Mode.TABS, group.mode());
        assertEquals(Arrays.asList(a, c), idsOf(group.windows()));
    }

    // ---- main icon and name ----------------------------------------------------------------------

    @Test
    public void theMainWindowIsTheBiggestThenTheLongestOpen() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long first = stack.open(SHELL);
        long app = stack.open(WindowSpec.linuxApp("org.gimp", "GIMP"));

        assertEquals(first, stack.workspace(1).mainWindow().id());

        stack.reportArea(app, 2000);
        stack.reportArea(first, 1000);
        assertEquals(app, stack.workspace(1).mainWindow().id());

        stack.reportArea(first, 2000);
        assertEquals(first, stack.workspace(1).mainWindow().id());
        assertNull(stack.workspace(2).mainWindow());
    }

    @Test
    public void aRenameSticks() {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);
        openInto(stack, 2);
        assertNull(stack.workspace(1).name());

        stack.renameWorkspace(2, "build");
        stack.close(a);

        assertEquals("build", stack.workspace(1).name());
        stack.renameWorkspace(1, "  ");
        assertNull(stack.workspace(1).name());
    }

    // ---- layouts ---------------------------------------------------------------------------------

    // ---- saved form ------------------------------------------------------------------------------

    @Test
    public void theSavedFormRoundTripsTheWholeStack() throws Exception {
        TilingStack stack = TilingStack.firstStart(2, "/home");
        long shell = stack.workspace(1).windows().get(0).id();
        stack.setWorkingDirectory(shell, "/home/src");
        stack.goTo(Place.workspace(1));
        long app = stack.open(WindowSpec.linuxApp("org.mozilla.firefox", "Firefox"));
        long tab = stack.open(WindowSpec.shell("/tmp"));
        stack.joinTab(tab, shell);
        long stacked = stack.open(WindowSpec.display());
        stack.stack(stacked, app);
        long floating = stack.open(WindowSpec.assistant());
        stack.setFloat(floating, true);
        stack.setPinned(floating, true);
        stack.setLayoutState(1, "{\"split\":0.5}");
        stack.renameWorkspace(1, "work");
        stack.reportArea(app, 500);
        long homeFloat = stack.openIn(Place.home(1), WindowSpec.shell("/sd"), true);
        stack.goTo(Place.workspace(1));
        stack.focusWindow(tab);

        JSONObject saved = stack.toJson();
        TilingStack back = TilingStack.fromJson(new JSONObject(saved.toString()));

        assertEquals(saved.toString(), back.toJson().toString());
        assertEquals(stack.places(), back.places());
        assertEquals(Place.workspace(1), back.current());
        assertEquals(tab, back.focusedWindowId());
        TilingWorkspace one = back.workspace(1);
        assertEquals("work", one.name());
        assertEquals(WorkspaceLayout.AUTO, one.layout());
        assertEquals("{\"split\":0.5}", one.layoutState());
        // The tab group and the stacked column both keep their shape.
        assertEquals(2, one.groups().size());
        assertEquals(TileGroup.Mode.TABS, one.groups().get(0).mode());
        assertEquals(Arrays.asList(shell, tab), idsOf(one.groups().get(0).windows()));
        assertEquals(TileGroup.Mode.STACK, one.groups().get(1).mode());
        assertEquals(Arrays.asList(app, stacked), idsOf(one.groups().get(1).windows()));
        assertEquals(Arrays.asList(floating), idsOf(one.floats()));
        assertTrue(back.window(floating).isPinned());
        assertEquals("/home/src", back.window(shell).workingDirectory());
        assertEquals("/tmp", back.window(tab).workingDirectory());
        assertEquals("org.mozilla.firefox", back.window(app).appId());
        assertEquals("Firefox", back.window(app).name());
        assertEquals(app, one.mainWindow().id());
        assertEquals(Place.home(1), back.placeOf(homeFloat));
        assertEquals("/sd", back.window(homeFloat).workingDirectory());

        long next = back.open(SHELL);
        for (long old : new long[] {shell, app, tab, stacked, floating, homeFloat})
            assertTrue(next != old);
    }

    @Test
    public void aWorkspacesAutoTileIsOnByDefaultAndSurvivesTheSavedForm() throws Exception {
        TilingStack stack = TilingStack.empty(0);
        stack.open(SHELL);
        assertTrue(stack.workspace(1).autoTile());
        assertTrue(stack.setAutoTile(1, false));
        TilingStack back = TilingStack.fromJson(new JSONObject(stack.toJson().toString()));
        assertFalse(back.workspace(1).autoTile());
        assertTrue("the waiting Workspace keeps the default", back.workspace(2).autoTile());
        assertFalse(stack.setAutoTile(9, true));
    }

    @Test
    public void aRestoredStackKeepsItsRules() throws Exception {
        JSONObject json = new JSONObject("{\"version\":1,\"homePages\":1,\"workspaces\":["
            + "{\"groups\":[]},"
            + "{\"groups\":[{\"mode\":\"stack\",\"windows\":[{\"id\":4,\"kind\":\"shell\",\"dir\":\"/a\"},"
            + "{\"id\":4,\"kind\":\"shell\"},{\"id\":5,\"kind\":\"teapot\"}]}]}],"
            + "\"current\":{\"workspace\":9}}");

        TilingStack stack = TilingStack.fromJson(json);

        assertEquals(2, stack.workspaceCount());
        assertEquals(1, stack.workspace(1).windows().size());
        assertEquals("/a", stack.workspace(1).windows().get(0).workingDirectory());
        assertWaitingAtEndOnly(stack);
        assertTrue(stack.places().contains(stack.current()));
    }

    @Test
    public void aSavedFormThatIsNotOneIsRefused() {
        try {
            TilingStack.fromJson(new JSONObject());
            fail();
        } catch (TilingStack.SavedFormException expected) {
            // the caller starts fresh
        }
    }

    // ---- review fixes ----------------------------------------------------------------------------

    @Test
    public void joiningATabOntoTheFocusedWindowFocusesTheShownTab() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(SHELL);
        long b = stack.open(SHELL);
        assertEquals(b, stack.focusedWindowId());

        assertTrue(stack.joinTab(a, b));

        TileGroup group = stack.workspace(1).groups().get(0);
        assertEquals(a, group.active().id());
        assertEquals(a, stack.focusedWindowId());
    }

    @Test
    public void aGroupedWindowJoiningATileBringsOnlyItselfAndOneDropAddsOneTab() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(SHELL);
        long b = stack.open(SHELL);
        long c = stack.open(SHELL);
        long d = stack.open(SHELL);
        assertTrue(stack.joinTab(b, a));
        assertEquals(2, stack.workspace(1).groups().get(0).windows().size());

        // c carried onto the group's tile: the group has three tabs, no more.
        assertTrue(stack.joinTab(c, a));
        assertEquals(3, stack.workspace(1).groups().get(0).windows().size());

        // d is joined to c (already a tab of the group): d joins, the group is not dragged along.
        assertTrue(stack.joinTab(d, c));
        assertEquals(4, stack.workspace(1).groups().get(0).windows().size());

        // A tab let go on its own group moves within it and adds nothing.
        stack.joinTab(d, a);
        assertEquals(4, stack.workspace(1).groups().get(0).windows().size());
        assertEquals(1, stack.workspace(1).groups().size());
    }

    @Test
    public void aGroupedTabDroppedOnAnotherTileLeavesItsGroupWithTheRest() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(SHELL);
        long b = stack.open(SHELL);
        long c = stack.open(SHELL);
        assertTrue(stack.joinTab(b, a));

        assertTrue(stack.joinTab(b, c));

        assertEquals(2, stack.workspace(1).groups().size());
        assertEquals(1, stack.workspace(1).groups().get(0).windows().size());
        assertEquals(2, stack.workspace(1).groups().get(1).windows().size());
    }

    @Test
    public void aStackedColumnHoldsAtMostTwoWindowsWhileTabsAreUnlimited() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(SHELL);
        long b = stack.open(SHELL);
        long c = stack.open(SHELL);
        long d = stack.open(SHELL);
        assertTrue(stack.stack(b, a));

        assertFalse(stack.stack(c, a));
        assertEquals(Place.workspace(1), stack.placeOf(c));
        assertEquals(3, stack.workspace(1).groups().size());

        assertTrue(stack.joinTab(c, d));
        assertTrue(stack.joinTab(a, d));
        assertFalse(stack.stack(b, d));
    }

    @Test
    public void anOverFullStackInTheSavedFormIsSplitIntoColumnsOfTwo() throws Exception {
        JSONObject json = new JSONObject("{\"version\":1,\"homePages\":0,\"workspaces\":["
            + "{\"groups\":[{\"mode\":\"stack\",\"windows\":[{\"id\":1,\"kind\":\"shell\"},"
            + "{\"id\":2,\"kind\":\"shell\"},{\"id\":3,\"kind\":\"shell\"}]}]}]}");

        TilingStack stack = TilingStack.fromJson(json);

        List<TileGroup> groups = stack.workspace(1).groups();
        assertEquals(2, groups.size());
        assertEquals(Arrays.asList(1L, 2L), idsOf(groups.get(0).windows()));
        assertEquals(Arrays.asList(3L), idsOf(groups.get(1).windows()));
    }

    @Test
    public void countsInTheSavedFormAreBounded() throws Exception {
        for (String bad : new String[] {
            "{\"homePages\":2147483647,\"workspaces\":[]}",
            "{\"homePages\":-1,\"workspaces\":[]}"}) {
            try {
                TilingStack.fromJson(new JSONObject(bad));
                fail(bad);
            } catch (TilingStack.SavedFormException expected) {
                // the caller starts fresh
            }
        }
        StringBuilder many = new StringBuilder("{\"homePages\":1,\"workspaces\":[");
        for (int i = 0; i <= TilingStack.MAX_WORKSPACES; i++) many.append(i == 0 ? "" : ",").append("{}");
        try {
            TilingStack.fromJson(new JSONObject(many.append("]}").toString()));
            fail();
        } catch (TilingStack.SavedFormException expected) {
            // the caller starts fresh
        }
    }

    @Test
    public void aHomeFloatCanBePinnedAndThePinSurvivesTheSavedForm() throws Exception {
        TilingStack stack = TilingStack.empty(2);
        long id = stack.openIn(Place.home(1), WindowSpec.assistant(), true);

        assertTrue(stack.setPinned(id, true));
        assertEquals(Arrays.asList(id), idsOf(stack.pinnedFloats()));

        TilingStack back = TilingStack.fromJson(stack.toJson());
        assertTrue(back.window(id).isPinned());
        assertEquals(Place.home(1), back.placeOf(id));
    }

    // ---- Home pages by their ids (#421) ----------------------------------------------------------

    @Test
    public void removingAMiddleHomePageKeepsEveryOtherPagesFloatsOnTheirOwnPage() {
        TilingStack stack = TilingStack.empty(3);
        stack.setHomePages(Arrays.asList(10, 20, 30));
        long onA = stack.openIn(Place.home(0), SHELL, true);
        long onB = stack.openIn(Place.home(1), SHELL, true);
        long onC = stack.openIn(Place.home(2), SHELL, true);

        stack.setHomePages(Arrays.asList(20, 30));

        assertEquals(Arrays.asList(20, 30), stack.homePageIds());
        assertEquals(Place.home(0), stack.placeOf(onB));
        assertEquals(Place.home(1), stack.placeOf(onC));
        assertEquals("a gone page's Floats move to the last page left", Place.home(1), stack.placeOf(onA));
        assertEquals(Arrays.asList(onC, onA), idsOf(stack.homeFloats(1)));
    }

    @Test
    public void movingAHomePageTakesItsFloatsAndTheFrontWithIt() {
        TilingStack stack = TilingStack.empty(3);
        stack.setHomePages(Arrays.asList(10, 20, 30));
        long onB = stack.openIn(Place.home(1), SHELL, true);
        stack.goTo(Place.home(1));

        stack.setHomePages(Arrays.asList(30, 10, 20));

        assertEquals(Place.home(2), stack.placeOf(onB));
        assertEquals("the page in front is the same page", Place.home(2), stack.current());
        assertEquals(onB, stack.focusedWindowId());
    }

    @Test
    public void aNewHomePageComesEmptyWhereverItStands() {
        TilingStack stack = TilingStack.empty(2);
        stack.setHomePages(Arrays.asList(10, 20));
        long onB = stack.openIn(Place.home(1), SHELL, true);

        stack.setHomePages(Arrays.asList(10, 15, 20));

        assertTrue(stack.homeFloats(1).isEmpty());
        assertEquals(Place.home(2), stack.placeOf(onB));
    }

    @Test
    public void pagesSavedWithoutIdsTakeTheIdsStandingAtTheirIndexThenFollowThem() throws Exception {
        TilingStack old = TilingStack.empty(2);
        long first = old.openIn(Place.home(0), SHELL, true);
        long second = old.openIn(Place.home(1), SHELL, true);
        JSONObject json = old.toJson();
        for (int i = 0; i < 2; i++) json.getJSONArray("home").getJSONObject(i).remove("id");

        TilingStack stack = TilingStack.fromJson(json);
        stack.setHomePages(Arrays.asList(7, 9));
        assertEquals(Place.home(0), stack.placeOf(first));
        assertEquals(Place.home(1), stack.placeOf(second));

        stack.setHomePages(Arrays.asList(9));
        assertEquals(Place.home(0), stack.placeOf(second));
        assertEquals(Place.home(0), stack.placeOf(first));
    }

    @Test
    public void aTapBesideHomesFloatsLeavesThePageWithNoFocusedFloat() {
        TilingStack stack = TilingStack.empty(2);
        long id = stack.openIn(Place.home(0), SHELL, true);
        stack.focusWindow(id);
        assertEquals(id, stack.focusedWindowId());

        assertTrue(stack.clearHomeFocus());

        assertEquals(TilingStack.NO_WINDOW, stack.focusedWindowId());
        assertFalse(stack.clearHomeFocus());
        assertEquals(Place.home(0), stack.placeOf(id));
        stack.goTo(Place.workspace(1));
        assertFalse("not on a Workspace", stack.clearHomeFocus());
    }

    @Test
    public void homePageIdsSurviveTheSavedForm() throws Exception {
        TilingStack stack = TilingStack.empty(2);
        stack.setHomePages(Arrays.asList(4, 8));
        long id = stack.openIn(Place.home(1), SHELL, true);

        TilingStack back = TilingStack.fromJson(stack.toJson());
        back.setHomePages(Arrays.asList(8));

        assertEquals(Place.home(0), back.placeOf(id));
    }

    @Test
    public void noHomePagesLeftSendsTheirFloatsToTheWaitingWorkspace() {
        TilingStack stack = TilingStack.empty(1);
        stack.setHomePages(Arrays.asList(5));
        long id = stack.openIn(Place.home(0), SHELL, true);

        stack.setHomePages(java.util.Collections.<Integer>emptyList());

        assertEquals(0, stack.homePageCount());
        assertEquals(Place.workspace(1), stack.placeOf(id));
        assertTrue(stack.window(id).isFloat());
    }

    // ---- a Float's box (#421) --------------------------------------------------------------------

    @Test
    public void aFloatsBoxIsKeptWithItsWindowAndSurvivesTheSavedForm() throws Exception {
        TilingStack stack = TilingStack.empty(1);
        long tile = openInto(stack, 1);
        long floating = stack.openIn(Place.workspace(1), SHELL, true);
        long home = stack.openIn(Place.home(0), WindowSpec.assistant(), true);
        FloatGeometry.Box box = new FloatGeometry.Box(10f, 20f, 300f, 200f);
        FloatGeometry.Box homeBox = new FloatGeometry.Box(0f, 40f, 250f, 180f);

        assertNull("a window has no box until it is given one", stack.window(floating).floatBox());
        assertTrue(stack.setFloatBox(floating, box));
        assertTrue(stack.setFloatBox(home, homeBox));
        assertFalse(stack.setFloatBox(99, box));

        TilingStack back = TilingStack.fromJson(stack.toJson());
        assertEquals(box, back.window(floating).floatBox());
        assertEquals(homeBox, back.window(home).floatBox());
        assertNull(back.window(tile).floatBox());
    }

    @Test
    public void aFloatTiledAndFloatedAgainComesBackToItsBox() throws Exception {
        TilingStack stack = TilingStack.empty(1);
        openInto(stack, 1);
        long id = stack.openIn(Place.workspace(1), SHELL, true);
        FloatGeometry.Box box = new FloatGeometry.Box(30f, 60f, 220f, 160f);
        stack.setFloatBox(id, box);

        assertTrue(stack.setFloat(id, false));
        assertEquals("a tile keeps the box it had", box, TilingStack.fromJson(stack.toJson()).window(id).floatBox());
        assertTrue(stack.setFloat(id, true));

        assertEquals(box, stack.window(id).floatBox());
    }

    @Test
    public void anUnreadableSavedBoxIsDroppedAndTheWindowStays() throws Exception {
        TilingStack stack = TilingStack.empty(1);
        long id = stack.openIn(Place.workspace(1), SHELL, true);
        JSONObject json = stack.toJson();
        json.getJSONArray("workspaces").getJSONObject(0).getJSONArray("floats").getJSONObject(0)
            .put("box", "not a box");

        TilingStack back = TilingStack.fromJson(json);

        assertNotNull(back.window(id));
        assertTrue(back.window(id).isFloat());
        assertNull(back.window(id).floatBox());
    }

    @Test
    public void theSavedFormKeepsTheHomePageLastShownWhileAWorkspaceIsInFront() throws Exception {
        TilingStack stack = TilingStack.firstStart(3, "/home");
        stack.goTo(Place.home(2));
        stack.goTo(Place.workspace(1));

        TilingStack back = TilingStack.fromJson(stack.toJson());

        assertEquals(Place.workspace(1), back.current());
        assertTrue(back.home());
        assertEquals(Place.home(2), back.current());
    }

    @Test
    public void floatingAWindowThatIsNotFocusedLeavesFocusWhereItWas() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(SHELL);
        long b = stack.open(SHELL);
        stack.focusWindow(a);

        stack.setFloat(b, true);
        assertEquals(a, stack.focusedWindowId());
        stack.setFloat(b, false);
        assertEquals(a, stack.focusedWindowId());
    }

    @Test
    public void aFocusedFloatMovedOffARemovedHomePageKeepsFocus() {
        TilingStack stack = TilingStack.empty(3);
        long id = stack.openIn(Place.home(2), WindowSpec.assistant(), true);
        stack.focusWindow(id);

        stack.setHomePageCount(2);

        assertEquals(Place.home(1), stack.current());
        assertEquals(id, stack.focusedWindowId());
    }

    // ---- the front window's kind (#419) ----------------------------------------------------------

    @Test
    public void theFrontKindIsTheFocusedWindowsOfThePlaceInFront() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        assertNull("Home has no window in front", stack.frontKind());

        stack.goTo(Place.workspace(1));
        assertEquals(WindowKind.SHELL, stack.frontKind());
        stack.open(WindowSpec.linuxApp("firefox", "Firefox"));
        assertEquals(WindowKind.LINUX_APP, stack.frontKind());
        stack.open(WindowSpec.display());
        assertEquals(WindowKind.DISPLAY, stack.frontKind());
        stack.focusLeft();
        assertEquals(WindowKind.LINUX_APP, stack.frontKind());

        assertFalse(stack.goTo(Place.workspace(2)));
        stack.openIn(Place.workspace(2), SHELL, false);
        assertTrue(stack.goTo(Place.workspace(2)));
        assertEquals(WindowKind.SHELL, stack.frontKind());
    }

    @Test
    public void firstOfKindFindsTheOneDisplayOrAssistantAnywhere() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        assertNull(stack.firstOfKind(WindowKind.ASSISTANT));

        long assistant = stack.openIn(Place.workspace(2), WindowSpec.assistant(), false);

        assertNotNull(stack.firstOfKind(WindowKind.ASSISTANT));
        assertEquals(assistant, stack.firstOfKind(WindowKind.ASSISTANT).id());
        assertEquals(1, stack.firstOfKind(WindowKind.SHELL).id());
    }

    // ---- full screen (#426) ----------------------------------------------------------------------

    @Test
    public void aWindowGoesFullScreenFocusedAndAloneOnItsWorkspace() {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);
        long b = openInto(stack, 1);

        assertTrue(stack.setFullScreen(a, true));
        assertEquals(a, stack.fullScreenWindow(1).id());
        assertEquals(a, stack.workspace(1).focusedWindow().id());
        assertTrue(stack.setFullScreen(b, true));
        assertEquals(b, stack.fullScreenWindow(1).id());
        assertFalse(stack.window(a).isFullScreen());
    }

    @Test
    public void fullScreenIsRefusedOnHomeForNoWindowAndWhenItChangesNothing() {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);

        assertFalse(stack.setFullScreen(999, true));
        assertFalse(stack.setFullScreen(a, false));
        assertTrue(stack.setFullScreen(a, true));
        assertFalse(stack.setFullScreen(a, true));
        assertTrue(stack.setFullScreen(a, false));
        assertNull(stack.fullScreenWindow(1));
        assertNull(stack.fullScreenWindow(0));
        assertNull(stack.fullScreenWindow(99));
    }

    @Test
    public void focusMovingToAnotherWindowEndsFullScreen() {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);
        long b = openInto(stack, 1);
        stack.setFullScreen(b, true);

        stack.focusWindow(a);

        assertNull(stack.fullScreenWindow(1));
        stack.focusWindow(b);
        assertNull(stack.fullScreenWindow(1));
    }

    @Test
    public void fullScreenIsSavedWithTheWindowAndStaysAcrossAWorkspaceSwitch() throws Exception {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);
        openInto(stack, 2);
        stack.setFullScreen(a, true);

        stack.goTo(Place.workspace(2));
        stack.goTo(Place.workspace(1));
        assertEquals(a, stack.fullScreenWindow(1).id());

        TilingStack back = TilingStack.fromJson(new JSONObject(stack.toJson().toString()));
        assertEquals(a, back.fullScreenWindow(1).id());
    }

    @Test
    public void closingTheFullScreenWindowEndsIt() {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);
        long b = openInto(stack, 1);
        stack.setFullScreen(b, true);

        stack.close(b);

        assertNull(stack.fullScreenWindow(1));
        assertFalse(stack.window(a).isFullScreen());
    }

    // ---- one Workspace's saved form (#431) -------------------------------------------------------

    @Test
    public void aWorkspaceCopiesIntoAnotherStackBeforeItsWaitingOneUnderNewIds() throws Exception {
        TilingStack source = TilingStack.empty(1);
        long shell = source.openIn(Place.workspace(1), WindowSpec.shell("/src"), false);
        long app = source.openIn(Place.workspace(1), WindowSpec.linuxApp("firefox", "Firefox"), false);
        long tab = source.openIn(Place.workspace(1), WindowSpec.shell("/tab"), false);
        long floating = source.openIn(Place.workspace(1), WindowSpec.shell("/float"), true);
        assertTrue(source.joinTab(tab, app));
        assertTrue(source.setPinned(floating, true));
        source.renameWorkspace(1, "dev");
        source.setLayoutState(1, "{\"kept\":true}");
        source.focusWindow(app);
        JSONObject saved = source.workspaceToJson(1);
        assertNotNull(saved);

        TilingStack target = TilingStack.firstStart(1, "/home");
        java.util.Map<Long, Long> ids = target.addWorkspace(saved);

        assertEquals(Arrays.asList(shell, app, tab, floating), new java.util.ArrayList<>(ids.keySet()));
        assertEquals("the front stays", Place.home(0), target.current());
        assertEquals(3, target.workspaceCount());
        assertEquals(1, target.workspace(1).windows().size());
        TilingWorkspace copy = target.workspace(2);
        assertTrue(target.workspace(3).isEmpty());
        assertEquals("dev", copy.name());
        assertEquals(WorkspaceLayout.AUTO, copy.layout());
        assertEquals("the layout state is the caller's to renumber", "{\"kept\":true}", copy.layoutState());
        assertEquals(2, copy.groups().size());
        assertEquals(TileGroup.Mode.TABS, copy.groups().get(1).mode());
        assertEquals(Arrays.asList(ids.get(app), ids.get(tab)), idsOf(copy.groups().get(1).windows()));
        assertEquals(ids.get(app), Long.valueOf(copy.focusedWindow().id()));
        assertEquals("/src", target.window(ids.get(shell)).workingDirectory());
        assertEquals("firefox", target.window(ids.get(app)).appId());
        assertEquals("Firefox", target.window(ids.get(app)).name());
        assertTrue(target.window(ids.get(floating)).isFloat());
        assertTrue(target.window(ids.get(floating)).isPinned());
        java.util.Set<Long> fresh = new java.util.HashSet<>(ids.values());
        assertEquals(4, fresh.size());
        assertFalse("no id of the target's own is taken", fresh.contains(target.workspace(1).windows().get(0).id()));
        long next = target.openIn(Place.workspace(1), SHELL, false);
        assertFalse("ids keep growing past the copied ones", fresh.contains(next));
    }

    @Test
    public void aCopyLandsInFrontOfTheWaitingWorkspaceAndTheViewStaysOnIt() throws Exception {
        TilingStack source = TilingStack.empty(0);
        source.openIn(Place.workspace(1), SHELL, false);
        TilingStack target = TilingStack.empty(0);
        assertEquals(Place.workspace(1), target.current());

        target.addWorkspace(source.workspaceToJson(1));

        assertEquals(2, target.workspaceCount());
        assertEquals(1, target.workspace(1).windows().size());
        assertEquals("the copy is in front, not the empty one after it", Place.workspace(1), target.current());
    }

    @Test
    public void theSavedWorkspaceAWorkspaceCameFromIsKeptThroughARestart() throws Exception {
        TilingStack stack = TilingStack.empty(1);
        stack.openIn(Place.workspace(1), SHELL, false);
        assertNull(stack.workspace(1).savedId());

        assertTrue(stack.setSavedId(1, "abc"));
        assertFalse(stack.setSavedId(7, "abc"));

        assertEquals("abc", TilingStack.fromJson(stack.toJson()).workspace(1).savedId());
        stack.setSavedId(1, null);
        assertNull(TilingStack.fromJson(stack.toJson()).workspace(1).savedId());
    }

    @Test
    public void nothingReadableAddsNoWorkspace() throws Exception {
        TilingStack target = TilingStack.empty(1);
        assertTrue(target.addWorkspace(new JSONObject("{\"groups\":[{\"windows\":[{\"id\":1,\"kind\":\"nope\"}]}]}"))
            .isEmpty());
        assertEquals(1, target.workspaceCount());
        assertNull("the waiting Workspace has no saved form", target.workspaceToJson(1));
        assertNull(target.workspaceToJson(5));
    }

    // ---- helpers ---------------------------------------------------------------------------------

    // ---- the waiting Workspace is out of reach; a Workspace that empties lands elsewhere ---------------

    @Test
    public void theWaitingWorkspaceIsOutOfReachOfPagingAndOnlyOpeningIntoItStartsAWorkspace() {
        TilingStack stack = TilingStack.empty(1);
        assertEquals("all empty: Workspace 1 alone", 1, stack.reachableCount());
        openInto(stack, 1);
        openInto(stack, 2);
        assertEquals(3, stack.workspaceCount());
        assertEquals(2, stack.reachableCount());

        stack.goTo(Place.workspace(2));
        assertFalse("down stops at the last Workspace with windows", stack.focusDown());
        assertEquals(Place.workspace(2), stack.current());
        assertFalse("a direct go cannot enter it either", stack.goTo(Place.workspace(3)));
        assertEquals(Place.workspace(2), stack.current());

        openInto(stack, 3);
        assertTrue("it is a place once a window is in it", stack.goTo(Place.workspace(3)));
        assertTrue(stack.goTo(Place.workspace(2)));
        assertEquals(3, stack.reachableCount());
        assertTrue(stack.focusDown());
        assertEquals(Place.workspace(3), stack.current());
    }

    @Test
    public void closingTheFrontWorkspacesLastWindowLandsOnTheWorkspaceVisitedLast() {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);
        long b = openInto(stack, 2);
        long c = openInto(stack, 3);
        stack.goTo(Place.workspace(3));
        stack.goTo(Place.workspace(2));

        stack.close(b);

        assertEquals("Workspace 3 was visited last and is Workspace 2 now", Place.workspace(2), stack.current());
        assertEquals(c, stack.focusedWindowId());
        assertEquals(Place.workspace(1), stack.placeOf(a));
        assertEquals(3, stack.workspaceCount());
    }

    @Test
    public void theLastVisitedIsTrackedByIdentityNotByNumber() {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);
        long b = openInto(stack, 2);
        long c = openInto(stack, 3);
        stack.goTo(Place.workspace(1));
        stack.goTo(Place.workspace(2));
        // Workspace 1 goes while away from it: what was Workspace 3 is 2 now, Workspace 2 is 1.
        stack.close(a);
        assertEquals(Place.workspace(1), stack.current());
        assertEquals(Place.workspace(1), stack.placeOf(b));

        stack.goTo(Place.workspace(2));
        stack.goTo(Place.workspace(1));
        stack.close(b);

        assertEquals(Place.workspace(1), stack.placeOf(c));
        assertEquals("the one left last, still holding windows", Place.workspace(1), stack.current());
        assertEquals(c, stack.focusedWindowId());
    }

    @Test
    public void withNoVisitedOneTheFrontLandsAboveElseBelowElseOnWorkspaceOne() {
        TilingStack above = TilingStack.empty(1);
        long a = openInto(above, 1);
        long b = openInto(above, 2);
        openInto(above, 3);
        above.goTo(Place.workspace(2));
        above.close(b);
        assertEquals("above", Place.workspace(1), above.current());
        assertEquals(a, above.focusedWindowId());

        TilingStack below = TilingStack.empty(1);
        long first = openInto(below, 1);
        long second = openInto(below, 2);
        below.goTo(Place.workspace(1));
        below.close(first);
        assertEquals("below, renumbered to 1", Place.workspace(1), below.current());
        assertEquals(second, below.focusedWindowId());

        TilingStack none = TilingStack.empty(1);
        long only = openInto(none, 1);
        none.goTo(Place.workspace(1));
        none.close(only);
        assertEquals(Place.workspace(1), none.current());
        assertEquals(1, none.reachableCount());
        assertTrue(none.workspace(1).isEmpty());
    }

    @Test
    public void aWorkspaceThatEmptiesOffScreenLeavesTheFrontWhereItIs() {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);
        openInto(stack, 2);
        long c = openInto(stack, 3);
        stack.goTo(Place.workspace(3));
        TilingWorkspace front = stack.workspace(3);

        stack.close(stack.workspace(2).windows().get(0).id());

        assertSame(front, stack.workspace(2));
        assertEquals(Place.workspace(2), stack.current());
        assertEquals(c, stack.focusedWindowId());
        assertEquals(Place.workspace(1), stack.placeOf(a));
    }

    @Test
    public void aFloatAndALinuxWindowGoTheSameWayWhenTheyAreTheLastOfAWorkspace() {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);
        long linux = stack.openIn(Place.workspace(2), WindowSpec.linuxApp("org.x.app", null), false);
        long floating = stack.openIn(Place.workspace(3), SHELL, true);
        stack.goTo(Place.workspace(3));
        stack.goTo(Place.workspace(2));

        stack.close(linux);
        assertEquals("the one visited last", Place.workspace(2), stack.current());
        assertEquals(floating, stack.focusedWindowId());

        stack.close(floating);
        assertEquals(Place.workspace(1), stack.current());
        assertEquals(a, stack.focusedWindowId());
    }

    @Test
    public void aBaysChosenWindowTakesFocusWhenItsBayCloses() {
        TilingStack stack = TilingStack.empty(1);
        long a = openInto(stack, 1);
        long b = openInto(stack, 1);
        long c = openInto(stack, 1);
        stack.goTo(Place.workspace(1));
        stack.focusWindow(c);

        stack.close(c, a);

        assertEquals("the bays' choice, not the neighbour", a, stack.focusedWindowId());
        stack.focusWindow(a);
        stack.close(b, a);
        assertEquals("a window that was not in focus leaves focus alone", a, stack.focusedWindowId());
    }

    private static long openInto(TilingStack stack, int number) {
        return stack.openIn(Place.workspace(number), SHELL, false);
    }

    private static List<Long> idsOf(List<TilingWindow> windows) {
        Long[] ids = new Long[windows.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = windows.get(i).id();
        return Arrays.asList(ids);
    }

    private static void assertWaitingAtEndOnly(TilingStack stack) {
        int count = stack.workspaceCount();
        for (int n = 1; n <= count; n++) {
            assertEquals("Workspace " + n, n == count, stack.workspace(n).isEmpty());
        }
    }

    // ---- the leader's window moves (#439) -------------------------------------------------------

    @Test
    public void reorderSwapsATileWithItsNeighbourInTheRow() {
        TilingStack stack = TilingStack.firstStart(0, "/h");
        long a = stack.focusedWindowId();
        long b = stack.open(SHELL);
        long c = stack.open(SHELL);

        assertTrue(stack.reorder(c, -1));
        assertEquals(Arrays.asList(a, c, b), ids(stack.workspace(1).tiledWindows()));
        assertEquals("focus stays", c, stack.focusedWindowId());
        assertTrue(stack.reorder(c, -1));
        assertFalse("the start of the row", stack.reorder(c, -1));
        assertTrue(stack.reorder(c, 1));
        assertEquals(Arrays.asList(a, c, b), ids(stack.workspace(1).tiledWindows()));
        assertFalse(stack.reorder(b, 1));
    }

    @Test
    public void tabWithNeighbourJoinsTheGroupBeforeElseAfter() {
        TilingStack stack = TilingStack.firstStart(0, "/h");
        long a = stack.focusedWindowId();
        long b = stack.open(SHELL);
        long c = stack.open(SHELL);

        assertTrue(stack.tabWithNeighbour(c));
        assertEquals(2, stack.workspace(1).groups().size());
        assertEquals(TileGroup.Mode.TABS, stack.workspace(1).groups().get(1).mode());
        assertTrue(stack.tabWithNeighbour(a));
        assertEquals("the first window tabs into the one after", 1, stack.workspace(1).groups().size());
        assertFalse("nothing left to tab with", stack.tabWithNeighbour(b));
    }

    @Test
    public void tabWithNeighbourPassesOverAStackedColumnAndToggleTabLeavesTheTabs() {
        TilingStack stack = TilingStack.firstStart(0, "/h");
        long a = stack.focusedWindowId();
        long b = stack.open(SHELL);
        long c = stack.open(SHELL);
        assertTrue(stack.stack(b, a));
        assertEquals(2, stack.workspace(1).groups().size());
        assertFalse("the stacked column stays stacked", stack.tabWithNeighbour(c));
        assertEquals(TileGroup.Mode.STACK, stack.workspace(1).groups().get(0).mode());

        TilingStack row = TilingStack.firstStart(0, "/h");
        long x = row.focusedWindowId();
        long y = row.open(SHELL);
        assertTrue(row.toggleTab(y));
        assertEquals(1, row.workspace(1).groups().size());
        assertTrue("a second press leaves the tabs", row.toggleTab(y));
        assertEquals(2, row.workspace(1).groups().size());
        assertEquals(x, row.workspace(1).groups().get(0).active().id());
    }

    private static java.util.List<Long> ids(java.util.List<TilingWindow> windows) {
        java.util.List<Long> ids = new java.util.ArrayList<>();
        for (TilingWindow window : windows) ids.add(window.id());
        return ids;
    }

    @Test
    public void aWindowStackedAboveAnotherStandsOverItInItsColumn() {
        // #433: a carried window dropped on another's top half.
        TilingStack stack = TilingStack.empty(1);
        long a = stack.openIn(Place.workspace(1), SHELL, false);
        long b = stack.openIn(Place.workspace(1), SHELL, false);
        assertTrue(stack.stackAbove(b, a));

        List<TilingWindow> column = stack.workspace(1).groups().get(0).windows();
        assertEquals(1, stack.workspace(1).groups().size());
        assertEquals(b, column.get(0).id());
        assertEquals(a, column.get(1).id());
    }

    // ---- round 3 ------------------------------------------------------------------------------------

    @Test
    public void moveSidewaysTakesAStackedWindowOutOnThatSideAndSwapsALoneOne() {
        TilingStack stack = TilingStack.empty(0);
        long one = stack.open(SHELL);
        long two = stack.open(SHELL);
        assertTrue(stack.stack(two, one));
        stack.focusWindow(two);
        // Stacked, nothing on the left: it leaves its column, as a column of its own on the left.
        assertTrue(stack.moveSideways(two, -1));
        List<TileGroup> groups = stack.workspace(1).groups();
        assertEquals(2, groups.size());
        assertEquals(two, groups.get(0).active().id());
        assertEquals(1, groups.get(0).windows().size());
        assertEquals(one, groups.get(1).active().id());
        assertEquals(two, stack.focusedWindowId());
        // Alone: it swaps with its neighbour.
        assertTrue(stack.moveSideways(two, 1));
        assertEquals(one, stack.workspace(1).groups().get(0).active().id());
        assertEquals(two, stack.workspace(1).groups().get(1).active().id());
        assertFalse("nothing right of the last", stack.moveSideways(two, 1));
    }

    @Test
    public void moveSidewaysOnAStackedWindowJoinsTheColumnBesideItWhenThatHasRoom() {
        // Decision 7: at its column's edge a stacked window joins the neighbour's column.
        TilingStack stack = TilingStack.empty(0);
        long one = stack.open(SHELL);
        long two = stack.open(SHELL);
        long three = stack.open(SHELL);
        assertTrue(stack.stack(three, two));
        stack.focusWindow(three);
        assertTrue(stack.moveSideways(three, -1));
        List<TileGroup> groups = stack.workspace(1).groups();
        assertEquals(2, groups.size());
        assertEquals(java.util.Arrays.asList(one, three), java.util.Arrays.asList(
            groups.get(0).windows().get(0).id(), groups.get(0).windows().get(1).id()));
        assertEquals(two, groups.get(1).active().id());
        assertEquals(three, stack.focusedWindowId());
        // Toward a full column it leaves its own instead, as a column of its own on that side.
        long four = stack.open(SHELL);
        assertTrue(stack.stack(four, two));
        stack.focusWindow(four);
        assertTrue(stack.moveSideways(four, -1));
        groups = stack.workspace(1).groups();
        assertEquals(3, groups.size());
        assertEquals(four, groups.get(1).active().id());
        assertEquals(1, groups.get(1).windows().size());
        assertEquals(two, groups.get(2).active().id());
    }

    @Test
    public void consumeOrExpelJoinsTheNeighboursColumnOrLeavesAStack() {
        TilingStack stack = TilingStack.empty(0);
        long one = stack.open(SHELL);
        long two = stack.open(SHELL);
        // Alone: [ joins the column on the left, under its window.
        assertTrue(stack.consumeOrExpel(two, -1));
        List<TileGroup> groups = stack.workspace(1).groups();
        assertEquals(1, groups.size());
        assertEquals(Arrays.asList(one, two), Arrays.asList(groups.get(0).windows().get(0).id(),
            groups.get(0).windows().get(1).id()));
        assertEquals(two, stack.focusedWindowId());
        // Stacked: ] leaves the column as one of its own on the right.
        assertTrue(stack.consumeOrExpel(two, 1));
        assertEquals(2, stack.workspace(1).groups().size());
        assertEquals(two, stack.workspace(1).groups().get(1).active().id());
        // Alone again: ] at the end of the row has nowhere to go.
        assertFalse(stack.consumeOrExpel(two, 1));
        // Going right it stands over the window it joins.
        assertTrue(stack.consumeOrExpel(one, 1));
        assertEquals(one, stack.workspace(1).groups().get(0).windows().get(0).id());
    }

    @Test
    public void focusEndGoesToTheFirstOrLastTile() {
        TilingStack stack = TilingStack.empty(0);
        long one = stack.open(SHELL);
        stack.open(SHELL);
        long three = stack.open(SHELL);
        assertTrue(stack.focusEnd(false));
        assertEquals(one, stack.focusedWindowId());
        assertFalse("already there", stack.focusEnd(false));
        assertTrue(stack.focusEnd(true));
        assertEquals(three, stack.focusedWindowId());
    }

    @Test
    public void theHomePressUnderStartInWorkspaceGoesToWorkspaceOneAndStays() {
        TilingStack stack = TilingStack.firstStart(2, "/home");
        assertEquals(Place.home(0), stack.current());

        assertTrue(stack.homePress(HomePlacePolicy.StartIn.WORKSPACE));
        assertEquals(Place.workspace(1), stack.current());
        assertFalse("pressed there it stays", stack.homePress(HomePlacePolicy.StartIn.WORKSPACE));

        stack.openIn(Place.workspace(2), SHELL, false);
        stack.goTo(Place.workspace(2));
        assertTrue(stack.homePress(HomePlacePolicy.StartIn.WORKSPACE));
        assertEquals(Place.workspace(1), stack.current());
    }

    @Test
    public void theHomePressUnderStartInHomeIsTheHomePress() {
        TilingStack stack = TilingStack.firstStart(3, "/home");
        stack.goTo(Place.home(1));
        stack.goTo(Place.workspace(1));

        assertTrue(stack.homePress(HomePlacePolicy.StartIn.HOME));
        assertEquals(Place.home(1), stack.current());
        assertFalse(stack.homePress(HomePlacePolicy.StartIn.HOME));

        TilingStack terminal = TilingStack.firstStart(0, "/home");
        terminal.openIn(Place.workspace(2), SHELL, false);
        terminal.goTo(Place.workspace(2));
        assertTrue("without Home it is Workspace 1", terminal.homePress(HomePlacePolicy.StartIn.HOME));
        assertEquals(Place.workspace(1), terminal.current());
    }

    // ---- moving Workspaces ----------------------------------------------------------------------

    private static TilingStack threeWorkspaces() {
        TilingStack stack = TilingStack.empty(1);
        for (int n = 1; n <= 3; n++) {
            openInto(stack, n);
            stack.renameWorkspace(n, "w" + n);
        }
        return stack;
    }

    private static String names(TilingStack stack) {
        StringBuilder out = new StringBuilder();
        for (int n = 1; n <= stack.workspaceCount(); n++) {
            String name = stack.workspace(n).name();
            out.append(name == null ? "-" : name);
        }
        return out.toString();
    }

    @Test
    public void aWorkspaceMovesDownUpAndToTheEnds() {
        TilingStack stack = threeWorkspaces();
        assertEquals("w1w2w3-", names(stack));
        assertTrue(stack.moveWorkspace(1, 3));
        assertEquals("w2w3w1-", names(stack));
        assertTrue(stack.moveWorkspace(3, 1));
        assertEquals("w1w2w3-", names(stack));
        assertTrue(stack.moveWorkspace(2, 1));
        assertEquals("w2w1w3-", names(stack));
        assertTrue(stack.moveWorkspace(1, 2));
        assertEquals("w1w2w3-", names(stack));
        for (int n = 1; n <= stack.workspaceCount(); n++) assertEquals(n, stack.workspace(n).number());
        assertWaitingAtEndOnly(stack);
    }

    @Test
    public void theWaitingWorkspaceIsPinnedAndNothingGoesAfterIt() {
        TilingStack stack = threeWorkspaces();
        assertFalse(stack.moveWorkspace(4, 1));
        assertFalse(stack.moveWorkspace(1, 4));
        assertFalse(stack.moveWorkspace(2, 2));
        assertFalse(stack.moveWorkspace(0, 1));
        assertFalse(stack.moveWorkspace(1, 9));
        assertEquals("w1w2w3-", names(stack));
        assertWaitingAtEndOnly(stack);
    }

    @Test
    public void aMoveBackIsTheInverse() {
        TilingStack stack = threeWorkspaces();
        String before = stack.toJson().toString();
        assertTrue(stack.moveWorkspace(1, 3));
        assertTrue(stack.moveWorkspace(3, 1));
        assertEquals(before, stack.toJson().toString());
    }

    @Test
    public void whatAWorkspaceOwnsAndTheFrontPlaceFollowIt() {
        TilingStack stack = threeWorkspaces();
        stack.setSavedId(1, "saved-a");
        stack.setAutoTile(1, false);
        stack.setLayoutState(1, "state-a");
        TilingWorkspace first = stack.workspace(1);
        long window = first.windows().get(0).id();
        stack.goTo(Place.workspace(2));
        TilingWorkspace front = stack.workspace(2);

        assertTrue(stack.moveWorkspace(1, 3));

        assertSame(first, stack.workspace(3));
        assertEquals("saved-a", stack.workspace(3).savedId());
        assertFalse(stack.workspace(3).autoTile());
        assertEquals("state-a", stack.workspace(3).layoutState());
        assertEquals(Place.workspace(3), stack.placeOf(window));
        assertSame(front, stack.workspace(1));
        assertEquals("the front Workspace stays in front", Place.workspace(1), stack.current());
        assertEquals(window, stack.workspace(3).focusedWindow().id());
    }

    @Test
    public void homeStaysInFrontWhenWorkspacesMove() {
        TilingStack stack = threeWorkspaces();
        stack.home();
        assertTrue(stack.moveWorkspace(2, 1));
        assertEquals(Place.home(0), stack.current());
    }

    @Test
    public void theNewOrderSurvivesARestart() throws Exception {
        TilingStack stack = threeWorkspaces();
        stack.goTo(Place.workspace(3));
        assertTrue(stack.moveWorkspace(3, 1));
        TilingStack back = TilingStack.fromJson(new JSONObject(stack.toJson().toString()));
        assertEquals("w3w1w2-", names(back));
        assertEquals(Place.workspace(1), back.current());
        assertEquals(stack.toJson().toString(), back.toJson().toString());
    }

    // ---- who a Workspace is ------------------------------------------------------------------------

    @Test
    public void aWorkspaceKeepsItsUidWhileItsWindowsMoveAndItsNumberChanges() throws Exception {
        TilingStack stack = TilingStack.empty(0);
        long a1 = stack.openIn(Place.workspace(1), SHELL, false);
        long a2 = stack.openIn(Place.workspace(1), SHELL, false);
        stack.openIn(Place.workspace(2), SHELL, false);
        long uidA = stack.workspace(1).uid();
        long uidB = stack.workspace(2).uid();
        assertTrue(uidA != uidB);
        assertEquals(1, stack.numberOfUid(uidA));

        // A's first window goes to B: A is still A, now by its second.
        assertTrue(stack.moveWindow(a1, Place.workspace(2)));
        assertEquals(1, stack.numberOfUid(uidA));
        assertEquals(Place.workspace(1), stack.placeOf(a2));
        // Numbers change, uids do not; so they do over a copy of the stack.
        assertTrue(stack.moveWorkspace(1, 2));
        assertEquals(2, stack.numberOfUid(uidA));
        assertEquals(1, stack.numberOfUid(uidB));
        TilingStack copy = TilingStack.fromJson(new JSONObject(stack.toJson().toString()));
        assertEquals(2, copy.numberOfUid(uidA));
        assertEquals(1, copy.numberOfUid(uidB));
        // A Workspace that has gone is nobody.
        stack.close(a2);
        assertEquals(0, stack.numberOfUid(uidA));
    }

    @Test
    public void aSavedWorkspaceLoadedTwiceIsTwoWorkspaces() {
        TilingStack stack = TilingStack.empty(0);
        stack.openIn(Place.workspace(1), SHELL, false);
        JSONObject saved = stack.workspaceToJson(1);
        stack.addWorkspace(saved);
        stack.addWorkspace(saved);
        assertEquals(3, stack.movableWorkspaceCount());
        assertTrue(stack.workspace(1).uid() != stack.workspace(2).uid());
        assertTrue(stack.workspace(2).uid() != stack.workspace(3).uid());
    }

    @Test
    public void theWaitingWorkspaceIsNoMoveDestination() {
        TilingStack stack = threeWorkspaces();
        assertEquals(4, stack.workspaceCount());
        assertEquals(3, stack.movableWorkspaceCount());
        assertFalse(stack.moveWorkspace(1, 4));
    }
}
