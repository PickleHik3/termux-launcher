package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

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
}
