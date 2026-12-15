package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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

    /**
     * Review round 6 (P2): only the finger that went down on the handle moves the keyboard. A
     * second finger moving does not drag it; the first finger lifting ends the gesture as a cancel
     * does (the drag settles where it was let go, no fling, no tap, no swipe); the second finger's
     * moves and release afterwards do nothing.
     */
    @Test
    public void liftingTheStartingPointerDoesNotTransferTheGesture() {
        Context context = ApplicationProvider.getApplicationContext();
        final java.util.List<String> calls = new java.util.ArrayList<>();
        KeyboardHandleDrawable handle = new KeyboardHandleDrawable(context);
        KeyboardHandleTouch touch = new KeyboardHandleTouch(context, new KeyboardHandle.Listener() {
            @Override public void onSwiped(@NonNull KeyboardHandle.Swipe swipe) { calls.add("swipe " + swipe); }
            @Override public int onDragBegin(boolean opening) { calls.add("begin " + opening); return 300; }
            @Override public void onDrag(float dyPx) { calls.add("drag " + Math.round(dyPx)); }
            @Override public void onDragEnd(float dyPx, float vyPxPerSec) {
                calls.add("end " + Math.round(dyPx) + " " + Math.round(vyPxPerSec));
            }
        }, handle, true);
        View view = new View(context);
        float density = context.getResources().getDisplayMetrics().density;
        float far = 80f * density;

        // A second finger alone moving far: nothing moves.
        touch.onTouchEvent(view, event(0L, MotionEvent.ACTION_DOWN, 0, 500f));
        touch.onTouchEvent(view, event(10L, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 1, 500f, 500f));
        touch.onTouchEvent(view, event(20L, MotionEvent.ACTION_MOVE, 2, 500f, 500f - far));
        assertTrue("a second finger does not drag: " + calls, calls.isEmpty());

        // The first finger drags; its id, not index 0, is followed.
        touch.onTouchEvent(view, event(30L, MotionEvent.ACTION_MOVE, 2, 500f - far, 500f - far));
        assertEquals(java.util.Arrays.asList("begin true", "drag " + Math.round(-far)), calls);
        calls.clear();

        // The first finger lifts with the second still down: the drag ends, no fling.
        touch.onTouchEvent(view, event(40L, MotionEvent.ACTION_POINTER_UP, 2, 500f - far, 500f - far));
        assertEquals(java.util.Arrays.asList("end " + Math.round(-far) + " 0"), calls);
        assertFalse("the glow goes with the finger", handle.pressed());
        calls.clear();

        // The second finger carries on and lets go: no drag, no tap, no swipe.
        touch.onTouchEvent(view, event(50L, MotionEvent.ACTION_MOVE, 3, 500f - 2 * far));
        touch.onTouchEvent(view, event(60L, MotionEvent.ACTION_UP, 3, 500f - 2 * far));
        assertTrue("the gesture is not handed on: " + calls, calls.isEmpty());
        assertFalse(touch.tracking());
    }

    /**
     * A touch event at {@code x} 100 with pointers whose ids and y follow {@code ys}: {@code ids}
     * 0 is the first finger alone, 1 the action of the second going down (both), 2 both fingers,
     * 3 the second finger alone.
     */
    private static MotionEvent event(long time, int action, int ids, float... ys) {
        int[] pointerIds = ids == 0 ? new int[] {0} : ids == 3 ? new int[] {1} : new int[] {0, 1};
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[pointerIds.length];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[pointerIds.length];
        for (int i = 0; i < pointerIds.length; i++) {
            props[i] = new MotionEvent.PointerProperties();
            props[i].id = pointerIds[i];
            props[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            coords[i] = new MotionEvent.PointerCoords();
            coords[i].x = 100f;
            coords[i].y = ys[Math.min(i, ys.length - 1)];
        }
        return MotionEvent.obtain(0L, time, action, pointerIds.length, props, coords, 0, 0, 1f, 1f,
            0, 0, 0, 0);
    }
}
