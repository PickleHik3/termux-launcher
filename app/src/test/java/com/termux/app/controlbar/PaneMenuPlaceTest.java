package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The window menu card's place across the screen: centred under its pill, kept clear of the sides. */
public class PaneMenuPlaceTest {

    @Test public void theCardIsCentredUnderItsAnchor() {
        assertEquals(100, PaneMenuPlace.left(250, 300, 1000, 8));
    }

    @Test public void theCardIsKeptAGapFromTheStartSide() {
        assertEquals(8, PaneMenuPlace.left(40, 300, 1000, 8));
    }

    @Test public void theCardIsKeptAGapFromTheEndSide() {
        assertEquals(1000 - 300 - 8, PaneMenuPlace.left(990, 300, 1000, 8));
    }

    @Test public void aCardWiderThanTheRoomStartsAtTheGap() {
        assertEquals(8, PaneMenuPlace.left(500, 990, 1000, 8));
    }

    @Test public void aRailOnTheRightHasTheCardOnItsLeft() {
        assertEquals(1000 - 40 - 8 - 300, PaneMenuPlace.railLeft(960, 1000, 300, 1000, 8));
    }

    @Test public void aRailOnTheLeftHasTheCardOnItsRight() {
        assertEquals(40 + 8, PaneMenuPlace.railLeft(0, 40, 300, 1000, 8));
    }

    @Test public void aRailCardTakesItsHeightLevelWithTheHeldCell() {
        // A cell near the top of a 1000-tall host: the card hangs from it, not shortened to it.
        assertEquals(95, PaneMenuPlace.railTop(95, 600, 1000, 8));
    }

    @Test public void aRailCardSlidesUpToStayOnScreen() {
        assertEquals(1000 - 8 - 600, PaneMenuPlace.railTop(700, 600, 1000, 8));
    }

    @Test public void aRailCardTallerThanTheRoomStartsAtTheGap() {
        assertEquals(8, PaneMenuPlace.railTop(300, 2000, 1000, 8));
    }
}
