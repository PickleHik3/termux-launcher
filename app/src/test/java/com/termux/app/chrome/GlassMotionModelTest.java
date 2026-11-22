package com.termux.app.chrome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * The motion-model experiment (debug.tl.glass_motion): the choice's spring, the room's key light
 * for a slab rect, and that rigid and settle lag as they should and come to rest asking nothing.
 */
public class GlassMotionModelTest {

    private static final float DENSITY = 2.625f;
    private static final long FRAME_MS = 11L;
    /** A pong-sized window, px. */
    private static final float WINDOW_W = 1080f, WINDOW_H = 2400f;

    private static final class CountingGate implements GlassMotionLight.Gate {
        int asked;

        @Override public float multiplier() {
            asked++;
            return 1f;
        }
    }

    // ------------------------------------------------------------------------------ the choice

    @Test
    public void unsetOrUnknownIsTheShippedSpring() {
        assertSame(GlassMotionModel.SPRING, GlassMotionModel.parse(null));
        assertSame(GlassMotionModel.SPRING, GlassMotionModel.parse(""));
        assertSame(GlassMotionModel.SPRING, GlassMotionModel.parse("spring"));
        assertSame(GlassMotionModel.SPRING, GlassMotionModel.parse("wobbly"));
        assertSame(GlassMotionModel.RIGID, GlassMotionModel.parse("rigid"));
        assertSame(GlassMotionModel.SETTLE, GlassMotionModel.parse("settle"));
    }

    @Test
    public void eachModelCarriesItsSpring() {
        GlassMotionModel spring = GlassMotionModel.SPRING;
        assertTrue(spring.hasSpring());
        assertEquals(GlassMotionLight.LAG_HZ, spring.hz, 0f);
        assertEquals(GlassMotionLight.DAMPING, spring.damping, 0f);
        assertEquals(GlassMotionLight.LAG_MAX_DP, spring.maxLagDp, 0f);
        assertFalse(spring.roomLight);

        assertFalse(GlassMotionModel.RIGID.hasSpring());
        assertTrue(GlassMotionModel.RIGID.roomLight);

        GlassMotionModel settle = GlassMotionModel.SETTLE;
        assertTrue(settle.hasSpring());
        assertEquals(8f, settle.hz, 0f);
        assertEquals(0.8f, settle.damping, 0f);
        assertTrue(settle.maxLagDp <= 6f);
        assertTrue(settle.roomLight);
    }

    // ------------------------------------------------------------------------- the room's light

    @Test
    public void aSlabInTheMiddleOfTheWindowSeesTheShippedKeyLight() {
        float[] key = new float[2];
        GlassMotionModel.roomKeyLight(WINDOW_W / 2f, WINDOW_H / 2f, WINDOW_W, WINDOW_H, DENSITY, key);
        assertEquals(GlassRefraction.KEY_LIGHT_X, key[0], 1e-3f);
        assertEquals(GlassRefraction.KEY_LIGHT_Y, key[1], 1e-3f);
    }

    @Test
    public void theLightStaysInTheRoomAsTheSlabSlides() {
        float[] middle = new float[2];
        float[] right = new float[2];
        float[] left = new float[2];
        float cy = WINDOW_H / 2f;
        GlassMotionModel.roomKeyLight(WINDOW_W / 2f, cy, WINDOW_W, WINDOW_H, DENSITY, middle);
        GlassMotionModel.roomKeyLight(WINDOW_W * 1.5f, cy, WINDOW_W, WINDOW_H, DENSITY, right);
        GlassMotionModel.roomKeyLight(-WINDOW_W * 0.5f, cy, WINDOW_W, WINDOW_H, DENSITY, left);
        // A slab a page to the right has the light further to its left; a page to the left, less.
        assertTrue(right[0] < middle[0]);
        assertTrue(left[0] > middle[0]);
        for (float[] k : new float[][] {middle, right, left}) {
            assertEquals(1f, (float) Math.hypot(k[0], k[1]), 1e-4f);
            assertTrue("the light stays above", k[1] < 0f);
        }
        // A page's slide turns it by a clear, bounded angle: the highlight slides, never flips.
        double turn = Math.toDegrees(Math.acos(right[0] * middle[0] + right[1] * middle[1]));
        assertTrue("turn " + turn, turn > 10.0 && turn < 60.0);
    }

