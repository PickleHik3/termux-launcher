package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The numbered Home-page segments' widths at 1 to 5 pages and at font scales 1 and 1.3. */
public class PageSegmentsTest {

    private static final float DELTA = 0.001f;
    /** A digit's advance, in em, a little wide for a UI sans. */
    private static final float DIGIT_EM = 0.58f;
    private static final float DENSITY = 2.625f;

    private static float widestPx(int pages, float fontScale) {
        int digits = String.valueOf(pages).length();
        return digits * DIGIT_EM * BarType.px(BarType.SEGMENT_SP, fontScale, DENSITY);
    }

    @Test public void theyAreHiddenWithOneHomePage() {
        assertFalse(PageSegments.shown(1));
        assertFalse(PageSegments.shown(0));
        assertTrue(PageSegments.shown(2));
    }

    @Test public void aSingleDigitSegmentIsTheLeastWideAtBothFontScales() {
        for (float scale : new float[] {1f, 1.3f}) {
            for (int pages = 2; pages <= 9; pages++) {
                assertEquals(26f * DENSITY, PageSegments.cellPx(widestPx(pages, scale), DENSITY), DELTA);
            }
        }
    }

    @Test public void aTwoDigitSegmentWidensWithTheFontScale() {
        float plain = PageSegments.cellPx(widestPx(10, 1f), DENSITY);
        float large = PageSegments.cellPx(widestPx(10, 1.3f), DENSITY);
        assertTrue(large > plain);
        assertTrue(large >= widestPx(10, 1.3f) + 2f * 7f * DENSITY - DELTA);
    }

    @Test public void theStripOfOneToFiveGrowsByACellAndAGap() {
        float cell = PageSegments.cellPx(widestPx(5, 1.3f), DENSITY);
        for (int pages = 2; pages <= 5; pages++) {
            MarkStrip strip = new MarkStrip(pages, cell, 2f * DENSITY, 1000f);
            assertEquals(pages * cell + (pages - 1) * 2f * DENSITY, strip.packedLength(), DELTA);
        }
    }

    @Test public void aNarrowedCellKeepsItsNumberInsideOrShrinksIt() {
        float label = widestPx(5, 1.3f);
        assertEquals(1f, PageSegments.labelScale(label, 26f * DENSITY, DENSITY), DELTA);
        float scale = PageSegments.labelScale(label, label, DENSITY);
        assertTrue(scale < 1f && scale >= PageSegments.MIN_SCALE);
        assertEquals(PageSegments.MIN_SCALE, PageSegments.labelScale(label, 1f, DENSITY), DELTA);
        assertEquals(1f, PageSegments.labelScale(0f, 10f, DENSITY), DELTA);
    }

    @Test public void aTapAnywhereInACellOrItsGapGoesToThatPage() {
        float cell = PageSegments.cellPx(widestPx(3, 1f), DENSITY);
        float gap = 2f * DENSITY;
        MarkStrip strip = new MarkStrip(3, cell, gap, 1000f);
        assertEquals(0, strip.indexAt(cell / 2f));
        assertEquals(1, strip.indexAt(strip.cellCentre(1)));
        assertEquals(2, strip.indexAt(strip.cellEnd(2) - 1f));
        assertEquals(1, strip.indexAt(strip.cellEnd(0) + gap - 0.1f));
    }

    @Test public void theSegmentStandsOnTheRowsCentre() {
        float height = PageSegments.heightPx(44f * DENSITY, DENSITY);
        assertEquals(28f * DENSITY, height, DELTA);
        assertEquals(22f * DENSITY - height / 2f, PageSegments.top(22f * DENSITY, height), DELTA);
        assertEquals(10f, PageSegments.heightPx(10f, DENSITY), DELTA);
    }

    @Test public void twoDigitPageCountsFitTheirMeasuredNumbersWithoutClipping() {
        // Measured widths, as the segment paint reports them: 2 digits at 1 and at 1.3.
        for (float widest : new float[] {17f, 22f, 30f, 45f}) {
            float cell = PageSegments.cellPx(widest, DENSITY);
            assertTrue(cell >= 26f * DENSITY);
            assertTrue(cell >= widest + 2f * PageSegments.PAD_DP * DENSITY - DELTA);
            assertEquals(1f, PageSegments.labelScale(widest, cell, DENSITY), DELTA);
        }
    }
}
