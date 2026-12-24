package com.termux.app.dock;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The Dock's sizes: the presets, the curves the icon follows and the side gap each style keeps. */
public class DockLayoutPolicyTest {

    /** A 440 dpi phone. */
    private static final float DENSITY = 2.75f;

    @Test
    public void horizontalInset_isInertWhileDockedAndVerbatimWhileFloating() {
        // Docked is flush with the screen edges, so the side gap does nothing at any configured
        // value - it no longer spends the 10dp default and then starts moving past that.
        assertEquals(0, DockLayoutPolicy.surfaceHorizontalInsetPx(10, false, DENSITY));
        assertEquals(0, DockLayoutPolicy.surfaceHorizontalInsetPx(0, false, DENSITY));
        assertEquals(0, DockLayoutPolicy.surfaceHorizontalInsetPx(24, false, DENSITY));
        assertEquals(0, DockLayoutPolicy.surfaceHorizontalInsetPx(96, false, DENSITY));
        // A capsule keeps its configured inset as-is, clamped to the 48dp ceiling.
        assertEquals(28, DockLayoutPolicy.surfaceHorizontalInsetPx(10, true, DENSITY));
        assertEquals(66, DockLayoutPolicy.surfaceHorizontalInsetPx(24, true, DENSITY));
        assertEquals(132, DockLayoutPolicy.surfaceHorizontalInsetPx(96, true, DENSITY));
    }

    @Test
    public void sizeProgress_normalizesThePresetWindowAndShiftsForTheDefaultDock() {
        assertEquals(0f, DockLayoutPolicy.sizeProgress(1.45f), 0f);
        assertEquals(0f, DockLayoutPolicy.sizeProgress(0.5f), 0f);
        assertEquals(0.27f, DockLayoutPolicy.sizeProgress(1.72f), 0.000001f);
        assertEquals(1f, DockLayoutPolicy.sizeProgress(2.45f), 0f);
        // Past the window it runs on to the top of the stored range, 3.0.
        assertEquals(1.55f, DockLayoutPolicy.sizeProgress(3.0f), 0.000001f);
        assertEquals(1.55f, DockLayoutPolicy.sizeProgress(9f), 0.000001f);
        assertEquals(0.27f, DockLayoutPolicy.defaultDockSizeProgress(1.45f), 0.000001f);
        assertEquals(0.54f, DockLayoutPolicy.defaultDockSizeProgress(1.72f), 0.000001f);
        assertEquals(1.27f, DockLayoutPolicy.defaultDockSizeProgress(2.45f), 0.000001f);
        // The shifted progress has a cap of its own, where Docked's icon meets Floating's top.
        assertEquals(1.38f, DockLayoutPolicy.defaultDockSizeProgress(2.56f), 0.000001f);
        assertEquals(1.38f, DockLayoutPolicy.defaultDockSizeProgress(99f), 0.000001f);
    }

    @Test
    public void iconCurves_interpolateBetweenPresetsAndExtrapolatePastTheEnds() {
        // Midway between the first two capsule presets is midway between their scales.
        assertEquals((1.7252f + 1.9633334f) / 2f,
            DockLayoutPolicy.capsuleDockIconScaleForProgress((0.27f + 0.50f) / 2f), 0.0001f);
        // Below the first point and above the last, the end segments extrapolate.
        assertTrue(DockLayoutPolicy.capsuleDockIconScaleForProgress(0f) < 1.7252f);
        assertTrue(DockLayoutPolicy.capsuleDockIconScaleForProgress(1.5f) > 2.508f);
        assertEquals((1.3068f + 1.487604f) / 2f,
            DockLayoutPolicy.defaultDockIconScaleForProgress((0.54f + 0.77f) / 2f), 0.0001f);
        assertTrue(DockLayoutPolicy.defaultDockIconScaleForProgress(0.2f) < 1.3068f);
    }

    /** What each preset has always drawn at 440 dpi: an icon that moves here moves on every Dock. */
    @Test
    public void eachPresetDrawsTheIconItAlwaysHas() {
        float[] presets = {1.72f, 1.95f, 2.18f, 2.45f};
        int[] docked = {75, 91, 110, 139};
        int[] floating = {83, 96, 108, 122};
        for (int i = 0; i < presets.length; i++) {
            assertEquals("docked " + i, docked[i],
                DockLayoutPolicy.iconPxForScale(false, false, presets[i], DENSITY));
            assertEquals("floating " + i, floating[i],
                DockLayoutPolicy.iconPxForScale(true, false, presets[i], DENSITY));
        }
    }
}
