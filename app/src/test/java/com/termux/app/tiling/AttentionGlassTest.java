package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AttentionGlassTest {

    private static final float W = 120f;
    private static final float H = 32f;
    private static final float R = 12f;

    @Test
    public void perimeterOfACapsuleIsItsStraightsPlusACircle() {
        assertEquals(2f * (120f - 32f) + (float) (2 * Math.PI * 16), AttentionGlass.perimeter(W, H, 99f), 1e-3f);
    }

    @Test
    public void boundaryStartsOnTheTopEdgeAndWrapsAsALap() {
        float[] a = new float[2];
        float[] b = new float[2];
        AttentionGlass.boundaryPoint(0f, W, H, R, a);
        assertEquals(R, a[0], 1e-4f);
        assertEquals(0f, a[1], 1e-4f);
        AttentionGlass.boundaryPoint(1.25f, W, H, R, a);
        AttentionGlass.boundaryPoint(0.25f, W, H, R, b);
        assertEquals(b[0], a[0], 1e-3f);
        assertEquals(b[1], a[1], 1e-3f);
    }

    @Test
    public void rightMidIsOnTheRightEdgeMiddle() {
        float[] p = new float[2];
        AttentionGlass.boundaryPoint(AttentionGlass.rightMid(W, H, R), W, H, R, p);
        assertEquals(W, p[0], 1e-2f);
        assertEquals(H / 2f, p[1], 1e-2f);
    }

    @Test
    public void stepsAlongTheOutlineAreArcLengthTrueThroughCorners() {
        float perimeter = AttentionGlass.perimeter(W, H, R);
        float step = 0.5f;
        float[] a = new float[2];
        float[] b = new float[2];
        int n = (int) (perimeter / step);
        for (int i = 0; i < n; i++) {
            AttentionGlass.boundaryPoint(i * step / perimeter, W, H, R, a);
            AttentionGlass.boundaryPoint((i + 1) * step / perimeter, W, H, R, b);
            float d = (float) Math.hypot(b[0] - a[0], b[1] - a[1]);
            assertTrue("chord never longer than its arc: " + d, d <= step + 1e-3f);
            assertTrue("chord near its arc: " + d, d >= step * 0.97f);
            assertTrue(a[0] >= -1e-3f && a[0] <= W + 1e-3f && a[1] >= -1e-3f && a[1] <= H + 1e-3f);
        }
    }

    @Test
    public void beamRunsItsLapsAndIsDarkAtBothEnds() {
        assertEquals(0f, AttentionGlass.beamHeadLaps(0f), 1e-6f);
        assertEquals(AttentionGlass.LAPS, AttentionGlass.beamHeadLaps(1f), 1e-5f);
        float last = -1f;
        for (int i = 0; i <= 100; i++) {
            float head = AttentionGlass.beamHeadLaps(i / 100f);
            assertTrue("never goes back", head >= last);
            last = head;
        }
        assertEquals(0f, AttentionGlass.beamAlpha(0f), 0f);
        assertEquals(0f, AttentionGlass.beamAlpha(1f), 0f);
        assertEquals(1f, AttentionGlass.beamAlpha(0.5f), 1e-6f);
    }

    @Test
    public void beamLengthIsCappedOnASmallPill() {
        assertEquals(AttentionGlass.BEAM_MAX_FRACTION, AttentionGlass.beamFraction(100f, 2f), 0f);
        assertEquals(64f * 2f / 1000f, AttentionGlass.beamFraction(1000f, 2f), 1e-6f);
        assertEquals(0f, AttentionGlass.beamFraction(0f, 2f), 0f);
    }

    @Test
    public void lightSwellsThenSettlesIntoTheRestLook() {
        assertEquals(0f, AttentionGlass.swellRadius(0f), 0f);
        assertEquals(1f, AttentionGlass.swellRadius(1f), 0f);
        assertEquals(0f, AttentionGlass.glowAlpha(0f), 0f);
        assertEquals(AttentionGlass.GLOW_PEAK, AttentionGlass.glowAlpha(0.35f), 1e-5f);
        assertEquals(0f, AttentionGlass.glowAlpha(1f), 1e-6f);
        assertEquals(0f, AttentionGlass.restIn(0f), 0f);
        assertEquals(1f, AttentionGlass.restIn(1f), 0f);
    }

    @Test
    public void timeIsClampedAndTheRunEnds() {
        assertEquals(0f, AttentionGlass.progress(-5L, 1400L), 0f);
        assertEquals(0.5f, AttentionGlass.progress(700L, 1400L), 1e-6f);
        assertEquals(1f, AttentionGlass.progress(2000L, 1400L), 0f);
        assertEquals(1f, AttentionGlass.progress(10L, 0L), 0f);
        assertTrue(AttentionGlass.running(0L, 1400L));
        assertFalse(AttentionGlass.running(1400L, 1400L));
        assertFalse(AttentionGlass.running(-1L, 1400L));
    }
}
