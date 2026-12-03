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
}
