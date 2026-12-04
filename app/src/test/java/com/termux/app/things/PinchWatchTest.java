package com.termux.app.things;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The window-level pinch look: two fingers closing on bare space, never a one-finger swipe. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PinchWatchTest {

    private int fired;
    private final PinchWatch watch = new PinchWatch(() -> fired++);

    private void send(int action, int index, float... xy) {
        int count = xy.length / 2;
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            props[i] = new MotionEvent.PointerProperties();
            props[i].id = i;
            coords[i] = new MotionEvent.PointerCoords();
            coords[i].x = xy[2 * i];
            coords[i].y = xy[2 * i + 1];
        }
        int act = action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP
            ? action | (index << MotionEvent.ACTION_POINTER_INDEX_SHIFT) : action;
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, act, count, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0);
        watch.onTouch(event, claimedNow);
        event.recycle();
    }

    private boolean claimedNow;

    @Test public void twoFingersClosingToThreeQuartersFireOnce() {
        send(MotionEvent.ACTION_DOWN, 0, 100, 500);
        send(MotionEvent.ACTION_POINTER_DOWN, 1, 100, 500, 500, 500);
        send(MotionEvent.ACTION_MOVE, 0, 120, 500, 480, 500);
        assertEquals("360 of 400 apart is not yet a pinch in", 0, fired);
        send(MotionEvent.ACTION_MOVE, 0, 200, 500, 400, 500);
        send(MotionEvent.ACTION_MOVE, 0, 250, 500, 350, 500);
        assertEquals(1, fired);
    }

    @Test public void oneFingerAndSpreadingFireNothing() {
        send(MotionEvent.ACTION_DOWN, 0, 100, 500);
        send(MotionEvent.ACTION_MOVE, 0, 100, 300);
        send(MotionEvent.ACTION_POINTER_DOWN, 1, 100, 300, 300, 300);
        send(MotionEvent.ACTION_MOVE, 0, 50, 300, 400, 300);
        assertEquals(0, fired);
    }

    @Test public void aGestureEditModeClaimedIsLeftToIt() {
        claimedNow = true;
        send(MotionEvent.ACTION_DOWN, 0, 100, 500);
        send(MotionEvent.ACTION_POINTER_DOWN, 1, 100, 500, 500, 500);
        send(MotionEvent.ACTION_MOVE, 0, 300, 500, 320, 500);
        assertEquals(0, fired);
    }
}
