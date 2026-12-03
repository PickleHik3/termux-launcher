package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FocusRimTest {
    private static final float D = 3f;

    @Test public void unfocusedKeepsToday() {
        assertEquals(0, FocusRim.widthPx(false, true, true, 2f, D));
        assertEquals(0, FocusRim.widthPx(false, false, true, 2f, D));
    }

    @Test public void loneWindowKeepsToday() {
        assertEquals(WindowLook.rimWidthPx(true, true, 2f, D), FocusRim.widthPx(true, false, true, 2f, D));
        assertEquals(0, FocusRim.widthPx(true, false, false, 2f, D));
    }

    @Test public void focusedAmongOthersWearsARimWhateverTheLook() {
        int today = WindowLook.rimWidthPx(true, true, 2f, D);
        assertTrue(FocusRim.widthPx(true, true, true, 2f, D) >= today);
        // The others wear none, so the focused one's rim is the cue.
        assertEquals(0, FocusRim.widthPx(false, true, true, 2f, D));
        // Even with the Look's rim off: the cue is the focus, not the Look's rim.
        assertEquals(Math.round(FocusRim.STRONG_DP * D), FocusRim.widthPx(true, true, false, 2f, D));
    }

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
