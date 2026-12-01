package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LinuxLayerPolicyTest {

    private static LinuxLayerPolicy.Inputs allowed() {
        LinuxLayerPolicy.Inputs in = new LinuxLayerPolicy.Inputs();
        in.switchOn = true;
        in.sdkOk = true;
        in.shown = true;
        in.mainWindow = true;
        in.alone = true;
        in.opaque = true;
        in.plainTransform = true;
        in.cornersClear = true;
        in.motion = false;
        in.failed = false;
        return in;
    }

    @Test
    public void aSettledOpaqueMainWindowAloneMayPromote() {
        assertTrue(LinuxLayerPolicy.mayPromote(allowed()));
    }

    @Test
    public void everyNoWins() {
        LinuxLayerPolicy.Inputs in;
        in = allowed(); in.switchOn = false; assertFalse(LinuxLayerPolicy.mayPromote(in));
        in = allowed(); in.sdkOk = false; assertFalse(LinuxLayerPolicy.mayPromote(in));
        in = allowed(); in.shown = false; assertFalse(LinuxLayerPolicy.mayPromote(in));
        in = allowed(); in.mainWindow = false; assertFalse(LinuxLayerPolicy.mayPromote(in));
        in = allowed(); in.alone = false; assertFalse(LinuxLayerPolicy.mayPromote(in));
        in = allowed(); in.opaque = false; assertFalse(LinuxLayerPolicy.mayPromote(in));
        in = allowed(); in.plainTransform = false; assertFalse(LinuxLayerPolicy.mayPromote(in));
        in = allowed(); in.cornersClear = false; assertFalse(LinuxLayerPolicy.mayPromote(in));
        assertEquals("corners", LinuxLayerPolicy.firstNo(in));
        in = allowed(); in.motion = true; assertFalse(LinuxLayerPolicy.mayPromote(in));
        in = allowed(); in.failed = true; assertFalse(LinuxLayerPolicy.mayPromote(in));
    }

    @Test
    public void aPageThatPaintsItsCornersLetsAWindowReachThem() {
        LinuxLayerPolicy.Inputs in = allowed();
        in.cornersClear = false;
        in.cornerMaskReady = true;
        assertTrue(LinuxLayerPolicy.mayPromote(in));
    }

    @Test
    public void theFirstNoIsNamed() {
        assertNull(LinuxLayerPolicy.firstNo(allowed()));
        LinuxLayerPolicy.Inputs in = allowed();
        in.opaque = false;
        in.motion = true;
        assertEquals("opaque", LinuxLayerPolicy.firstNo(in));
    }

    @Test
    public void theDwellNeedsBothRestAndFrames() {
        long since = 1000L;
        long done = since + LinuxLayerPolicy.DWELL_MS;
        assertTrue(LinuxLayerPolicy.dwellDone(done, since, LinuxLayerPolicy.DWELL_FRAMES));
        assertFalse(LinuxLayerPolicy.dwellDone(done - 1, since, LinuxLayerPolicy.DWELL_FRAMES));
        // An idle window (too few frames) never promotes, however long it rests.
        assertFalse(LinuxLayerPolicy.dwellDone(done * 10, since, LinuxLayerPolicy.DWELL_FRAMES - 1));
    }

    @Test
    public void aSquarePageIsAlwaysClear() {
        assertTrue(LinuxLayerPolicy.clearOfCorners(0, 0, 1080, 2000, 1080, 2000, 0f));
    }

    @Test
    public void aWindowFillingARoundedPageMeetsItsCorners() {
        assertFalse(LinuxLayerPolicy.clearOfCorners(0, 0, 1080, 2000, 1080, 2000, 60f));
        // Below the status row's room the top corners are out of reach, the bottom ones are not.
        assertFalse(LinuxLayerPolicy.clearOfCorners(0, 120, 1080, 2000, 1080, 2000, 60f));
    }

    @Test
    public void aCentredWindowClearOfTheCornerSquaresIsClear() {
        assertTrue(LinuxLayerPolicy.clearOfCorners(140, 700, 940, 1300, 1080, 2000, 60f));
        // Touching only one edge band (not a corner square) is still clear.
        assertTrue(LinuxLayerPolicy.clearOfCorners(0, 700, 800, 1300, 1080, 2000, 60f));
    }

    @Test
    public void aWindowReachingOneCornerSquareIsNotClear() {
        assertFalse(LinuxLayerPolicy.clearOfCorners(1000, 1950, 1080, 2000, 1080, 2000, 60f));
        assertFalse(LinuxLayerPolicy.clearOfCorners(0, 0, 70, 70, 1080, 2000, 60f));
    }

    @Test
    public void anEmptyRectIsNeverClear() {
        assertFalse(LinuxLayerPolicy.clearOfCorners(10, 10, 10, 40, 1080, 2000, 60f));
    }
}
