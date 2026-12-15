package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Smoothing, the dead zone, recentring, the clamp and stillness of Wallpaper tilt's filter. */
public class WallpaperTiltFilterTest {

    private static final long STEP_MS = 20L;

    /** Feeds {@code x} for {@code ms}, returns the clock after. */
    private static long feed(WallpaperTiltFilter f, float x, float y, long from, long ms) {
        long t = from;
        for (; t < from + ms; t += STEP_MS) f.update(x, y, t);
        return t;
    }

    @Test public void startsAtZeroWherePhoneIsHeld() {
        WallpaperTiltFilter f = new WallpaperTiltFilter();
        f.update(0.4f, -0.3f, 0L);
        assertEquals(0f, f.x(), 0f);
        assertEquals(0f, f.y(), 0f);
    }

    @Test public void steadyHandJitterStaysInTheDeadZone() {
        WallpaperTiltFilter f = new WallpaperTiltFilter();
        long t = 0;
        for (int i = 0; i < 300; i++, t += STEP_MS) {
            f.update(0.1f + (i % 2 == 0 ? 0.01f : -0.01f), 0f, t);
            assertEquals(0f, f.x(), 0f);
        }
    }

    @Test public void aRealTiltMovesTheOutputWithoutAStep() {
        WallpaperTiltFilter f = new WallpaperTiltFilter();
        long t = feed(f, 0f, 0f, 0, 200);
        f.update(0.2f, 0f, t);
        assertTrue("a single event does not jump", f.x() < 0.2f);
        feed(f, 0.2f, 0f, t + STEP_MS, 400);
        assertTrue(f.x() > 0.2f);
        assertTrue(f.x() < 1f);
    }

    @Test public void tiltTheOtherWayIsNegative() {
        WallpaperTiltFilter f = new WallpaperTiltFilter();
        long t = feed(f, 0f, 0f, 0, 200);
        feed(f, 0f, -0.2f, t, 400);
        assertTrue(f.y() < -0.2f);
    }

    @Test public void outputIsHeldToOne() {
        WallpaperTiltFilter f = new WallpaperTiltFilter();
        long t = feed(f, 0f, 0f, 0, 200);
        feed(f, 5f, -5f, t, 600);
        assertEquals(1f, f.x(), 0f);
        assertEquals(-1f, f.y(), 0f);
    }

    @Test public void notANumberIsRest() {
        WallpaperTiltFilter f = new WallpaperTiltFilter();
        long t = feed(f, 0f, 0f, 0, 200);
        f.update(Float.NaN, Float.POSITIVE_INFINITY, t);
        assertEquals(0f, f.x(), 0f);
    }

    @Test public void aHeldAngleRecentresToZero() {
        WallpaperTiltFilter f = new WallpaperTiltFilter();
        long t = feed(f, 0f, 0f, 0, 200);
        t = feed(f, 0.3f, 0f, t, 400);
        assertTrue(f.x() > 0.3f);
        feed(f, 0.3f, 0f, t, 12000);
        assertEquals(0f, f.x(), 0f);
    }

    @Test public void stillAfterTheTimeoutAndNotBefore() {
        WallpaperTiltFilter f = new WallpaperTiltFilter();
        long t = feed(f, 0f, 0f, 0, 1000);
        assertFalse(f.still(t));
        t = feed(f, 0f, 0f, t, WallpaperTiltFilter.STILL_AFTER_MS);
        assertTrue(f.still(t));
    }

    @Test public void movementRestartsTheStillnessClock() {
        WallpaperTiltFilter f = new WallpaperTiltFilter();
        long t = feed(f, 0f, 0f, 0, 4000);
        t = feed(f, 0.3f, 0f, t, 1000);
        assertFalse(f.still(t));
    }

    @Test public void resetForgetsEverything() {
        WallpaperTiltFilter f = new WallpaperTiltFilter();
        long t = feed(f, 0f, 0f, 0, 6000);
        assertTrue(f.still(t));
        f.reset();
        assertFalse(f.still(t));
    }
}
