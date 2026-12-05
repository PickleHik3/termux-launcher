package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SwitcherGestureTest {

    private static final float STEP = 32f;

    /** Home (no windows), Workspace 1 (three windows, the second focused), 2 (one), waiting (none). */
    private static SwitcherGesture opened(int start) {
        SwitcherGesture g = new SwitcherGesture(STEP, new int[] {0, 3, 1, 0}, new int[] {-1, 1, 0, -1}, start);
        g.begin(500f, 1000f, false);
        return g;
    }

    @Test
    public void theStepIs32dp() {
        assertEquals(32f, SwitcherGesture.STEP_DP, 0f);
    }

    @Test
    public void opensOnThePlaceItWasOpenedFromWithItsFocusedWindow() {
        SwitcherGesture g = opened(1);
        assertEquals(1, g.place());
        assertEquals(1, g.window());
        assertFalse(g.moved());
    }

    @Test
    public void eachVerticalStepPicksTheNextPlace() {
        SwitcherGesture g = opened(2);
        assertFalse("under a step: nothing", g.move(500f, 1000f - 31f));
        assertTrue(g.move(500f, 1000f - 32f));
        assertEquals("up is the place above", 1, g.place());
        assertTrue(g.move(500f, 1000f - 64f));
        assertEquals(0, g.place());
        assertFalse("clamped at the top", g.move(500f, 1000f - 96f));
        assertEquals(0, g.place());
        assertTrue("down comes back", g.move(500f, 1000f + 32f));
        assertEquals(3, g.place());
        assertTrue(g.moved());
    }

    @Test
    public void sidewaysDoesNothingBeforeAVerticalStep() {
        SwitcherGesture g = opened(1);
        assertFalse(g.move(500f + 100f, 1000f));
        assertEquals(1, g.window());
        assertFalse(g.unlocked());
        assertFalse(g.moved());
    }

    @Test
    public void aVerticalStepUnlocksSidewaysCountedFromThere() {
        SwitcherGesture g = opened(2);
        assertTrue(g.move(510f, 1000f - 40f));
        assertEquals(1, g.place());
        assertEquals("reset to the place's focused window", 1, g.window());
        assertTrue(g.unlocked());
        assertFalse("under a step sideways from where it unlocked", g.move(510f + 31f, 1000f - 40f));
        assertTrue(g.move(510f + 32f, 1000f - 40f));
        assertEquals(2, g.window());
        assertFalse("clamped at the row's end", g.move(510f + 96f, 1000f - 40f));
        assertTrue(g.move(510f - 32f, 1000f - 40f));
        assertEquals(0, g.window());
    }

    @Test
    public void aLaterVerticalStepResetsTheWindow() {
        SwitcherGesture g = opened(2);
        g.move(500f, 1000f - 40f);
        g.move(500f + 40f, 1000f - 40f);
        assertEquals(2, g.window());
        g.move(540f, 1000f - 72f);
        assertEquals(0, g.place());
        assertEquals("Home has no windows", -1, g.window());
        g.move(540f, 1000f - 40f);
        assertEquals(1, g.place());
        assertEquals(1, g.window());
    }

    @Test
    public void anOpeningSwipeAStepPastTheSlopIsUnlocked() {
        assertTrue(SwitcherGesture.opensUnlocked(52f, 20f, 32f));
        assertFalse(SwitcherGesture.opensUnlocked(51f, 20f, 32f));
        SwitcherGesture g = new SwitcherGesture(STEP, new int[] {3}, new int[] {0}, 0);
        g.begin(0f, 0f, true);
        assertTrue(g.move(32f, 0f));
        assertEquals(1, g.window());
    }

    @Test
    public void theJoystickStepsWithNoUnlock() {
        SwitcherGesture g = opened(1);
        assertTrue(g.stepWindow(1));
        assertEquals(2, g.window());
        assertFalse(g.stepWindow(1));
        assertTrue(g.stepPlace(1));
        assertEquals(2, g.place());
        assertEquals(0, g.window());
        assertFalse("no windows to step", new SwitcherGesture(STEP, new int[] {0}, new int[] {-1}, 0).stepWindow(1));
    }

    @Test
    public void liftingOverTheBarCancels() {
        assertTrue(SwitcherGesture.cancels(2000f, 2000f));
        assertTrue(SwitcherGesture.cancels(2100f, 2000f));
        assertFalse(SwitcherGesture.cancels(1999f, 2000f));
    }

    @Test
    public void noPlacesIsSafe() {
        SwitcherGesture g = new SwitcherGesture(STEP, new int[0], new int[0], 0);
        g.begin(0f, 0f, true);
        assertFalse(g.move(100f, -100f));
        assertFalse(g.stepPlace(1));
    }

    @Test
    public void stepAlongWalksWindowsThenGoesOnToThePlace() {
        SwitcherGesture g = new SwitcherGesture(STEP, new int[] {0, 2, 1}, new int[] {-1, 0, 0}, 1);
        assertTrue(g.stepAlong(1));
        assertEquals(1, g.place());
        assertEquals(1, g.window());
        assertTrue("past the last window: the next place", g.stepAlong(1));
        assertEquals(2, g.place());
        assertTrue(g.stepAlong(-1));
        assertEquals(1, g.place());
    }
}
