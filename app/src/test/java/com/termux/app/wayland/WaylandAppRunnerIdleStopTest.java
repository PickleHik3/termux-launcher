package com.termux.app.wayland;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WaylandAppRunnerIdleStopTest {
    @Test
    public void stopsWhenNothingIsOpenOrOpening() {
        assertTrue(WaylandAppRunner.idleStops(true, 0, false, 0));
    }

    @Test
    public void waitsForAWindowThatIsStillOpening() {
        assertFalse(WaylandAppRunner.idleStops(true, 0, false, 1));
    }

    @Test
    public void waitsForOpenWindowsAndOwnLaunches() {
        assertFalse(WaylandAppRunner.idleStops(true, 1, false, 0));
        assertFalse(WaylandAppRunner.idleStops(true, 0, true, 0));
    }

    @Test
    public void neverStopsAHostThatIsNotRunning() {
        assertFalse(WaylandAppRunner.idleStops(false, 0, false, 0));
    }
}
