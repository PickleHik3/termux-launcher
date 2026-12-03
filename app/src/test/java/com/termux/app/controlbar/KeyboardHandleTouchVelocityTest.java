package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.os.Build;
import android.view.MotionEvent;
import android.view.VelocityTracker;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** A fling is read in screen space, whether or not the view under the finger moves with it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class KeyboardHandleTouchVelocityTest {

    /** The finger rises 20 px a step; {@code follows} moves the view under it, so local y stays. */
    private static float velocity(boolean follows) {
        VelocityTracker tracker = VelocityTracker.obtain();
        float screenY = 1000f;
        float viewTop = 980f;
        for (int i = 0; i < 6; i++) {
            MotionEvent ev = MotionEvent.obtain(0L, i * 10L, MotionEvent.ACTION_MOVE, 100f, screenY, 0);
            ev.offsetLocation(0f, -viewTop);
            KeyboardHandleTouch.addScreenMovement(tracker, ev);
            assertEquals("the event is put back", screenY - viewTop, ev.getY(), 1e-3f);
            ev.recycle();
            screenY -= 20f;
            if (follows) viewTop -= 20f;
        }
        tracker.computeCurrentVelocity(1000);
        float vy = tracker.getYVelocity();
        tracker.recycle();
        return vy;
    }

    @Test
    public void theSameScreenGestureFlingsTheSameWithAMovingOrStationaryView() {
        assertEquals(velocity(false), velocity(true), 1f);
        assertEquals(-2000f, velocity(true), 100f);
    }
}
