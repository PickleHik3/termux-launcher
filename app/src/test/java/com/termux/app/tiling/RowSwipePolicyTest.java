package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The row swipe on a terminal (spec terl-tiling-rework decision 5): what it claims and what it steps. */
public class RowSwipePolicyTest {

    private static final float SLOP = 8f;
    private static final long HOLD = 300L;
    private static final float COMMIT = 64f;
    private static final float FLING = 400f;

    private static RowSwipePolicy.Start start(float dx, float dy) {
        return RowSwipePolicy.start(dx, dy, 50L, 1, SLOP, HOLD);
    }

    @Test
    public void aFingerInsideTheSlopWaits() {
        assertEquals(RowSwipePolicy.Start.WAIT, start(5f, 5f));
        assertEquals(RowSwipePolicy.Start.WAIT, start(0f, 0f));
    }

    @Test
    public void aClearlySidewaysStartClaims() {
        assertEquals(RowSwipePolicy.Start.CLAIM, start(12f, 0f));
        assertEquals(RowSwipePolicy.Start.CLAIM, start(-12f, 3f));
        // Exactly 1.5 times as far across as down still claims.
        assertEquals(RowSwipePolicy.Start.CLAIM, start(15f, 10f));
    }

    @Test
    public void aScrollThatDriftsStaysTheTerminals() {
        assertEquals(RowSwipePolicy.Start.YIELD, start(0f, 12f));
        assertEquals(RowSwipePolicy.Start.YIELD, start(10f, 10f));
        assertEquals(RowSwipePolicy.Start.YIELD, start(14f, -10f));
    }

    @Test
    public void aSecondFingerIsAPinch() {
        assertEquals(RowSwipePolicy.Start.YIELD, RowSwipePolicy.start(20f, 0f, 50L, 2, SLOP, HOLD));
        assertEquals(RowSwipePolicy.Start.YIELD, RowSwipePolicy.start(0f, 0f, 50L, 2, SLOP, HOLD));
    }

    @Test
    public void aFingerThatHeldIsTheTerminals() {
        assertEquals(RowSwipePolicy.Start.YIELD, RowSwipePolicy.start(2f, 0f, HOLD, 1, SLOP, HOLD));
        assertEquals(RowSwipePolicy.Start.WAIT, RowSwipePolicy.start(2f, 0f, HOLD - 1, 1, SLOP, HOLD));
        assertEquals("still until then, it sent no move before this one", RowSwipePolicy.Start.YIELD,
            RowSwipePolicy.start(60f, 0f, HOLD + 200L, 1, SLOP, HOLD));
    }

    @Test
    public void aFingerGoingLeftStepsToTheWindowOnTheRight() {
        assertEquals(1, RowSwipePolicy.release(-80f, 0f, COMMIT, FLING));
        assertEquals(-1, RowSwipePolicy.release(80f, 0f, COMMIT, FLING));
    }

    @Test
    public void aShortSlowSwipeStepsNothing() {
        assertEquals(0, RowSwipePolicy.release(-40f, -100f, COMMIT, FLING));
        assertEquals(0, RowSwipePolicy.release(0f, -1000f, COMMIT, FLING));
    }

    @Test
    public void aFlickStepsHoweverShort() {
        assertEquals(1, RowSwipePolicy.release(-20f, -FLING, COMMIT, FLING));
        assertEquals(-1, RowSwipePolicy.release(20f, 900f, COMMIT, FLING));
    }

    @Test
    public void aFlickBackAgainstTheTravelStepsNothing() {
        assertEquals(0, RowSwipePolicy.release(-100f, 600f, COMMIT, FLING));
        assertEquals(0, RowSwipePolicy.release(100f, -600f, COMMIT, FLING));
    }

    @Test
    public void theRowFollowsTheFingerOneToOneInsideTheEnds() {
        assertEquals(300f, RowSwipePolicy.follow(400f, 100f, 1000f), 0.001f);
        assertEquals(450f, RowSwipePolicy.follow(400f, -50f, 1000f), 0.001f);
    }

    @Test
    public void pastTheEndsTheRowGivesAThirdOfTheTravel() {
        assertEquals(-10f, RowSwipePolicy.follow(0f, 30f, 1000f), 0.001f);
        assertEquals(1010f, RowSwipePolicy.follow(1000f, -30f, 1000f), 0.001f);
        assertEquals(-10f, RowSwipePolicy.follow(20f, 50f, 1000f), 0.001f);
        assertEquals(0f, RowSwipePolicy.follow(0f, 0f, 0f), 0.001f);
    }

