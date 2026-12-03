package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

/**
 * The long press through the handle's touch: the popup opens once after the platform's long-press
 * time, a press that opened it is neither a tap nor a drag, and a tap, a drag or a peek card's
 * press never opens it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class KeyboardHandleTouchLongPressTest {

    private Context context;
    private View view;
    private int popups;
    private int drags;
    private int swipes;

    private KeyboardHandleTouch touch(boolean peek) {
        return new KeyboardHandleTouch(context, new KeyboardHandle.Listener() {
            @Override public void onSwiped(@NonNull KeyboardHandle.Swipe swipe) { swipes++; }
            @Override public int onDragBegin(boolean opening) { drags++; return 100; }
            @Override public void onLongPress(@NonNull View owner) { popups++; }
        }, new KeyboardHandleDrawable(context), peek);
    }

    @Before public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        // On a window: a grip detached under the finger raises no popup (see the last test).
        android.app.Activity activity =
            org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        view = new View(activity);
        activity.setContentView(view);
        popups = 0;
        drags = 0;
        swipes = 0;
    }

    private static void send(KeyboardHandleTouch touch, View view, int action, long t, float y) {
        MotionEvent ev = MotionEvent.obtain(0L, t, action, 100f, y, 0);
        touch.onTouchEvent(view, ev);
        ev.recycle();
    }

    private static void idle(long ms) {
        ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS);
    }

    private static long due() {
        return ViewConfiguration.getLongPressTimeout() + 50L;
    }

    @Test public void aStillPressOpensThePopupOnceAndItsReleaseIsNoTap() {
        KeyboardHandleTouch touch = touch(false);
        send(touch, view, MotionEvent.ACTION_DOWN, 0L, 500f);
        idle(due());
        assertEquals(1, popups);
        idle(due());
        assertEquals("once", 1, popups);
        send(touch, view, MotionEvent.ACTION_UP, due() * 2, 500f);
        assertEquals("no tap", 0, swipes);
        assertEquals("no drag", 0, drags);
    }

    @Test public void aPressThatOpenedThePopupDoesNotDragWhenItMovesAfterwards() {
        KeyboardHandleTouch touch = touch(false);
        send(touch, view, MotionEvent.ACTION_DOWN, 0L, 500f);
        idle(due());
        send(touch, view, MotionEvent.ACTION_MOVE, due() + 10L, 300f);
        send(touch, view, MotionEvent.ACTION_UP, due() + 20L, 300f);
        assertEquals(1, popups);
        assertEquals(0, drags);
        assertEquals(0, swipes);
    }

    @Test public void aTapNeverOpensThePopup() {
        KeyboardHandleTouch touch = touch(false);
        send(touch, view, MotionEvent.ACTION_DOWN, 0L, 500f);
        send(touch, view, MotionEvent.ACTION_UP, 40L, 500f);
        idle(due());
        assertEquals(0, popups);
        assertEquals("a tap", 1, swipes);
    }

    @Test public void aDragPastTheSlopNeverOpensThePopup() {
        KeyboardHandleTouch touch = touch(false);
        send(touch, view, MotionEvent.ACTION_DOWN, 0L, 500f);
        send(touch, view, MotionEvent.ACTION_MOVE, 20L, 500f - 200f);
        idle(due());
        assertEquals(0, popups);
        assertEquals(1, drags);
        send(touch, view, MotionEvent.ACTION_UP, due() + 20L, 300f);
        assertEquals(0, popups);
    }

    @Test public void aGripDetachedUnderTheFingerOpensNoPopup() {
        KeyboardHandleTouch touch = touch(false);
        View detached = new View(context);
        send(touch, detached, MotionEvent.ACTION_DOWN, 0L, 500f);
        idle(due());
        assertEquals(0, popups);
    }

    @Test public void thePeekCardHasNoLongPress() {
        KeyboardHandleTouch touch = touch(true);
        send(touch, view, MotionEvent.ACTION_DOWN, 0L, 500f);
        idle(due());
        assertEquals(0, popups);
        send(touch, view, MotionEvent.ACTION_UP, due() + 10L, 500f);
        assertTrue("its tap still shows the keyboard", swipes == 1);
    }
}
