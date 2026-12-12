package com.termux.app.window;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TopRefreshModeTest {

    /** Pong's modes: 120, 90 and 60 Hz at 1080 x 2412. */
    private static final int[][] PONG = {
        {1, 1080, 2412, 120000}, {2, 1080, 2412, 90000}, {3, 1080, 2412, 60000}};

    @Test
    public void theFastestModeAtTheSameResolutionIsAskedFor() {
        assertEquals(1, TopRefreshMode.pick(1080, 2412, PONG));
    }

    @Test
    public void aFasterModeAtAnotherResolutionIsNotTaken() {
        int[][] modes = {{1, 1080, 2412, 90000}, {2, 720, 1600, 144000}};
        assertEquals(1, TopRefreshMode.pick(1080, 2412, modes));
    }

    @Test
    public void noModeAtTheResolutionMeansNoPreference() {
        assertEquals(0, TopRefreshMode.pick(1440, 3200, PONG));
    }
}
