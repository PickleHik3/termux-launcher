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
        in.onScreen = true;
        in.frameAtRest = true;
        return in;
    }

    @Test
    public void aTileMustStandWholeOnScreenAndItsFrameAtRest() {
        LinuxLayerPolicy.Inputs in = allowed();
        in.tile = true;
        assertNull(LinuxLayerPolicy.firstNo(in));
        in.onScreen = false;
        assertEquals("onScreen", LinuxLayerPolicy.firstNo(in));
        in = allowed();
        in.tile = true;
        in.frameAtRest = false;
        assertEquals("frameMotion", LinuxLayerPolicy.firstNo(in));
    }

    @Test
    public void aTileWhoseCornersCannotBeMaskedSaysWhy() {
        LinuxLayerPolicy.Inputs in = allowed();
        in.tile = true;
        in.cornersClear = false;
        in.cornerMaskReady = false;
        in.cornersNo = LinuxLayerFrame.CORNERS_FLOAT;
        assertEquals(LinuxLayerFrame.CORNERS_FLOAT, LinuxLayerPolicy.firstNo(in));
        in.cornersNo = null;
        assertEquals("corners", LinuxLayerPolicy.firstNo(in));
        in.cornerMaskReady = true;
        assertNull(LinuxLayerPolicy.firstNo(in));
    }

    @Test
    public void aMoveIsADifferentPose() {
        int[] a = {0, 100, 500, 900};
        int[] b = {0, 100, 500, 900};
        assertTrue(LinuxLayerPolicy.samePose(a, b));
        b[0] = 1;
        assertFalse(LinuxLayerPolicy.samePose(a, b));
        b[0] = 0;
        b[3] = 901;
        assertFalse(LinuxLayerPolicy.samePose(a, b));
    }

    @Test
    public void theFocusedWindowIsChosenFirstThenTheOneThatPostedLast() {
        assertEquals(7L, LinuxLayerPolicy.choose(0, false, 7, true, 9, true));
        assertEquals(9L, LinuxLayerPolicy.choose(0, false, 7, false, 9, true));
        assertEquals(9L, LinuxLayerPolicy.choose(0, false, 0, false, 9, true));
        assertEquals(0L, LinuxLayerPolicy.choose(0, false, 7, false, 9, false));
    }

    @Test
    public void aPromotedWindowStaysWhileItMayAndIsNeverDisplaced() {
        assertEquals(5L, LinuxLayerPolicy.choose(5, true, 7, true, 9, true));
        assertEquals(0L, LinuxLayerPolicy.choose(5, false, 7, true, 9, true));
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
