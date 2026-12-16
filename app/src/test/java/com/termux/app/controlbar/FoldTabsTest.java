package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The folded windows' tabs in the bar's row (#487, spec terl-tiling-rework, decision 7). */
public class FoldTabsTest {

    private static final float EPS = 1e-3f;
    /** Every character 10 px. */
    private static final FoldTabs.Measure TEN = text -> text.length() * 10f;

    @Test
    public void theTabsShareTheRowEquallyWithTheGapBetween() {
        float[] out = new float[2];
        FoldTabs.cell(0, 2, 6f, 406f, 6f, out);
        assertEquals(6f, out[0], EPS);
        assertEquals(203f, out[1], EPS);
        FoldTabs.cell(1, 2, 6f, 406f, 6f, out);
        assertEquals(209f, out[0], EPS);
        assertEquals(406f, out[1], EPS);
    }

    @Test
    public void aTabReadsNumberThenName() {
        assertEquals("2 · ~", FoldTabs.label(2, "~", 1000f, TEN));
    }

    @Test
    public void aLongNameIsCutWithAnEllipsis() {
        // "2 · " is 40 px; 80 px leaves four characters, the ellipsis one of them.
        assertEquals("2 · pro…", FoldTabs.label(2, "projects", 80f, TEN));
    }

    @Test
    public void noRoomForTheNameLeavesTheNumberAndNoRoomForThatLeavesTheGlyph() {
        assertEquals("2", FoldTabs.label(2, "projects", 30f, TEN));
        assertEquals("2", FoldTabs.label(2, "", 1000f, TEN));
        assertNull(FoldTabs.label(2, "projects", 5f, TEN));
    }

    // ---- a minimum length, then a window and "+n"

    @Test
    public void tabsThatFitAllShow() {
        // 4 tabs of 48 with gaps of 6 need 210.
        FoldTabs.Window window = FoldTabs.window(4, 1, 210f, 6f, 48f);
        assertEquals(0, window.first);
        assertEquals(4, window.shown);
        assertEquals(0, window.hidden);
        assertEquals(4, window.slots());
    }

    @Test
    public void tabsThatDoNotFitShowAWindowAroundTheFocusedAndAPlusCell() {
        // 203 px holds 3 slots: two tabs and "+n".
        FoldTabs.Window window = FoldTabs.window(6, 3, 203f, 6f, 48f);
        assertEquals(2, window.shown);
        assertEquals(4, window.hidden);
        assertEquals(3, window.slots());
        assertEquals("around the focused one", 2, window.first);
        assertEquals(0, FoldTabs.window(6, 0, 203f, 6f, 48f).first);
        assertEquals("the window stays inside the tabs", 4, FoldTabs.window(6, 6, 203f, 6f, 48f).first);
    }

    @Test
    public void everySlotIsAtLeastTheMinimum() {
        float[] out = new float[2];
        FoldTabs.Window window = FoldTabs.window(9, 4, 300f, 6f, 48f);
        for (int i = 0; i < window.slots(); i++) {
            FoldTabs.cell(i, window.slots(), 0f, 300f, 6f, out);
            assertTrue(out[1] - out[0] >= 48f - EPS);
        }
    }

    @Test
    public void aRailTooShortForOneTabStillShowsOne() {
        FoldTabs.Window window = FoldTabs.window(5, 2, 40f, 6f, 48f);
        assertEquals(1, window.shown);
        assertEquals(4, window.hidden);
    }

    @Test
    public void theFocusedPanesPlaceIsTheNumberMissingFromTheTabs() {
        assertEquals(2, FoldTabs.anchor(new int[] {1, 2, 4, 5}, 4));
        assertEquals(0, FoldTabs.anchor(new int[] {2, 3}, 2));
        assertEquals(3, FoldTabs.anchor(new int[] {1, 2, 3}, 3));
    }

    @Test
    public void aLoneTabTakesTheWholeRow() {
        float[] out = new float[2];
        FoldTabs.cell(0, 1, 6f, 406f, 6f, out);
        assertEquals(6f, out[0], EPS);
        assertEquals(406f, out[1], EPS);
    }

    @Test
    public void theFocusedPanesOwnTabIsTheAnchorWhenItHasOne() {
        assertEquals(1, FoldTabs.anchor(new int[] {1, 2, 3}, 3, 1));
        assertEquals(2, FoldTabs.anchor(new int[] {1, 2, 4, 5}, 4, -1));
    }
}
