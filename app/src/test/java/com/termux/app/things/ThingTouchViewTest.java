package com.termux.app.things;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** The touch owner follows the finger that started a move, whatever other fingers do. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp")
public class ThingTouchViewTest {

    private final List<String> said = new ArrayList<>();
    private ThingTouchView view;
    private final FakeProvider provider = new FakeProvider()
        .add("widget:1", "home", "Clock", new Thing.Box(0, 0, 400, 400));
    private final ThingRegistry registry = new ThingRegistry();
    private final Selection selection = new Selection();

    @Before public void setUp() {
        registry.register(provider);
        selection.select("widget:1");
        view = new ThingTouchView(ApplicationProvider.getApplicationContext(), new TouchDispatch.Target() {
            @Nullable @Override public ThingRegistry.Hit hit(float x, float y) {
                return registry.hitTest(x, y, selection);
            }
            @Override public boolean isSelected(@NonNull String id) { return selection.contains(id); }
            @Override public boolean hasSelection() { return !selection.isEmpty(); }
            @Override public void select(@NonNull ThingRegistry.Hit hit) { said.add("select"); }
            @Override public void add(@NonNull ThingRegistry.Hit hit) { said.add("add"); }
            @Override public boolean beginMove(@NonNull ThingRegistry.Hit hit, float x, float y) {
                said.add("begin " + (int) x + "," + (int) y);
                return true;
            }
            @Override public void move(@NonNull ThingRegistry.Hit hit, float x, float y) {
                said.add("move " + (int) x + "," + (int) y);
            }
            @Override public void endMove(@NonNull ThingRegistry.Hit hit, boolean canceled) {
                said.add(canceled ? "cancel" : "end");
            }
            @Override public boolean beginSize(@NonNull ThingRegistry.Hit hit, float x, float y) { return false; }
            @Override public void size(@NonNull ThingRegistry.Hit hit, float x, float y) { }
            @Override public void endSize(@NonNull ThingRegistry.Hit hit, boolean canceled) { }
            @Override public void pinchIn() { said.add("pinch"); }
        });
    }

    private void send(int action, float[][] fingers, int[] ids, int index) {
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[ids.length];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[ids.length];
        for (int i = 0; i < ids.length; i++) {
            props[i] = new MotionEvent.PointerProperties();
            props[i].id = ids[i];
            props[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            coords[i] = new MotionEvent.PointerCoords();
            coords[i].x = fingers[i][0];
            coords[i].y = fingers[i][1];
        }
        int act = action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP
            ? action | (index << MotionEvent.ACTION_POINTER_INDEX_SHIFT) : action;
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, act, ids.length, props, coords, 0, 0, 1f, 1f,
            0, 0, 0, 0);
        view.onTouchEvent(event);
        event.recycle();
    }

    @Test public void aSecondFingerLiftingOrMovingNeverMovesTheThing() {
        send(MotionEvent.ACTION_DOWN, new float[][] {{100, 100}}, new int[] {0}, 0);
        send(MotionEvent.ACTION_MOVE, new float[][] {{150, 120}}, new int[] {0}, 0);
        send(MotionEvent.ACTION_POINTER_DOWN, new float[][] {{150, 120}, {300, 300}}, new int[] {0, 1}, 1);
        send(MotionEvent.ACTION_MOVE, new float[][] {{160, 130}, {350, 350}}, new int[] {0, 1}, 0);
        send(MotionEvent.ACTION_POINTER_UP, new float[][] {{160, 130}, {350, 350}}, new int[] {0, 1}, 1);
        send(MotionEvent.ACTION_MOVE, new float[][] {{170, 140}}, new int[] {0}, 0);
        send(MotionEvent.ACTION_UP, new float[][] {{170, 140}}, new int[] {0}, 0);
        assertEquals("[begin 100,100, move 150,120, move 160,130, move 170,140, end]", said.toString());
    }

