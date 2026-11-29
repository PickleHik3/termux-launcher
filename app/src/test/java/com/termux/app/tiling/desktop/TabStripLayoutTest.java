package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The window header's geometry: the spec's tab algorithm at its validation widths (a pane's width
 * less the 6dp insets is the tabs' room) and counts, and the header's buttons, ⋯ and grip.
 */
public class TabStripLayoutTest {

    private static final float D = 2f;
    private static final float EPS = 0.01f;

    /** The spec's tabs in a pane {@code paneDp} wide, its header holding nothing but tabs. */
    private static TabStripLayout.Tabs pane(float paneDp, int count, int shown) {
        return TabStripLayout.tabs((paneDp - 2f * TabStripLayout.INSET_DP) * D, count, shown, D, 1f);
    }

    private static void assertTargets(TabStripLayout.Tabs tabs) {
        for (float w : tabs.widths) assertTrue("a target under 48dp: " + w / D, w >= 48f * D - EPS);
    }

    @Test
    public void oneTabFillsItsRoomUpToTheWidest() {
        assertEquals(116f * D, pane(128f, 1, 0).widths[0], EPS);
        assertEquals(TabStripLayout.EXPANDED_MAX_DP * D, pane(360f, 1, 0).widths[0], EPS);
        assertTrue(pane(128f, 1, 0).expanded[0]);
        assertFalse(pane(128f, 1, 0).scrolls);
    }

    @Test
    public void twoTabsExpandEquallyFrom192dp() {
        TabStripLayout.Tabs at192 = pane(192f, 2, 0);
        assertEquals(88f * D, at192.widths[0], EPS);
        assertEquals(88f * D, at192.widths[1], EPS);
        assertTrue(at192.expanded[0] && at192.expanded[1]);
        assertFalse(at192.scrolls);
        // One dp narrower: the other tab goes compact and the shown one takes the rest.
        TabStripLayout.Tabs at191 = pane(191f, 2, 1);
        assertEquals(48f * D, at191.widths[0], EPS);
        assertEquals((179f - 52f) * D, at191.widths[1], EPS);
        assertFalse(at191.expanded[0]);
        assertFalse(at191.scrolls);
        assertEquals(96f * D, pane(160f, 2, 0).widths[0], EPS);
        assertEquals(TabStripLayout.EXPANDED_MAX_DP * D, pane(480f, 2, 0).widths[0], EPS);
    }

    @Test
    public void tooNarrowTheShownTabKeepsItsExpandedWidthAndTheStripScrolls() {
        TabStripLayout.Tabs at128 = pane(128f, 2, 0);
        assertEquals(88f * D, at128.widths[0], EPS);
        assertEquals(48f * D, at128.widths[1], EPS);
        assertTrue(at128.scrolls);
        assertTargets(at128);
    }

    @Test
    public void threeCompactTabsNeed204dp() {
        TabStripLayout.Tabs at204 = pane(204f, 3, 1);
        assertFalse(at204.scrolls);
        assertEquals(88f * D, at204.widths[1], EPS);
        assertEquals(48f * D, at204.widths[0], EPS);
        assertEquals(192f * D, at204.content, EPS);
        assertTrue(pane(203f, 3, 1).scrolls);
        assertEquals(148f * D, pane(264f, 3, 2).widths[2], EPS);
    }

    @Test
    public void groupsKeepOrderAndTargetsAtEveryValidationWidth() {
        float[] widths = {128f, 160f, 191f, 192f, 204f, 280f, 360f};
        int[] counts = {1, 2, 3, 5, 10};
        for (float w : widths) {
            for (int n : counts) {
                for (int shown : new int[] {0, n / 2, n - 1}) {
                    TabStripLayout.Tabs tabs = pane(w, n, shown);
                    assertTargets(tabs);
                    assertTrue(tabs.expanded[shown]);
                    for (int i = 1; i < n; i++) {
                        assertEquals(tabs.lefts[i - 1] + tabs.widths[i - 1] + TabStripLayout.GAP_DP * D,
                            tabs.lefts[i], EPS);
                    }
                    if (n >= 3) {
                        for (int i = 0; i < n; i++) if (i != shown) assertEquals(48f * D, tabs.widths[i], EPS);
                    }
                }
            }
        }
        assertEquals(140f * D, pane(360f, 5, 2).widths[2], EPS);
        assertTrue(pane(280f, 5, 2).scrolls);
        TabStripLayout.Tabs ten = pane(360f, 10, 9);
        assertTrue(ten.scrolls);
        assertEquals((88f + 9f * 52f) * D, ten.content, EPS);
    }

    @Test
    public void theFontScaleRaisesTheMinimaAndTheHeight() {
        assertEquals(56f * D, TabStripLayout.heightPx(D, 1f), EPS);
        assertTrue(TabStripLayout.heightPx(D, 1.3f) > 56f * D);
        assertEquals(TabStripLayout.heightPx(D, TabStripLayout.TEXT_SCALE_CAP), TabStripLayout.heightPx(D, 3f), EPS);
        assertEquals(56f * D, TabStripLayout.heightPx(D, 0.85f), EPS);
        TabStripLayout.Tabs big = TabStripLayout.tabs(180f * D, 2, 0, D, 1.3f);
        assertFalse(big.expanded[1]);
        assertTrue(big.widths[1] >= 48f * D * 1.3f - EPS);
    }

    @Test
    public void wideHeadersShowTheButtonsAndAGrip() {
        TabStripLayout.Header h = TabStripLayout.header(360f * D, 1, 0, D, 1f);
        assertTrue(h.buttons);
        assertEquals(3, h.controls());
        assertEquals((360f - 6f - 144f) * D, h.controlsLeft, EPS);
        assertEquals(172f * D, h.tabs.widths[0], EPS);
        assertTrue(h.hasGrip());
        assertEquals(h.tabsRight + TabStripLayout.GAP_DP * D, h.gripLeft, EPS);
        assertEquals(h.controlsLeft - TabStripLayout.GAP_DP * D, h.gripRight, EPS);
        assertTrue(TabStripLayout.header(280f * D, 1, 0, D, 1f).buttons);
    }

    @Test
    public void narrowHeadersFoldTheButtonsIntoOne() {
        TabStripLayout.Header h = TabStripLayout.header(270f * D, 1, 0, D, 1f);
        assertFalse(h.buttons);
        assertEquals(1, h.controls());
        assertEquals((270f - 6f - 48f) * D, h.controlsLeft, EPS);
        // A two-tab group in half a phone: folded, its grip kept beside the expanded shown tab.
        TabStripLayout.Header half = TabStripLayout.header(192f * D, 2, 0, D, 1f);
        assertFalse(half.buttons);
        assertTrue(half.hasGrip());
        assertTrue(half.gripRight <= half.controlsLeft);
        // Ten tabs never fit a phone: the ⋯, and the strip scrolls.
        TabStripLayout.Header ten = TabStripLayout.header(360f * D, 10, 3, D, 1f);
        assertFalse(ten.buttons);
        assertTrue(ten.tabs.scrolls);
        assertTrue(ten.tabsRight <= ten.controlsLeft);
    }

    @Test
    public void theNarrowestHeaderStillHoldsItsTabsAndTheFold() {
        TabStripLayout.Header h = TabStripLayout.header(128f * D, 3, 2, D, 1f);
        assertFalse(h.buttons);
        assertFalse(h.hasGrip());
        assertTrue(h.tabs.scrolls);
        assertTargets(h.tabs);
    }

    @Test
    public void scrollingKeepsTheShownTabWholeAndMovesAsLittleAsItCan() {
        TabStripLayout.Tabs ten = pane(204f, 10, 0);
        float room = 192f * D;
        assertEquals(0f, TabStripLayout.scrollToShow(ten, 0, room, 0f), EPS);
        float s = TabStripLayout.scrollToShow(ten, 9, room, 0f);
        assertEquals(ten.content - room, s, EPS);
        assertEquals(s, TabStripLayout.scrollToShow(ten, 8, room, s), EPS);
        assertEquals(ten.lefts[2], TabStripLayout.scrollToShow(ten, 2, room, s), EPS);
        assertEquals(0f, TabStripLayout.clampScroll(ten, room, -40f), EPS);
        assertEquals(ten.content - room, TabStripLayout.clampScroll(ten, room, 1e6f), EPS);
    }

    @Test
    public void theInsertionSlotIsBeforeTheTabWhoseMiddleIsPastTheFinger() {
        TabStripLayout.Tabs tabs = pane(360f, 3, 0);
        assertEquals(0, TabStripLayout.insertionAt(tabs, 0f));
        assertEquals(1, TabStripLayout.insertionAt(tabs, tabs.lefts[1] + 1f));
        assertEquals(3, TabStripLayout.insertionAt(tabs, tabs.content + 10f));
    }
}
