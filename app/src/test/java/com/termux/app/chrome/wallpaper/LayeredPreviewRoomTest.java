package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** How the making screen shares its room between the preview and the controls. */
public class LayeredPreviewRoomTest {
    @Test
    public void widerThanTallPutsTheControlsBeside() {
        assertTrue(LayeredPreviewRoom.beside(2560, 1500));
        assertFalse(LayeredPreviewRoom.beside(1080, 2100));
        assertFalse(LayeredPreviewRoom.beside(1000, 1000));
    }

    @Test
    public void underThePreviewTheControlsTakeAtMostTheirShare() {
        // A Nothing Phone 2's room under its bars, at 2.625 dp: the share wins over the few rows.
        assertEquals(Math.round(2100 * LayeredPreviewRoom.SHARE), LayeredPreviewRoom.controlsCap(2100, 2.625f));
        // A short room still offers a few rows, never more than half.
        assertEquals(Math.round(LayeredPreviewRoom.MIN_CONTROLS_DP * 2f), LayeredPreviewRoom.controlsCap(1000, 2f));
        assertEquals(200, LayeredPreviewRoom.controlsCap(400, 3f));
    }

    @Test
    public void besideThePreviewTheColumnIsHeldBetweenItsWidthsAndNeverHalf() {
        assertEquals(Math.round(LayeredPreviewRoom.SIDE_MAX_DP * 2f), LayeredPreviewRoom.sideWidth(2560, 2f));
        assertEquals(Math.round(1000 * LayeredPreviewRoom.SIDE_SHARE), LayeredPreviewRoom.sideWidth(1000, 1f));
        assertEquals(400, LayeredPreviewRoom.sideWidth(800, 2f));
    }
}
