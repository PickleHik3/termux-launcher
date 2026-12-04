package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FocusHaloTest {

    private static final int ACCENT = 0xFF3366CC;

    @Test public void itReachesAFewDpPastTheOutline() {
        assertEquals(2.625f * FocusHalo.RINGS * FocusHalo.RING_DP, FocusHalo.reachPx(2.625f), 1e-4f);
        assertTrue("a few dp, not a glow across the gap", FocusHalo.RINGS * FocusHalo.RING_DP <= 4f);
        assertEquals("never thinner than a pixel a ring", 1f, FocusHalo.ringPx(0.5f), 0f);
    }

    @Test public void theRingsLieSideBySideOutward() {
        float ring = 3f;
        for (int r = 0; r < FocusHalo.RINGS; r++) {
            float inner = FocusHalo.ringOutsetPx(r, ring) - ring / 2f;
            assertEquals("ring " + r + " starts where the last ends", r * ring, inner, 1e-4f);
        }
    }

    @Test public void eachRingFollowsTheRoundedOutlineAtItsDistance() {
        assertEquals(24f + 1.5f, FocusHalo.ringRadiusPx(24f, 0, 3f), 1e-4f);
        assertEquals(24f + 10.5f, FocusHalo.ringRadiusPx(24f, 3, 3f), 1e-4f);
        // A square corner's outset rounds by the distance alone, as an offset outline does.
        assertEquals(4.5f, FocusHalo.ringRadiusPx(0f, 1, 3f), 1e-4f);
        // A small 4 dp tile keeps the same gap round its corner.
        assertEquals(4f * 2.625f + 1.5f, FocusHalo.ringRadiusPx(4f * 2.625f, 0, 3f), 1e-4f);
    }

    @Test public void itIsFaintAndFadesOutward() {
        int previous = 256;
        for (int r = 0; r < FocusHalo.RINGS; r++) {
            int a = FocusHalo.ringAlpha(r, 1f, 1f);
            assertTrue("fades outward at ring " + r, a < previous);
            previous = a;
        }
        assertEquals(FocusHalo.PEAK_ALPHA, FocusHalo.ringAlpha(0, 1f, 1f));
        assertTrue("faint: light catching the edge, not a neon line", FocusHalo.PEAK_ALPHA <= 0x40);
        assertEquals(0, FocusHalo.ringAlpha(FocusHalo.RINGS, 1f, 1f));
    }

    @Test public void itFollowsTheCueAndTheWindowsFade() {
        assertEquals(Math.round(FocusHalo.PEAK_ALPHA * FocusGlow.QUIET), FocusHalo.ringAlpha(0, FocusGlow.QUIET, 1f));
        assertEquals(Math.round(FocusHalo.PEAK_ALPHA * 0.5f), FocusHalo.ringAlpha(0, 1f, 0.5f));
        assertEquals(0, FocusHalo.ringAlpha(0, 0f, 1f));
        int c = FocusHalo.ringColour(ACCENT, 0, 1f, 1f);
        assertEquals(ACCENT & 0xFFFFFF, c & 0xFFFFFF);
        assertEquals(FocusHalo.PEAK_ALPHA, c >>> 24);
    }

    @Test public void itShowsWhereTheCueShowsAndNeverOnAFloatsContent() {
        assertEquals(1f, FocusHalo.strength(false, true, true, false), 0f);
        assertEquals(FocusGlow.QUIET, FocusHalo.strength(false, true, false, true), 0f);
        assertEquals("a lone window without the rim", 0f, FocusHalo.strength(false, true, false, false), 0f);
        assertEquals("not focused", 0f, FocusHalo.strength(false, false, true, true), 0f);
        assertEquals("a Float's content", 0f, FocusHalo.strength(true, true, true, true), 0f);
    }
}
