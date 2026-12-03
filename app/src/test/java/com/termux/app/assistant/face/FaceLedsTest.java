package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class FaceLedsTest {
    private static final float EPS = 1e-5f;

    @Test
    public void riseHalvesTheGapInTwentyFourMilliseconds() {
        float[] a = {0f};
        float[] w = {0f};
        FaceLeds.respond(a, w, new float[] {1f}, new float[] {1f}, FaceLeds.RISE_HALF_LIFE);
        assertEquals(.5f, a[0], EPS);
        assertEquals(.5f, w[0], EPS);
    }

    @Test
    public void fallHalvesTheGapInSeventyFourMilliseconds() {
        float[] a = {1f};
        float[] w = {.8f};
        FaceLeds.respond(a, w, new float[] {0f}, new float[] {0f}, FaceLeds.FALL_HALF_LIFE);
        assertEquals(.5f, a[0], EPS);
        assertEquals(.4f, w[0], EPS);
    }

    @Test
    public void stepsComposeLikeOneBigStep() {
        float[] a = {0f};
        float[] w = {0f};
        float[] one = {1f};
        for (int i = 0; i < 6; i++) FaceLeds.respond(a, w, one, one, .004);
        float[] b = {0f};
        float[] bw = {0f};
        FaceLeds.respond(b, bw, one, one, .024);
        assertEquals(b[0], a[0], EPS);
    }

    @Test
    public void overfullCellScalesToOneKeepingHue() {
        float[] a = {.9f, .3f};
        float[] w = {.6f, .2f};
        FaceLeds.clamp(a, w);
        assertEquals(1f, a[0] + w[0], EPS);
        assertEquals(.9f / .6f, a[0] / w[0], EPS);
        assertEquals(.3f, a[1], EPS);
        assertEquals(.2f, w[1], EPS);
    }
}
