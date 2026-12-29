package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A swipe down over the keys, taken over by the handle: it puts the keyboard away unless the finger goes back up. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class KeyboardHandleTouchTakeTest {

    private final Context context = ApplicationProvider.getApplicationContext();
    private final float density = context.getResources().getDisplayMetrics().density;
    private final View view = new View(context);
    private final List<String> calls = new ArrayList<>();
    /** The keyboard's height the finger moves it over; 0 where it cannot follow. */
    private int travel = 600;
    private final KeyboardHandleTouch touch = new KeyboardHandleTouch(context, new KeyboardHandle.Listener() {
        @Override public void onSwiped(@NonNull KeyboardHandle.Swipe swipe) { calls.add("swipe " + swipe); }
        @Override public void onSwipedOverKeys() { calls.add("swipe over keys"); }
        @Override public int onDragBegin(boolean opening) { calls.add("begin " + opening); return travel; }
        @Override public void onDrag(float dyPx) { calls.add("drag " + Math.round(dyPx)); }
        @Override public void onDragEnd(float dyPx, float vyPxPerSec) {
            boolean flicked = vyPxPerSec >= KeyboardHandle.FLING_DP_PER_SEC * density;
            calls.add("end " + Math.round(dyPx) + (flicked ? " flicked down" : ""));
        }
    }, new KeyboardHandleDrawable(context), false);

    /** Taken at y 300, then to {@code moves}, each 100 ms on, and let go at the last. */
    private List<String> taken(float... moves) {
        calls.clear();
        touch.take(view, MotionEvent.obtain(0L, 1000L, MotionEvent.ACTION_MOVE, 100f, 300f, 0));
        long t = 1000L;
        float y = 300f;
        for (float move : moves) {
            t += 100L;
            y = 300f + move;
            touch.onTouchEvent(view, MotionEvent.obtain(0L, t, MotionEvent.ACTION_MOVE, 100f, y, 0));
        }
        touch.onTouchEvent(view, MotionEvent.obtain(0L, t, MotionEvent.ACTION_UP, 100f, y, 0));
        return calls;
    }

    @Test
    public void theKeyboardFollowsTheFingerAndGoesAwayHoweverSlowTheRest() {
        assertEquals(Arrays.asList("begin false", "drag 4", "end 4 flicked down"), taken(4f));
        assertEquals(Arrays.asList("begin false", "end 0 flicked down"), taken());
        float wobble = -4f * density;
        assertEquals("a wobble is no way back", Arrays.asList("begin false", "drag " + Math.round(wobble),
            "end " + Math.round(wobble) + " flicked down"), taken(wobble));
    }

    @Test
    public void aFingerThatGoesBackUpKeepsIt() {
        int up = Math.round(-20f * density);
        assertEquals(Arrays.asList("begin false", "drag 90", "drag " + up, "end " + up), taken(90f, up));
    }

    @Test
    public void whereItCannotFollowTheReleaseDecides() {
        travel = 0;
        assertEquals(Arrays.asList("begin false", "swipe over keys"), taken(30f));
        assertEquals(Arrays.asList("begin false"), taken(30f, -40f * density));
    }

    /** The swiping finger lifts with the other thumb already on a key. */
    @Test
    public void aSecondFingerOnTheKeysDoesNotBringItBack() {
        for (int way : new int[] {600, 0}) {
            travel = way;
            calls.clear();
            touch.take(view, MotionEvent.obtain(0L, 1000L, MotionEvent.ACTION_MOVE, 100f, 300f, 0));
            MotionEvent.PointerProperties[] ids = new MotionEvent.PointerProperties[2];
            MotionEvent.PointerCoords[] at = new MotionEvent.PointerCoords[2];
            for (int i = 0; i < 2; i++) {
                ids[i] = new MotionEvent.PointerProperties();
                ids[i].id = i;
                at[i] = new MotionEvent.PointerCoords();
                at[i].x = 100f + 300f * i;
                at[i].y = 310f;
            }
            touch.onTouchEvent(view, MotionEvent.obtain(0L, 1100L, MotionEvent.ACTION_POINTER_UP, 2, ids, at,
                0, 0, 1f, 1f, 0, 0, 0, 0));
            assertEquals(Arrays.asList("begin false", way > 0 ? "end 10 flicked down" : "swipe over keys"), calls);
        }
    }

    @Test
    public void aTouchTakenAwayPutsNothingAway() {
        calls.clear();
        touch.take(view, MotionEvent.obtain(0L, 1000L, MotionEvent.ACTION_MOVE, 100f, 300f, 0));
        touch.onTouchEvent(view, MotionEvent.obtain(0L, 1050L, MotionEvent.ACTION_CANCEL, 100f, 310f, 0));
        assertEquals(Arrays.asList("begin false", "end 10"), calls);
    }
}
