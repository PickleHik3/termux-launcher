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

    @Test public void focusedAmongOthersIsClearlyStrongerWhateverTheLook() {
        int today = WindowLook.rimWidthPx(true, true, 2f, D);
        assertTrue(FocusRim.widthPx(true, true, true, 2f, D) > today);
        // Even with the Look's rim off: the cue is the focus, not the Look's rim.
        assertEquals(Math.round(FocusRim.STRONG_DP * D), FocusRim.widthPx(true, true, false, 2f, D));
    }

    @Test public void alphaIsWholeForTheCueAndTheColoursOtherwise() {
        assertEquals(255, FocusRim.alpha(true, true, 0x33FFFFFF));
        assertEquals(0x33, FocusRim.alpha(true, false, 0x33FFFFFF));
        assertEquals(0x33, FocusRim.alpha(false, true, 0x33FFFFFF));
    }

    @Test public void twoOrMoreWindowsShowTheCue() {
        assertFalse(FocusRim.crowded(0));
        assertFalse(FocusRim.crowded(1));
        assertTrue(FocusRim.crowded(2));
    }
}
