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
 * When the keyboard opens (#487): Stay in place covers the other windows as {@link KeyboardRoom}
 * does; Fold into tabs gives the focused window the room and folds every other window into a tab
 * in a row above the dock. Keyboard down, the layout shows as laid out: nothing is kept.
 */
public class KeyboardFoldTest {

    private static final float EPS = 0.01f;
    /** A 400 x 1000 room at density 1, the keyboard leaving 600 of it; gap 8. */
    private static final float W = 400f;
    private static final float H = 1000f;
    private static final float V = 600f;
    private static final float GAP = 8f;
    private static final float ROW = KeyboardFold.ROW_DP;

    private static ScrollingLayoutPolicy.Placement at(long id, int column, int row,
                                                      float l, float t, float r, float b) {
        return new ScrollingLayoutPolicy.Placement(id, column, row, l, t, r, b);
    }

    private static ScrollingLayoutPolicy.Layout layout(ScrollingLayoutPolicy.Placement... placements) {
        float width = 0f;
        for (ScrollingLayoutPolicy.Placement p : placements) width = Math.max(width, p.right);
        return new ScrollingLayoutPolicy.Layout(new ArrayList<>(Arrays.asList(placements)), width);
    }

    /** The board's Workspace: one window across the top, two side by side under it. */
    private static ScrollingLayoutPolicy.Layout three() {
        return layout(at(1, 0, 0, 0, 0, W, 496), at(2, 0, 1, 0, 504, 196, H), at(3, 1, 1, 204, 504, W, H));
    }

    private static KeyboardFold.Arranged fold(ScrollingLayoutPolicy.Layout layout, long focused) {
        return KeyboardFold.arrange(KeyboardFold.Mode.FOLD, layout, focused, 0f, W, H, V, GAP, 1f);
    }

    private static ScrollingLayoutPolicy.Placement placed(KeyboardFold.Arranged arranged, long id) {
        for (ScrollingLayoutPolicy.Placement p : arranged.layout.placements) if (p.windowId == id) return p;
        throw new AssertionError("no window " + id);
    }

    private static void assertBounds(ScrollingLayoutPolicy.Placement p, float l, float t, float r, float b) {
        assertEquals(l, p.left, EPS);
        assertEquals(t, p.top, EPS);
        assertEquals(r, p.right, EPS);
        assertEquals(b, p.bottom, EPS);
    }

    private static long[] tabIds(KeyboardFold.Arranged arranged) {
        long[] ids = new long[arranged.tabs.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = arranged.tabs.get(i).windowId;
        return ids;
    }

    @Test
    public void foldGivesTheFocusedWindowTheRoomAboveTheRowOfTabs() {
        KeyboardFold.Arranged arranged = fold(three(), 1);
        assertNotNull(arranged);
        assertTrue(arranged.folded());
        assertBounds(placed(arranged, 1), 0, 0, W, V - ROW - GAP);
    }

    @Test
    public void everyOtherWindowBecomesOneTabInLayoutOrderAndIsHiddenAtItsOwnSize() {
        KeyboardFold.Arranged arranged = fold(three(), 1);
        assertTrue(Arrays.equals(new long[] {2, 3}, tabIds(arranged)));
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
    public void theTabsShareTheRowAboveTheKeyboardEquallyWithTheWindowGapBetween() {
        KeyboardFold.Arranged arranged = fold(three(), 1);
        KeyboardFold.Tab a = arranged.tabs.get(0);
        KeyboardFold.Tab b = arranged.tabs.get(1);
        float width = (W - GAP) / 2f;
        assertEquals(0f, a.left, EPS);
        assertEquals(width, a.right, EPS);
        assertEquals(width + GAP, b.left, EPS);
        assertEquals(W, b.right, EPS);
        for (KeyboardFold.Tab tab : arranged.tabs) {
            assertEquals(V - ROW, tab.top, EPS);
            assertEquals(V, tab.bottom, EPS);
        }
    }

    @Test
    public void aTabIsNumberedByItsWindowsPlaceInTheWorkspace() {
        KeyboardFold.Arranged arranged = fold(three(), 2);
        assertEquals(1, arranged.tabs.get(0).number);
        assertEquals(3, arranged.tabs.get(1).number);
    }

    @Test
    public void tappingATabSwapsItInAndTheWindowThatWasShownFoldsInItsPlace() {
        // A tap focuses the tab's window: the fold is worked out again for the new focus.
        KeyboardFold.Arranged swapped = fold(three(), 3);
        assertTrue(Arrays.equals(new long[] {1, 2}, tabIds(swapped)));
        assertBounds(placed(swapped, 3), 0, 0, W, V - ROW - GAP);
        assertBounds(placed(swapped, 1), 0, 0, W, 496);
        assertTrue(swapped.covers.containsKey(1L));
        assertFalse(swapped.covers.containsKey(3L));
    }

    @Test
    public void twoWindowsFoldIntoOneWindowAndOneTab() {
        KeyboardFold.Arranged arranged = fold(layout(at(1, 0, 0, 0, 0, W, 496), at(2, 0, 1, 0, 504, W, H)), 2);
        assertTrue(Arrays.equals(new long[] {1}, tabIds(arranged)));
        assertEquals(0f, arranged.tabs.get(0).left, EPS);
        assertEquals(W, arranged.tabs.get(0).right, EPS);
        assertBounds(placed(arranged, 2), 0, 0, W, V - ROW - GAP);
    }

    @Test
    public void aLoneWindowHasNoTabsAndTakesTheRoomAsItDoesToday() {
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
        assertBounds(placed(arranged, 2), W + GAP, 0, 2 * W + GAP, V - ROW - GAP);
        // A window off the view folds too: every other window is a tab, in the view's coordinates.
        assertTrue(Arrays.equals(new long[] {1}, tabIds(arranged)));
        assertEquals(0f, arranged.tabs.get(0).left, EPS);
        assertEquals(W, arranged.tabs.get(0).right, EPS);
    }

    @Test
    public void theRowAndTheGapsFollowTheDensity() {
        ScrollingLayoutPolicy.Layout scaled = layout(at(1, 0, 0, 0, 0, 2 * W, 992), at(2, 0, 1, 0, 1008, 2 * W, 2 * H));
        KeyboardFold.Arranged arranged = KeyboardFold.arrange(KeyboardFold.Mode.FOLD, scaled, 1, 0f, 2 * W, 2 * H,
            2 * V, 2 * GAP, 2f);
        assertNotNull(arranged);
        assertBounds(placed(arranged, 1), 0, 0, 2 * W, 2 * V - 2 * ROW - 2 * GAP);
        assertEquals(2 * V - 2 * ROW, arranged.tabs.get(0).top, EPS);
    }

    @Test
    public void keyboardDownEveryModeShowsTheLayoutAsLaidOut() {
        // The restore: nothing the keyboard did is kept, so closing it gives back the tiling exactly.
        for (KeyboardFold.Mode mode : KeyboardFold.Mode.values()) {
            assertNull(KeyboardFold.arrange(mode, three(), 1, 0f, W, H, H, GAP, 1f));
        }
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
    public void stayInPlaceIsTheCoverAsToday() {
        ScrollingLayoutPolicy.Layout given = three();
        KeyboardFold.Arranged stay = KeyboardFold.arrange(KeyboardFold.Mode.STAY, given, 1, 0f, W, H, V, GAP, 1f);
        KeyboardRoom.Covered today = KeyboardRoom.over(given, 1, 0f, W, V, GAP, 1f);
        assertNotNull(stay);
        assertNotNull(today);
        assertFalse(stay.folded());
        assertTrue(stay.tabs.isEmpty());
        assertEquals(today.layout.placements.size(), stay.layout.placements.size());
        for (int i = 0; i < today.layout.placements.size(); i++) {
            ScrollingLayoutPolicy.Placement t = today.layout.placements.get(i);
            assertBounds(stay.layout.placements.get(i), t.left, t.top, t.right, t.bottom);
        }
        assertEquals(today.covers.keySet(), stay.covers.keySet());
        for (Map.Entry<Long, KeyboardRoom.Shown> e : today.covers.entrySet()) {
            KeyboardRoom.Shown s = stay.covers.get(e.getKey());
            assertEquals(e.getValue().dy, s.dy, EPS);
            assertEquals(e.getValue().clipBottom, s.clipBottom, EPS);
        }
    }

    @Test
    public void aFocusNotInTheLayoutFoldsNothing() {
        assertNull(fold(three(), 9));
    }

    @Test
    public void theStoredChoiceReadsAsAMode() {
        assertSame(KeyboardFold.Mode.FOLD, KeyboardFold.Mode.of("fold"));
        assertSame(KeyboardFold.Mode.STAY, KeyboardFold.Mode.of("stay"));
        // Fold into tabs is the default: unset or unknown folds.
        assertSame(KeyboardFold.Mode.FOLD, KeyboardFold.Mode.of(null));
        assertSame(KeyboardFold.Mode.FOLD, KeyboardFold.Mode.of("sideways"));
        assertSame(KeyboardFold.Mode.FOLD, KeyboardFold.Mode.of(
            com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                .DEFAULT_VALUE_TERL_WINDOWS_KEYBOARD));
        assertSame(KeyboardFold.Mode.FOLD, com.termux.app.tiling.desktop.WindowLook.DEFAULT.keyboardMode());
    }
}
