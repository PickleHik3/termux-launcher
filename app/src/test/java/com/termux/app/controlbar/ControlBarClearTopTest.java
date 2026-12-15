package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * Emulator 12-13: with the keyboard up the folded tabs' row stands above the Dock, and Overview's
 * sheet, clear of the Dock's top alone, ended over it with the row's last 10 px peeking out under
 * its rounded corners and its last row cut short. What stands clear of the bar clears what the bar
 * carries above itself.
 */
public class ControlBarClearTopTest {

    private static final float DENSITY = 2.625f;

    @Test public void aRowCarriesItsFoldedTabsAndPillsAboveItsTop() {
        assertEquals("the Dock alone", 1506, ControlBarLayout.clearTopPx(1506, false, 0, false, DENSITY));
        assertEquals("the folded tabs' row", 1506 - 85, ControlBarLayout.clearTopPx(1506, false, 85, false, DENSITY));
        int band = Math.round((MinimisedPills.BAND_DP + MinimisedPills.LIFT_DP) * DENSITY);
        assertEquals("the pills' band and its lift", 1506 - band,
            ControlBarLayout.clearTopPx(1506, false, 0, true, DENSITY));
        assertEquals("both", 1506 - 85 - band, ControlBarLayout.clearTopPx(1506, false, 85, true, DENSITY));
    }

    @Test public void aRailsRowsStandBesideItSoItsTopIsTheAnswer() {
        assertEquals(400, ControlBarLayout.clearTopPx(400, true, 85, true, DENSITY));
    }

    @Test public void theAnswerAgreesWithWhereThePillsStand() {
        // The band's bottom stands above the Dock's top by the folded row and the lift; its top a band higher.
        float dockTopAbove = 200f;
        float bandBottomAbove = MinimisedPills.bottomAbovePx(dockTopAbove, 85, DENSITY);
        float bandTopAbove = bandBottomAbove + MinimisedPills.BAND_DP * DENSITY;
        int host = 2400;
        int restTop = host - Math.round(dockTopAbove);
        assertEquals(host - Math.round(bandTopAbove), ControlBarLayout.clearTopPx(restTop, false, 85, true, DENSITY), 1);
    }
}
