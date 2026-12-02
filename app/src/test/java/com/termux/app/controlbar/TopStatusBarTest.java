package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The top status bar (#492): where it stands and when, the pure answers its view applies. */
public class TopStatusBarTest {

    private static final float DENSITY = 2.625f;
    private static final float BAR_H = StatusPlacement.TOP_BAR_DP * DENSITY;

    @Test
    public void itStandsOnlyOnTopOnHomeWithTheDockShown() {
        assertTrue(TopStatusBar.shown(StatusPlacement.TOP, true, true));
        assertFalse(TopStatusBar.shown(StatusPlacement.DOCK, true, true));
        assertFalse(TopStatusBar.shown(StatusPlacement.HIDDEN, true, true));
        assertFalse(TopStatusBar.shown(null, true, true));
        // A Workspace in front, or the dock gone (full screen, under a sheet), takes it away too.
        assertFalse(TopStatusBar.shown(StatusPlacement.TOP, false, true));
        assertFalse(TopStatusBar.shown(StatusPlacement.TOP, true, false));
    }

    /** 44 dp, 8 dp under Android's bar or the cutout, whichever reaches lower, in the layer's own frame. */
    @Test
    public void itStandsEightDpBelowTheStatusBarOrTheCutout() {
        int gap = Math.round(StatusPlacement.TOP_GAP_DP * DENSITY);
        assertEquals(63 + gap, TopStatusBar.topInLayerPx(63, 0, 0, DENSITY));
        assertEquals(90 + gap, TopStatusBar.topInLayerPx(63, 90, 0, DENSITY));
        // A layer that starts lower in the window takes its own top off, never past its edge.
        assertEquals(63 + gap - 40, TopStatusBar.topInLayerPx(63, 0, 40, DENSITY));
        assertEquals(0, TopStatusBar.topInLayerPx(10, 0, 500, DENSITY));
        assertEquals(Math.round(44f * DENSITY), StatusPlacement.topBarHeightPx(DENSITY));
    }

    /**
     * The values pill along the bar's end, from the widest value's and the temperature's width at
     * the reading's size (dp): the same ReadingDetail fit as the dock's, with the bar's own room.
     */
    private static float valuesPillPx(float widestDp, float weatherDp) {
        float weather = ReadingGlyphLayout.weatherWidthPx(DENSITY, weatherDp * DENSITY);
        return ReadingSpread.pillWidthPx(ControlBarView.READING_COMPACT_DP * DENSITY, DENSITY, weather, 1f,
            ReadingPill.END_PAD_DP * DENSITY, ReadingDetail.valuePx(true, DENSITY, widestDp * DENSITY));
    }

    /** The pages pill of {@code pips} pips, each as wide as a number at the segments' size allows. */
    private static float pagesPx(int pips) {
        float cell = PageSegments.cellPx(8f * DENSITY, DENSITY);
        return WindowPips.packedPx(pips, cell, ControlBarView.MARK_GAP_DP * DENSITY);
    }

    /**
     * #493: in the top status bar values fit at 412 dp, beside the AI page and two Home pages.
     * "100%" at 14.5 sp in tabular figures is about 36 dp; "-12°" about 30 dp (generous).
     */
    @Test
    public void valuesFitInTheTopBarAt412Dp() {
        float bar = TopStatusBar.widthPx(412f * DENSITY, DENSITY);
        assertTrue(TopStatusBar.showValues(true, valuesPillPx(36f, 30f), bar, BAR_H, pagesPx(3), DENSITY));
        // Glyphs were asked for: none.
        assertFalse(TopStatusBar.showValues(false, valuesPillPx(36f, 30f), bar, BAR_H, pagesPx(3), DENSITY));
    }

    /** Values are a wish: with many Home pages the pill falls back to its glyphs, the bar never grows. */
    @Test
    public void manyPagesLeaveTheTopBarItsGlyphs() {
        float bar = TopStatusBar.widthPx(412f * DENSITY, DENSITY);
        assertFalse(TopStatusBar.showValues(true, valuesPillPx(36f, 30f), bar, BAR_H, pagesPx(8), DENSITY));
    }

    @Test
    public void itsLengthIsTheWindowLessASideMarginEachSideAt412Dp() {
        assertEquals((412f - 2f * TopStatusBar.SIDE_MARGIN_DP) * DENSITY, TopStatusBar.widthPx(412f * DENSITY, DENSITY), 1e-3f);
        assertEquals(0f, TopStatusBar.widthPx(10f, DENSITY), 0f);
    }

    /** Parity: Home's band ends where the bar stands, its height, and the same gap again below it. */
    @Test
    public void homesTopBandEndsTheGapBelowTheBar() {
        int gap = Math.round(StatusPlacement.TOP_GAP_DP * DENSITY);
        for (int[] at : new int[][] {{63, 0}, {63, 90}, {0, 0}}) {
            int barTop = TopStatusBar.topInLayerPx(at[0], at[1], 0, DENSITY);
            assertEquals(barTop + StatusPlacement.topBarHeightPx(DENSITY) + gap,
                ControlBarPlacement.statusTopBandPx(true, at[0], at[1], DENSITY));
        }
        assertEquals(0, ControlBarPlacement.statusTopBandPx(false, 63, 90, DENSITY));
    }

    /** In Top Home's page starts below the band, measured from where the page starts in the window. */
    @Test
    public void inTopHomeStartsBelowTheBarsBand() {
        int band = ControlBarPlacement.statusTopBandPx(true, 63, 0, DENSITY);
        assertEquals(band, ControlBarPlacement.homeTopInsetPx(0, band, 0));
        assertEquals(band - 63, ControlBarPlacement.homeTopInsetPx(0, band, 63));
        // An own inset that already reaches further stands.
        assertEquals(band + 10, ControlBarPlacement.homeTopInsetPx(band + 10, band, 0));
    }

    /** In the dock or hidden there is no band: Home's inset is exactly its own, as before. */
    @Test
    public void inTheDockOrHiddenHomesInsetIsItsOwn() {
        assertEquals(0, ControlBarPlacement.homeTopInsetPx(0, 0, 63));
        assertEquals(42, ControlBarPlacement.homeTopInsetPx(42, 0, 0));
        assertEquals(42, ControlBarPlacement.homeTopInsetPx(42,
            ControlBarPlacement.statusTopBandPx(false, 63, 0, DENSITY), 0));
    }

    @Test
    public void theIndicatorsRoomIsTheBarLessItsPaddingThePagesAndTheGap() {
        float bar = 388f * DENSITY;
        float pages = 82f * DENSITY;
        float pad = 8f * DENSITY;
        float expected = bar - 2f * pad - pages - TopStatusBar.GAP_DP * DENSITY;
        assertEquals(expected, TopStatusBar.readingRoomPx(bar, BAR_H, pages, DENSITY), 1e-3f);
        // With a single Home page there is no pages pill and no gap.
        assertEquals(bar - 2f * pad, TopStatusBar.readingRoomPx(bar, BAR_H, 0f, DENSITY), 1e-3f);
    }

    /** The pills stand as far from the bar's ends as from its top, so their corner is concentric. */
    @Test
    public void thePillsAreAsFarFromTheEndsAsFromTheTop() {
        float bar = StatusPlacement.TOP_BAR_DP * DENSITY;
        float pill = PageSegments.heightPx(bar, DENSITY);
        assertEquals(8f * DENSITY, TopStatusBar.endPadPx(bar, DENSITY), 1e-3f);
        assertEquals((bar - pill) / 2f, TopStatusBar.endPadPx(bar, DENSITY), 1e-3f);
        // The bar is a capsule (corner bar/2), the pill's corner pill/2: concentric at that gap.
        assertEquals(bar / 2f - TopStatusBar.endPadPx(bar, DENSITY), pill / 2f, 1e-3f);
    }

    @Test
    public void theIndicatorsRoomReadsTheRealBarHeight() {
        float bar = 388f * DENSITY;
        float tall = 52f * DENSITY;
        // 52 dp bar, 28 dp pills: 12 dp at each end.
        assertEquals(bar - 2f * 12f * DENSITY, TopStatusBar.readingRoomPx(bar, tall, 0f, DENSITY), 1e-3f);
    }
}
