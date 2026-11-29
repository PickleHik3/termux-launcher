package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Where a swipe along a tab strip sends its group. */
public class TabSwipeTest {

    private static final float W = 1000f;
    private static final float D = 2f;

    @Test public void aLongSwipeLeftIsTheNextTabAndRightThePreviousOne() {
        assertEquals(TabSwipe.Result.NEXT, TabSwipe.decide(-300f, 0f, W, D, 1, 3));
        assertEquals(TabSwipe.Result.PREVIOUS, TabSwipe.decide(300f, 0f, W, D, 1, 3));
    }

    @Test public void aShortSlowSwipeStays() {
        assertEquals(TabSwipe.Result.STAY, TabSwipe.decide(-200f, -100f, W, D, 1, 3));
        assertEquals(TabSwipe.Result.STAY, TabSwipe.decide(0f, 0f, W, D, 1, 3));
    }

    @Test public void aShortFlickChangesTheTab() {
        assertEquals(TabSwipe.Result.NEXT, TabSwipe.decide(-80f, -1500f, W, D, 0, 2));
        assertEquals(TabSwipe.Result.PREVIOUS, TabSwipe.decide(80f, 1500f, W, D, 1, 2));
    }

    @Test public void aFlickBackAgainstTheTravelStays() {
        assertEquals(TabSwipe.Result.STAY, TabSwipe.decide(-80f, 1500f, W, D, 0, 2));
    }

    @Test public void aTinyTravelIsNeverAFlick() {
        assertEquals(TabSwipe.Result.STAY, TabSwipe.decide(-10f, -3000f, W, D, 0, 2));
    }

    @Test public void thereIsNoTabPastEitherEnd() {
        assertEquals(TabSwipe.Result.STAY, TabSwipe.decide(-600f, -2000f, W, D, 2, 3));
        assertEquals(TabSwipe.Result.STAY, TabSwipe.decide(600f, 2000f, W, D, 0, 3));
    }

    @Test public void theTargetIsTheNeighbourOrTheSameTab() {
        assertEquals(2, TabSwipe.target(1, TabSwipe.Result.NEXT));
        assertEquals(0, TabSwipe.target(1, TabSwipe.Result.PREVIOUS));
        assertEquals(1, TabSwipe.target(1, TabSwipe.Result.STAY));
    }

    @Test public void theStripFollowsTheFingerAndHoldsBackAtAnEnd() {
        assertEquals(-100f, TabSwipe.follow(-100f, 0, 2), 0f);
        assertEquals(-25f, TabSwipe.follow(-100f, 1, 2), 0f);
        assertEquals(100f, TabSwipe.follow(100f, 1, 2), 0f);
        assertEquals(25f, TabSwipe.follow(100f, 0, 2), 0f);
    }
}
