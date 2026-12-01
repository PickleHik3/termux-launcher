package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The window menu card's place across the screen: centred under its pill, kept clear of the sides. */
public class WindowMenuPlaceTest {

    @Test public void theCardIsCentredUnderItsAnchor() {
        assertEquals(100, WindowMenuPlace.left(250, 300, 1000, 8));
    }

    @Test public void theCardIsKeptAGapFromTheStartSide() {
        assertEquals(8, WindowMenuPlace.left(40, 300, 1000, 8));
    }

    @Test public void theCardIsKeptAGapFromTheEndSide() {
        assertEquals(1000 - 300 - 8, WindowMenuPlace.left(990, 300, 1000, 8));
    }

    @Test public void aCardWiderThanTheRoomStartsAtTheGap() {
        assertEquals(8, WindowMenuPlace.left(500, 990, 1000, 8));
    }

    @Test public void aRailOnTheRightHasTheCardOnItsLeft() {
        assertEquals(1000 - 40 - 8 - 300, WindowMenuPlace.railLeft(960, 1000, 300, 1000, 8));
    }

    @Test public void aRailOnTheLeftHasTheCardOnItsRight() {
        assertEquals(40 + 8, WindowMenuPlace.railLeft(0, 40, 300, 1000, 8));
    }

    @Test public void aRailCardTakesItsHeightLevelWithTheHeldCell() {
        // A cell near the top of a 1000-tall host: the card hangs from it, not shortened to it.
        assertEquals(95, WindowMenuPlace.railTop(95, 600, 1000, 8));
    }

    @Test public void aRailCardSlidesUpToStayOnScreen() {
        assertEquals(1000 - 8 - 600, WindowMenuPlace.railTop(700, 600, 1000, 8));
    }

    @Test public void aRailCardTallerThanTheRoomStartsAtTheGap() {
        assertEquals(8, WindowMenuPlace.railTop(300, 2000, 1000, 8));
    }

    @Test public void theNameLineShowsWhereTheCardFits() {
        assertTrue(WindowMenuPlace.showsName(500, 470, 500));
        assertTrue(WindowMenuPlace.showsName(300, 270, 1000));
    }

    @Test public void theNameLineGoesWhereOnlyTheCardWithoutItFits() {
        assertFalse(WindowMenuPlace.showsName(501, 471, 500));
    }

    @Test public void theNameLineGoesWhereTheCardScrollsEitherWay() {
        assertFalse(WindowMenuPlace.showsName(900, 870, 500));
    }
}
