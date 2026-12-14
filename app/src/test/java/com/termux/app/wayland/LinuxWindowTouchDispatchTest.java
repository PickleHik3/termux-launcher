package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** A gesture on a Linux window asks Android once, as it starts, to deliver its moves unbatched. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LinuxWindowTouchDispatchTest {

    private int asks;

    private static MotionEvent event(int action) {
        long now = SystemClock.uptimeMillis();
        return MotionEvent.obtain(now, now, action, 10f, 10f, 0);
    }

    @Test
    public void aGestureAsksOnceAsItStarts() {
        LinuxWindowsController.unbufferGesture(e -> asks++, event(MotionEvent.ACTION_DOWN));
        assertEquals(1, asks);
        for (int action : new int[] {MotionEvent.ACTION_MOVE, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP}) {
            LinuxWindowsController.unbufferGesture(e -> asks++, event(action));
        }
        assertEquals("moves and the lift ask nothing more", 1, asks);
    }
}
