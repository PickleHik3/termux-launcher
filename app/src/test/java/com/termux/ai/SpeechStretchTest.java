package com.termux.ai;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** Speech at another speed: as long as asked for, at the same pitch, without clicks, whatever pieces it comes in. */
public class SpeechStretchTest {
    private static final int RATE = 24_000;

    /** Two seconds of a voice-like tone: 140 Hz with overtones. */
    private static float[] tone() {
        float[] out = new float[2 * RATE];
        for (int i = 0; i < out.length; i++) {
            double t = 2 * Math.PI * 140 * i / RATE;
            out[i] = (float) (0.3 * Math.sin(t) + 0.15 * Math.sin(2 * t + 1) + 0.08 * Math.sin(5 * t + 2));
        }
        return out;
    }

    private static float[] stretch(float[] input, float speed, int piece) {
        SpeechStretch stretch = new SpeechStretch(RATE, speed);
        float[] out = new float[0];
        for (int at = 0; at < input.length; at += piece) {
            out = join(out, stretch.feed(Arrays.copyOfRange(input, at, Math.min(input.length, at + piece))));
        }
        return join(out, stretch.finish());
    }

    private static float[] join(float[] a, float[] b) {
        float[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    /** The pitch between 100 and 400 Hz in the middle of {@code audio}, which has to repeat itself nearly exactly at it. */
    private static double pitch(float[] audio) {
        int from = audio.length / 3, best = 0;
        double bestLikeness = 0;
        for (int lag = RATE / 400; lag <= RATE / 100; lag++) {
            double product = 0, here = 0, there = 0;
            for (int i = 0; i < 4_000; i++) {
                float a = audio[from + i], b = audio[from + i + lag];
                product += a * b;
                here += a * a;
                there += b * b;
            }
            double likeness = product / Math.sqrt(here * there);
            if (likeness > bestLikeness) {
                bestLikeness = likeness;
                best = lag;
            }
        }
        assertTrue("repeats itself only " + bestLikeness, bestLikeness > 0.97);
        return RATE / (double) best;
    }

    @Test
    public void itLastsAsLongAsAskedAndKeepsItsPitch() {
        float[] tone = tone();
        for (float speed : new float[] {0.5f, 0.75f, 1.25f, 1.5f, 2f}) {
            float[] out = stretch(tone, speed, 1920);
            assertEquals("speed " + speed, tone.length / speed, out.length, 1);
            assertEquals("speed " + speed, 140, pitch(out), 3);
        }
    }

    @Test
    public void thePiecesMeetWithoutAClick() {
        float[] tone = tone();
        float step = largestStep(tone, 0, tone.length);
        for (float speed : new float[] {0.5f, 1.25f, 2f}) {
            float[] out = stretch(tone, speed, 1920);
            // The last pieces fade into the silence after the end.
            assertTrue("speed " + speed, largestStep(out, 0, out.length - 1_500) < 1.3f * step);
        }
    }

    private static float largestStep(float[] audio, int from, int to) {
        float largest = 0f;
        for (int i = from + 1; i < to; i++) largest = Math.max(largest, Math.abs(audio[i] - audio[i - 1]));
        return largest;
    }

    @Test
    public void howTheAudioArrivesDoesNotChangeIt() {
        float[] tone = tone();
        assertArrayEquals(stretch(tone, 1.5f, tone.length), stretch(tone, 1.5f, 700), 0f);
    }

    @Test
    public void itComesOutWhileMoreIsStillGoingIn() {
        SpeechStretch stretch = new SpeechStretch(RATE, 2f);
        float[] tone = tone();
        int out = 0;
        for (int at = 0; at + 1920 <= tone.length; at += 1920) out += stretch.feed(Arrays.copyOfRange(tone, at, at + 1920)).length;
        assertTrue(out > tone.length / 2 - RATE / 10);
    }

    @Test
    public void theVoicesOwnPaceIsLeftAlone() {
        float[] tone = tone();
        SpeechStretch stretch = new SpeechStretch(RATE, 1f);
        assertSame(tone, stretch.feed(tone));
        assertEquals(0, stretch.finish().length);
    }

    @Test
    public void aWordShorterThanAPieceStillComesOut() {
        float[] blip = Arrays.copyOf(tone(), 500);
        assertEquals(250, stretch(blip, 2f, 500).length);
        assertEquals(1_000, stretch(blip, 0.5f, 500).length);
        assertEquals(0, stretch(new float[0], 2f, 1).length);
    }
}
