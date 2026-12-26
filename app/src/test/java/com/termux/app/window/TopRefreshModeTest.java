package com.termux.app.window;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class TopRefreshModeTest {

    private static final int W = 1080;
    private static final int H = 2412;

    /** Pong's modes: seamless between all three. */
    private static final TopRefreshMode.Mode[] PONG = {
        mode(1, 120000, 60000, 90000), mode(2, 90000, 60000, 120000), mode(3, 60000, 90000, 120000)};

    /** A 144 Hz phone, seamless between all four. */
    private static final TopRefreshMode.Mode[] FAST = {
        mode(1, 60000, 90000, 120000, 144000), mode(2, 90000, 60000, 120000, 144000),
        mode(3, 120000, 60000, 90000, 144000), mode(4, 144000, 60000, 90000, 120000)};

    private static TopRefreshMode.Mode mode(int id, int milliHz, int... seamless) {
        return new TopRefreshMode.Mode(id, W, H, milliHz, seamless);
    }

    private static int pick(int shown, TopRefreshMode.Mode... modes) {
        return TopRefreshMode.pick(W, H, shown, false, Arrays.asList(modes));
    }

    @Test
    public void theFastestModeUpTo120IsAskedForWhateverTheDisplayRunsAt() {
        for (int shown : new int[] {60000, 90000, 120000}) assertEquals(1, pick(shown, PONG));
        for (int shown : new int[] {60000, 90000, 120000, 144000}) assertEquals(3, pick(shown, FAST));
    }

    @Test
    public void aFractionOfThePanelsRateStillFindsTheMode() {
        // Android 14 shows an app drawn at 40 of 120 Hz a mode of its own, id 255, listed or not.
        assertEquals(1, pick(40000, PONG));
        assertEquals(1, pick(40000, PONG[0], PONG[1], PONG[2], mode(255, 40000)));
        // Shown a rate no listed mode is a multiple of.
        assertEquals("never the made-up mode", 1,
            pick(80000, PONG[0], PONG[1], PONG[2], mode(255, 80000)));
    }

    @Test
    public void aModeTheDisplayMayNotReachSeamlesslyIsNotAskedFor() {
        TopRefreshMode.Mode[] apart = {mode(1, 60000), mode(2, 120000)};
        assertEquals(0, pick(60000, apart));
        TopRefreshMode.Mode[] partly = {mode(1, 60000, 90000), mode(2, 90000, 60000), mode(3, 120000)};
        assertEquals("the panel may be at 120 and draw the app at 60", 0, pick(60000, partly));
        assertEquals(2, pick(90000, partly));
    }

    @Test
    public void anAdaptivePanelNeedsNoSwitch() {
        // Its one real mode, and the 60 Hz mode Android adds for apps.
        List<TopRefreshMode.Mode> modes = Arrays.asList(mode(1, 120000), mode(2, 60000));
        assertEquals(1, TopRefreshMode.pick(W, H, 60000, true, modes));
    }

    @Test
    public void aFastPanelWithNothingNear120IsNotHeldDown() {
        assertEquals(0, pick(60000, mode(1, 60000, 144000), mode(2, 144000, 60000)));
    }

    @Test
    public void aFasterModeAtAnotherResolutionIsNotTaken() {
        assertEquals(1, pick(90000, mode(1, 90000, 120000),
            new TopRefreshMode.Mode(2, 720, 1600, 120000, 90000)));
        assertEquals("no mode at the resolution", 0, TopRefreshMode.pick(1440, 3200, 120000, false,
            Arrays.asList(PONG)));
    }
}
