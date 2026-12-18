package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Fold panes into tabs (#487, spec dock-folders-workspace-view-2026-12-16): with the keyboard up
 * or down, the focused pane takes the room and every pane, the focused one too, is a tab, shown as
 * capsules above the Dock. Off, the keyboard shortens every pane; keyboard down unfolded, the
 * layout shows as laid out: nothing is kept.
 */
public class KeyboardFoldTest {

    private static final float EPS = 0.01f;
    /** A 400 x 1000 room at density 1, the keyboard leaving 600 of it; gap 8. */
    private static final float W = 400f;
    private static final float H = 1000f;
    private static final float V = 600f;
    private static final float GAP = 8f;

    private static ScrollingLayoutPolicy.Placement at(long id, int column, int row,
                                                      float l, float t, float r, float b) {
        return new ScrollingLayoutPolicy.Placement(id, column, row, l, t, r, b);
    }

    private static ScrollingLayoutPolicy.Layout layout(ScrollingLayoutPolicy.Placement... placements) {
        float width = 0f;
        for (ScrollingLayoutPolicy.Placement p : placements) width = Math.max(width, p.right);
        return new ScrollingLayoutPolicy.Layout(new ArrayList<>(Arrays.asList(placements)), width);
    }

    /** The board's Workspace: one pane across the top, two side by side under it. */
    private static ScrollingLayoutPolicy.Layout three() {
        return layout(at(1, 0, 0, 0, 0, W, 496), at(2, 0, 1, 0, 504, 196, H), at(3, 1, 1, 204, 504, W, H));
    }

    private static KeyboardFold.Arranged fold(ScrollingLayoutPolicy.Layout layout, long focused) {
        return KeyboardFold.arrange(KeyboardFold.Mode.FOLD, layout, focused, 0f, W, H, V, GAP, 1f);
    }

    private static ScrollingLayoutPolicy.Placement placed(KeyboardFold.Arranged arranged, long id) {
        for (ScrollingLayoutPolicy.Placement p : arranged.layout.placements) if (p.paneId == id) return p;
        throw new AssertionError("no window " + id);
    }

    private static void assertBounds(ScrollingLayoutPolicy.Placement p, float l, float t, float r, float b) {
        assertBounds("", p, l, t, r, b);
    }

    private static void assertBounds(String what, ScrollingLayoutPolicy.Placement p, float l, float t, float r,
                                     float b) {
        assertEquals(what, l, p.left, EPS);
        assertEquals(what, t, p.top, EPS);
        assertEquals(what, r, p.right, EPS);
        assertEquals(what, b, p.bottom, EPS);
    }

    private static long[] tabIds(KeyboardFold.Arranged arranged) {
        long[] ids = new long[arranged.tabs.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = arranged.tabs.get(i).paneId;
        return ids;
    }

    @Test
    public void foldGivesTheFocusedPaneTheWholeRoomAboveTheKeyboard() {
        // The tabs stand in the bar's row (decision 7): no row of their own above it.
        KeyboardFold.Arranged arranged = fold(three(), 1);
        assertNotNull(arranged);
        assertTrue(arranged.folded());
        assertBounds(placed(arranged, 1), 0, 0, W, V);
    }

    @Test
    public void everyPaneIsATabInLayoutOrderAndTheOthersAreHiddenAtTheirOwnSize() {
        KeyboardFold.Arranged arranged = fold(three(), 1);
        assertTrue(Arrays.equals(new long[] {1, 2, 3}, tabIds(arranged)));
        assertTrue(arranged.tabs.get(0).focused);
        assertFalse(arranged.tabs.get(1).focused);
        assertFalse(arranged.tabs.get(2).focused);
        for (long id : new long[] {2, 3}) {
            // Laid out as before (its content keeps its size, nothing restarts) and shown nowhere.
            ScrollingLayoutPolicy.Placement before = three().placements.get((int) id - 1);
            assertBounds(placed(arranged, id), before.left, before.top, before.right, before.bottom);
            KeyboardRoom.Shown cover = arranged.covers.get(id);
            assertNotNull(cover);
            assertTrue(cover.covered());
            assertEquals(0f, cover.clipRight - cover.clipLeft, EPS);
            assertEquals(0f, cover.clipBottom - cover.clipTop, EPS);
        }
        assertFalse(arranged.covers.containsKey(1L));
    }

    @Test
    public void aTabIsNumberedByItsPanesPlaceInTheWorkspace() {
        KeyboardFold.Arranged arranged = fold(three(), 2);
        assertEquals(1, arranged.tabs.get(0).number);
        assertEquals(2, arranged.tabs.get(1).number);
        assertEquals(3, arranged.tabs.get(2).number);
        assertTrue(arranged.tabs.get(1).focused);
    }

    @Test
    public void tappingATabSwapsItInAndThePaneThatWasShownFoldsInItsPlace() {
        // A tap focuses the tab's pane: the fold is worked out again for the new focus.
        KeyboardFold.Arranged swapped = fold(three(), 3);
        assertTrue(Arrays.equals(new long[] {1, 2, 3}, tabIds(swapped)));
        assertTrue(swapped.tabs.get(2).focused);
        assertBounds(placed(swapped, 3), 0, 0, W, V);
        assertBounds(placed(swapped, 1), 0, 0, W, 496);
        assertTrue(swapped.covers.containsKey(1L));
        assertFalse(swapped.covers.containsKey(3L));
    }

    @Test
    public void aFirstSplitFoldsIntoOnePaneAndTwoTabs() {
        KeyboardFold.Arranged arranged = fold(layout(at(1, 0, 0, 0, 0, W, 496), at(2, 0, 1, 0, 504, W, H)), 2);
        assertTrue(Arrays.equals(new long[] {1, 2}, tabIds(arranged)));
        assertBounds(placed(arranged, 2), 0, 0, W, V);
    }

    @Test
    public void aLonePaneHasNoTabsAndTakesTheRoomAsItDoesToday() {
        ScrollingLayoutPolicy.Layout one = layout(at(1, 0, 0, 0, 0, W, H));
        KeyboardFold.Arranged arranged = fold(one, 1);
        assertNotNull(arranged);
        assertFalse(arranged.folded());
        assertBounds(placed(arranged, 1), 0, 0, W, V);
    }

    @Test
    public void foldTakesTheViewTheStripIsScrolledTo() {
        ScrollingLayoutPolicy.Layout columns = layout(at(1, 0, 0, 0, 0, W, H), at(2, 1, 0, W + GAP, 0, 2 * W + GAP, H));
        KeyboardFold.Arranged arranged = KeyboardFold.arrange(KeyboardFold.Mode.FOLD, columns, 2, W + GAP, W, H, V,
            GAP, 1f);
        assertNotNull(arranged);
        assertBounds(placed(arranged, 2), W + GAP, 0, 2 * W + GAP, V);
        // A pane off the view folds too: every pane is a tab.
        assertTrue(Arrays.equals(new long[] {1, 2}, tabIds(arranged)));
    }

    @Test
    public void theRoomFollowsTheDensity() {
        ScrollingLayoutPolicy.Layout scaled = layout(at(1, 0, 0, 0, 0, 2 * W, 992), at(2, 0, 1, 0, 1008, 2 * W, 2 * H));
        KeyboardFold.Arranged arranged = KeyboardFold.arrange(KeyboardFold.Mode.FOLD, scaled, 1, 0f, 2 * W, 2 * H,
            2 * V, 2 * GAP, 2f);
        assertNotNull(arranged);
        assertBounds(placed(arranged, 1), 0, 0, 2 * W, 2 * V);
        assertEquals(2, arranged.tabs.size());
    }

    @Test
    public void keyboardDownUnfoldedShowsTheLayoutAsLaidOut() {
        // The restore: nothing the keyboard did is kept, so closing it gives back the tiling exactly.
        assertNull(KeyboardFold.arrange(KeyboardFold.Mode.SHORTEN, three(), 1, 0f, W, H, H, GAP, 1f));
    }

    @Test
    public void keyboardDownTheFoldStillFoldsOverTheWholeRoom() {
        KeyboardFold.Arranged arranged = KeyboardFold.arrange(KeyboardFold.Mode.FOLD, three(), 2, 0f, W, H, H, GAP, 1f);
        assertNotNull(arranged);
        assertTrue(arranged.folded());
        assertBounds(placed(arranged, 2), 0, 0, W, H);
        assertTrue(Arrays.equals(new long[] {1, 2, 3}, tabIds(arranged)));
    }

    @Test
    public void keyboardDownALonePaneIsNotFolded() {
        ScrollingLayoutPolicy.Layout one = layout(at(1, 0, 0, 0, 0, W, H));
        assertNull(KeyboardFold.arrange(KeyboardFold.Mode.FOLD, one, 1, 0f, W, H, H, GAP, 1f));
    }

    /**
     * Review of feat/fold-mode-capsules: the capsules' room moved the Workspaces' shared bottom, so
     * every pane resized on a trip Home. Only a folded Workspace keeps the reserve, its focused pane
     * ending short of it; a lone pane keeps the whole room, keyboard up or down.
     */
    @Test
    public void onlyAFoldedWorkspaceKeepsTheCapsulesReserve() {
        KeyboardFold.Reserve reserve = new KeyboardFold.Reserve(0f, 0f, 40f);
        KeyboardFold.Arranged folded = KeyboardFold.arrange(KeyboardFold.Mode.FOLD, three(), 2, 0f, W, H, H, GAP, 1f,
            false, reserve);
        assertNotNull(folded);
        assertBounds(placed(folded, 2), 0, 0, W, H - 40f);
        assertBounds("a hidden pane keeps its own size", placed(folded, 1), 0, 0, W, 496);
        KeyboardFold.Arranged up = KeyboardFold.arrange(KeyboardFold.Mode.FOLD, three(), 2, 0f, W, H, V, GAP, 1f,
            false, reserve);
        assertBounds("keyboard up: short of the capsules above it", placed(up, 2), 0, 0, W, V - 40f);
        ScrollingLayoutPolicy.Layout one = layout(at(1, 0, 0, 0, 0, W, H));
        assertNull("a lone pane, keyboard down: its whole room",
            KeyboardFold.arrange(KeyboardFold.Mode.FOLD, one, 1, 0f, W, H, H, GAP, 1f, false, reserve));
        KeyboardFold.Arranged loneUp = KeyboardFold.arrange(KeyboardFold.Mode.FOLD, one, 1, 0f, W, H, V, GAP, 1f,
            false, reserve);
        assertBounds("a lone pane, keyboard up: all the keyboard leaves", placed(loneUp, 1), 0, 0, W, V);
    }

    @Test
    public void besideARailTheReserveIsTheColumnsSide() {
        KeyboardFold.Arranged folded = KeyboardFold.arrange(KeyboardFold.Mode.FOLD, three(), 2, 0f, W, H, H, GAP, 1f,
            false, new KeyboardFold.Reserve(30f, 0f, 0f));
        assertBounds(placed(folded, 2), 30f, 0, W, H);
        KeyboardFold.Arranged right = KeyboardFold.arrange(KeyboardFold.Mode.FOLD, three(), 2, 0f, W, H, H, GAP, 1f,
            false, new KeyboardFold.Reserve(0f, 30f, 0f));
        assertBounds(placed(right, 2), 0, 0, W - 30f, H);
    }

    @Test
    public void aStepMovesToTheNeighbourTabAndStopsAtEitherEnd() {
        List<KeyboardFold.Tab> tabs = fold(three(), 2).tabs;
        assertEquals(1L, KeyboardFold.stepTab(tabs, -1));
        assertEquals(3L, KeyboardFold.stepTab(tabs, 1));
        List<KeyboardFold.Tab> first = fold(three(), 1).tabs;
        assertEquals(KeyboardFold.NO_TAB, KeyboardFold.stepTab(first, -1));
        List<KeyboardFold.Tab> last = fold(three(), 3).tabs;
        assertEquals(KeyboardFold.NO_TAB, KeyboardFold.stepTab(last, 1));
        assertEquals(KeyboardFold.NO_TAB, KeyboardFold.stepTab(new ArrayList<KeyboardFold.Tab>(), 1));
    }

    @Test
    public void foldLeavesTheLayoutItWasGivenUntouched() {
        ScrollingLayoutPolicy.Layout given = three();
        fold(given, 1);
        assertBounds(given.placements.get(0), 0, 0, W, 496);
        assertBounds(given.placements.get(1), 0, 504, 196, H);
        assertBounds(given.placements.get(2), 204, 504, W, H);
    }

    @Test
    public void shorteningScalesEveryPaneAndCoversNone() {
        ScrollingLayoutPolicy.Layout given = three();
        KeyboardFold.Arranged off = KeyboardFold.arrange(KeyboardFold.Mode.SHORTEN, given, 1, 0f, W, H, V, GAP, 1f);
        assertNotNull(off);
        assertFalse(off.folded());
        assertTrue(off.tabs.isEmpty());
        assertTrue(off.covers.isEmpty());
        float k = V / H;
        assertBounds(off.layout.placements.get(0), 0, 0, W, 496 * k);
        assertBounds(off.layout.placements.get(1), 0, 504 * k, 196, V);
        assertBounds(off.layout.placements.get(2), 204, 504 * k, W, V);
        // The layout it was given is untouched, so closing the keyboard gives it back.
        assertBounds(given.placements.get(1), 0, 504, 196, H);
    }

    /** Shortened, the panes say by how much, so their edges can be shown (and dragged) where they meet. */
    @Test
    public void shorteningSaysHowMuchAndFoldingIsNotShortening() {
        KeyboardFold.Arranged off = KeyboardFold.arrange(KeyboardFold.Mode.SHORTEN, three(), 1, 0f, W, H, V, GAP, 1f);
        assertNotNull(off);
        assertTrue(off.shortened());
        assertEquals(V / H, off.scaleY, 1e-4f);
        KeyboardFold.Arranged folded = fold(three(), 1);
        assertNotNull(folded);
        assertFalse(folded.shortened());
        assertEquals(1f, folded.scaleY, 0f);
    }

    @Test
    public void shorteningDoesNotDependOnTheFocusOrThePaneCount() {
        ScrollingLayoutPolicy.Layout one = layout(at(1, 0, 0, 0, 0, W, H));
        KeyboardFold.Arranged off = KeyboardFold.arrange(KeyboardFold.Mode.SHORTEN, one, 9, 0f, W, H, V, GAP, 1f);
        assertNotNull(off);
        assertBounds(off.layout.placements.get(0), 0, 0, W, V);
    }

    /**
     * Shortened windows keep where a swipe stops at each ({@link Windows.Box#stop}): a bare window's
     * box is wider than its stop, and a stop taken from the box would hold the swipe back from it.
     */
    @Test
    public void shortenedWindowsKeepTheirStopsAndABareOnesReach() {
        KeyboardFold.Arranged off = KeyboardFold.arrange(KeyboardFold.Mode.SHORTEN, three(), 1, 0f, W, H, V, GAP, 1f);
        assertNotNull(off);
        List<Windows.Box> laid = Arrays.asList(new Windows.Box(-10f, -40f, W + 10f, H + 20f, 0f),
            new Windows.Box(W + 8f, 0f, 2 * W + 8f, H, W + 8f));
        List<Windows.Box> shown = off.windows(laid);
        assertEquals(0f, shown.get(0).stop, EPS);
        assertEquals(-40f, shown.get(0).top, EPS);
        assertEquals(V, shown.get(0).bottom, EPS);
        assertEquals(-10f, shown.get(0).left, EPS);
        assertEquals(W + 8f, shown.get(1).stop, EPS);
        assertEquals(0f, shown.get(1).top, EPS);
        assertEquals(V, shown.get(1).bottom, EPS);
    }

    @Test
    public void aFocusNotInTheLayoutFoldsNothing() {
        assertNull(fold(three(), 9));
    }

    @Test
    public void theSwitchReadsAsAMode() {
        assertSame(KeyboardFold.Mode.FOLD, KeyboardFold.Mode.of(true));
        assertSame(KeyboardFold.Mode.SHORTEN, KeyboardFold.Mode.of(false));
        // Off for everyone (spec dock-folders-workspace-view-2026-12-16).
        assertSame(KeyboardFold.Mode.SHORTEN, KeyboardFold.Mode.of(
            com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                .DEFAULT_VALUE_TRMX_WINDOWS_FOLD_TABS));
        assertSame(KeyboardFold.Mode.SHORTEN, com.termux.app.tiling.desktop.PaneLook.DEFAULT.keyboardMode());
    }
}
