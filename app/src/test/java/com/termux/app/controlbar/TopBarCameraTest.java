package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * How the Floating top bar meets the camera in Full screen: it rises to the screen's top, its
 * items either side of the camera's box, or stays under the camera where it cannot.
 */
public class TopBarCameraTest {

    /** pong-like: a 1080 px window, the hole's box 454..562 from the top down to 96. */
    private static final int[] BOX = {454, 0, 562, 96};
    private static final int MIN_SIDE = 110;

    @Test public void outsideFullScreenOrDockedTheBarStays() {
        assertEquals(TopBarCamera.Answer.STAYS, TopBarCamera.answer(null, false, 24, 1056, 22, 132, MIN_SIDE));
        assertEquals(TopBarCamera.Answer.STAYS, TopBarCamera.answer(BOX, true, 0, 1080, 0, 132, MIN_SIDE));
    }

    @Test public void acrossTheCameraTheBarRisesWithTheBoxAsItsGap() {
        TopBarCamera.Answer answer = TopBarCamera.answer(BOX, false, 24, 1056, 22, 132, MIN_SIDE);
        assertTrue(answer.rises);
        assertTrue(answer.hasGap());
        assertEquals("the gap in the bar's own x", 454 - 24, answer.gapFromPx);
        assertEquals(562 - 24, answer.gapToPx);
    }

    @Test public void besideOrBelowTheCameraTheBarRisesClear() {
        TopBarCamera.Answer beside = TopBarCamera.answer(BOX, false, 600, 1056, 22, 132, MIN_SIDE);
        assertEquals(TopBarCamera.Answer.CLEAR, beside);
        // A box that ends above where the risen bar starts is no gap.
        TopBarCamera.Answer above = TopBarCamera.answer(new int[] {454, 0, 562, 20}, false, 24, 1056, 22, 132,
            MIN_SIDE);
        assertTrue(above.rises);
        assertFalse(above.hasGap());
    }

    @Test public void aCameraNearAnEndLeavesTheBarOneCardOnTheOtherSide() {
        // The camera at the left end: too little room before it, the gap runs from the bar's start.
        TopBarCamera.Answer left = TopBarCamera.answer(new int[] {40, 0, 140, 96}, false, 24, 1056, 22, 132,
            MIN_SIDE);
        assertTrue(left.rises);
        assertEquals(0, left.gapFromPx);
        assertEquals(140 - 24, left.gapToPx);
        TopBarCamera.Answer right = TopBarCamera.answer(new int[] {960, 0, 1040, 96}, false, 24, 1056, 22, 132,
            MIN_SIDE);
        assertTrue(right.rises);
        assertEquals(960 - 24, right.gapFromPx);
        assertEquals(1056 - 24, right.gapToPx);
    }

    @Test public void aBarNarrowerThanTheCameraStays() {
        assertEquals(TopBarCamera.Answer.STAYS, TopBarCamera.answer(BOX, false, 460, 560, 22, 132, MIN_SIDE));
    }

    @Test public void theBarStandsUnderNoCutoutOnceRisen() {
        assertEquals(0, TopBarCamera.cutoutUnderPx(true, 96));
        assertEquals(96, TopBarCamera.cutoutUnderPx(false, 96));
    }

    @Test public void theSplitIsTheRoomsProportionWhereItCutsNothing() {
        // Nothing in the row at the proportion: the proportion itself.
        int[] firsts = {0, 80};
        int[] ends = {30, 100};
        assertEquals(50, TopBarCamera.splitCell(firsts, ends, 2, 100, 400f, 400f));
    }

    @Test public void theSplitMovesToTheNearestEndOfTheRunItWouldCut() {
        // The place chip 0..60 and the readings 60..100, rooms even: the split lands at 60, never inside the chip.
        int[] firsts = {0, 60};
        int[] ends = {60, 100};
        assertEquals(60, TopBarCamera.splitCell(firsts, ends, 2, 100, 400f, 400f));
        // A run across the middle: the nearer of its ends, the row's own end if need be.
        int[] one = {0};
        int[] all = {100};
        assertEquals(0, TopBarCamera.splitCell(one, all, 1, 100, 300f, 400f));
        assertEquals(100, TopBarCamera.splitCell(one, all, 1, 100, 400f, 300f));
    }

    @Test public void noRoomOnASideSendsEveryCellToTheOther() {
        int[] firsts = {0, 60};
        int[] ends = {60, 100};
        assertEquals(0, TopBarCamera.splitCell(firsts, ends, 2, 100, -8f, 400f));
        assertEquals(100, TopBarCamera.splitCell(firsts, ends, 2, 100, 400f, -8f));
    }

    @Test public void eachSideHoldsWhatStandsOnIt() {
        int[] firsts = {0, 60};
        int[] ends = {60, 100};
        assertTrue(TopBarCamera.holdsBefore(firsts, 2, 60));
        assertTrue(TopBarCamera.holdsAfter(ends, 2, 60));
        assertFalse(TopBarCamera.holdsBefore(firsts, 2, 0));
        assertFalse(TopBarCamera.holdsAfter(ends, 2, 100));
    }
}
