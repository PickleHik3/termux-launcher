package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Which way a finger on the control bar is going (#429). */
public class BarGestureTest {

    @Test
    public void undecidedUntilItMovesPastTheSlop() {
        BarGesture gesture = new BarGesture(8f);
        gesture.down(100f, 100f);
        assertEquals(BarGesture.Kind.UNDECIDED, gesture.move(104f, 95f));
    }

    @Test
    public void aMostlyUpwardMoveIsTheListSlide() {
        BarGesture gesture = new BarGesture(8f);
        gesture.down(100f, 100f);
        assertEquals(BarGesture.Kind.SLIDE_UP, gesture.move(104f, 80f));
    }

    @Test
    public void theSlopIsADistanceSoADiagonalDriftPastItIsDecided() {
        BarGesture gesture = new BarGesture(8f);
        gesture.down(100f, 100f);
        assertEquals(BarGesture.Kind.SLIDE_UP, gesture.move(103f, 92.3f));
    }

    @Test
    public void aSidewaysMoveIsTheBarsOwn() {
        BarGesture gesture = new BarGesture(8f);
        gesture.down(100f, 100f);
        assertEquals(BarGesture.Kind.OTHER, gesture.move(120f, 96f));
    }

    @Test
    public void aDownwardMoveIsTheBarsOwn() {
        BarGesture gesture = new BarGesture(8f);
        gesture.down(100f, 100f);
        assertEquals(BarGesture.Kind.OTHER, gesture.move(100f, 130f));
    }

    @Test
    public void theFirstDecisionHoldsForTheRestOfTheTouch() {
        BarGesture gesture = new BarGesture(8f);
        gesture.down(100f, 100f);
        gesture.move(100f, 60f);
        assertEquals(BarGesture.Kind.SLIDE_UP, gesture.move(300f, 60f));
        gesture.down(100f, 100f);
        gesture.move(140f, 100f);
        assertEquals(BarGesture.Kind.OTHER, gesture.move(100f, 20f));
    }

    @Test
    public void aNewTouchStartsUndecided() {
        BarGesture gesture = new BarGesture(8f);
        gesture.down(0f, 0f);
        gesture.move(0f, -50f);
        gesture.down(0f, 0f);
        assertEquals(BarGesture.Kind.UNDECIDED, gesture.kind());
    }

    @Test
    public void aSlideUpFromSearchRaisesTheAzRailAndFromAnywhereElseTheWorkspaceList() {
        assertEquals(BarGesture.Target.AZ_RAIL, BarGesture.targetFor(true));
        assertEquals(BarGesture.Target.WORKSPACE_LIST, BarGesture.targetFor(false));
    }

    @Test
    public void aQuickSwipeFromTheChipChoosesNothingAndASlowOneOrOneFromElsewhereDoes() {
        org.junit.Assert.assertFalse(BarGesture.releaseChooses(true, BarGesture.QUICK_SWIPE_MS - 1));
        org.junit.Assert.assertTrue(BarGesture.releaseChooses(true, BarGesture.QUICK_SWIPE_MS));
        org.junit.Assert.assertTrue("from the bar's free room a quick slide still chooses",
            BarGesture.releaseChooses(false, 10));
    }

    // ---- the App deck's pages against the bar's own gestures ---------------------------------

    @Test
    public void nothingIsClaimedBeforeTheSlopSoATapOrAHoldOnADeckIconStillLands() {
        assertEquals(BarGesture.Owner.UNDECIDED,
            BarGesture.ownerFor(BarGesture.Kind.UNDECIDED, 3f, 0f, true, 3));
    }

    @Test
    public void aSidewaysSwipeOnTheDeckFlipsAppPages() {
        assertEquals(BarGesture.Owner.APP_PAGES,
            BarGesture.ownerFor(BarGesture.Kind.OTHER, -40f, 6f, true, 3));
        assertEquals(BarGesture.Owner.APP_PAGES,
            BarGesture.ownerFor(BarGesture.Kind.OTHER, 40f, -6f, true, 2));
    }

    @Test
    public void aSlideUpFromTheDeckStillRaisesTheList() {
        assertEquals(BarGesture.Owner.SLIDE_UP,
            BarGesture.ownerFor(BarGesture.Kind.SLIDE_UP, 5f, -40f, true, 3));
    }

    @Test
    public void aSwipeOffTheDeckStaysTheBarsOwn() {
        assertEquals(BarGesture.Owner.BAR,
            BarGesture.ownerFor(BarGesture.Kind.OTHER, -40f, 0f, false, 3));
    }

    @Test
    public void oneAppPageHasNothingToFlip() {
        assertEquals(BarGesture.Owner.BAR,
            BarGesture.ownerFor(BarGesture.Kind.OTHER, -40f, 0f, true, 1));
    }

    @Test
    public void aMostlyDownwardMoveOnTheDeckIsNoPageFlip() {
        assertEquals(BarGesture.Owner.BAR,
            BarGesture.ownerFor(BarGesture.Kind.OTHER, 5f, 30f, true, 3));
    }
}
