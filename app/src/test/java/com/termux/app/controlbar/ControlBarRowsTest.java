package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.WindowKind;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** What the control bar's two rows hold for the place in front (#424). */
public class ControlBarRowsTest {

    @Test
    public void homeShowsADotPerHomePageWithTheOneInFrontLit() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.home(3, 1));
        assertTrue(rows.home);
        assertEquals(3, rows.marks.size());
        for (ControlBarRows.Mark mark : rows.marks) assertNull(mark.kind);
        assertFalse(rows.marks.get(0).lit);
        assertTrue(rows.marks.get(1).lit);
        assertFalse(rows.marks.get(2).lit);
        assertEquals(1, rows.marks.get(1).target);
        assertEquals(1, rows.litIndex());
    }

    @Test
    public void homeAlwaysHasAtLeastOneDotAndClampsThePageInFront() {
        ControlBarRows none = ControlBarRows.of(ControlBarFront.home(0, 0));
        assertEquals(1, none.marks.size());
        assertTrue(none.marks.get(0).lit);
        ControlBarRows past = ControlBarRows.of(ControlBarFront.home(2, 5));
        assertEquals(1, past.litIndex());
    }

    @Test
    public void theAiPageStandsAsTheAssistantMarkBeforeHomeOne() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.home(2, 0, true, false));
        assertEquals(3, rows.marks.size());
        ControlBarRows.Mark assistant = rows.marks.get(0);
        assertTrue(assistant.isAssistant());
        assertNull(assistant.kind);
        assertFalse(assistant.lit);
        assertEquals(0, rows.marks.get(1).target);
        assertEquals(1, rows.marks.get(2).target);
        assertFalse(rows.marks.get(1).isAssistant());
        assertEquals(1, rows.litIndex());
        assertEquals(2, rows.homePageMarks());
    }

    @Test
    public void theAssistantMarkIsLitWhileTheAiPageIsInFront() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.home(2, 0, true, true));
        assertEquals(0, rows.litIndex());
        assertFalse(rows.marks.get(1).lit);
    }

    @Test
    public void noAssistantMarkWhileTheAiPageIsOff() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.home(2, 1, false, true));
        assertEquals(2, rows.marks.size());
        for (ControlBarRows.Mark mark : rows.marks) assertFalse(mark.isAssistant());
        // In front without the page: the Home page stays lit.
        assertEquals(1, rows.litIndex());
        assertFalse(ControlBarRows.of(ControlBarFront.home(2, 0, true, false))
            .equals(ControlBarRows.of(ControlBarFront.home(2, 0))));
    }

    @Test
    public void homesToolsAreThePinnedAppsThenNavigationAndSearch() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.home(1, 0));
        assertEquals(Collections.singletonList(ControlBarTool.PINNED_APPS), rows.tools);
        assertEquals(Arrays.asList(ControlBarTool.NAVIGATION, ControlBarTool.SEARCH), rows.trailing);
    }

    @Test
    public void aWorkspaceShowsItsNumberItsMainWindowsIconAndAMarkPerWindow() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(2, WindowKind.SHELL,
            windows(win(7, WindowKind.SHELL), win(9, WindowKind.LINUX_APP), win(11, WindowKind.SHELL)), 9));
        assertFalse(rows.home);
        assertEquals(2, rows.workspaceNumber);
        assertEquals(WindowKind.SHELL, rows.badgeKind);
        assertEquals(3, rows.marks.size());
        assertEquals(7, rows.marks.get(0).target);
        assertEquals(WindowKind.LINUX_APP, rows.marks.get(1).kind);
        assertTrue(rows.marks.get(1).lit);
        assertFalse(rows.marks.get(0).lit);
        assertFalse(rows.marks.get(2).lit);
        assertEquals(1, rows.litIndex());
    }

    @Test
    public void aTerminalInFrontHasNewWindowOnly() {
        // Spec "The tiling wall": the keyboard, split and the window's menu moved to the pills.
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            windows(win(1, WindowKind.SHELL)), 1));
        assertEquals(Collections.singletonList(ControlBarTool.NEW_TERMINAL), rows.tools);
        assertEquals(Arrays.asList(ControlBarTool.NAVIGATION, ControlBarTool.SEARCH), rows.trailing);
    }

    @Test
    public void aLinuxAppOrTheDisplayInFrontAddsMouseMode() {
        for (WindowKind kind : new WindowKind[] {WindowKind.LINUX_APP, WindowKind.DISPLAY}) {
            ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, kind,
                windows(win(4, kind)), 4));
            assertEquals(Arrays.asList(ControlBarTool.NEW_TERMINAL, ControlBarTool.MOUSE_MODE), rows.tools);
        }
    }

    @Test
    public void theAssistantInFrontHasNewWindowOnly() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.ASSISTANT,
            windows(win(4, WindowKind.ASSISTANT)), 4));
        assertEquals(Collections.singletonList(ControlBarTool.NEW_TERMINAL), rows.tools);
    }

    /**
     * A mark per window, the code's bay (the developer, 2026-12-12): each draws its own split with
     * its pane in front lit, panes get no mark each, and a pane outside the bays none here.
     */
    @Test
    public void aWorkspacesMarksAreItsWindowsEachWithItsOwnSplit() {
        // Bay A: 2 over 1; bay B: 4 alone; 3 minimised; 1 focused; B's lead 4.
        com.termux.app.tiling.Bays.Shape a = new com.termux.app.tiling.Bays.Shape(new long[] {2, 1},
            new float[] {0f, 0f, 1f, 0.5f, 0f, 0.5f, 1f, 1f}, 0.5f, 2);
        com.termux.app.tiling.Bays.Shape b = new com.termux.app.tiling.Bays.Shape(new long[] {4},
            new float[] {0f, 0f, 1f, 1f}, 0.5f);
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            windows(win(1, WindowKind.SHELL), win(2, WindowKind.SHELL), new ControlBarFront.Window(3, WindowKind.SHELL, null, true),
                win(4, WindowKind.LINUX_APP)), 1)
            .withBays(Arrays.asList(a, b)));
        assertEquals("two windows, no mark per pane, none for the minimised one", 2, rows.marks.size());
        ControlBarRows.Mark first = rows.marks.get(0);
        assertTrue("it holds the focused pane", first.lit);
        assertEquals("a tap stays on the focused pane", 1, first.target);
        assertNotNull(first.picture);
        assertEquals("its own split only", 2, first.picture.count());
        assertEquals("the focused pane is the lower one", 0.5f, first.picture.top(first.tile), 1e-4f);
        ControlBarRows.Mark second = rows.marks.get(1);
        assertFalse(second.lit);
        assertEquals("a tap goes to the pane focused there last", 4, second.target);
        assertNull("a window of one pane wears its pane's glyph", second.picture);
        assertEquals(WindowKind.LINUX_APP, second.kind);
        assertEquals(0, rows.litIndex());
    }

    /** A window away from the focus lights the pane focused there last. */
    @Test
    public void aWindowAwayLightsItsLead() {
        com.termux.app.tiling.Bays.Shape a = new com.termux.app.tiling.Bays.Shape(new long[] {5},
            new float[] {0f, 0f, 1f, 1f}, 0.5f);
        com.termux.app.tiling.Bays.Shape b = new com.termux.app.tiling.Bays.Shape(new long[] {6, 7},
            new float[] {0f, 0f, 0.5f, 1f, 0.5f, 0f, 1f, 1f}, 0.5f, 7);
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            windows(win(5, WindowKind.SHELL), win(6, WindowKind.SHELL), win(7, WindowKind.SHELL)), 5)
            .withBays(Arrays.asList(a, b)));
        ControlBarRows.Mark away = rows.marks.get(1);
        assertEquals(7, away.target);
        assertEquals("the right pane", 0.5f, away.picture.left(away.tile), 1e-4f);
    }

    @Test
    public void aFrontWithoutBaysHasAMarkPerPaneAndNoPictures() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            windows(win(1, WindowKind.SHELL)), 1));
        assertNull(rows.marks.get(0).picture);
        assertEquals(-1, rows.marks.get(0).tile);
    }

    @Test
    public void anEmptyWorkspaceOffersANewTerminalAndNoMarks() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(3, null,
            Collections.emptyList(), TilingStack.NO_WINDOW));
        assertEquals(3, rows.workspaceNumber);
        assertNull(rows.badgeKind);
        assertTrue(rows.marks.isEmpty());
        assertEquals(-1, rows.litIndex());
        assertEquals(Collections.singletonList(ControlBarTool.NEW_TERMINAL), rows.tools);
    }

    @Test
    public void aFocusNoWindowHoldsLightsNothingAndTakesTheFirstWindowsTools() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.LINUX_APP,
            windows(win(1, WindowKind.LINUX_APP), win(2, WindowKind.SHELL)), 99));
        assertEquals(-1, rows.litIndex());
        assertEquals(Arrays.asList(ControlBarTool.NEW_TERMINAL, ControlBarTool.MOUSE_MODE), rows.tools);
    }

    @Test
    public void rowsCompareByWhatTheyHold() {
        ControlBarFront a = ControlBarFront.workspace(1, WindowKind.SHELL, windows(win(1, WindowKind.SHELL)), 1);
        ControlBarFront b = ControlBarFront.workspace(1, WindowKind.SHELL, windows(win(1, WindowKind.SHELL)), 1);
        assertEquals(ControlBarRows.of(a), ControlBarRows.of(b));
        assertEquals(ControlBarRows.of(a).hashCode(), ControlBarRows.of(b).hashCode());
        assertFalse(ControlBarRows.of(a).equals(ControlBarRows.of(ControlBarFront.home(1, 0))));
    }

    @Test
    public void aWindowsStateMarkRidesOnItsPipTiledOrNot() {
        com.termux.app.tiling.Bays.Shape t = new com.termux.app.tiling.Bays.Shape(new long[] {1},
            new float[] {0f, 0f, 1f, 1f}, 0.5f);
        ControlBarFront.Window asking = new ControlBarFront.Window(1, WindowKind.SHELL, null, false,
            com.termux.app.terminal.WindowStateMark.ATTENTION);
        ControlBarFront.Window done = new ControlBarFront.Window(2, WindowKind.SHELL, null, true,
            com.termux.app.terminal.WindowStateMark.FINISHED);
        ControlBarRows tiled = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            windows(asking, done), 1).withBays(Collections.singletonList(t)));
        assertEquals(com.termux.app.terminal.WindowStateMark.ATTENTION, tiled.marks.get(0).state);
        assertEquals("a minimised pane has no mark of its own here", 1, tiled.marks.size());
        // A window wears the most urgent state among its panes.
        com.termux.app.tiling.Bays.Shape two = new com.termux.app.tiling.Bays.Shape(new long[] {1, 4},
            new float[] {0f, 0f, 1f, 0.5f, 0f, 0.5f, 1f, 1f}, 0.5f);
        ControlBarRows both = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            windows(new ControlBarFront.Window(1, WindowKind.SHELL, null, false,
                com.termux.app.terminal.WindowStateMark.FINISHED), new ControlBarFront.Window(4, WindowKind.SHELL, null, false,
                com.termux.app.terminal.WindowStateMark.ATTENTION)), 1).withBays(Collections.singletonList(two)));
        assertEquals(com.termux.app.terminal.WindowStateMark.ATTENTION, both.marks.get(0).state);
        ControlBarRows plain = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            windows(asking, win(3, WindowKind.SHELL)), 3));
        assertEquals("the focused one or not", com.termux.app.terminal.WindowStateMark.ATTENTION,
            plain.marks.get(0).state);
        assertEquals(com.termux.app.terminal.WindowStateMark.NONE, plain.marks.get(1).state);
        assertEquals(com.termux.app.terminal.WindowStateMark.NONE,
            ControlBarRows.of(ControlBarFront.home(2, 0)).marks.get(0).state);
    }

    @Test
    public void aMarkChangingIsNewsToTheBar() {
        ControlBarFront a = ControlBarFront.workspace(1, WindowKind.SHELL, windows(win(1, WindowKind.SHELL)), 1);
        ControlBarFront b = ControlBarFront.workspace(1, WindowKind.SHELL, windows(new ControlBarFront.Window(1,
            WindowKind.SHELL, null, false, com.termux.app.terminal.WindowStateMark.FINISHED)), 1);
        assertFalse(ControlBarRows.of(a).equals(ControlBarRows.of(b)));
    }

    private static ControlBarFront.Window win(long id, WindowKind kind) {
        return new ControlBarFront.Window(id, kind);
    }

    private static List<ControlBarFront.Window> windows(ControlBarFront.Window... windows) {
        return Arrays.asList(windows);
    }

    @Test
    public void homeHoldsTheDrawerItemFirstWhenItIsOn() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.home(1, 0), true);
        assertEquals(java.util.Arrays.asList(ControlBarTool.DRAWER, ControlBarTool.PINNED_APPS), rows.tools);
        assertEquals(java.util.Collections.singletonList(ControlBarTool.PINNED_APPS),
            ControlBarRows.of(ControlBarFront.home(1, 0), false).tools);
        assertEquals(ControlBarRows.of(ControlBarFront.home(1, 0)),
            ControlBarRows.of(ControlBarFront.home(1, 0), false));
    }

    /** Round 4: in full screen the window's menu stays first, so one row keeps it. */
    @Test
    public void aFullScreenWindowsMenuStandsFirstAmongTheTools() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            windows(win(7, WindowKind.SHELL)), 7));
        ControlBarRows first = rows.withToolFirst(ControlBarTool.WINDOW_MENU);
        assertEquals(ControlBarTool.WINDOW_MENU, first.tools.get(0));
        assertEquals("no tool twice", rows.tools.size() + (rows.tools.contains(ControlBarTool.WINDOW_MENU) ? 0 : 1),
            first.tools.size());
        assertTrue(first.withToolFirst(ControlBarTool.WINDOW_MENU) == first);
    }

    @Test
    public void aWorkspaceAfterTheDisplayPlaceShowsItsOwnNumberAndTheDisplayNone() {
        // Workspace 1, the Display place at level 2, Workspace 2 at level 3.
        ControlBarRows after = ControlBarRows.of(ControlBarFront.workspace(3, WindowKind.SHELL,
            Collections.<ControlBarFront.Window>emptyList(), -1).withDisplayLevel(2));
        ControlBarRows before = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            Collections.<ControlBarFront.Window>emptyList(), -1).withDisplayLevel(2));
        ControlBarRows display = ControlBarRows.of(ControlBarFront.workspace(2, WindowKind.DISPLAY,
            Collections.<ControlBarFront.Window>emptyList(), -1).named("Display").withDisplayLevel(2));

        assertEquals(2, after.shownNumber());
        assertEquals(3, after.workspaceNumber);
        assertEquals(1, before.shownNumber());
        assertEquals(0, display.shownNumber());
        assertTrue(display.isDisplayPlace());
        assertFalse(after.isDisplayPlace());
        assertEquals("Display", display.placeName);
    }

    @Test
    public void theDisplayInFrontWithNoWorkspaceListedShowsNoNumber() {
        ControlBarRows display = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.DISPLAY,
            Collections.<ControlBarFront.Window>emptyList(), -1)
            .withWorkspaces(Collections.<ControlBarFront.Workspace>emptyList()).withDisplayLevel(1));

        assertEquals(0, display.shownNumber());
        assertTrue(display.isDisplayPlace());
        assertEquals(1, ControlBarRows.shown(2, 1));
    }

    @Test
    public void theDisplayLevelSurvivesTheToolWithers() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(3, WindowKind.SHELL,
            Collections.<ControlBarFront.Window>emptyList(), -1).withDisplayLevel(2));

        assertEquals(2, rows.withToolsOnly(ControlBarTool.NEW_TERMINAL).shownNumber());
        assertEquals(2, rows.withToolFirst(ControlBarTool.NEW_TERMINAL).shownNumber());
    }

    /** A window's tab reads the name the user gave it, else its number among the Workspace's windows. */
    @Test public void aWindowsLabelIsItsNameOrItsNumber() {
        java.util.List<ControlBarFront.Window> panes = java.util.Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL, "nvim"), new ControlBarFront.Window(2, WindowKind.SHELL, "htop"),
            new ControlBarFront.Window(3, WindowKind.SHELL, "logs"));
        ControlBarRows bays = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, panes, 1)
            .withBays(java.util.Arrays.asList(
                new com.termux.app.tiling.Bays.Shape(new long[] {1, 2}, new float[] {0f, 0f, 0.5f, 1f, 0.5f, 0f, 1f, 1f}, 0.55f, 1),
                new com.termux.app.tiling.Bays.Shape(new long[] {3}, new float[] {0f, 0f, 1f, 1f}, 0.55f, 3, new float[0], "web"))));
        org.junit.Assert.assertEquals("unnamed: its number, not its pane's name", "1", bays.marks.get(0).label);
        org.junit.Assert.assertEquals("web", bays.marks.get(1).label);
        ControlBarRows loose = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, panes, 1));
        org.junit.Assert.assertEquals("a mark per pane, numbered", "3", loose.marks.get(2).label);
        org.junit.Assert.assertNull("Home's pages have none", ControlBarRows.of(ControlBarFront.home(2, 0)).marks.get(0).label);
    }
}
