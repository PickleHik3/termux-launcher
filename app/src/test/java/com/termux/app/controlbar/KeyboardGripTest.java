package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Where the handle in the keyboard's glass stands. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class KeyboardGripTest {

    private final Context context = ApplicationProvider.getApplicationContext();

    /** The glass goes on under a camera at the left, then, with the phone turned round, at the right. */
    @Test
    public void theHandleStandsOverTheKeysNotTheGlassUnderTheCamera() {
        KeyboardGrip grip = new KeyboardGrip(context, new KeyboardHandle.Listener() {
            @Override public void onSwiped(@NonNull KeyboardHandle.Swipe swipe) { }
        });
        View glass = new View(context);
        glass.setPadding(136, 0, 0, 0);
        glass.layout(-136, 0, 2264, 400);
        grip.attach(glass);
        grip.setShown(true);

        assertEquals(136 + 2264 / 2f, grip.handle().getBounds().exactCenterX(), 0.5f);
        assertTrue(pressed(grip, glass, 136 + 2264 / 2f));

        glass.setPadding(0, 0, 136, 0);
        glass.layout(0, 0, 2400, 400);

        assertEquals(2264 / 2f, grip.handle().getBounds().exactCenterX(), 0.5f);
        float half = KeyboardHandle.TOUCH_WIDTH_DP * context.getResources().getDisplayMetrics().density / 2f;
        assertFalse(pressed(grip, glass, 2264 / 2f + half + 2f));
    }

    private static boolean pressed(@NonNull KeyboardGrip grip, @NonNull View glass, float x) {
        MotionEvent down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, x, 1f, 0);
        boolean taken = grip.onTouch(glass, down);
        MotionEvent cancel = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_CANCEL, x, 1f, 0);
        grip.onTouch(glass, cancel);
        down.recycle();
        cancel.recycle();
        return taken;
    }
}
