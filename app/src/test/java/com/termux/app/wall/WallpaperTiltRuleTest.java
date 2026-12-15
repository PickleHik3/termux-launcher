package com.termux.app.wall;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The sensor is registered only when every condition holds; each one alone releases it. */
public class WallpaperTiltRuleTest {

    private static boolean rule(boolean switchOn, boolean home, boolean front, boolean screenOn,
                                boolean saver, boolean animations, boolean still, boolean sensor) {
        return WallpaperTiltRule.shouldRegister(switchOn, home, front, screenOn, saver, animations,
            still, sensor);
    }

    @Test public void everythingRightRegisters() {
        assertTrue(rule(true, true, true, true, false, true, false, true));
    }

    @Test public void switchOffNeverRegisters() {
        assertFalse(rule(false, true, true, true, false, true, false, true));
    }

    @Test public void notAHomePageReleases() {
        assertFalse(rule(true, false, true, true, false, true, false, true));
    }

    @Test public void launcherBehindReleases() {
        assertFalse(rule(true, true, false, true, false, true, false, true));
    }

    @Test public void screenOffReleases() {
        assertFalse(rule(true, true, true, false, false, true, false, true));
    }

    @Test public void batterySaverReleases() {
        assertFalse(rule(true, true, true, true, true, true, false, true));
    }

    @Test public void animationsOffReleases() {
        assertFalse(rule(true, true, true, true, false, false, false, true));
    }

    @Test public void stillnessReleases() {
        assertFalse(rule(true, true, true, true, false, true, true, true));
    }

    @Test public void noSensorNeverRegisters() {
        assertFalse(rule(true, true, true, true, false, true, false, false));
    }
}
