package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The top status bar (#492): where it stands and when, the pure answers its view applies. */
public class TopStatusBarTest {

    private static final float DENSITY = 2.625f;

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

    @Test
    public void itsLengthIsTheWindowLessASideMarginEachSide() {
        assertEquals((412f - 2f * TopStatusBar.SIDE_MARGIN_DP) * DENSITY, TopStatusBar.widthPx(412f * DENSITY, DENSITY), 1e-3f);
        assertEquals(0f, TopStatusBar.widthPx(10f, DENSITY), 0f);
    }

    @Test
    public void theIndicatorsRoomIsTheBarLessItsPaddingThePagesAndTheGap() {
        float bar = 388f * DENSITY;
        float pages = 82f * DENSITY;
        float expected = bar - 2f * TopStatusBar.PAD_DP * DENSITY - pages - TopStatusBar.GAP_DP * DENSITY;
        assertEquals(expected, TopStatusBar.readingRoomPx(bar, pages, DENSITY), 1e-3f);
        // With a single Home page there is no pages pill and no gap.
        assertEquals(bar - 2f * TopStatusBar.PAD_DP * DENSITY, TopStatusBar.readingRoomPx(bar, 0f, DENSITY), 1e-3f);
    }
}
