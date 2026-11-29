package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The four-arrow button's press: tap, flick or hold (developer decisions, 2026-11-29). */
public class ThumbGestureTest {

    private static final float SLOP = 8f;
    private static final float FLICK = 24f;

    @Test
    public void theDecidedNumbers() {
        assertEquals(8f, ThumbGesture.TAP_SLOP_DP, 0f);
        assertEquals(24f, ThumbGesture.FLICK_DP, 0f);
        assertEquals(250L, ThumbGesture.HOLD_MS);
    }

    @Test
    public void aPressStillDownAtTheHoldDelayIsAHold() {
        assertFalse(ThumbGesture.holds(1000L, 1249L));
        assertTrue(ThumbGesture.holds(1000L, 1250L));
    }

    @Test
    public void aShortPressThatStaysPutIsATap() {
        assertEquals(ThumbGesture.Kind.TAP, ThumbGesture.onLift(0f, 0f, SLOP, FLICK));
        assertEquals(ThumbGesture.Kind.TAP, ThumbGesture.onLift(5f, -6f, SLOP, FLICK));
    }

    @Test
    public void aShortFastSwipeIsAFlickItsWay() {
        assertEquals(ThumbGesture.Kind.FLICK, ThumbGesture.onLift(0f, -24f, SLOP, FLICK));
        assertEquals(JoystickSteps.Dir.UP, ThumbGesture.direction(4f, -30f));
        assertEquals(JoystickSteps.Dir.DOWN, ThumbGesture.direction(-4f, 30f));
        assertEquals(JoystickSteps.Dir.LEFT, ThumbGesture.direction(-30f, 10f));
        assertEquals(JoystickSteps.Dir.RIGHT, ThumbGesture.direction(30f, -10f));
    }

    @Test
    public void aFingerMovingRightPastTheButtonsEdgeIsARightFlick() {
        // The button sits at the bar's right: the finger leaves it and is a flick, its way right.
        assertFalse(ThumbGesture.flicks(10f, 1f, FLICK));
        assertTrue(ThumbGesture.flicks(50f, 3f, FLICK));
        assertEquals(JoystickSteps.Dir.RIGHT, ThumbGesture.direction(50f, 3f));
        assertEquals(JoystickSteps.Dir.LEFT, ThumbGesture.direction(-50f, 3f));
    }

    @Test
    public void aHalfMadeFlickIsNothingNotATap() {
        assertEquals(ThumbGesture.Kind.NONE, ThumbGesture.onLift(0f, -15f, SLOP, FLICK));
    }
}
