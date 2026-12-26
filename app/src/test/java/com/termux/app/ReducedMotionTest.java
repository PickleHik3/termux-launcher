package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.provider.Settings;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import com.termux.app.launcher.icon.FocusOutlineRenderer;

@RunWith(RobolectricTestRunner.class)
public class ReducedMotionTest {

    @Test
    public void offAndTurnedDownAreReducedNormalAndFasterAreNot() {
        assertTrue(ReducedMotion.isReduced(0f));
        assertTrue(ReducedMotion.isReduced(0.5f));
        assertTrue(ReducedMotion.isReduced(0.25f));
        assertFalse(ReducedMotion.isReduced(1f));
        assertFalse(ReducedMotion.isReduced(1.5f));
        assertFalse(ReducedMotion.isReduced(Float.NaN));
    }

    @Test
    public void everyCheckReadsTheSystemScaleThroughTheOneRule() {
        Context context = ApplicationProvider.getApplicationContext();
        set(context, 1f);
        assertFalse(ReducedMotion.isEnabled(context));
        assertTrue(FocusOutlineRenderer.animationsEnabled(context));
        set(context, 0.5f);
        assertTrue(ReducedMotion.isEnabled(context));
        assertFalse(FocusOutlineRenderer.animationsEnabled(context));
        set(context, 0f);
        assertTrue(ReducedMotion.isEnabled(context));
        assertEquals(false, FocusOutlineRenderer.animationsEnabled(context));
    }

    private static void set(Context context, float scale) {
        Settings.Global.putFloat(context.getContentResolver(),
            Settings.Global.ANIMATOR_DURATION_SCALE, scale);
    }
}
