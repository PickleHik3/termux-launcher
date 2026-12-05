package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;

import com.termux.app.wayland.WaylandAppRunner.IdleAction;
import com.termux.app.wayland.WaylandAppRunner.LaunchRoute;

import org.junit.Test;

public class WaylandAppRunnerIdleStopTest {
    private static final int MAX = WaylandAppRunner.IDLE_REFUSALS_MAX;

    @Test
    public void asksTheHostWhenNothingIsOpen() {
        assertEquals(IdleAction.ASK, WaylandAppRunner.idleAction(true, 0, false, 0));
    }

    /** The host decides: no count of the launcher's stops it outright, at any number of refusals. */
    @Test
    public void firstFrameDuringIdleCheckKeepsHostRunning() {
        for (int refusals = 0; refusals < MAX; refusals++) {
            assertEquals(IdleAction.ASK, WaylandAppRunner.idleAction(true, 0, false, refusals));
        }
    }

    /**
     * Past the limit the host is still asked, only without its windows that never drew
     * (window_class.rs, first_frame_at_retry_limit_keeps_host_running, is the host's half).
     */
    @Test
    public void firstFrameAtRetryLimitKeepsHostRunning() {
        assertEquals(IdleAction.ASK_OPEN_ONLY, WaylandAppRunner.idleAction(true, 0, false, MAX));
        assertEquals(IdleAction.ASK_OPEN_ONLY, WaylandAppRunner.idleAction(true, 0, false, MAX + 3));
    }

    @Test
    public void stalledToplevelDoesNotKeepHostAliveForever() {
        assertEquals(IdleAction.ASK_OPEN_ONLY, WaylandAppRunner.idleAction(true, 0, false, MAX));
    }

    @Test
    public void waitsForOpenWindowsAndOwnLaunches() {
        assertEquals(IdleAction.NONE, WaylandAppRunner.idleAction(true, 1, false, 0));
        assertEquals(IdleAction.NONE, WaylandAppRunner.idleAction(true, 1, false, MAX));
        assertEquals(IdleAction.NONE, WaylandAppRunner.idleAction(true, 0, true, 0));
        assertEquals(IdleAction.NONE, WaylandAppRunner.idleAction(true, 0, true, MAX));
    }

    @Test
    public void neverStopsAHostThatIsNotRunning() {
        assertEquals(IdleAction.NONE, WaylandAppRunner.idleAction(false, 0, false, 0));
        assertEquals(IdleAction.NONE, WaylandAppRunner.idleAction(false, 0, false, MAX));
    }

    /**
     * A launch asked for while an idle stop is with the host stays queued; when the host then
     * stops, the queue is not empty, so the host is started again and the launch runs once on it.
     */
    @Test
    public void launchDuringAcceptedIdleStopRestartsHost() {
        assertEquals(LaunchRoute.HOLD, WaylandAppRunner.launchRoute(true, true, true, false));
        assertEquals(WaylandAppRunner.StoppedAction.RESTART,
            WaylandAppRunner.onHostStopped(false, false, false, false));
    }

    @Test
    public void launchRunsAtOnceOnARunningHostWithNoStopAsked() {
        assertEquals(LaunchRoute.DISPATCH, WaylandAppRunner.launchRoute(true, false, true, false));
    }

    @Test
    public void launchStartsAStoppedHostOnceItsStateIsKnown() {
        assertEquals(LaunchRoute.START, WaylandAppRunner.launchRoute(false, false, true, false));
        assertEquals(LaunchRoute.WAIT, WaylandAppRunner.launchRoute(false, false, false, false));
        assertEquals(LaunchRoute.WAIT, WaylandAppRunner.launchRoute(false, false, true, true));
    }
}
