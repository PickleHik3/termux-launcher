package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The top status bar (#492): where it stands and when, the pure answers its view applies. */
public class TopStatusBarTest {

    private static final float DENSITY = 2.625f;

    @Test
    public void itStandsWhileTheFrontTopRowHoldsSomethingAndTheDockShown() {
        assertTrue(TopStatusBar.shown(true, true));
        // An empty top row shows nowhere outside the editor.
        assertFalse(TopStatusBar.shown(false, true));
        // The dock gone (full screen, under a sheet) takes it away too.
        assertFalse(TopStatusBar.shown(true, false));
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
        assertEquals(Math.round(32f * DENSITY), StatusPlacement.topBarHeightPx(StatusPlacement.MIN_TOP_BAR_DP, DENSITY));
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
            assertEquals(barTop + StatusPlacement.topBarHeightPx(StatusPlacement.MIN_TOP_BAR_DP, DENSITY) + gap,
                ControlBarPlacement.statusTopBandPx(true, at[0], at[1], StatusPlacement.MIN_TOP_BAR_DP, DENSITY));
        }
        assertEquals(0, ControlBarPlacement.statusTopBandPx(false, 63, 90, StatusPlacement.MIN_TOP_BAR_DP, DENSITY));
    }

    /** In Top Home's page starts below the band, measured from where the page starts in the window. */
    @Test
    public void inTopHomeStartsBelowTheBarsBand() {
        int band = ControlBarPlacement.statusTopBandPx(true, 63, 0, StatusPlacement.MIN_TOP_BAR_DP, DENSITY);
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
            ControlBarPlacement.statusTopBandPx(false, 63, 0, StatusPlacement.MIN_TOP_BAR_DP, DENSITY), 0));
    }

    /** The pills stand as far from the bar's ends as from its top, so their corner is concentric. */
    @Test
    public void thePillsAreAsFarFromTheEndsAsFromTheTop() {
        float bar = StatusPlacement.MIN_TOP_BAR_DP * DENSITY;
        float pill = PageSegments.heightPx(bar, DENSITY);
        // The least bar (32 dp) holds a 28 dp pill: 2 dp to the ends and to the top.
        assertEquals(2f * DENSITY, TopStatusBar.endPadPx(bar, DENSITY), 1e-3f);
        assertEquals((bar - pill) / 2f, TopStatusBar.endPadPx(bar, DENSITY), 1e-3f);
        // The bar is a capsule (corner bar/2), the pill's corner pill/2: concentric at that gap.
        assertEquals(bar / 2f - TopStatusBar.endPadPx(bar, DENSITY), pill / 2f, 1e-3f);
    }
}
