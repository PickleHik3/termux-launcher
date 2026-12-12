package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * A wall page under the bar riding the keyboard (the Assistant's composer): laid out once per
 * ride, cut to the bar's drawn top on every frame, and the rest is the ride's last frame.
 */
public class PageKeyboardRideTest {

    // Emulator, 12-03 (420 dpi, Trmx, Home's bar): the bar's top at the keyboard-down rest, at the
    // keyboard-up rest, and the lowest it goes while riding (its one row on the navigation band).
    private static final int DOWN_TOP = 63 + 21 + 315;
    private static final int UP_TOP = 652 + 21 + 200;
    private static final int FLOOR = 63 + 21 + 200;

    @Test
    public void atRestThePageIsLaidOutAtItsRestAndUncut() {
        for (int rest : new int[] {DOWN_TOP, UP_TOP}) {
            int laidOut = PageKeyboardRide.laidOutInsetPx(rest, false, FLOOR);
            assertEquals(rest, laidOut);
            assertEquals(0, PageKeyboardRide.cutPx(laidOut, rest));
        }
    }

    @Test
    public void whileRidingThePageIsLaidOutNoHigherThanTheFloor() {
        assertEquals(FLOOR, PageKeyboardRide.laidOutInsetPx(UP_TOP, true, FLOOR));
        assertEquals(FLOOR, PageKeyboardRide.laidOutInsetPx(DOWN_TOP, true, FLOOR));
        // A rest already below the floor (a page whose room is the bar's alone) keeps it.
        assertEquals(50, PageKeyboardRide.laidOutInsetPx(50, true, FLOOR));
    }

    @Test
    public void everyFrameOfTheRideDrawsThePagesBottomOnTheBarsTop() {
        int laidOut = PageKeyboardRide.laidOutInsetPx(UP_TOP, true, FLOOR);
        for (float top = DOWN_TOP; top <= UP_TOP; top += 37.5f) {
            int cut = PageKeyboardRide.cutPx(laidOut, top);
            assertEquals(Math.round(top), PageKeyboardRide.drawnInsetPx(laidOut, cut));
        }
    }

    @Test
    public void theRestIsTheRidesLastFrameBothWays() {
        // Up: the last ridden frame (laid out on the floor, cut to the up top) and the landing's
        // layout (the up rest, uncut) draw the page's bottom on the same line.
        int riding = PageKeyboardRide.laidOutInsetPx(UP_TOP, true, FLOOR);
        int landed = PageKeyboardRide.laidOutInsetPx(UP_TOP, false, FLOOR);
        assertEquals(PageKeyboardRide.drawnInsetPx(landed, PageKeyboardRide.cutPx(landed, UP_TOP)),
            PageKeyboardRide.drawnInsetPx(riding, PageKeyboardRide.cutPx(riding, UP_TOP)));
        // Down: the same at the keyboard-down rest.
        riding = PageKeyboardRide.laidOutInsetPx(DOWN_TOP, true, FLOOR);
        landed = PageKeyboardRide.laidOutInsetPx(DOWN_TOP, false, FLOOR);
        assertEquals(DOWN_TOP, PageKeyboardRide.drawnInsetPx(landed,
            PageKeyboardRide.cutPx(landed, DOWN_TOP)));
        assertEquals(DOWN_TOP, PageKeyboardRide.drawnInsetPx(riding,
            PageKeyboardRide.cutPx(riding, DOWN_TOP)));
    }

    @Test
    public void aPageEndingAboveTheBarIsNotCutAndNoLayoutIsNotCut() {
        assertEquals(0, PageKeyboardRide.cutPx(UP_TOP, DOWN_TOP));
        assertEquals(0, PageKeyboardRide.cutPx(-1, UP_TOP));
        assertEquals(0, PageKeyboardRide.cutPx(FLOOR, Float.NaN));
    }

    @Test
    public void withoutTheBarTheRestIsTheLayout() {
        // Trmx off: no bar to ride, the page stands at its own rest (the keyboard's room).
        assertEquals(1234, PageKeyboardRide.laidOutInsetPx(1234, false, 0));
    }
}
