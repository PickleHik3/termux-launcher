package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class EditModePlacementTest {

    @Test
    public void theCardStandsAboveTheKeyboard() {
        // A 2000px overlay, the keyboard's top at 1400: the card clears 600px plus the gap.
        assertEquals(616, EditModePlacement.cardBottomMarginPx(2000, 1400, 120, 16));
    }

    @Test
    public void withTheSurfaceOffScreenTheCardStandsAboveTheStrip() {
        assertEquals(136, EditModePlacement.cardBottomMarginPx(2000,
            EditModePlacement.OFF_SCREEN, 120, 16));
    }

    @Test
    public void aSurfaceLowerThanTheStripTopStillLeavesTheStripClear() {
        assertEquals(136, EditModePlacement.cardBottomMarginPx(2000, 1950, 120, 16));
    }

    @Test
    public void aSurfaceBelowTheOverlayCountsAsOffScreen() {
        assertEquals(136, EditModePlacement.cardBottomMarginPx(2000, 2100, 120, 16));
    }

    @Test
    public void aKeyboardOverTheFootRaisesTheCardAboveIt() {
        // Window 2400 tall, overlay bottom at 2400 (not resized), keyboard reach 880, padding 60.
        int overlap = EditModePlacement.imeOverlapPx(true, 880, 2400, 2400);
        assertEquals(880, overlap);
        assertEquals(880 - 60 + 16, EditModePlacement.cardMarginAboveImePx(300, overlap, 60, 16));
    }

    @Test
    public void aWindowAlreadyResizedForTheKeyboardOrNoKeyboardLeavesTheCardAlone() {
        assertEquals(0, EditModePlacement.imeOverlapPx(true, 880, 2400, 1520));
        assertEquals(0, EditModePlacement.imeOverlapPx(false, 880, 2400, 2400));
        assertEquals(300, EditModePlacement.cardMarginAboveImePx(300, 0, 60, 16));
        // A card already higher than the keyboard stays where it is.
        assertEquals(1200, EditModePlacement.cardMarginAboveImePx(1200, 880, 60, 16));
    }
}
