package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.List;

/**
 * The Add widget card stands in the window's sheets layer, over the Dock, down to the screen's
 * edge (developer, 2026-12-11). A widget carried out of it is still the pane's gesture: a second
 * finger turns pages under it and the carrying finger's lift is the drop, as in the pane.
 */
@RunWith(RobolectricTestRunner.class)
public class WidgetPickerSheetsLayerTest {

    private static final int WIDTH = 1080;
    private static final int HEIGHT = 2000;
    /** The pane starts under a top bar, so the two frames differ. */
    private static final int PANE_TOP = 200;

    private final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
    private final FrameLayout sheets = new FrameLayout(activity);
    private WidgetPaneView pane;
    private final List<String> heard = new ArrayList<>();

    private View pickerFrame() {
        activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        FrameLayout root = new FrameLayout(activity);
        pane = new WidgetPaneView(activity);
        FrameLayout.LayoutParams paneParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        paneParams.topMargin = PANE_TOP;
        root.addView(pane, paneParams);
        sheets.setId(WindowLayer.SHEETS.hostId());
        root.addView(sheets, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        activity.setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, WIDTH, HEIGHT);
        assertEquals("the picker's frame moved to the sheets layer", 1, sheets.getChildCount());
        View frame = sheets.getChildAt(0);
        assertSame(pane.picker(), ((ViewGroup) frame).getChildAt(0));
        return frame;
    }

    private void carry() {
        pane.beginCarry(new WidgetPaneView.CarryListener() {
            @Override public void onCarryMove(float rawX, float rawY) {
                heard.add("move " + (int) rawX + "," + (int) rawY);
            }
            @Override public void onCarryEnd(float rawX, float rawY, boolean canceled) {
                heard.add((canceled ? "cancel " : "drop ") + (int) rawX + "," + (int) rawY);
            }
        });
    }

    @Test public void theCardStartsUnderThePanesTopAndRunsToTheEdge() {
        View frame = pickerFrame();
        assertEquals(PANE_TOP, frame.getPaddingTop());
        assertEquals(HEIGHT, frame.getBottom());
    }

    /** The layer's count hides the Workspace Trackpad's pointer, so a closed card must not be in it. */
    @Test public void theCardCountsAsUpOnlyWhileItIsOpen() {
        pickerFrame();
        assertEquals("closed, its frame stays in the layer and shows nothing", 0, WindowLayers.showing(sheets));
        pane.picker().open();
        assertEquals(1, WindowLayers.showing(sheets));
        pane.picker().closeImmediate();
        assertEquals(0, WindowLayers.showing(sheets));
        // A view that draws itself has no children to go by.
        sheets.addView(new View(activity));
        assertEquals(1, WindowLayers.showing(sheets));
    }

    /** A window that comes again (the activity made anew) gets the card in its own sheets layer. */
    @Test public void aNewWindowGetsTheCardInItsSheetsLayer() {
        View frame = pickerFrame();
        // The window's whole content goes, as when the activity is destroyed.
        activity.setContentView(new FrameLayout(activity));
        assertTrue("nothing left attached to the window that went", !pane.picker().isAttachedToWindow());
        ((ViewGroup) pane.getParent()).removeView(pane);
        FrameLayout root = new FrameLayout(activity);
        FrameLayout fresh = new FrameLayout(activity);
        root.addView(pane);
        fresh.setId(WindowLayer.SHEETS.hostId());
        sheets.setId(View.NO_ID);
        root.addView(fresh);
        Robolectric.buildActivity(Activity.class).setup().get().setContentView(root);
        assertSame(fresh, frame.getParent());
        assertEquals(0, sheets.getChildCount());
        assertTrue(pane.picker().isAttachedToWindow());
    }

    /**
     * A second finger's tap during the carry names its point on screen: the stream moved into the
     * pane's frame (under the top bar) and back gives the screen point it started as.
     */
    @Test public void aSecondFingerTapDuringTheCarryNamesTheScreenPoint() {
        View frame = pickerFrame();
        List<String> taps = new ArrayList<>();
        pane.setDragPager(new WidgetPaneView.DragPager() {
            @Override public boolean dragTurnsPages() { return false; }
            @Override public void turnDragPage(int direction) { }
            @Override public void tapDuringDrag(float rawX, float rawY) {
                taps.add((int) rawX + "," + (int) rawY);
            }
        });
        carry();
        send(frame, MotionEvent.ACTION_POINTER_DOWN, 1, new float[][] {{500, 900}, {300, 1400}});
        send(frame, MotionEvent.ACTION_POINTER_UP, 1, new float[][] {{500, 900}, {300, 1400}});
        assertEquals(java.util.Collections.singletonList("300,1400"), taps);
        assertTrue("still carried", pane.carrying());
    }

    @Test public void theCarryingFingerLiftingFirstIsTheDrop() {
        View frame = pickerFrame();
        carry();
        send(frame, MotionEvent.ACTION_POINTER_DOWN, 1, new float[][] {{500, 900}, {900, 1400}});
        send(frame, MotionEvent.ACTION_MOVE, 0, new float[][] {{520, 950}, {900, 1400}});
        send(frame, MotionEvent.ACTION_POINTER_UP, 0, new float[][] {{520, 950}, {900, 1400}});
        assertEquals("move 520,950", heard.get(0));
        assertEquals("the carrying finger's lift, where it lifted", "drop 520,950",
            heard.get(heard.size() - 1));
        assertTrue(!pane.carrying());
    }

    @Test public void aSecondFingerSwipeTurnsThePageUnderTheCarry() {
        View frame = pickerFrame();
        List<Integer> turns = new ArrayList<>();
        pane.setDragPager(new WidgetPaneView.DragPager() {
            @Override public boolean dragTurnsPages() { return false; }
            @Override public void turnDragPage(int direction) { turns.add(direction); }
        });
        carry();
        float sx = WIDTH * 0.9f, sy = 1400f;
        send(frame, MotionEvent.ACTION_POINTER_DOWN, 1, new float[][] {{500, 900}, {sx, sy}});
        for (float travel = 40f; travel <= WIDTH * 0.5f; travel += 40f) {
            send(frame, MotionEvent.ACTION_MOVE, 0, new float[][] {{500, 900}, {sx - travel, sy}});
        }
        assertEquals("one turn to the next page", java.util.Collections.singletonList(1), turns);
        assertTrue("still carried", pane.carrying());
    }

    private long time;

    /** One two-finger event, delivered where the screen delivers it: at the picker's frame. */
    private void send(View frame, int action, int actionIndex, float[][] points) {
        int count = points.length;
        MotionEvent.PointerProperties[] properties = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            properties[i] = new MotionEvent.PointerProperties();
            properties[i].id = i;
            properties[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            coords[i] = new MotionEvent.PointerCoords();
            coords[i].x = points[i][0];
            coords[i].y = points[i][1];
            coords[i].pressure = 1f;
            coords[i].size = 1f;
        }
        int full = action;
        if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP) {
            full = action | (actionIndex << MotionEvent.ACTION_POINTER_INDEX_SHIFT);
        }
        time += 16L;
        MotionEvent event = MotionEvent.obtain(0L, time, full, count, properties, coords, 0, 0,
            1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        frame.dispatchTouchEvent(event);
        event.recycle();
    }

    @NonNull @Override public String toString() { return heard.toString(); }
}
