package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** What a pane at the screen's top keeps clear of the camera in Full screen ({@link TopClear}). */
public class TopClearTest {

    /** The emulator's camera: in the middle of a 1080 px screen, 136 px deep. */
    private static final int[] BOX = {480, 0, 625, 136};

    @Test public void aWholeWidthPanesBarPartsRoundTheCamera() {
        assertEquals(new TopClear(115, 0, 459, 604), TopClear.of(BOX, 21, 21, 1059, 0, 47, false, 2.6f));
    }

    @Test public void aCameraAtAPanesEndTakesThatEndOfItsBar() {
        assertEquals(new TopClear(115, 0, 459, TopClear.END), TopClear.of(BOX, 21, 21, 535, 0, 47, false, 2.6f));
        assertEquals(new TopClear(115, 0, 0, 80), TopClear.of(BOX, 545, 21, 1059, 0, 47, false, 2.6f));
    }

    @Test public void aPaneNoWiderThanTheCameraHasItsBarBelowIt() {
        assertEquals(new TopClear(115, -1, 0, 0), TopClear.of(BOX, 460, 21, 650, 0, 47, false, 2.6f));
    }

    @Test public void aPaneBesideOrBelowTheCameraIsLeftAlone() {
        assertNull(TopClear.of(BOX, 640, 21, 1059, 0, 47, false, 2.6f));
        assertNull(TopClear.of(BOX, 21, 900, 1059, 0, 47, false, 2.6f));
    }

    @Test public void wherePanesStandAnywhereAcrossTheScreenEveryOneClearsTheCamera() {
        assertEquals(new TopClear(115, -1, 0, 0), TopClear.of(BOX, 640, 21, 1059, 0, 47, true, 2.6f));
    }

    @Test public void withNoCameraABarePanesNameStillClearsTheRoundCorner() {
        assertEquals(new TopClear(0, 40, 0, 0), TopClear.of(null, 0, 0, 1080, 40, 47, false, 2.6f));
        assertNull(TopClear.of(null, 21, 21, 1059, 0, 47, false, 2.6f));
    }
}
