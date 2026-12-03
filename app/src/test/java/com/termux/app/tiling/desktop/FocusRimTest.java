package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FocusRimTest {
    private static final float D = 3f;

    @Test public void twoOrMoreWindowsShowTheCue() {
        assertFalse(FocusRim.crowded(0));
        assertFalse(FocusRim.crowded(1));
        assertTrue(FocusRim.crowded(2));
    }

    @Test public void aPinnedFloatCountsAsAWindowOnThePage() {
        assertFalse(FocusRim.crowded(1, 0, 0));
        // One tile and a pinned Float, one Float and a pinned one, two pinned: each shows the cue.
        assertTrue(FocusRim.crowded(1, 0, 1));
        assertTrue(FocusRim.crowded(0, 1, 1));
        assertTrue(FocusRim.crowded(0, 0, 2));
        assertFalse(FocusRim.crowded(0, 0, 1));
    }

    @Test public void cueStrengthIsLoudestAmongOthersAndQuietAlone() {
        assertEquals(1f, FocusRim.cueStrength(true, true, false), 0f);
        assertEquals(FocusGlow.QUIET, FocusRim.cueStrength(true, false, true), 0f);
        assertEquals(0f, FocusRim.cueStrength(true, false, false), 0f);
        assertEquals(0f, FocusRim.cueStrength(false, true, true), 0f);
    }

    /** The light beneath the glass: focused among others, lone, unfocused, and Solid. */
    @Test public void theLightBeneathFollowsTheCueAndIsOutWithNoGlassToSeeItThrough() {
        assertEquals("focused among others", 1f, FocusRim.underLight(true, true, false, 30), 0f);
        assertEquals("lone, Rim on", FocusGlow.QUIET, FocusRim.underLight(true, false, true, 30), 0f);
        assertEquals("lone, Rim off", 0f, FocusRim.underLight(true, false, false, 30), 0f);
        assertEquals("unfocused", 0f, FocusRim.underLight(false, true, true, 30), 0f);
        assertEquals("Solid", 0f, FocusRim.underLight(true, true, true, 100), 0f);
        assertEquals("Clear", 1f, FocusRim.underLight(true, true, true, 0), 0f);
    }

    /** The cue never vanishes: the rim stands in wherever the glass does not show the light. */
    @Test public void theRimStandsInWhereverTheLightIsNotSeen() {
        assertEquals("lit glass", 0f, FocusRim.rimStrength(true, true, true, 30, true), 0f);
        assertEquals("no program, no backdrop or old Android", 1f, FocusRim.rimStrength(true, true, true, 30, false), 0f);
        assertEquals("Solid", 1f, FocusRim.rimStrength(true, true, true, 100, true), 0f);
        assertEquals("lone, Rim on, unlit", FocusGlow.QUIET, FocusRim.rimStrength(true, false, true, 30, false), 0f);
        assertEquals("lone, Rim off", 0f, FocusRim.rimStrength(true, false, false, 30, false), 0f);
        assertEquals("unfocused", 0f, FocusRim.rimStrength(false, true, true, 100, false), 0f);
    }

    @Test public void anOpaqueContentKeepsTheRimOverALitGlass() {
        assertEquals(1f, FocusRim.rimStrength(true, true, true, 30, 100, true), 0f);
        assertEquals(0f, FocusRim.rimStrength(true, true, true, 30, 60, true), 0f);
        assertEquals(0f, FocusRim.underLight(true, true, true, 30, 100), 0f);
        assertEquals(1f, FocusRim.underLight(true, true, true, 30, 60), 0f);
    }
}
