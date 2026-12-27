package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The Media tab's bars follow an FFT capture of the output mix, bucketed on a log scale. */
public class MediaBarsTest {

    private static final int CAPTURE = 1024;

    /** A capture with {@code magnitude} in the real byte of {@code bin}. */
    private static byte[] tone(int bin, int magnitude) {
        byte[] fft = new byte[CAPTURE];
        fft[2 * bin] = (byte) magnitude;
        return fft;
    }

    @Test public void aSilentOrZeroedCaptureRestsEveryBar() {
        float[] out = new float[MediaBars.COUNT];
        java.util.Arrays.fill(out, 0.5f);
        MediaBars.levels(new byte[CAPTURE], CAPTURE, out);
        for (float level : out) assertEquals(0f, level, 0f);
    }

    @Test public void aLowToneLiftsTheFirstBarAndNoOther() {
        float[] out = new float[MediaBars.COUNT];
        MediaBars.levels(tone(1, 100), CAPTURE, out);
        assertTrue(out[0] > 0.8f);
        for (int i = 1; i < out.length; i++) assertEquals(0f, out[i], 0f);
    }

    @Test public void aToneAtTheTopOfTheCoveredBandLiftsTheLastBar() {
        float[] out = new float[MediaBars.COUNT];
        int top = (int) (CAPTURE / 2 * MediaBars.TOP_FRACTION) - 1;
        MediaBars.levels(tone(top, 100), CAPTURE, out);
        assertTrue(out[MediaBars.COUNT - 1] > 0.8f);
        for (int i = 0; i < out.length - 1; i++) assertEquals(0f, out[i], 0f);
    }

    @Test public void aToneAboveTheCoveredBandMovesNothing() {
        float[] out = new float[MediaBars.COUNT];
        MediaBars.levels(tone(CAPTURE / 2 - 2, 127), CAPTURE, out);
        for (float level : out) assertEquals(0f, level, 0f);
    }

    @Test public void everyBinOfTheCoveredBandBelongsToExactlyOneBar() {
        int top = (int) (CAPTURE / 2 * MediaBars.TOP_FRACTION);
        float[] out = new float[MediaBars.COUNT];
        for (int bin = 1; bin < top; bin++) {
            MediaBars.levels(tone(bin, 64), CAPTURE, out);
            int lit = 0;
            for (float level : out) if (level > 0f) lit++;
            assertEquals("bin " + bin, 1, lit);
        }
    }

    @Test public void aLouderBinGivesATallerBarAndNoneGoesPastFull() {
        float[] quiet = new float[MediaBars.COUNT];
        float[] loud = new float[MediaBars.COUNT];
        MediaBars.levels(tone(3, 10), CAPTURE, quiet);
        byte[] full = tone(3, -128);
        full[7] = -128;
        MediaBars.levels(full, CAPTURE, loud);
        float q = 0f, l = 0f;
        for (int i = 0; i < quiet.length; i++) {
            q = Math.max(q, quiet[i]);
            l = Math.max(l, loud[i]);
        }
        assertTrue(l > q);
        assertTrue(l <= 1f);
    }

    @Test public void aSmallCaptureStillFillsEveryBarWithoutReadingPastIt() {
        float[] out = new float[MediaBars.COUNT];
        byte[] small = new byte[64];
        java.util.Arrays.fill(small, (byte) 40);
        MediaBars.levels(small, small.length, out);
        for (float level : out) assertTrue(level >= 0f && level <= 1f);
    }

    /** Music that keeps a band between 0.6 and 0.8 of the scale moves its bar over most of its height. */
    @Test public void aBeatMovesABarOverMostOfItsHeightAndASteadyNoiseDoesNot() {
        MediaBars.Range range = new MediaBars.Range();
        float low = 1f, high = 0f, noiseLow = 1f, noiseHigh = 0f;
        for (int capture = 0; capture < 200; capture++) {
            float[] levels = new float[MediaBars.COUNT];
            levels[0] = capture % 10 < 3 ? 0.8f : 0.6f;
            // Louder first, then held.
            levels[1] = capture < 20 ? 0.8f : capture % 2 == 0 ? 0.6f : 0.62f;
            range.spread(levels);
            for (float level : levels) assertTrue(level >= 0f && level <= 1f);
            if (capture < 100) continue;
            low = Math.min(low, levels[0]);
            high = Math.max(high, levels[0]);
            noiseLow = Math.min(noiseLow, levels[1]);
            noiseHigh = Math.max(noiseHigh, levels[1]);
        }
        assertTrue("moved " + (high - low), high - low > 0.5f);
        assertTrue("a steady sound moved " + (noiseHigh - noiseLow), noiseHigh - noiseLow < 0.15f);
        assertTrue("and stands, unlike silence: " + noiseLow, noiseLow > 0.2f);
    }

    @Test public void silenceRestsTheBarsAfterMusicToo() {
        MediaBars.Range range = new MediaBars.Range();
        float[] levels = new float[MediaBars.COUNT];
        java.util.Arrays.fill(levels, 0.7f);
        range.spread(levels);
        java.util.Arrays.fill(levels, 0f);
        range.spread(levels);
        for (float level : levels) assertEquals(0f, level, 0f);
    }

    @Test public void aBarJumpsUpAndFallsBackSlowly() {
        assertEquals(0.9f, MediaBars.ease(0.2f, 0.9f), 0f);
        float fallen = MediaBars.ease(0.9f, 0f);
        assertTrue(fallen < 0.9f && fallen > 0f);
        assertEquals(0.9f * (1f - MediaBars.FALL), fallen, 1e-6f);
    }

    @Test public void captureCadenceFollowsLazyModeAndVisibility() {
        assertEquals(20_000, MediaBars.captureRateMilliHz(false, 50_000));
        // Lazy mode asks a third of the rate, by the same stretch the stats sampler uses.
        assertEquals(20_000 / com.termux.app.chrome.LazyCadence.MULTIPLIER,
            MediaBars.captureRateMilliHz(true, 50_000));
        // Never above what the device offers, never below one a second.
        assertEquals(8_000, MediaBars.captureRateMilliHz(false, 8_000));
        assertEquals(MediaBars.MIN_RATE_MILLIHZ, MediaBars.captureRateMilliHz(true, 500));
        // Captures only while live, attached, in a visible pane and shown.
        org.junit.Assert.assertTrue(MediaBars.captures(true, true, true, true));
        org.junit.Assert.assertFalse(MediaBars.captures(false, true, true, true));
        org.junit.Assert.assertFalse(MediaBars.captures(true, false, true, true));
        org.junit.Assert.assertFalse(MediaBars.captures(true, true, false, true));
        org.junit.Assert.assertFalse(MediaBars.captures(true, true, true, false));
    }
}
