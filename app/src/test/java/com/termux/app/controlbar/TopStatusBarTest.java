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
        // Its row: 32 dp less the Dock card's inside air above and below, 24 dp.
        assertEquals(Math.round(24f * DENSITY), StatusPlacement.topBarHeightPx(StatusPlacement.MIN_TOP_BAR_DP, DENSITY));
    }

    @Test
    public void dockedReachesUpBehindTheStatusBarAndTheCutout() {
        assertEquals(63, TopStatusBar.dockedInsetPx(63, 40));
        assertEquals(80, TopStatusBar.dockedInsetPx(63, 80));
        assertEquals(0, TopStatusBar.dockedInsetPx(-1, 0));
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
        assertEquals(band, ControlBarPlacement.homeTopInsetPx(band, 0));
        assertEquals(band - 63, ControlBarPlacement.homeTopInsetPx(band, 63));
    }

    /** In the dock or hidden there is no band, so no inset. */
    @Test
    public void inTheDockOrHiddenHomeHasNoInset() {
        assertEquals(0, ControlBarPlacement.homeTopInsetPx(0, 63));
        assertEquals(0, ControlBarPlacement.homeTopInsetPx(
            ControlBarPlacement.statusTopBandPx(false, 63, 0, StatusPlacement.MIN_TOP_BAR_DP, DENSITY), 0));
    }

    /**
     * The bar is its row, its items keeping only their own air from its edges: at its ends too, and
     * a taller row (media, 56 dp) loses the same air as a status row.
     */
    @Test
    public void theBarIsItsRowItsItemsKeepingTheirOwnAir() {
        assertEquals(DockButtonRows.ITEM_AIR_DP * DENSITY, TopStatusBar.endPadPx(DENSITY), 1e-3f);
        float air = 2f * ControlBarPlacement.INSIDE_AIR_DP;
        assertEquals(Math.round((56f - air) * DENSITY), StatusPlacement.topBarHeightPx(56f, DENSITY));
        // pong, Docked: under its 126 px status bar, the band Home's and a Workspace's top read.
        int gap = Math.round(StatusPlacement.TOP_GAP_DP * DENSITY);
        assertEquals(126 + Math.round(24f * DENSITY) + gap,
            ControlBarPlacement.statusTopBandPx(true, true, false, 126, 126, StatusPlacement.MIN_TOP_BAR_DP, DENSITY));
    }

    /** In Full screen a Docked bar's items rise beside the camera, on the line a Floating bar's stand on. */
    @Test
    public void risenPastTheCameraBothFormsKeepNoStripUnderIt() {
        assertEquals("the pages start under the same line",
            ControlBarPlacement.statusTopBandPx(true, false, true, 0, 126, StatusPlacement.MIN_TOP_BAR_DP, DENSITY),
            ControlBarPlacement.statusTopBandPx(true, true, true, 0, 126, StatusPlacement.MIN_TOP_BAR_DP, DENSITY));
    }

    /** A Docked bar's ends are the screen's: its first piece stands clear of the screen's round corner, as pong's 115 px. */
    @Test
    public void aDockedBarsEndsClearTheScreensRoundCorners() {
        float corner = 115f, piece = 28f;
        int inset = TopStatusBar.dockedInsetPx(0, 126, true, DENSITY);
        float pad = TopStatusBar.dockedEndPadPx(inset, piece, corner, DENSITY);
        // Along the piece's own corner, which stands its air under the items' line.
        float top = inset + TopStatusBar.endPadPx(DENSITY);
        for (int deg = 0; deg <= 90; deg += 5) {
            double x = pad + piece * (1 - Math.cos(Math.toRadians(deg)));
            float y = top + piece * (float) (1 - Math.sin(Math.toRadians(deg)));
            assertTrue(deg + " degrees: " + x, x + 1 >= com.termux.app.chrome.FullScreenCornerPolicy.cornerInsetPx(corner, y));
        }
        assertEquals("below the curve, the items' own air", TopStatusBar.endPadPx(DENSITY),
            TopStatusBar.dockedEndPadPx(126, piece, corner, DENSITY), 0f);
        assertEquals("a square screen", TopStatusBar.endPadPx(DENSITY),
            TopStatusBar.dockedEndPadPx(inset, piece, 0f, DENSITY), 0f);
    }
}
