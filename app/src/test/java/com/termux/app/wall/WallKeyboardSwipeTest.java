package com.termux.app.wall;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WallKeyboardSwipeTest {

    @Test
    public void homeArmsTheSwipeForThePaletteGestureOrAKeyboardToPutAway() {
        assertTrue(WallKeyboardSwipe.armedOnHome(true, false, false, false));
        assertTrue(WallKeyboardSwipe.armedOnHome(false, true, false, false));
        assertFalse("palette gesture off and no keyboard up",
            WallKeyboardSwipe.armedOnHome(false, false, false, false));
    }

    /** Sideways the Dock is not over it, and Home's pill stood beside the keyboard's own handle. */
    @Test
    public void aKeyboardWithItsHandleLeavesHomesSwipeUnarmedUntilItIsDown() {
        assertFalse(WallKeyboardSwipe.armedOnHome(false, true, true, false));
        assertFalse("the palette gesture too", WallKeyboardSwipe.armedOnHome(true, true, true, false));
        assertTrue("down again, the swipe is the palette's", WallKeyboardSwipe.armedOnHome(true, false, true, false));
    }

    @Test
    public void anEngagedDrawerDisarmsHomesSwipe() {
        // The drawer covers Home and holds the keyboard band while it is open, dragged or
        // closing: its search keyboard is the drawer's. Armed, Home's pill stood on that
        // keyboard's top and showed as the drawer closed (pong, 12-14).
        assertFalse(WallKeyboardSwipe.armedOnHome(false, true, false, true));
        assertFalse("the palette gesture too", WallKeyboardSwipe.armedOnHome(true, false, false, true));
        assertFalse(WallKeyboardSwipe.armedOnHome(true, true, false, true));
    }
}
