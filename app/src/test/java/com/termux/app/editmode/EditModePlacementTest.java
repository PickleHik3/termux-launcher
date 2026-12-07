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
    /**
     * Parity: the lift and the ride answer one drawn place. The emulator log of the keyboard
     * coming up (2026-12-05): the bar's box landed 63 px lower on each of three passes while its
     * ride took the 63 back (box bottom 2075, 2138, 2201; ride 63, 63, 0 at the pass's end). The
     * strip's top less the gap is 2020. Read from the box alone, the lift went 55, 118, 181 and
     * the bar was drawn at 2083, 2083, 2020: a jump the overlay read on one side of. Read from
     * where the ride carries it (118, 181, 181), the bar is drawn at 2020 throughout.
     */
    @Test
    public void theLiftReadsWhereTheRideCarriesTheBarSoALayoutLandingMovesNothing() {
        int[] boxBottoms = {2075, 2138, 2201};
        float[] rides = {63f, 63f, 0f};
        int stripTop = 2028;
        int gap = 8;
        for (int pass = 0; pass < boxBottoms.length; pass++) {
            int lift = EditModePlacement.barLiftPx(
                EditModePlacement.riddenBottomPx(boxBottoms[pass], rides[pass]), stripTop, gap);
            float ty = com.termux.app.controlbar.ControlBarPlacement.drawnTyPx(rides[pass], 0f, lift);
            // What the bar draws (box + translation) is what the overlay reads: one place.
            assertEquals(stripTop - gap, boxBottoms[pass] + Math.round(ty));
        }
    }

    @Test
    public void withNoRideTheLiftIsReadFromTheLayoutAsBefore() {
        assertEquals(EditModePlacement.barLiftPx(2100, 2028, 8),
            EditModePlacement.barLiftPx(EditModePlacement.riddenBottomPx(2100, 0f), 2028, 8));
        // A bar the keyboard carries above the strip needs no lift.
        assertEquals(0, EditModePlacement.barLiftPx(EditModePlacement.riddenBottomPx(2100, -400f), 2028, 8));
    }

    @Test
    public void aFreshConfigurationGetsTheSettledCardMarginAtOnce() {
        // After a turn the bar's translation is reset (0) while the old lift (90) is remembered:
        // the bar is laid out with its top at 1900, lifted by 90 it stands at 1810.
        int settledTop = EditModePlacement.settledBarTopPx(1900, 0f, 90);
        assertEquals(1810, settledTop);
        int fresh = EditModePlacement.cardBottomMarginPx(2000, settledTop, 120, 16);
        assertEquals(2000 - 1810 + 16, fresh);
    }

    @Test
    public void theSettledBarTopCountsTheRideAndNotTheDrawnTranslation() {
        assertEquals(1900 - 400 - 90, EditModePlacement.settledBarTopPx(1900, -400f, 90));
    }

    @Test
    public void theWallpaperCardReachesUpToTheStatusBarOnTop() {
        // Pong: the status bar 150..260 under a 139 px system bar, a 16 px gap.
        assertEquals(276, EditModePlacement.tallCardTopPx(260, 139, 16));
    }

    @Test
    public void withNoStatusBarOnTopItReachesUpToTheSystemBar() {
        assertEquals(155, EditModePlacement.tallCardTopPx(EditModePlacement.OFF_SCREEN, 139, 16));
        // A status bar under the system bar's line never lets the card above that line.
        assertEquals(155, EditModePlacement.tallCardTopPx(100, 139, 16));
    }

    @Test
    public void theWallpaperCardsHeightIsTheRoomUpToItsTop() {
        // Its bottom 1700 px from the overlay's top: tall up to 276.
        assertEquals(1700 - 276, EditModePlacement.tallCardMaxHeightPx(1700, 276, 16));
        // The keyboard up leaves 200 px: the room wins, the gap kept.
        assertEquals(0, EditModePlacement.tallCardMaxHeightPx(200, 276, 16));
        assertEquals(284, EditModePlacement.tallCardMaxHeightPx(300, 0, 16));
    }
}
