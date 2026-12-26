package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;

import com.termux.app.wayland.WaylandAppRunner.XReport;

import org.junit.Test;

/**
 * Launches on a host that starts Xwayland wait for its display. When Xwayland cannot start (a
 * library it needs is missing), the host reports no display; the launches must go at once
 * instead of sitting out the whole wait, native Wayland apps included.
 */
public class WaylandAppRunnerXwaylandWaitTest {

    @Test
    public void aReadyDisplayLetsTheLaunchesGo() {
        assertEquals(XReport.READY, WaylandAppRunner.xReport(":1", true, true));
        assertEquals(XReport.READY, WaylandAppRunner.xReport(":0", false, true));
    }

    @Test
    public void xwaylandFailingToStartLetsTheLaunchesGoWithoutWaiting() {
        assertEquals(XReport.GONE, WaylandAppRunner.xReport("", true, true));
        assertEquals(XReport.GONE, WaylandAppRunner.xReport(null, true, true));
    }

    /**
     * Attaching to a running host replays its current display, empty while its Xwayland is still
     * starting: that is not a failure, and the launches keep waiting.
     */
    @Test
    public void anEmptyDisplayInTheReplayIsNotAFailure() {
        assertEquals(XReport.NOT_YET, WaylandAppRunner.xReport("", false, true));
    }

    /**
     * A stopped or dead host's empty display comes after its state: launches held for it are the
     * restart's, not to be sent to a host that is gone.
     */
    @Test
    public void anEmptyDisplayFromAStoppedHostIsNotAFailure() {
        assertEquals(XReport.NOT_YET, WaylandAppRunner.xReport("", true, false));
    }
}
