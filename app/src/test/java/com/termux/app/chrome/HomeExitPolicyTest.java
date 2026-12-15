package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HomeExitPolicyTest {

    private static HomeExitPolicy.Step step(boolean open, boolean draft, boolean inFront) {
        return HomeExitPolicy.decide(open, draft, inFront);
    }

    @Test public void nothingOpenInFrontGoesToTheHomePage() {
        assertEquals(HomeExitPolicy.Step.GO_HOME, step(false, false, true));
    }

    @Test public void nothingOpenReturningComesBackToThePageLeft() {
        assertEquals(HomeExitPolicy.Step.RETURN, step(false, false, false));
    }

    @Test public void openWithoutDraftClosesAndStaysOnThePage() {
        assertEquals(HomeExitPolicy.Step.CLOSE_STAY, step(true, false, true));
        assertEquals(HomeExitPolicy.Step.CLOSE_STAY, step(true, false, false));
    }

    @Test public void openWithDraftAsksFirstWhereverTheLauncherIs() {
        assertEquals(HomeExitPolicy.Step.ASK, step(true, true, true));
        assertEquals(HomeExitPolicy.Step.ASK, step(true, true, false));
    }

    @Test public void aDraftOnASurfaceThatIsNotOpenAsksNothing() {
        assertEquals(HomeExitPolicy.Step.GO_HOME, step(false, true, true));
    }

    @Test public void theAnswerContinueClosesAndStaysStayChangesNothing() {
        assertEquals(HomeExitPolicy.Step.CLOSE_STAY, HomeExitPolicy.afterAnswer(true));
        assertEquals(HomeExitPolicy.Step.NONE, HomeExitPolicy.afterAnswer(false));
    }

    private static final HomeExitPolicy.Motion SYSTEM = HomeExitPolicy.Motion.SYSTEM;
    private static final HomeExitPolicy.Motion LAUNCHER = HomeExitPolicy.Motion.LAUNCHER;
    private static final HomeExitPolicy.Motion NONE = HomeExitPolicy.Motion.NONE;

    @Test public void gesturesOrAWindowNotShownAreTheSystemsMotionWhateverTheSettings() {
        for (boolean reduced : new boolean[] {false, true}) {
            for (float speed : new float[] {0f, 0.67f, 1f, 1.5f}) {
                assertEquals(SYSTEM, HomeExitPolicy.motion(true, true, reduced, speed));
                assertEquals(SYSTEM, HomeExitPolicy.motion(false, false, reduced, speed));
                assertEquals(SYSTEM, HomeExitPolicy.motion(false, true, reduced, speed));
            }
        }
    }

    @Test public void buttonsInFrontAreTheLaunchersMotionUnlessMotionIsOff() {
        assertEquals(LAUNCHER, HomeExitPolicy.motion(true, false, false, 1f));
        assertEquals(LAUNCHER, HomeExitPolicy.motion(true, false, false, 1.5f));
        assertEquals(LAUNCHER, HomeExitPolicy.motion(true, false, false, 0.67f));
        assertEquals("Animation speed Off", NONE, HomeExitPolicy.motion(true, false, false, 0f));
        assertEquals("reduce motion", NONE, HomeExitPolicy.motion(true, false, true, 1f));
    }

    @Test public void afterTheQuestionTheMotionIsTheLaunchers() {
        assertEquals(LAUNCHER, HomeExitPolicy.motionAfterAnswer(false, 1f));
        assertEquals(NONE, HomeExitPolicy.motionAfterAnswer(false, 0f));
        assertEquals(NONE, HomeExitPolicy.motionAfterAnswer(true, 1f));
    }

    @Test public void onlyTheLaunchersMotionFadesTheExitOrSpringsTheWall() {
        assertTrue(HomeExitPolicy.fadesExit(HomeExitPolicy.Step.CLOSE_STAY, LAUNCHER));
        assertFalse(HomeExitPolicy.fadesExit(HomeExitPolicy.Step.CLOSE_STAY, SYSTEM));
        assertFalse(HomeExitPolicy.fadesExit(HomeExitPolicy.Step.CLOSE_STAY, NONE));
        for (HomeExitPolicy.Step other : HomeExitPolicy.Step.values()) {
            if (other == HomeExitPolicy.Step.CLOSE_STAY) continue;
            assertFalse(other.name(), HomeExitPolicy.fadesExit(other, LAUNCHER));
        }
        assertTrue(HomeExitPolicy.animatesWall(LAUNCHER));
        assertFalse(HomeExitPolicy.animatesWall(SYSTEM));
        assertFalse(HomeExitPolicy.animatesWall(NONE));
    }

    @Test public void aGestureHomeFromAnotherKindOfPageHoldsTheLanding() {
        assertTrue(HomeExitPolicy.holdsLanding(HomeExitPolicy.Step.GO_HOME, true, true, SYSTEM));
    }

    @Test public void aGestureHomeThatClosesSurfacesHoldsTheLanding() {
        assertTrue(HomeExitPolicy.holdsLanding(HomeExitPolicy.Step.CLOSE_STAY, true, true, SYSTEM));
        assertFalse("nothing closed, nothing to hold",
            HomeExitPolicy.holdsLanding(HomeExitPolicy.Step.CLOSE_STAY, false, true, SYSTEM));
    }

    @Test public void theLandingIsHeldOnlyUnderTheSystemsMotionOnAShownWindow() {
        assertFalse("buttons: the launcher's own motion",
            HomeExitPolicy.holdsLanding(HomeExitPolicy.Step.GO_HOME, true, true, LAUNCHER));
        assertFalse(HomeExitPolicy.holdsLanding(HomeExitPolicy.Step.CLOSE_STAY, true, true, LAUNCHER));
        assertFalse("motion off on buttons",
            HomeExitPolicy.holdsLanding(HomeExitPolicy.Step.CLOSE_STAY, true, true, NONE));
        assertFalse("a window not shown draws no stale frame",
            HomeExitPolicy.holdsLanding(HomeExitPolicy.Step.GO_HOME, true, false, SYSTEM));
        assertFalse(HomeExitPolicy.holdsLanding(HomeExitPolicy.Step.CLOSE_STAY, true, false, SYSTEM));
        assertFalse("on a Home page already, or landing on another kind",
            HomeExitPolicy.holdsLanding(HomeExitPolicy.Step.GO_HOME, false, true, SYSTEM));
        for (HomeExitPolicy.Step other : new HomeExitPolicy.Step[] {
                HomeExitPolicy.Step.ASK, HomeExitPolicy.Step.RETURN, HomeExitPolicy.Step.NONE}) {
            assertFalse(other.name(), HomeExitPolicy.holdsLanding(other, true, true, SYSTEM));
        }
    }
}
