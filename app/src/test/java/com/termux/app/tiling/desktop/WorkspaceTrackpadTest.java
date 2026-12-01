package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Workspace cursor on the chrome: a left press there is a finger's touch handed to the desktop
 * (down, moves, up; a cancel when the mode goes off), a right click does a long press's work at
 * once, a sideways scroll pans the columns, and a press on a window's body still goes to the window.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WorkspaceTrackpadTest {

    /** Window 1 at 0..400 × 0..1000 with its pill at its top middle, a gap's strip at 400..424, window 2 beyond. */
    private static final float GAP_X = 412f;
    private static final float GAP_Y = 500f;
    private static final float PILL_X = 200f;
    private static final float PILL_Y = 6f;

    private final List<String> calls = new ArrayList<>();
    private WorkspaceTrackpad trackpad;
    private WorkspaceCursor cursor;
    private boolean pickUpTakes = true;

    @Before public void setUp() {
        cursor = new WorkspaceCursor(RuntimeEnvironment.getApplication());
        trackpad = new WorkspaceTrackpad(new FakeDesk(), cursor);
        trackpad.setActive(true);
    }

    @Test public void aLeftPressOnAGapIsAFingersTouchToItsRelease() {
        trackpad.warpForTest(GAP_X, GAP_Y);
        trackpad.button(TrackpadGesture.LEFT, true, 100L);
        trackpad.moveForTest(GAP_X + 50f, GAP_Y, 116L);
        trackpad.moveForTest(GAP_X + 80f, GAP_Y + 10f, 132L);
        trackpad.button(TrackpadGesture.LEFT, false, 148L);

        assertEquals(Arrays.asList("touch down 412,500", "touch move 462,500", "touch move 492,510",
            "touch up 492,510"), calls);
    }

    @Test public void aClickOnAPillIsATapThere() {
        trackpad.warpForTest(PILL_X, PILL_Y);
        trackpad.button(TrackpadGesture.LEFT, true, 100L);
        trackpad.button(TrackpadGesture.LEFT, false, 100L);

        assertEquals(Arrays.asList("touch down 200,6", "touch up 200,6"), calls);
    }

    @Test public void theModeGoingOffMidTouchCancelsIt() {
        trackpad.warpForTest(GAP_X, GAP_Y);
        trackpad.button(TrackpadGesture.LEFT, true, 100L);
        trackpad.moveForTest(GAP_X + 30f, GAP_Y, 116L);
        trackpad.setActive(false);
        trackpad.button(TrackpadGesture.LEFT, false, 148L);

        assertEquals(Arrays.asList("touch down 412,500", "touch move 442,500", "touch cancel 442,500"), calls);
    }

    @Test public void aPressOnAWindowsBodyStillGoesToTheWindow() {
        trackpad.warpForTest(100f, 500f);
        trackpad.button(TrackpadGesture.LEFT, true, 100L);
        trackpad.button(TrackpadGesture.LEFT, false, 116L);

        assertEquals(Arrays.asList("press 1"), calls);
    }

    @Test public void aRightClickOnAPillLiftsItAndTheNextClickPutsItDown() {
        trackpad.warpForTest(PILL_X, PILL_Y);
        trackpad.button(TrackpadGesture.RIGHT, true, 100L);
        trackpad.button(TrackpadGesture.RIGHT, false, 100L);
        assertTrue(trackpad.carrying());
        assertEquals(CursorShape.GRABBING, cursor.shape());

        trackpad.moveForTest(600f, 300f, 200L);
        trackpad.button(TrackpadGesture.LEFT, true, 300L);
        trackpad.button(TrackpadGesture.LEFT, false, 300L);

        assertEquals("the long press's lift, the cursor's carry, the click's drop; no touch",
            Arrays.asList("pickUp 1 at 200", "carry 600,300", "drop 600,300"), calls);
        assertFalse(trackpad.carrying());
    }

    @Test public void aRightClickOnAGapStepsAsAHoldThereDoes() {
        trackpad.warpForTest(GAP_X, GAP_Y);
        trackpad.button(TrackpadGesture.RIGHT, true, 100L);
        trackpad.button(TrackpadGesture.RIGHT, false, 100L);

        assertEquals(Arrays.asList("longPress 412,500"), calls);
    }

    @Test public void aSidewaysScrollOverAGapPansTheColumnsAndAnUpAndDownOneDoesNothing() {
        trackpad.warpForTest(GAP_X, GAP_Y);
        trackpad.scroll(0f, 30f, 100L);
        trackpad.scroll(0f, 0f, 116L);
        assertTrue("up and down over the chrome does nothing", calls.isEmpty());

        trackpad.scroll(20f, 0f, 200L);
        trackpad.scroll(5f, 3f, 216L);
        trackpad.scroll(0f, 0f, 232L);

        assertEquals(Arrays.asList("pan 20", "pan 5", "panEnded"), calls);
    }

    @Test public void theShapeTellsWhatAPressDoes() {
        trackpad.warpForTest(GAP_X, GAP_Y);
        assertEquals(CursorShape.RESIZE_EW, cursor.shape());
        trackpad.warpForTest(PILL_X, PILL_Y);
        assertEquals(CursorShape.GRAB, cursor.shape());
        trackpad.warpForTest(100f, 500f);
        assertEquals(CursorShape.DEFAULT, cursor.shape());
    }

    private final class FakeDesk implements WorkspaceTrackpad.Desk {
        @Override public void fillScene(@NonNull CursorTarget.Scene scene) {
            scene.clear();
            scene.addWindow(1L, 0f, 0f, 400f, 1000f);
            scene.addWindow(2L, 424f, 0f, 824f, 1000f);
            scene.addHeader(1L, 160f, 0f, 240f, 12f, 0f, 0f);
            scene.addGap(400f, 0f, 424f, 1000f, true);
        }

        @Override public void cursorArea(@NonNull float[] out) {
            out[0] = 0f;
            out[1] = 0f;
            out[2] = 1000f;
            out[3] = 2000f;
        }

        @Nullable @Override public View contentOf(long windowId) {
            return null;
        }

        @Override public int headerPartAt(long windowId, float localX) {
            return TabStripLayout.ON_GRIP;
        }

        @Override public void pointerTouch(int action, float x, float y, long time) {
            String name = action == MotionEvent.ACTION_DOWN ? "down" : action == MotionEvent.ACTION_MOVE ? "move"
                : action == MotionEvent.ACTION_UP ? "up" : action == MotionEvent.ACTION_CANCEL ? "cancel" : "?";
            calls.add("touch " + name + " " + Math.round(x) + "," + Math.round(y));
        }

        @Override public boolean windowsTakeTaps() {
            return false;
        }

        @Override public void longPressAt(float x, float y) {
            calls.add("longPress " + Math.round(x) + "," + Math.round(y));
        }

        @Override public void panColumns(float dx, long time) {
            calls.add("pan " + Math.round(dx));
        }

        @Override public void panColumnsEnded(long time) {
            calls.add("panEnded");
        }

        @Override public boolean carrying() {
            return false;
        }

        @Override public boolean pickUp(long windowId, float localX, float x, float y) {
            calls.add("pickUp " + windowId + " at " + Math.round(localX));
            return pickUpTakes;
        }

        @Override public void carryMoved(float x, float y) {
            calls.add("carry " + Math.round(x) + "," + Math.round(y));
        }

        @Override public void carryEnded(boolean drop, float x, float y) {
            calls.add((drop ? "drop " : "putBack ") + Math.round(x) + "," + Math.round(y));
        }

        @Override public void pressWindow(long windowId) {
            calls.add("press " + windowId);
        }

        @Override public void locationInWindow(@NonNull int[] out) {
            out[0] = 0;
            out[1] = 0;
        }

        @Override public boolean isTerminal(long windowId) {
            return false;
        }

        @Override public boolean isLinux(long windowId) {
            return false;
        }
    }
}
