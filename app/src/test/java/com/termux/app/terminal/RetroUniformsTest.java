package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RetroUniformsTest {

    private static final float DENSITY = 2.75f;
    private static final float PERIOD = RetroVeil.periodPx(PaneRetroStyle.CRT, DENSITY);

    /** Where in the period the shader puts local coordinate {@code local}: {@code (p + uOrigin) mod P}. */
    private static float shaderRow(float local, float phase) {
        return RetroUniforms.phase(local + phase, PERIOD);
    }

    /** Two places in the period are the same row when they are close, across the wrap too. */
    private static void assertSameRow(String message, float expected, float actual) {
        float d = Math.abs(expected - actual);
        assertTrue(message + ": " + expected + " vs " + actual, Math.min(d, PERIOD - d) < 1e-2f);
    }

    @Test public void phaseIsAlwaysInsideOnePeriod() {
        for (float origin : new float[] {0f, 1f, 8.25f, 8.2499f, 1999f, -1f, -8.25f, -700.3f}) {
            float phase = RetroUniforms.phase(origin, PERIOD);
            assertTrue(origin + " -> " + phase, phase >= 0f && phase < PERIOD);
        }
        assertEquals(0f, RetroUniforms.phase(5f, 0f), 0f);
        assertEquals(0f, RetroUniforms.phase(Float.NaN, PERIOD), 0f);
    }

    @Test public void everySurfaceDrawsTheScreensRowsWhereverItStands() {
        // The status bar at the top, a pane under it, the dock and a keyboard lifted mid-travel:
        // the same window row lands on the same place in the period on each of them.
        float[] tops = {0f, 263f, 1789f, 1990.6f, -12f};
        for (float windowRow = 0f; windowRow < 2400f; windowRow += 37.3f) {
            float expected = RetroUniforms.phase(windowRow, PERIOD);
            for (float top : tops) {
                RetroUniforms u = new RetroUniforms().place(1080f, 300f, 0f, top, 1f, 1f, DENSITY, PERIOD, 1f);
                assertSameRow("row " + windowRow + " on a view at " + top,
                    expected, shaderRow(windowRow - top, u.phaseY));
            }
        }
    }

    @Test public void aScaledFrameKeepsTheScreensRows() {
        // The Appearance editor scales every surface by one factor: the lines stay the screen's,
        // so a scaled pane keeps the rows of the unscaled layer over it.
        float scale = 0.76f;
        float[] windowTops = {40f, 40f + 263f * scale, 40f + 1789f * scale};
        for (float windowRow = 50f; windowRow < 1800f; windowRow += 11.1f) {
            float expected = RetroUniforms.phase(windowRow, PERIOD);
            for (float top : windowTops) {
                if (windowRow < top) continue;
                RetroUniforms u = new RetroUniforms().place(1080f, 300f, 0f, top, scale, scale, DENSITY, PERIOD, 1f);
                float local = (windowRow - top) / scale;
                assertSameRow("row " + windowRow + " on a view at " + top, expected,
                    shaderRow(local * u.scaleY, u.phaseY));
            }
        }
    }

    @Test public void theCardRadiusNeverPassesHalfItsShorterSide() {
        RetroUniforms u = new RetroUniforms().place(200f, 40f, 0f, 0f, 1f, 1f, DENSITY, PERIOD, 1f)
            .card(0f, 0f, 200f, 40f, 64f, 40f);
        assertEquals(20f, u.radius, 0f);
        assertEquals(0f, RetroUniforms.cappedRadius(-3f, 100f, 100f), 0f);
        assertEquals(0f, RetroUniforms.cappedRadius(8f, 0f, 100f), 0f);
        assertEquals(8f, RetroUniforms.cappedRadius(8f, 100f, 100f), 0f);
    }

    @Test public void aStillViewComparesEqualAndAMovedOneDoesNot() {
        RetroUniforms a = new RetroUniforms().place(1080f, 300f, 0f, 1789f, 1f, 1f, DENSITY, PERIOD, 1f);
        RetroUniforms b = new RetroUniforms();
        b.copyFrom(a);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        b.place(1080f, 300f, 0f, 1790f, 1f, 1f, DENSITY, PERIOD, 1f);
        assertNotEquals(a, b);
        // A move by whole periods keeps every row where it was: nothing to redraw.
        b.place(1080f, 300f, 0f, 1789f + 4f * PERIOD, 1f, 1f, DENSITY, PERIOD, 1f);
        assertSameRow("whole periods", a.phaseY, b.phaseY);
    }

    /** Whatever a slider, a switch or an event moves is a new picture; a fresh place has none of it. */
    @Test public void everyPartOfThePictureCountsInEquality() {
        java.util.List<java.util.function.Consumer<RetroUniforms>> parts = java.util.Arrays.asList(
            u -> u.card(0f, 0f, 1080f, 200f, 0f, 300f),
            u -> u.card(0f, 0f, 1080f, 300f, 9f, 300f),
            u -> u.card(0f, 0f, 1080f, 300f, 0f, 400f),
            u -> u.tuning(1.8f, 0f),
            u -> u.tuning(1f, 0.1f),
            u -> u.open(true, false, false, false),
            u -> u.open(false, true, false, false),
            u -> u.open(false, false, true, false),
            u -> u.open(false, false, false, true),
            u -> u.picture(true, 0f, false),
            u -> u.picture(false, 1f, false),
            u -> u.picture(false, 0f, true),
            u -> u.event(PaneScreenEvent.Kind.BELL_TEAR.id, 0.25f, 0.75f),
            u -> u.ambient(PaneAmbient.FLICKER_MAX, 12.5f));
        RetroUniforms plain = plain();
        for (java.util.function.Consumer<RetroUniforms> part : parts) {
            RetroUniforms a = plain();
            part.accept(a);
            assertNotEquals(plain, a);
            RetroUniforms copy = new RetroUniforms();
            copy.copyFrom(a);
            assertEquals(a, copy);
            assertEquals(a.hashCode(), copy.hashCode());
            a.place(1080f, 300f, 0f, 0f, 1f, 1f, DENSITY, PERIOD, 1f);
            assertEquals("placed again, nothing is left of it", plain, a);
        }
        assertNotEquals("how much of the veil is over it", plain,
            new RetroUniforms().place(1080f, 300f, 0f, 0f, 1f, 1f, DENSITY, PERIOD, 0.5f));
    }

    private static RetroUniforms plain() {
        return new RetroUniforms().place(1080f, 300f, 0f, 0f, 1f, 1f, DENSITY, PERIOD, 1f);
    }

    /** Sideways, a full-screen pane's ground goes on beside the camera and under the gesture bar. */
    @Test
    public void onlyAnEdgeAtTheSystemsOwnStripIsRunPast() {
        assertTrue("the camera's strip", RetroUniforms.runsPast(136f, 136, 21f));
        assertTrue("a sliver clear of the gesture bar", RetroUniforms.runsPast(68f, 63, 21f));
        assertFalse("the Dock stands there", RetroUniforms.runsPast(400f, 136, 21f));
        assertFalse("the window's own edge", RetroUniforms.runsPast(0f, 0, 21f));
        assertTrue("the keyboard, a little below", RetroUniforms.runsPastBottom(480f, 63, 21f, false));
        assertFalse("the Dock's row", RetroUniforms.runsPastBottom(480f, 63, 21f, true));
    }
}