    @Test
    public void theSettleRunsAtTheFocusScrollsSpeed() {
        assertEquals(250L, RowSwipePolicy.settleMs(500f, 1000f, 500L));
        assertEquals(500L, RowSwipePolicy.settleMs(1500f, 1000f, 500L));
        assertEquals(16L, RowSwipePolicy.settleMs(0f, 1000f, 500L));
        assertEquals(500L, RowSwipePolicy.settleMs(10f, 0f, 500L));
    }

    @Test
    public void aStillFingerUnderAMovingFrameDoesNotClaim() {
        // Screen deltas: the finger has not moved, whatever the frame under it did.
        assertEquals(RowSwipePolicy.Start.WAIT, RowSwipePolicy.start(0f, 0f, 50L, 1, SLOP, HOLD));
    }

    @Test
    public void aRealHorizontalDragOnTheScreenStillClaims() {
        assertEquals(RowSwipePolicy.Start.CLAIM, RowSwipePolicy.start(-SLOP * 3f, 2f, 50L, 1, SLOP, HOLD));
    }

    @Test
    public void theDragStopsAtTheNeighbouringWindowsAndGivesAThirdPastThem() {
        // At rest 500, the windows either side at 200 and 900.
        assertEquals(700f, RowSwipePolicy.follow(500f, -200f, 200f, 900f), 0.001f);
        assertEquals(900f, RowSwipePolicy.follow(500f, -400f, 200f, 900f), 0.001f);
        assertEquals(1000f, RowSwipePolicy.follow(500f, -700f, 200f, 900f), 0.001f);
        assertEquals(200f - 100f / 3f, RowSwipePolicy.follow(500f, 400f, 200f, 900f), 0.001f);
    }

    @Test
    public void aBoundTheRowAlreadyStandsBeyondMovesOutToIt() {
        // Started at 950 beyond the high bound 900: no jump at the claim.
        assertEquals(950f, RowSwipePolicy.follow(950f, 0f, 200f, 900f), 0.001f);
        assertEquals(940f, RowSwipePolicy.follow(950f, 10f, 200f, 900f), 0.001f);
    }

    @Test
    public void theDragEndpointsComeFromTheWindowEdgesAlone() {
        float[] windows = {0f, 500f, 1000f};
        assertEquals(0f, RowSwipePolicy.lowBound(500f, windows, 1000f), 0.001f);
        assertEquals(1000f, RowSwipePolicy.highBound(500f, windows, 1000f), 0.001f);
        // Between windows: the neighbours either side, nothing of a tile's own edge in it.
        assertEquals(500f, RowSwipePolicy.lowBound(700f, windows, 1000f), 0.001f);
        assertEquals(1000f, RowSwipePolicy.highBound(700f, windows, 1000f), 0.001f);
        // The last window: nothing to the right; the left clamps to the most the row scrolls.
        assertEquals(1000f, RowSwipePolicy.highBound(1000f, windows, 1000f), 0.001f);
        assertEquals(500f, RowSwipePolicy.lowBound(1000f, windows, 1000f), 0.001f);
        assertEquals(800f, RowSwipePolicy.highBound(500f, windows, 800f), 0.001f);
    }

    @Test
    public void aFoldedRowGivesOnlyAFifthOfTheTravelAndStaysMostlyOnScreen() {
        assertEquals(480f, RowSwipePolicy.followFolded(500f, 100f, 60f), 0.001f);
        assertEquals(520f, RowSwipePolicy.followFolded(500f, -100f, 60f), 0.001f);
        assertEquals(440f, RowSwipePolicy.followFolded(500f, 5000f, 60f), 0.001f);
    }

    @Test
    public void theDragNeverGoesMoreThanTheOverscrollPastTheNeighbouringStop() {
        assertEquals(900f + 32f, RowSwipePolicy.follow(500f, -5000f, 200f, 900f, 32f), 0.001f);
        assertEquals(200f - 32f, RowSwipePolicy.follow(500f, 5000f, 200f, 900f, 32f), 0.001f);
        // Inside the cap the resistance alone rules.
        assertEquals(900f + 10f, RowSwipePolicy.follow(500f, -430f, 200f, 900f, 32f), 0.001f);
        // Beyond where the row already stood, the cap holds from there.
        assertEquals(950f + 32f, RowSwipePolicy.follow(950f, -5000f, 200f, 900f, 32f), 0.001f);
    }

    @Test
    public void aFoldedClaimDuringASettleGoesOnFromWhereTheRowStands() {
        assertEquals(530f, RowSwipePolicy.followFolded(500f, 0f, 60f, 30f), 0.001f);
        assertEquals(520f, RowSwipePolicy.followFolded(500f, 50f, 60f, 30f), 0.001f);
        assertEquals(560f, RowSwipePolicy.followFolded(500f, -500f, 60f, 30f), 0.001f);
    }
}