    /** A Dock swipe turns its page when the finger is let go past 100 px of travel. */
    @Test public void dockSwipeSettlesAtReleasePosition() {
        selection.clear();
        float[] swipeX = {Float.NaN};
        float[] downX = {Float.NaN};
        view = new ThingTouchView(ApplicationProvider.getApplicationContext(), new TouchDispatch.Target() {
            @Nullable @Override public ThingRegistry.Hit hit(float x, float y) {
                return registry.hitTest(x, y, selection);
            }
            @Override public boolean isSelected(@NonNull String id) { return selection.contains(id); }
            @Override public boolean hasSelection() { return !selection.isEmpty(); }
            @Override public void select(@NonNull ThingRegistry.Hit hit) { said.add("select"); }
            @Override public void add(@NonNull ThingRegistry.Hit hit) { said.add("add"); }
            @Override public boolean beginMove(@NonNull ThingRegistry.Hit hit, float x, float y) { return false; }
            @Override public void move(@NonNull ThingRegistry.Hit hit, float x, float y) { }
            @Override public void endMove(@NonNull ThingRegistry.Hit hit, boolean canceled) { }
            @Override public boolean beginSize(@NonNull ThingRegistry.Hit hit, float x, float y) { return false; }
            @Override public void size(@NonNull ThingRegistry.Hit hit, float x, float y) { }
            @Override public void endSize(@NonNull ThingRegistry.Hit hit, boolean canceled) { }
            @Override public void pinchIn() { }
            @Override public boolean beginSwipe(@NonNull ThingRegistry.Hit hit, float fromX, float fromY,
                                                float x, float y) {
                downX[0] = fromX;
                swipeX[0] = x;
                return true;
            }
            @Override public void swipe(@NonNull ThingRegistry.Hit hit, float x, float y) { swipeX[0] = x; }
            @Override public void endSwipe(@NonNull ThingRegistry.Hit hit, boolean canceled) {
                said.add(!canceled && downX[0] - swipeX[0] > 100 ? "turned" : "stayed");
            }
        });
        send(MotionEvent.ACTION_DOWN, new float[][] {{300, 100}}, new int[] {0}, 0);
        send(MotionEvent.ACTION_MOVE, new float[][] {{260, 100}}, new int[] {0}, 0);
        // The last move falls short; the finger lifts past the threshold.
        send(MotionEvent.ACTION_UP, new float[][] {{150, 100}}, new int[] {0}, 0);
        assertEquals("[turned]", said.toString());
    }

    @Test public void theDraggingFingerLiftingEndsTheMoveAndTheOtherFingerDoesNotTakeOver() {
        send(MotionEvent.ACTION_DOWN, new float[][] {{100, 100}}, new int[] {0}, 0);
        send(MotionEvent.ACTION_POINTER_DOWN, new float[][] {{100, 100}, {300, 300}}, new int[] {0, 1}, 1);
        send(MotionEvent.ACTION_POINTER_UP, new float[][] {{120, 110}, {300, 300}}, new int[] {0, 1}, 0);
        send(MotionEvent.ACTION_MOVE, new float[][] {{320, 320}}, new int[] {1}, 0);
        send(MotionEvent.ACTION_UP, new float[][] {{320, 320}}, new int[] {1}, 0);
        assertEquals("[begin 100,100, end]", said.toString());
    }

    /** While the crop is on, a one-finger drag on a thing moves the framing: the thing is not touched. */
    @Test public void aOneFingerDragWhileTheCropIsOnGoesToTheCropNotTheThing() {
        List<String> crop = new ArrayList<>();
        android.view.View under = new android.view.View(ApplicationProvider.getApplicationContext()) {
            @Override public boolean onTouchEvent(MotionEvent event) {
                crop.add(MotionEvent.actionToString(event.getActionMasked()));
                return true;
            }
        };
        view.setTwoFingerTarget(under);
        send(MotionEvent.ACTION_DOWN, new float[][] {{100, 100}}, new int[] {0}, 0);
        send(MotionEvent.ACTION_MOVE, new float[][] {{150, 120}}, new int[] {0}, 0);
        send(MotionEvent.ACTION_MOVE, new float[][] {{200, 140}}, new int[] {0}, 0);
        send(MotionEvent.ACTION_UP, new float[][] {{200, 140}}, new int[] {0}, 0);
        assertEquals("[ACTION_DOWN, ACTION_MOVE, ACTION_MOVE, ACTION_UP]", crop.toString());
        assertEquals("the thing under the finger is never pressed, selected or moved", "[]", said.toString());

        // The crop goes: the same drag moves the thing again.
        view.setTwoFingerTarget(null);
        send(MotionEvent.ACTION_DOWN, new float[][] {{100, 100}}, new int[] {0}, 0);
        send(MotionEvent.ACTION_MOVE, new float[][] {{150, 120}}, new int[] {0}, 0);
        send(MotionEvent.ACTION_UP, new float[][] {{150, 120}}, new int[] {0}, 0);
        assertEquals("[begin 100,100, move 150,120, end]", said.toString());
    }
}
