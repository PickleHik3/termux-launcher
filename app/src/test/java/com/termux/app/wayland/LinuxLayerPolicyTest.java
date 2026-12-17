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
    public void aMoveOrNewCornersEndTheRest() {
        LinuxLayerPolicy.Inputs in = new LinuxLayerPolicy.Inputs();
        int[] rest = {0, 100, 500, 900};
        System.arraycopy(rest, 0, in.pose, 0, 4);
        in.cornerPx = 25f;
        assertNull(LinuxLayerPolicy.restBroken(in, rest, 25f));
        in.pose[3] = 901;
        assertEquals("moved", LinuxLayerPolicy.restBroken(in, rest, 25f));
        in.pose[3] = 900;
        // Square now: the mask cut to the round corners would paint arcs over a square frame.
        in.cornerPx = 0f;
        assertEquals("corners changed", LinuxLayerPolicy.restBroken(in, rest, 25f));
    }

    private static LinuxLayerPolicy.Candidate c(long id, boolean promoted, boolean focused, long lastFrameMs, long bytes) {
        return new LinuxLayerPolicy.Candidate(id, promoted, focused, lastFrameMs, bytes);
    }

    @Test
    public void everyWindowThatFitsTheBudgetGetsALayer() {
        assertEquals(java.util.Arrays.asList(7L, 9L, 8L), LinuxLayerPolicy.chooseSet(java.util.Arrays.asList(
            c(8, false, false, 100, 10), c(9, false, false, 200, 10), c(7, false, true, 50, 10)), 30));
    }

    @Test
    public void promotedWindowsKeepTheirLayersBeforeTheFocusedOneComes() {
        // 5 holds 20 of 25: the focused 7 (10) does not fit, the smaller 9 (5) does.
        assertEquals(java.util.Arrays.asList(5L, 9L), LinuxLayerPolicy.chooseSet(java.util.Arrays.asList(
            c(7, false, true, 300, 10), c(9, false, false, 100, 5), c(5, true, false, 0, 20)), 25));
    }

    @Test
    public void aWindowOverTheWholeBudgetStaysOnItsView() {
        assertTrue(LinuxLayerPolicy.chooseSet(java.util.Collections.singletonList(c(1, false, true, 0, 50)), 40).isEmpty());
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
