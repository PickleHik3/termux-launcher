package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;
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

    @Test
    public void aReleaseFarFromTheDownWithoutAMoveIsASwipeNeverATap() {
        Context context = ApplicationProvider.getApplicationContext();
        final KeyboardHandle.Swipe[] got = {null};
        KeyboardHandleTouch touch = new KeyboardHandleTouch(context, new KeyboardHandle.Listener() {
            @Override public void onSwiped(@NonNull KeyboardHandle.Swipe swipe) { got[0] = swipe; }
        }, new KeyboardHandleDrawable(context), true);
        View view = new View(context);
        float density = context.getResources().getDisplayMetrics().density;
        MotionEvent down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 100f, 500f, 0);
        touch.onTouchEvent(view, down);
        MotionEvent up = MotionEvent.obtain(0L, 40L, MotionEvent.ACTION_UP, 100f, 500f - 60f * density, 0);
        touch.onTouchEvent(view, up);
        assertEquals(KeyboardHandle.Swipe.UP, got[0]);

        // A short release past the slop that does not commit: nothing, not a tap.
        got[0] = null;
        touch.onTouchEvent(view, MotionEvent.obtain(0L, 100L, MotionEvent.ACTION_DOWN, 100f, 500f, 0));
        touch.onTouchEvent(view, MotionEvent.obtain(0L, 3000L, MotionEvent.ACTION_UP, 100f,
            500f + 20f * density, 0));
        assertEquals(null, got[0]);

        // A sideways drag that ends at the same height is not a tap.
        got[0] = null;
        touch.onTouchEvent(view, MotionEvent.obtain(0L, 5000L, MotionEvent.ACTION_DOWN, 100f, 500f, 0));
        touch.onTouchEvent(view, MotionEvent.obtain(0L, 5040L, MotionEvent.ACTION_UP,
            100f + 80f * density, 500f, 0));
        assertEquals(null, got[0]);

        // A real tap still taps.
        touch.onTouchEvent(view, MotionEvent.obtain(0L, 4000L, MotionEvent.ACTION_DOWN, 100f, 500f, 0));
        touch.onTouchEvent(view, MotionEvent.obtain(0L, 4040L, MotionEvent.ACTION_UP, 100f, 500f, 0));
        assertEquals(KeyboardHandle.Swipe.UP, got[0]);
    }

    /** Review P3: sideways past the slop first, then vertical drift: no drag, no swipe, no tap. */
    @Test
    public void aGestureThatWentSidewaysFirstNeverStartsADrag() {
        Context context = ApplicationProvider.getApplicationContext();
        final int[] calls = {0};
        KeyboardHandleTouch touch = new KeyboardHandleTouch(context, new KeyboardHandle.Listener() {
            @Override public void onSwiped(@NonNull KeyboardHandle.Swipe swipe) { calls[0]++; }
            @Override public int onDragBegin(boolean opening) { calls[0]++; return 1; }
            @Override public void onDrag(float dyPx) { calls[0]++; }
            @Override public void onDragEnd(float dyPx, float vyPxPerSec) { calls[0]++; }
        }, new KeyboardHandleDrawable(context), false);
        View view = new View(context);
        float density = context.getResources().getDisplayMetrics().density;
        touch.onTouchEvent(view, MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 100f, 500f, 0));
        touch.onTouchEvent(view, MotionEvent.obtain(0L, 20L, MotionEvent.ACTION_MOVE,
            100f + 80f * density, 500f, 0));
        touch.onTouchEvent(view, MotionEvent.obtain(0L, 40L, MotionEvent.ACTION_MOVE,
            100f + 80f * density, 500f + 80f * density, 0));
        touch.onTouchEvent(view, MotionEvent.obtain(0L, 60L, MotionEvent.ACTION_UP,
            100f + 80f * density, 500f + 80f * density, 0));
        assertEquals(0, calls[0]);
    }

    /** A finger that goes sideways past the slop and comes back is neither a swipe nor a tap. */
    @Test
    public void aSidewaysExcursionThatReturnsToTheStartIsNoTap() {
        Context context = ApplicationProvider.getApplicationContext();
        final int[] calls = {0};
        KeyboardHandleTouch touch = new KeyboardHandleTouch(context, new KeyboardHandle.Listener() {
            @Override public void onSwiped(@NonNull KeyboardHandle.Swipe swipe) { calls[0]++; }
        }, new KeyboardHandleDrawable(context), false);
        View view = new View(context);
        float density = context.getResources().getDisplayMetrics().density;
        touch.onTouchEvent(view, MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 100f, 500f, 0));
        touch.onTouchEvent(view, MotionEvent.obtain(0L, 20L, MotionEvent.ACTION_MOVE,
            100f + 80f * density, 500f, 0));
        touch.onTouchEvent(view, MotionEvent.obtain(0L, 40L, MotionEvent.ACTION_UP, 100f, 500f, 0));
        assertEquals(0, calls[0]);
    }
}
