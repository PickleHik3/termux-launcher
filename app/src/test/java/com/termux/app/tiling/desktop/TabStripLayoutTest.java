package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * A tab group's tab bar on its window's top border (spec "The tiling wall", Tab groups): it takes
 * no rows, every tab is named while they fit, past that the shown tab keeps its name and the others
 * shrink to icons, and past even that it scrolls with the shown tab whole.
 */
public class TabStripLayoutTest {

    private static final float D = 2f;
    private static final float EPS = 0.01f;

    /** The tabs' room in a bar {@code barDp} wide (as the old band left it: 30 dp of padding). */
    private static float room(float barDp) {
        return Math.max(0f, (barDp - 30f) * D);
    }

    /** The bar's tabs in a window {@code windowDp} wide. */
    private static TabStripLayout.Tabs window(float windowDp, int count, int shown) {
        return TabStripLayout.tabs(room(windowDp), count, shown, D, 1f);
    }


    @Test
    public void everyTabIsNamedWhileTheyAllFit() {
        // 360dp window: 336dp of room holds three 88dp named tabs and their gaps.
        TabStripLayout.Tabs three = window(360f, 3, 1);
        for (int i = 0; i < 3; i++) assertTrue(three.expanded[i]);
        assertEquals(three.widths[0], three.widths[2], EPS);
        assertFalse(three.scrolls);
    }

    @Test
    public void pastThatTheShownTabKeepsItsNameAndTheOthersShrinkToIcons() {
        // 200dp window: 170dp of room inside the row, too narrow for two named tabs (180dp).
        TabStripLayout.Tabs two = window(200f, 2, 1);
        assertFalse(two.expanded[0]);
        assertTrue(two.expanded[1]);
        assertEquals(32f * D, two.widths[0], EPS);
        assertEquals((170f - 32f - 4f) * D, two.widths[1], EPS);
        assertFalse(two.scrolls);
    }

    @Test
    public void pastEvenThatTheBarScrollsAndTheShownTabStaysWhole() {
        TabStripLayout.Tabs ten = window(200f, 10, 9);
        assertTrue(ten.scrolls);
        assertEquals(32f * D, ten.widths[9], EPS);
        float room = room(200f);
        float s = TabStripLayout.scrollToShow(ten, 9, room, 0f);
        assertEquals(ten.content - room, s, EPS);
        assertEquals(ten.lefts[2], TabStripLayout.scrollToShow(ten, 2, room, s), EPS);
        assertEquals(0f, TabStripLayout.clampScroll(ten, room, -40f), EPS);
    }

    @Test
    public void namedTabsStopAtTheWidest() {
        TabStripLayout.Tabs two = window(900f, 2, 0);
        assertEquals(220f * D, two.widths[0], EPS);
    }

    @Test
    public void aTapFindsTheTabUnderItAndNothingBetween() {
        TabStripLayout.Tabs three = window(360f, 3, 0);
        assertEquals(0, TabStripLayout.tabAt(three, 1f, 0f));
        assertEquals(2, TabStripLayout.tabAt(three, three.lefts[2] + 1f, 0f));
        assertEquals(-1, TabStripLayout.tabAt(three, three.lefts[1] - 1f, 0f));
        assertEquals(-1, TabStripLayout.tabAt(three, three.content + 1f, 0f));
    }

    @Test
    public void theInsertionSlotIsBeforeTheTabWhoseMiddleIsPastTheFinger() {
        TabStripLayout.Tabs tabs = window(360f, 3, 0);
        assertEquals(0, TabStripLayout.insertionAt(tabs, 0f));
        assertEquals(1, TabStripLayout.insertionAt(tabs, tabs.lefts[1] + 1f));
        assertEquals(3, TabStripLayout.insertionAt(tabs, tabs.content + 10f));
    }



    /** The others never go below an icon: the shown tab's name gives way, the bar scrolls only past that. */
    @Test
    public void theOthersKeepAnIconWhileTheShownNameGivesWay() {
        float[] scales = {1f, 1.3f, 2f};
        float[] rooms = {120f, 190f, 366f};
        int[] counts = {2, 3, 8};
        for (float scale : scales) {
            float c = TabStripLayout.compactPx(D, scale);
            float e = TabStripLayout.expandedPx(D, scale);
            float g = TabStripLayout.GAP_DP * D;
            for (float roomDp : rooms) {
                float room = room(roomDp);
                for (int n : counts) {
                    for (int shown = 0; shown < n; shown++) {
                        TabStripLayout.Tabs t = TabStripLayout.tabs(room, n, shown, D, scale);
                        boolean named = room >= n * e + (n - 1) * g;
                        for (int i = 0; i < n; i++) {
                            if (i != shown && !named) assertEquals(c, t.widths[i], EPS);
                            assertTrue(t.widths[i] >= c - EPS);
                        }
                        boolean iconsFit = room >= n * c + (n - 1) * g;
                        assertEquals("scrolls only when icons do not fit", !iconsFit, t.scrolls);
                    }
                }
            }
        }
    }

    @Test
    public void threeTabsInANarrowPaneAtDoubleTextStillShowTheOthersAsIcons() {
        float room = room(190f);
        TabStripLayout.Tabs t = TabStripLayout.tabs(room, 3, 0, D, 2f);
        // Three icons at 2x text (3 x 51.2dp + gaps) overshoot the 160dp room by under 2dp: the
        // others are still icons, none is pushed out of sight.
        assertEquals(TabStripLayout.compactPx(D, 2f), t.widths[1], EPS);
        assertEquals(TabStripLayout.compactPx(D, 2f), t.widths[2], EPS);
        assertTrue(t.lefts[2] + t.widths[2] <= room + 2f * D);
        float roomFits = room(196f);
        assertFalse(TabStripLayout.tabs(roomFits, 3, 0, D, 2f).scrolls);
    }
}
