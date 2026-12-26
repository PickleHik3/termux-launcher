package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The edge glow's fill from the finger, and the row of chevrons clear of the thumb. */
public class EdgeGlowTest {

    private static final float EPS = 1e-3f;
    private static final float EXTENT = 1000f;
    private static final float RADIUS = 60f;

    @Test
    public void theLightIsEmptyAtTheStartAndFullExactlyAtTheFire() {
        float length = EdgeGlow.outlineLength(EXTENT, RADIUS);
        float[] out = new float[2];
        EdgeGlow.span(400f, EXTENT, RADIUS, 0f, out);
        assertEquals(out[0], out[1], EPS);
        EdgeGlow.span(400f, EXTENT, RADIUS, 1f, out);
        assertEquals(0f, out[0], EPS);
        assertEquals(length, out[1], EPS);
        EdgeGlow.span(400f, EXTENT, RADIUS, 0.99f, out);
        assertTrue("not yet full a hair early", out[0] > 0f || out[1] < length);
    }

    @Test
    public void theLightGrowsFromTheFingerBothWaysAndStaysInsideTheOutline() {
        float[] a = new float[2];
        float[] b = new float[2];
        EdgeGlow.span(500f, EXTENT, RADIUS, 0.3f, a);
        EdgeGlow.span(500f, EXTENT, RADIUS, 0.6f, b);
        assertTrue(b[0] < a[0] && b[1] > a[1]);
        float at = EdgeGlow.pathOffset(500f, EXTENT, RADIUS);
        assertTrue(a[0] < at && a[1] > at);
        EdgeGlow.span(0f, EXTENT, RADIUS, 0.5f, a);
        assertEquals("a finger at the start lights one way only", 0f, a[0], EPS);
        assertTrue(a[1] > 0f);
    }

    @Test
    public void theFingersPlaceRunsAlongTheRoundedOutline() {
        float length = EdgeGlow.outlineLength(EXTENT, RADIUS);
        assertEquals(0f, EdgeGlow.pathOffset(0f, EXTENT, RADIUS), EPS);
        assertEquals(length, EdgeGlow.pathOffset(EXTENT, EXTENT, RADIUS), EPS);
        float arc = (float) Math.PI / 2f * RADIUS;
        assertEquals(arc, EdgeGlow.pathOffset(RADIUS, EXTENT, RADIUS), EPS);
        assertEquals(arc + 100f, EdgeGlow.pathOffset(RADIUS + 100f, EXTENT, RADIUS), EPS);
        assertEquals("a corner bigger than half the edge is clamped", (float) Math.PI * 50f,
            EdgeGlow.outlineLength(100f, 500f), EPS);
    }

    @Test
    public void theRowStandsAtTheMiddleUnlessTheFingerIsNearAndThenOnTheFarSideOfIt() {
        float avoid = 72f;
        assertEquals(500f, EdgeChevrons.rowCentre(500f, 100f, avoid, 0f, 1000f), EPS);
        assertEquals("a finger far from the middle leaves the row there", 500f,
            EdgeChevrons.rowCentre(500f, 300f, avoid, 0f, 1000f), EPS);
        assertEquals(480f + avoid, EdgeChevrons.rowCentre(500f, 480f, avoid, 0f, 1000f), EPS);
        assertEquals("below the middle: the row goes above the finger", 520f - avoid,
            EdgeChevrons.rowCentre(500f, 520f, avoid, 0f, 1000f), EPS);
        assertEquals("no room on that side: the other one", 40f - avoid,
            EdgeChevrons.rowCentre(50f, 40f, avoid, -100f, 100f), EPS);
        assertEquals("never outside its range", 0f, EdgeChevrons.rowCentre(5f, 3f, avoid, 0f, 10f), EPS);
    }

    @Test
    public void theChevronsLightOneAfterAnotherFromProgressAlone() {
        assertEquals(0, EdgeChevrons.rowAlpha(0, 0f));
        assertEquals(255, EdgeChevrons.rowAlpha(0, 1f / 3f));
        assertEquals(0, EdgeChevrons.rowAlpha(1, 1f / 3f));
        assertTrue(EdgeChevrons.rowAlpha(1, 0.5f) > 0);
        assertTrue(EdgeChevrons.rowAlpha(2, 0.5f) == 0);
        for (int i = 0; i < EdgeChevrons.ROW_COUNT; i++) assertEquals(255, EdgeChevrons.rowAlpha(i, 1f));
        assertTrue("readable at a glance", EdgeChevrons.ROW_SIZE_DP >= 20f && EdgeChevrons.ROW_SIZE_DP <= 24f);
    }
}
