package com.termux.app.chrome;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GestureNavigationTest {

    private static boolean springs(boolean visible, boolean gestures) {
        return HomeExitPolicy.animatesWall(HomeExitPolicy.motion(visible, gestures, false, 1f));
    }

    @Test public void gestureHomePressOnATerminalPageLandsWithoutTheSpring() {
        boolean gestures = GestureNavigation.resolve(2, 0, 0, false);
        assertFalse(springs(true, gestures));
    }

    @Test public void buttonHomePressKeepsTheSpring() {
        assertTrue(springs(true, GestureNavigation.resolve(0, 0, 0, false)));
        assertTrue(springs(true, GestureNavigation.resolve(1, 0, 0, false)));
    }

    @Test public void notVisibleNeverAnimates() {
        assertFalse(springs(false, false));
        assertFalse(springs(false, true));
    }

    @Test public void unreadableSettingFallsBackToInsets() {
        assertTrue(GestureNavigation.resolve(GestureNavigation.UNKNOWN, 48, 0, true));
        assertFalse(GestureNavigation.resolve(GestureNavigation.UNKNOWN, 48, 48, true));
    }

    @Test public void nothingAnsweringMeansButtons() {
        assertFalse(GestureNavigation.resolve(GestureNavigation.UNKNOWN, 0, 0, false));
        assertFalse(GestureNavigation.resolve(GestureNavigation.UNKNOWN, 0, 0, true));
    }
}
