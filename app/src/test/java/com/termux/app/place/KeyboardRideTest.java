package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Which way the keyboard slides with the one page that has it up. */
public class KeyboardRideTest {

    private static final int W = 1080;
    private static final int LEFT = KeyboardRide.LEAVES_LEFT;
    private static final int RIGHT = KeyboardRide.LEAVES_RIGHT;
    private static final int UNKNOWN = KeyboardRide.LEAVES_UNKNOWN;

    @Test public void itRidesOnlyWhereOneEndHasItUp() {
        assertTrue(KeyboardRide.rides(true, false));
        assertTrue(KeyboardRide.rides(false, true));
        assertFalse(KeyboardRide.rides(true, true));
        assertFalse(KeyboardRide.rides(false, false));
        assertEquals(0f, KeyboardRide.txPx(true, true, LEFT, 0.5f, W), 0f);
    }

    @Test public void itLeavesWithItsPageAndArrivesFromTheOtherSide() {
        assertEquals(-540f, KeyboardRide.txPx(true, false, LEFT, 0.5f, W), 0f);
        assertEquals("a whole wall away at the landing", -1080f,
            KeyboardRide.txPx(true, false, LEFT, 1f, W), 0f);
        assertEquals(1080f, KeyboardRide.txPx(false, true, LEFT, 0f, W), 0f);
        assertEquals(0f, KeyboardRide.txPx(false, true, LEFT, 1f, W), 0f);
        assertEquals(-1080f, KeyboardRide.txPx(false, true, RIGHT, 0f, W), 0f);
        assertEquals("past the end it stays there", -1080f,
            KeyboardRide.txPx(true, false, LEFT, 1.4f, W), 0f);
    }

    @Test public void aSwipeTurnedBackRunsTheSameFrames() {
        for (int k = 0; k <= 8; k++) {
            float p = k / 8f;
            assertEquals(KeyboardRide.txPx(true, false, LEFT, p, W),
                KeyboardRide.txPx(false, true, RIGHT, 1f - p, W), 1e-3f);
        }
    }

    /** The wall moves toward the arriving page, so the leaving one goes the other way. */
    @Test public void theDirectionIsTheWallsElseHomeIsOnTheLeft() {
        assertEquals(LEFT, KeyboardRide.leavesDirectionOf(1));
        assertEquals(RIGHT, KeyboardRide.leavesDirectionOf(-1));
        assertEquals(UNKNOWN, KeyboardRide.leavesDirectionOf(0));
        assertEquals("two Home pages", RIGHT, KeyboardRide.leavesDirection(RIGHT, true, true));
        assertEquals(LEFT, KeyboardRide.leavesDirection(UNKNOWN, true, false));
        assertEquals(RIGHT, KeyboardRide.leavesDirection(UNKNOWN, false, true));
        assertEquals(UNKNOWN, KeyboardRide.leavesDirection(UNKNOWN, true, true));
        assertEquals("no direction, no ride", 0f, KeyboardRide.txPx(true, false, UNKNOWN, 0.6f, W), 0f);
    }
}
