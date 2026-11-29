package com.termux.app.launcher.icon;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AppDeckGeometryTest {

    @Test
    public void diameterIs34dpAtEveryDensity() {
        assertEquals(34, AppDeckGeometry.diameterPx(1f));
        assertEquals(102, AppDeckGeometry.diameterPx(3f));
        assertEquals(51, AppDeckGeometry.reflectionHeightPx(102));
    }

    @Test
    public void massIsAlphaWeightedCoverage() {
        int[] half = {0xFF000000, 0xFF000000, 0, 0};
        assertEquals(0.5f, AppDeckGeometry.massOf(half, 4), 1e-4f);
        assertEquals(0f, AppDeckGeometry.massOf(new int[4], 4), 0f);
        assertEquals(0f, AppDeckGeometry.massOf(half, 0), 0f);
    }

    @Test
    public void denseMarkSitsSmallerThanSimpleGlyph() {
        float dense = AppDeckGeometry.opticalScale(0.60f, 0.6f);
        float simple = AppDeckGeometry.opticalScale(0.10f, 0.6f);
        assertTrue(dense < simple);
        assertEquals(AppDeckGeometry.OPTICAL_MIN, dense, 1e-4f);
        assertEquals(AppDeckGeometry.OPTICAL_MAX, simple, 1e-4f);
    }

    @Test
    public void averageMassKeepsAuthoredSizeAndClampHolds() {
        assertEquals(1f, AppDeckGeometry.opticalScale(AppDeckGeometry.TARGET_MASS, 0.5f), 1e-4f);
        for (float mass = 0.01f; mass <= 1f; mass += 0.05f) {
            float s = AppDeckGeometry.opticalScale(mass, 0.5f);
            assertTrue(s >= AppDeckGeometry.OPTICAL_MIN - 1e-4f && s <= AppDeckGeometry.OPTICAL_MAX + 1e-4f);
        }
    }

    @Test
    public void contentBeyondSafeZoneIsBroughtInside() {
        float s = AppDeckGeometry.opticalScale(0.1f, 0.95f);
        assertEquals(AppDeckGeometry.SAFE_ZONE / 0.95f, s, 1e-4f);
        assertTrue(0.95f * s <= AppDeckGeometry.SAFE_ZONE + 1e-4f);
    }

    @Test
    public void unknownMeasurementIsAuthoredSize() {
        assertEquals(1f, AppDeckGeometry.opticalScale(0f, 0f), 0f);
    }

    @Test
    public void fadeRunsFromOneToZeroAndNeverRises() {
        assertEquals(1f, AppDeckGeometry.fade(0f), 1e-6f);
        assertEquals(0f, AppDeckGeometry.fade(1f), 1e-6f);
        float prev = 1f;
        for (float t = 0f; t <= 1f; t += 0.05f) {
            float f = AppDeckGeometry.fade(t);
            assertTrue(f <= prev + 1e-6f);
            prev = f;
        }
    }

    @Test
    public void beadAnchorIsOnTheUpperRightEdge() {
        float[] a = new float[2];
        AppDeckGeometry.beadAnchor(102, a);
        float dx = a[0] - 51f;
        float dy = 51f - a[1];
        assertEquals(51f, (float) Math.hypot(dx, dy), 1e-3f);
        assertTrue(dx > 0 && dy > 0);
        assertEquals(dx, dy, 1e-3f);
    }

    @Test
    public void beadReflectionCentreLiesInsideTheFootprint() {
        float[] f = new float[4];
        float[] c = new float[2];
        AppDeckGeometry.reflectionFootprint(102, 3f, f);
        AppDeckGeometry.beadReflectionCentre(102, 3f, c);
        assertEquals(108f, f[1], 0f);
        assertEquals(159f, f[3], 0f);
        assertTrue(c[0] >= f[0] && c[0] <= f[2]);
        assertTrue(c[1] >= f[1] && c[1] <= f[3]);
    }

    @Test
    public void bytesPerAppAt3xIsIconPlusHalfHeightMirror() {
        assertEquals(62424, AppDeckArtCache.bytesPerApp(3f));
    }
}
