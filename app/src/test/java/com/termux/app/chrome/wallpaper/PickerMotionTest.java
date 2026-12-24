package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.animation.TimeInterpolator;

import org.junit.Test;

/** The picker's page rises in a quarter of a second and its sub-pages fade without flashing. */
public class PickerMotionTest {

    @Test
    public void eachMoveStartsWhereItIsAndEndsWhereItGoes() {
        for (PickerMotion move : PickerMotion.values()) {
            assertEquals(move.name(), 0f, move.curve().getInterpolation(0f), 1e-4f);
            assertEquals(move.name(), 1f, move.curve().getInterpolation(1f), 1e-4f);
            assertTrue(move + " is nearly there as it ends", move.curve().getInterpolation(0.99f) > 0.97f);
        }
        assertEquals(255, PickerMotion.PAGE_RISE.durationMs(), 5);
        assertEquals(145, PickerMotion.PAGE_FADE.durationMs(), 3);
    }

    @Test
    public void aFadeNeverPassesFull() {
        TimeInterpolator fade = PickerMotion.PAGE_FADE.curve();
        float last = 0f;
        for (int i = 0; i <= 100; i++) {
            float at = fade.getInterpolation(i / 100f);
            assertTrue(at >= last && at <= 1f);
            last = at;
        }
    }
}
