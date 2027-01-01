package com.termux.ai;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** TinyASR's log-mel front end against the reference's numbers ({@code tinyasr/gen_fixture.py}). */
public class TinyAsrFeaturesTest {
    private static final int FRAMES = 103;

    @Test
    public void framesOfTheFixtureSignalMatchTheReference() throws Exception {
        float[] expected = WhisperMelTest.readFloats("tinyasr/features_103x80.f32", FRAMES * TinyAsrFeatures.BINS);
        float[] actual = new float[FRAMES * TinyAsrFeatures.BINS];
        new TinyAsrFeatures().write(Arrays.copyOf(ParakeetFeaturesTest.fixtureSignal(), 20000), FRAMES, actual);
        double worst = 0;
        for (int i = 0; i < expected.length; i++) worst = Math.max(worst, Math.abs(expected[i] - actual[i]));
        assertTrue("log-mel max abs error " + worst, worst < 0.02);
    }

    @Test
    public void afterTheSoundComesSilence() {
        float[] out = new float[20 * TinyAsrFeatures.BINS];
        new TinyAsrFeatures().write(new float[TinyAsrFeatures.HOP], 20, out);
        for (float value : out) assertEquals(TinyAsrFeatures.SILENCE, value, 1e-4f);
    }

    @Test
    public void framesCoverTheSoundAndTheSilenceAfterItInWholeSteps() {
        // The reference pads the sound to (length + 80) / 160 frames, 16 to a step and 7 more.
        for (int samples : new int[] {0, 1600, 16000, 48000, 19 * 16000}) {
            int frames = TinyAsrSttRuntime.frames(samples);
            assertEquals(7, frames % 16);
            assertTrue(frames * 160 >= samples + 12800 - 160 && frames * 160 < samples + 12800 + 2560 + 160);
        }
        assertTrue("19 s and its silence fit the 20 s window", (TinyAsrSttRuntime.frames(19 * 16000) - 7) / 2 <= 1000);
    }
}
