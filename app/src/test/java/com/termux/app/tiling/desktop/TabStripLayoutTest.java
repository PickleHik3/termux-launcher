package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The window header's geometry: the spec's tab algorithm at its validation widths (a pane's width
 * less the spec's 6dp insets is the tabs' room) and counts, and the header's padding, corners,
 * buttons, ⋯, grip and touch regions.
 */
public class TabStripLayoutTest {

    private static final float D = 2f;
    private static final float EPS = 0.01f;
    /** The spec's validation widths are panes less 6dp each side. */
    private static final float SPEC_INSET_DP = 6f;

    /** The spec's tabs in a pane {@code paneDp} wide, its header holding nothing but tabs. */
    private static TabStripLayout.Tabs pane(float paneDp, int count, int shown) {
        return TabStripLayout.tabs((paneDp - 2f * SPEC_INSET_DP) * D, count, shown, D, 1f);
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
                    boolean allFit = (w - 2f * SPEC_INSET_DP) >= n * 88f + (n - 1) * 4f;
                    for (int i = 0; i < n; i++) {
                        if (allFit) assertTrue(tabs.expanded[i]);
                        else if (n >= 3 && i != shown) assertEquals(48f * D, tabs.widths[i], EPS);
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
        assertEquals((360f - 10f - 144f + 6f) * D, h.controlsLeft, EPS);
        assertTrue(h.titled);
        // The handle sits in the middle when its target clears the controls (it does at 360dp),
        // and moves left of it only when it would not; the title takes the room before it.
        assertEquals(Math.min(180f, 360f - 10f - 144f + 6f - 4f - 24f) * D, h.handleCentre, EPS);
        // The title takes the room up to the handle's target, which starts 24dp before its centre.
        assertEquals(142f * D, h.tabs.widths[0], EPS);
        assertTrue(h.hasGrip());
        assertEquals(h.tabsRight + TabStripLayout.GAP_DP * D, h.gripLeft, EPS);
        assertEquals(h.controlsLeft - TabStripLayout.GAP_DP * D, h.gripRight, EPS);
        assertTrue(TabStripLayout.header(290f * D, 1, 0, D, 1f).buttons);
        // Without Maximize, two buttons.
        TabStripLayout.Header two = TabStripLayout.header(360f * D, 1, 0, 2, D, 1f);
        assertEquals(2, two.controls());
        assertEquals((360f - 10f - 96f + 6f) * D, two.controlsLeft, EPS);
    }

    @Test
    public void narrowHeadersFoldTheButtonsIntoOne() {
        TabStripLayout.Header h = TabStripLayout.header(270f * D, 1, 0, D, 1f);
        assertFalse(h.buttons);
        assertEquals(1, h.controls());
        assertEquals((270f - 10f - 48f + 6f) * D, h.controlsLeft, EPS);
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
    public void everyTabExpandsWhileAllKeepTheExpandedWidth() {
        // Three tabs need 3·88 + 2·4 = 272dp to all show their labels.
        TabStripLayout.Tabs at272 = TabStripLayout.tabs(272f * D, 3, 1, D, 1f);
        for (int i = 0; i < 3; i++) {
            assertTrue(at272.expanded[i]);
            assertEquals(88f * D, at272.widths[i], EPS);
        }
        assertFalse(at272.scrolls);
        TabStripLayout.Tabs at271 = TabStripLayout.tabs(271f * D, 3, 1, D, 1f);
        assertFalse(at271.expanded[0]);
        assertEquals(48f * D, at271.widths[0], EPS);
        // Wider, they share the room equally up to the widest.
        TabStripLayout.Tabs at348 = pane(360f, 3, 0);
        assertEquals((348f - 8f) / 3f * D, at348.widths[2], EPS);
        assertEquals(TabStripLayout.EXPANDED_MAX_DP * D, TabStripLayout.tabs(900f * D, 3, 0, D, 1f).widths[1], EPS);
        // Four need 364dp.
        assertTrue(TabStripLayout.tabs(364f * D, 4, 0, D, 1f).expanded[3]);
        assertFalse(TabStripLayout.tabs(363f * D, 4, 0, D, 1f).expanded[3]);
    }

    @Test
    public void aFullWidthThreeTabGroupWithoutMaximizeShowsEveryLabel() {
        // A phone-wide window (411dp) that fills its Workspace: Minimize and Close only, and the
        // three tabs take the grip's least room to all show their labels.
        TabStripLayout.Header h = TabStripLayout.header(411f * D, 3, 1, 2, D, 1f);
        assertTrue(h.buttons);
        for (int i = 0; i < 3; i++) assertTrue("tab " + i, h.tabs.expanded[i]);
        assertTrue(h.tabsRight <= h.controlsLeft - TabStripLayout.GAP_DP * D + EPS);
        assertFalse(h.tabs.scrolls);
    }

    @Test
    public void thePaddingIsOneInsetAboveAndBesideTheCapsules() {
        for (float scale : new float[] {1f, 1.3f, 2f}) {
            float h = TabStripLayout.heightPx(D, scale);
            float capsule = TabStripLayout.capsulePx(D, scale);
            assertEquals(TabStripLayout.INSET_DP * D, (h - capsule) / 2f, EPS);
            assertTrue("the 48dp touch row fits", h >= TabStripLayout.TARGET_DP * D);
        }
        TabStripLayout.Header header = TabStripLayout.header(360f * D, 2, 0, D, 1f);
        assertEquals(TabStripLayout.INSET_DP * D, header.tabsLeft, EPS);
        
    }

    @Test
    public void theLeftInsetEqualsTheRightInsetOfTheDrawnCircle() {
        for (float scale : new float[] {1f, 1.3f, 2f}) {
            for (int count = 1; count <= 3; count++) {
                for (float w : new float[] {360f, 270f, 411f}) {
                    TabStripLayout.Header h = TabStripLayout.header(w * D, count, 0, D, scale);
                    float circle = TabStripLayout.buttonCirclePx(D, scale);
                    float right = w * D - (h.controlCenterX(h.controls() - 1) + circle / 2f);
                    assertEquals("count " + count + " w " + w + " scale " + scale,
                        h.tabsLeft, right, EPS);
                    assertEquals(TabStripLayout.INSET_DP * D, right, EPS);
                }
            }
        }
    }

    @Test
    public void theCapsulesCornerIsConcentricWithTheWindows() {
        assertEquals(16f * D, TabStripLayout.capsuleRadiusPx(26f * D, D, 1f), EPS);
        assertEquals(8f * D, TabStripLayout.capsuleRadiusPx(18f * D, D, 1f), EPS);
        // A square window, or a small pane's clamped corner: the least corner.
        assertEquals(TabStripLayout.CAPSULE_RADIUS_MIN_DP * D, TabStripLayout.capsuleRadiusPx(0f, D, 1f), EPS);
        assertEquals(TabStripLayout.CAPSULE_RADIUS_MIN_DP * D, TabStripLayout.capsuleRadiusPx(12f * D, D, 1f), EPS);
        // A very round window: never past a half capsule.
        assertEquals(18f * D, TabStripLayout.capsuleRadiusPx(60f * D, D, 1f), EPS);
        assertEquals(18f * 1.3f * D, TabStripLayout.capsuleRadiusPx(60f * D, D, 1.3f), EPS);
    }

    @Test
    public void inANarrowWindowTheShownCapsuleFitsBeforeTheFold() {
        // About 300px of a 1080px screen at 420dpi: no capsule runs under the ⋯.
        float d = 2.625f;
        float g = TabStripLayout.GAP_DP * d;
        for (int n = 1; n <= 4; n++) {
            for (int shown = 0; shown < n; shown++) {
                TabStripLayout.Header h = TabStripLayout.header(300f, n, shown, d, 1f);
                float room = h.tabsRight - h.tabsLeft;
                assertFalse(h.buttons);
                assertTrue(h.tabsRight <= h.controlsLeft - g + EPS);
                assertTrue("n=" + n + " the shown tab fits its room",
                    h.tabs.widths[shown] <= room + EPS);
                float scroll = TabStripLayout.scrollToShow(h.tabs, shown, room, 0f);
                assertTrue(h.tabs.lefts[shown] - scroll >= -EPS);
                assertTrue(h.tabs.lefts[shown] + h.tabs.widths[shown] - scroll <= room + EPS);
            }
        }
    }

    @Test
    public void everyTouchRegionIsWhatIsDrawnAndTheButtonsNeverTakeTheGrip() {
        // A full-width header on a 1080px screen at 420dpi.
        float d = 2.625f;
        int[] out = new int[2];
        for (int n : new int[] {1, 3}) {
            for (int buttons : new int[] {2, 3}) {
                TabStripLayout.Header h = TabStripLayout.header(1080f, n, 0, buttons, d, 1f);
                // Three tabs beside two buttons all expand and take the grip's room.
                if (n == 3 && buttons == 2) {
                    assertFalse(h.hasGrip());
                    continue;
                }
                assertTrue(h.hasGrip());
                float glyphLeft = h.handleCentre - TabStripLayout.HANDLE_DP * d / 2f;
                float glyphRight = h.handleCentre + TabStripLayout.HANDLE_DP * d / 2f;
                // The grip's region is the handle's 48dp target, clear of the tabs and the buttons.
                assertTrue(h.gripTouchLeft <= glyphLeft && h.gripTouchRight >= glyphRight);
                assertTrue(h.gripTouchLeft >= h.tabsRight);
                assertTrue(h.gripTouchRight < h.controlsLeft);
                assertTrue(h.gripTouchRight - h.gripTouchLeft <= TabStripLayout.TARGET_DP * d + EPS);
                // A single window's handle stands in the header's middle, its full 48dp target round it.
                if (n == 1) {
                    assertEquals(540f, h.handleCentre, EPS);
                    assertEquals(TabStripLayout.TARGET_DP * d, h.gripTouchRight - h.gripTouchLeft, EPS);
                }
                for (float x = 0f; x < 1080f; x += 1f) {
                    TabStripLayout.hit(h, x, 0f, out);
                    boolean onGrip = x >= h.gripTouchLeft && x < h.gripTouchRight;
                    if (onGrip) assertEquals("x=" + x, TabStripLayout.ON_GRIP, out[0]);
                    if (out[0] == TabStripLayout.ON_CONTROL) {
                        assertFalse(onGrip);
                        float left = h.controlsLeft + out[1] * h.target;
                        assertTrue(x >= left && x < left + h.target);
                    }
                    if (out[0] == TabStripLayout.ON_TAB) {
                        assertTrue(x >= h.tabsLeft + h.tabs.lefts[out[1]]
                            && x < h.tabsLeft + h.tabs.lefts[out[1]] + h.tabs.widths[out[1]]);
                    }
                    if (out[0] == TabStripLayout.ON_GRIP) assertTrue(onGrip);
                }
                // The inset and the gaps take nothing.
                TabStripLayout.hit(h, 1f, 0f, out);
                assertEquals(TabStripLayout.ON_NOTHING, out[0]);
            }
        }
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

    @Test
    public void eachButtonCircleFitsTheHeaderPaddingAndCentresOnItsTarget() {
        TabStripLayout.Header fit = TabStripLayout.header(400f * D, 1, 0, D, 1f);
        float circle = TabStripLayout.buttonCirclePx(D, 1f);
        assertEquals(TabStripLayout.heightPx(D, 1f) - 2f * TabStripLayout.INSET_DP * D, circle, EPS);
        assertTrue(circle <= fit.target - TabStripLayout.GAP_DP * D);
        for (int k = 0; k < fit.controls(); k++) {
            assertEquals(fit.controlsLeft + fit.target * k + fit.target / 2f, fit.controlCenterX(k), EPS);
        }
        assertEquals(fit.controlsRight() - fit.target / 2f, fit.controlCenterX(fit.controls() - 1), EPS);
    }
}
