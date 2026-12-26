package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertTrue;

import android.animation.TimeInterpolator;

import org.junit.Test;

/** The picker's sub-pages fade without flashing. */
public class PickerMotionTest {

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
