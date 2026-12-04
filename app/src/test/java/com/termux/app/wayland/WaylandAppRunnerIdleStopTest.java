package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;

import com.termux.app.wayland.WaylandAppRunner.IdleAction;

import org.junit.Test;

public class WaylandAppRunnerIdleStopTest {
    @Test
    public void asksTheHostWhenNothingIsOpen() {
        assertEquals(IdleAction.ASK, WaylandAppRunner.idleAction(true, 0, false, 0));
    }

    /** The host decides: the launcher never stops it outright on its own count of 0. */
    @Test
    public void firstFrameDuringIdleCheckKeepsHostRunning() {
        for (int refusals = 0; refusals < WaylandAppRunner.IDLE_REFUSALS_MAX; refusals++) {
            assertEquals(IdleAction.ASK, WaylandAppRunner.idleAction(true, 0, false, refusals));
        }
    }

    @Test
    public void waitsForOpenWindows() {
        assertEquals(IdleAction.NONE, WaylandAppRunner.idleAction(true, 1, false, 0));
        assertEquals(IdleAction.NONE, WaylandAppRunner.idleAction(true, 1, false, WaylandAppRunner.IDLE_REFUSALS_MAX));
    }

    /** A launch that waits holds the host whatever was asked or refused before it. */
    @Test
    public void launchInvalidatesOutstandingIdleReply() {
        assertEquals(IdleAction.NONE, WaylandAppRunner.idleAction(true, 0, true, 0));
        assertEquals(IdleAction.NONE, WaylandAppRunner.idleAction(true, 0, true, WaylandAppRunner.IDLE_REFUSALS_MAX));
    }

    @Test
    public void stalledToplevelDoesNotKeepHostAliveForever() {
        assertEquals(IdleAction.STOP,
            WaylandAppRunner.idleAction(true, 0, false, WaylandAppRunner.IDLE_REFUSALS_MAX));
    }

    @Test
    public void neverStopsAHostThatIsNotRunning() {
        assertEquals(IdleAction.NONE, WaylandAppRunner.idleAction(false, 0, false, 0));
        assertEquals(IdleAction.NONE, WaylandAppRunner.idleAction(false, 0, false, WaylandAppRunner.IDLE_REFUSALS_MAX));
    }
}
