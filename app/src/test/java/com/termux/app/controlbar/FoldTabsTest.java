package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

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
    public void aLoneTabTakesTheWholeRow() {
        float[] out = new float[2];
        FoldTabs.cell(0, 1, 6f, 406f, 6f, out);
        assertEquals(6f, out[0], EPS);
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
}