    @Test
    public void theRoomLightTurnsWithATiltAsTheShippedOneDoes() {
        float[] fixed = new float[2];
        float[] room = new float[2];
        GlassRefraction.keyLight(0.1f, 0f, 0f, 0f, DENSITY, fixed);
        GlassRefraction.keyLight(GlassRefraction.KEY_LIGHT_X, GlassRefraction.KEY_LIGHT_Y,
            0.1f, 0f, 0f, 0f, DENSITY, room);
        assertEquals(fixed[0], room[0], 0f);
        assertEquals(fixed[1], room[1], 0f);
    }

    // ------------------------------------------------------------------------------- the lag

    private static long slide(GlassMotionLight light, long now, float dpPerSecond, int frames,
                              float[] maxLagDp) {
        float pxPerFrame = dpPerSecond * DENSITY * FRAME_MS / 1000f;
        for (int i = 0; i <= frames; i++, now += FRAME_MS) {
            float x = i * pxPerFrame;
            light.onDraw(now, x, 100f, x + 400f, 700f);
            maxLagDp[0] = Math.max(maxLagDp[0], Math.abs(light.lagXPx() / DENSITY));
        }
        return now;
    }

    @Test
    public void rigidNeverLagsNeverAsksTheGateAndAsksForNoFrames() {
        CountingGate gate = new CountingGate();
        GlassMotionLight light = new GlassMotionLight(DENSITY, gate);
        light.setModel(GlassMotionModel.RIGID);
        float[] max = new float[1];
        float pxPerFrame = 2500f * DENSITY * FRAME_MS / 1000f;
        long now = 1000L;
        for (int i = 0; i <= 30; i++, now += FRAME_MS) {
            float x = i * pxPerFrame;
            assertFalse(light.onDraw(now, x, 100f, x + 400f, 700f));
        }
        assertEquals(0f, light.lagXPx(), 0f);
        assertEquals(0f, light.lagYPx(), 0f);
        assertEquals(0, gate.asked);
        assertEquals(0f, max[0], 0f);
    }

    @Test
    public void settleStaysWithinAFewDpAndComesToExactRest() {
        GlassMotionLight light = new GlassMotionLight(DENSITY, new CountingGate());
        light.setModel(GlassMotionModel.SETTLE);
        float[] max = new float[1];
        long now = slide(light, 1000L, 2500f, 30, max);
        assertTrue("some weight", max[0] > 0.5f);
        assertTrue("held to a few dp: " + max[0], max[0] <= GlassMotionModel.SETTLE.maxLagDp + 1e-3f);
        float x = 30 * 2500f * DENSITY * FRAME_MS / 1000f;
        boolean asked = true;
        int frames = 0;
        for (; frames < 60 && asked; frames++, now += FRAME_MS) {
            asked = light.onDraw(now, x, 100f, x + 400f, 700f);
        }
        assertFalse(asked);
        assertTrue("a short settle: " + frames, frames < 30);
        assertEquals(0f, light.lagXPx(), 0f);
        assertEquals(0f, light.lagYPx(), 0f);
    }

    @Test
    public void aModelChangeWaitsForRest() {
        GlassMotionLight light = new GlassMotionLight(DENSITY, new CountingGate());
        float[] max = new float[1];
        slide(light, 1000L, 2500f, 10, max);
        assertTrue(light.isMoving());
        light.setModel(GlassMotionModel.RIGID);
        // Mid-settle the spring keeps its lag; the rigid model takes over only at rest.
        assertTrue(Math.abs(light.lagXPx()) > 0f);
        light.reset();
        light.setModel(GlassMotionModel.RIGID);
        assertFalse(light.onDraw(5000L, 0f, 100f, 400f, 700f));
        assertFalse(light.onDraw(5000L + FRAME_MS, 50f, 100f, 450f, 700f));
        assertEquals(0f, light.lagXPx(), 0f);
    }
}
