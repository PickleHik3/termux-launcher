package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.PaneKind;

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
    public void aWorkspaceShowsItsNumberItsMainPanesIconAndAMarkPerPane() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(2, PaneKind.SHELL,
            panes(win(7, PaneKind.SHELL), win(9, PaneKind.LINUX_APP), win(11, PaneKind.SHELL)), 9));
        assertFalse(rows.home);
        assertEquals(2, rows.workspaceNumber);
        assertEquals(PaneKind.SHELL, rows.badgeKind);
        assertEquals(3, rows.marks.size());
        assertEquals(7, rows.marks.get(0).target);
        assertEquals(PaneKind.LINUX_APP, rows.marks.get(1).kind);
        assertTrue(rows.marks.get(1).lit);
        assertFalse(rows.marks.get(0).lit);
        assertFalse(rows.marks.get(2).lit);
        assertEquals(1, rows.litIndex());
    }

    @Test
    public void aTerminalInFrontHasNewPaneOnly() {
        // Spec "The tiling wall": the keyboard, split and the pane's menu moved to the pills.
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL,
            panes(win(1, PaneKind.SHELL)), 1));
        assertEquals(Collections.singletonList(ControlBarTool.NEW_TERMINAL), rows.tools);
        assertEquals(Arrays.asList(ControlBarTool.NAVIGATION, ControlBarTool.SEARCH), rows.trailing);
    }

    @Test
    public void aLinuxAppOrTheDisplayInFrontAddsMouseMode() {
        for (PaneKind kind : new PaneKind[] {PaneKind.LINUX_APP, PaneKind.DISPLAY}) {
            ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, kind,
                panes(win(4, kind)), 4));
            assertEquals(Arrays.asList(ControlBarTool.NEW_TERMINAL, ControlBarTool.MOUSE_MODE), rows.tools);
        }
    }

    @Test
    public void theAssistantInFrontHasNewPaneOnly() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.ASSISTANT,
            panes(win(4, PaneKind.ASSISTANT)), 4));
        assertEquals(Collections.singletonList(ControlBarTool.NEW_TERMINAL), rows.tools);
    }

    /**
     * A mark per window (the developer, 2026-12-12): each draws its own split with
     * its pane in front lit, panes get no mark each, and a pane outside the windows none here.
     */
    @Test
    public void aWorkspacesMarksAreItsWindowsEachWithItsOwnSplit() {
        // Window A: 2 over 1; window B: 4 alone; 3 minimised; 1 focused; B's lead 4.
        com.termux.app.tiling.Windows.Shape a = new com.termux.app.tiling.Windows.Shape(new long[] {2, 1},
            new float[] {0f, 0f, 1f, 0.5f, 0f, 0.5f, 1f, 1f}, 0.5f, 2);
        com.termux.app.tiling.Windows.Shape b = new com.termux.app.tiling.Windows.Shape(new long[] {4},
            new float[] {0f, 0f, 1f, 1f}, 0.5f);
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL,
            panes(win(1, PaneKind.SHELL), win(2, PaneKind.SHELL), new ControlBarFront.Pane(3, PaneKind.SHELL, null, true),
                win(4, PaneKind.LINUX_APP)), 1)
            .withWindows(Arrays.asList(a, b)));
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
        assertEquals(PaneKind.LINUX_APP, second.kind);
        assertEquals(0, rows.litIndex());
    }

    /** A window away from the focus lights the pane focused there last. */
    @Test
    public void aWindowAwayLightsItsLead() {
        com.termux.app.tiling.Windows.Shape a = new com.termux.app.tiling.Windows.Shape(new long[] {5},
            new float[] {0f, 0f, 1f, 1f}, 0.5f);
        com.termux.app.tiling.Windows.Shape b = new com.termux.app.tiling.Windows.Shape(new long[] {6, 7},
            new float[] {0f, 0f, 0.5f, 1f, 0.5f, 0f, 1f, 1f}, 0.5f, 7);
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL,
            panes(win(5, PaneKind.SHELL), win(6, PaneKind.SHELL), win(7, PaneKind.SHELL)), 5)
            .withWindows(Arrays.asList(a, b)));
        ControlBarRows.Mark away = rows.marks.get(1);
        assertEquals(7, away.target);
        assertEquals("the right pane", 0.5f, away.picture.left(away.tile), 1e-4f);
    }

    @Test
    public void aFrontWithoutWindowsHasAMarkPerPaneAndNoPictures() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL,
            panes(win(1, PaneKind.SHELL)), 1));
        assertNull(rows.marks.get(0).picture);
        assertEquals(-1, rows.marks.get(0).tile);
    }

    @Test
    public void anEmptyWorkspaceOffersANewTerminalAndNoMarks() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(3, null,
            Collections.emptyList(), TilingStack.NO_PANE));
        assertEquals(3, rows.workspaceNumber);
        assertNull(rows.badgeKind);
        assertTrue(rows.marks.isEmpty());
        assertEquals(-1, rows.litIndex());
        assertEquals(Collections.singletonList(ControlBarTool.NEW_TERMINAL), rows.tools);
    }

    @Test
    public void aFocusNoPaneHoldsLightsNothingAndTakesTheFirstPanesTools() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.LINUX_APP,
            panes(win(1, PaneKind.LINUX_APP), win(2, PaneKind.SHELL)), 99));
        assertEquals(-1, rows.litIndex());
        assertEquals(Arrays.asList(ControlBarTool.NEW_TERMINAL, ControlBarTool.MOUSE_MODE), rows.tools);
    }

    @Test
    public void rowsCompareByWhatTheyHold() {
        ControlBarFront a = ControlBarFront.workspace(1, PaneKind.SHELL, panes(win(1, PaneKind.SHELL)), 1);
        ControlBarFront b = ControlBarFront.workspace(1, PaneKind.SHELL, panes(win(1, PaneKind.SHELL)), 1);
        assertEquals(ControlBarRows.of(a), ControlBarRows.of(b));
        assertEquals(ControlBarRows.of(a).hashCode(), ControlBarRows.of(b).hashCode());
        assertFalse(ControlBarRows.of(a).equals(ControlBarRows.of(ControlBarFront.home(1, 0))));
    }

    @Test
    public void aPanesStateMarkRidesOnItsPipTiledOrNot() {
        com.termux.app.tiling.Windows.Shape t = new com.termux.app.tiling.Windows.Shape(new long[] {1},
            new float[] {0f, 0f, 1f, 1f}, 0.5f);
        ControlBarFront.Pane asking = new ControlBarFront.Pane(1, PaneKind.SHELL, null, false,
            com.termux.app.terminal.WindowStateMark.ATTENTION);
        ControlBarFront.Pane done = new ControlBarFront.Pane(2, PaneKind.SHELL, null, true,
            com.termux.app.terminal.WindowStateMark.FINISHED);
        ControlBarRows tiled = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL,
            panes(asking, done), 1).withWindows(Collections.singletonList(t)));
        assertEquals(com.termux.app.terminal.WindowStateMark.ATTENTION, tiled.marks.get(0).state);
        assertEquals("a minimised pane has no mark of its own here", 1, tiled.marks.size());
        // A window wears the most urgent state among its panes.
        com.termux.app.tiling.Windows.Shape two = new com.termux.app.tiling.Windows.Shape(new long[] {1, 4},
            new float[] {0f, 0f, 1f, 0.5f, 0f, 0.5f, 1f, 1f}, 0.5f);
        ControlBarRows both = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL,
            panes(new ControlBarFront.Pane(1, PaneKind.SHELL, null, false,
                com.termux.app.terminal.WindowStateMark.FINISHED), new ControlBarFront.Pane(4, PaneKind.SHELL, null, false,
                com.termux.app.terminal.WindowStateMark.ATTENTION)), 1).withWindows(Collections.singletonList(two)));
        assertEquals(com.termux.app.terminal.WindowStateMark.ATTENTION, both.marks.get(0).state);
        ControlBarRows plain = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL,
            panes(asking, win(3, PaneKind.SHELL)), 3));
        assertEquals("the focused one or not", com.termux.app.terminal.WindowStateMark.ATTENTION,
            plain.marks.get(0).state);
        assertEquals(com.termux.app.terminal.WindowStateMark.NONE, plain.marks.get(1).state);
        assertEquals(com.termux.app.terminal.WindowStateMark.NONE,
            ControlBarRows.of(ControlBarFront.home(2, 0)).marks.get(0).state);
    }

    @Test
    public void aMarkChangingIsNewsToTheBar() {
        ControlBarFront a = ControlBarFront.workspace(1, PaneKind.SHELL, panes(win(1, PaneKind.SHELL)), 1);
        ControlBarFront b = ControlBarFront.workspace(1, PaneKind.SHELL, panes(new ControlBarFront.Pane(1,
            PaneKind.SHELL, null, false, com.termux.app.terminal.WindowStateMark.FINISHED)), 1);
        assertFalse(ControlBarRows.of(a).equals(ControlBarRows.of(b)));
    }

    private static ControlBarFront.Pane win(long id, PaneKind kind) {
        return new ControlBarFront.Pane(id, kind);
    }

    private static List<ControlBarFront.Pane> panes(ControlBarFront.Pane... panes) {
        return Arrays.asList(panes);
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

    /** Round 4: in full screen the pane's menu stays first, so one row keeps it. */
    @Test
    public void aFullScreenPanesMenuStandsFirstAmongTheTools() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL,
            panes(win(7, PaneKind.SHELL)), 7));
        ControlBarRows first = rows.withToolFirst(ControlBarTool.WINDOW_MENU);
        assertEquals(ControlBarTool.WINDOW_MENU, first.tools.get(0));
        assertEquals("no tool twice", rows.tools.size() + (rows.tools.contains(ControlBarTool.WINDOW_MENU) ? 0 : 1),
            first.tools.size());
        assertTrue(first.withToolFirst(ControlBarTool.WINDOW_MENU) == first);
    }

    @Test
    public void aWorkspaceAfterTheDisplayPlaceShowsItsOwnNumberAndTheDisplayNone() {
        // Workspace 1, the Display place at level 2, Workspace 2 at level 3.
        ControlBarRows after = ControlBarRows.of(ControlBarFront.workspace(3, PaneKind.SHELL,
            Collections.<ControlBarFront.Pane>emptyList(), -1).withDisplayLevel(2));
        ControlBarRows before = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL,
            Collections.<ControlBarFront.Pane>emptyList(), -1).withDisplayLevel(2));
        ControlBarRows display = ControlBarRows.of(ControlBarFront.workspace(2, PaneKind.DISPLAY,
            Collections.<ControlBarFront.Pane>emptyList(), -1).named("Display").withDisplayLevel(2));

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
        ControlBarRows display = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.DISPLAY,
            Collections.<ControlBarFront.Pane>emptyList(), -1)
            .withWorkspaces(Collections.<ControlBarFront.Workspace>emptyList()).withDisplayLevel(1));

        assertEquals(0, display.shownNumber());
        assertTrue(display.isDisplayPlace());
        assertEquals(1, ControlBarRows.shown(2, 1));
    }

    @Test
    public void theDisplayLevelSurvivesTheToolWithers() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(3, PaneKind.SHELL,
            Collections.<ControlBarFront.Pane>emptyList(), -1).withDisplayLevel(2));

        assertEquals(2, rows.withToolsOnly(ControlBarTool.NEW_TERMINAL).shownNumber());
        assertEquals(2, rows.withToolFirst(ControlBarTool.NEW_TERMINAL).shownNumber());
    }

    /** A window's tab reads the name the user gave it, else its number among the Workspace's windows. */
    @Test public void aWindowsLabelIsItsNameOrItsNumber() {
        java.util.List<ControlBarFront.Pane> panes = java.util.Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL, "nvim"), new ControlBarFront.Pane(2, PaneKind.SHELL, "htop"),
            new ControlBarFront.Pane(3, PaneKind.SHELL, "logs"));
        ControlBarRows windows = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, panes, 1)
            .withWindows(java.util.Arrays.asList(
                new com.termux.app.tiling.Windows.Shape(new long[] {1, 2}, new float[] {0f, 0f, 0.5f, 1f, 0.5f, 0f, 1f, 1f}, 0.55f, 1),
                new com.termux.app.tiling.Windows.Shape(new long[] {3}, new float[] {0f, 0f, 1f, 1f}, 0.55f, 3, new float[0], "web"))));
        org.junit.Assert.assertEquals("unnamed: its number, not its pane's name", "1", windows.marks.get(0).label);
        org.junit.Assert.assertEquals("web", windows.marks.get(1).label);
        ControlBarRows loose = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, panes, 1));
        org.junit.Assert.assertEquals("a mark per pane, numbered", "3", loose.marks.get(2).label);
        org.junit.Assert.assertNull("Home's pages have none", ControlBarRows.of(ControlBarFront.home(2, 0)).marks.get(0).label);
    }

    /** A window holding one Linux app alone reads its number and the app's name; its glyph is the app's icon. */
    @Test public void aLoneLinuxAppsWindowReadsItsNumberAndTheAppsName() {
        java.util.List<ControlBarFront.Pane> panes = java.util.Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL, "nvim"), new ControlBarFront.Pane(2, PaneKind.LINUX_APP, "herdr"),
            new ControlBarFront.Pane(3, PaneKind.LINUX_APP, "gimp"), new ControlBarFront.Pane(4, PaneKind.SHELL, null),
            new ControlBarFront.Pane(5, PaneKind.LINUX_APP, "firefox"));
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, panes, 1)
            .withWindows(java.util.Arrays.asList(
                new com.termux.app.tiling.Windows.Shape(new long[] {1}, new float[] {0f, 0f, 1f, 1f}, 0.55f, 1),
                new com.termux.app.tiling.Windows.Shape(new long[] {2}, new float[] {0f, 0f, 1f, 1f}, 0.55f, 2),
                new com.termux.app.tiling.Windows.Shape(new long[] {3, 4}, new float[] {0f, 0f, 0.5f, 1f, 0.5f, 0f, 1f, 1f}, 0.55f, 3),
                new com.termux.app.tiling.Windows.Shape(new long[] {5}, new float[] {0f, 0f, 1f, 1f}, 0.55f, 5, new float[0], "web"))));
        assertEquals("a shell's window: its number", "1", rows.marks.get(0).label);
        assertEquals("a Linux app alone: number and name", "2:herdr", rows.marks.get(1).label);
        assertEquals("a Linux app sharing its window: the number", "3", rows.marks.get(2).label);
        assertEquals("a window the user named keeps its name", "web", rows.marks.get(3).label);
        ControlBarRows loose = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, panes, 1));
        assertEquals("a Workspace without windows: each pane alone", "2:herdr", loose.marks.get(1).label);
        assertEquals("an app with no name yet: its number", "1",
            ControlBarRows.windowLabel(0, null, new ControlBarFront.Pane(9, PaneKind.LINUX_APP, " ")));
    }
}
