package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.app.statusbar.TopPaneFeed;
import com.termux.app.statusbar.TopPaneMediaState;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** The Media tab's seek bar seeks only the track a gesture began on, only where it can, and tells readers. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class MediaSeekViewTest {

    private static final long LENGTH = 100_000L;

    /** Records every seek it is sent. */
    private static final class Seeks implements TopPaneFeed.Controls {
        final List<Long> seeks = new ArrayList<>();

        @Override public boolean skipPrevious() { return false; }
        @Override public boolean togglePlayPause(boolean play) { return false; }
        @Override public boolean skipNext() { return false; }
        @Override public boolean dismissPinned(@NonNull String key, boolean clear) { return false; }
        @Override public boolean openPinned(@NonNull String key) { return false; }
        @Override public void refreshPinned() { }
        @Override public void resyncMedia() { }
        @Override public boolean seekTo(@NonNull TopPaneMediaState on, long positionMs) {
            seeks.add(positionMs);
            return true;
        }
    }

    private Seeks mControls;
    private MediaSeekView mView;

    private static TopPaneMediaState track(String id, boolean canSeek) {
        return new TopPaneMediaState("com.music", "Title " + id, "Artist", "Music", null, 10_000L, LENGTH,
            true, 0L, 7, id, canSeek);
    }

    @Before
    public void setUp() {
        mControls = new Seeks();
        TopPaneFeed.setControls(mControls);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        mView = new MediaSeekView(activity, Color.BLACK, Color.GRAY);
        FrameLayout root = new FrameLayout(activity);
        root.addView(mView, new FrameLayout.LayoutParams(400, 28));
        activity.setContentView(root, new ViewGroup.LayoutParams(400, 800));
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 800);
    }

    @After
    public void tearDown() {
        TopPaneFeed.setControls(null);
    }

    private boolean touch(int action, float x) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, 14f, 0);
        boolean handled = mView.onTouchEvent(event);
        event.recycle();
        return handled;
    }

    @Test
    public void releaseAfterPlaybackTargetChanges() {
        mView.setPlayback(track("a", true));
        assertTrue(touch(MotionEvent.ACTION_DOWN, 200f));
        mView.setPlayback(track("b", true));
        touch(MotionEvent.ACTION_UP, 200f);
        assertTrue(mControls.seeks.isEmpty());

        // The same track all along is sought where it was let go.
        assertTrue(touch(MotionEvent.ACTION_DOWN, 200f));
        mView.setPlayback(track("b", true));
        touch(MotionEvent.ACTION_UP, 200f);
        assertEquals(1, mControls.seeks.size());
    }

    @Test
    public void clockAndCollapsedTrackDoNotSeek() {
        mView.setPlayback(track("a", true));
        // On the elapsed time at the left and the time left at the right: not the bar's touch.
        assertFalse(touch(MotionEvent.ACTION_DOWN, 4f));
        touch(MotionEvent.ACTION_UP, 4f);
        assertFalse(touch(MotionEvent.ACTION_DOWN, 396f));
        touch(MotionEvent.ACTION_UP, 396f);
        // Above the line by more than the slop: not on the track either.
        long now = SystemClock.uptimeMillis();
        MotionEvent high = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 200f, -40f, 0);
        assertFalse(mView.onTouchEvent(high));
        high.recycle();
        assertTrue(mControls.seeks.isEmpty());
        // On the track it still seeks.
        assertTrue(touch(MotionEvent.ACTION_DOWN, 200f));
        touch(MotionEvent.ACTION_UP, 200f);
        assertEquals(1, mControls.seeks.size());

        // A view too narrow for its times leaves the track nothing: no touch seeks.
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        MediaSeekView narrow = new MediaSeekView(activity, Color.BLACK, Color.GRAY);
        FrameLayout root = new FrameLayout(activity);
        root.addView(narrow, new FrameLayout.LayoutParams(10, 28));
        activity.setContentView(root, new ViewGroup.LayoutParams(400, 800));
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 800);
        narrow.setPlayback(track("a", true));
        long t = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 5f, 14f, 0);
        assertFalse("w=" + narrow.getWidth(), narrow.onTouchEvent(down));
        down.recycle();
        assertEquals(1, mControls.seeks.size());
    }

    @Test
    public void knownDurationWithoutSeekSupport() {
        mView.setPlayback(track("a", false));
        assertFalse(touch(MotionEvent.ACTION_DOWN, 200f));
        touch(MotionEvent.ACTION_UP, 200f);
        assertTrue(mControls.seeks.isEmpty());
        assertFalse(mView.isFocusable());
        AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain();
        mView.onInitializeAccessibilityNodeInfo(info);
        assertFalse(info.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS));
        Bundle args = new Bundle();
        args.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 30f);
        mView.performAccessibilityAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(), args);
        assertTrue(mControls.seeks.isEmpty());
    }

    @Test
    public void aSecondFingerNeverTakesOverTheDrag() {
        mView.setPlayback(track("a", true));
        long now = SystemClock.uptimeMillis();
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[2];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[2];
        for (int i = 0; i < 2; i++) {
            props[i] = new MotionEvent.PointerProperties();
            props[i].id = i;
            coords[i] = new MotionEvent.PointerCoords();
            coords[i].y = 14f;
        }
        coords[0].x = 100f;
        coords[1].x = 300f;
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 1, props, coords, 0, 0, 1f, 1f,
            0, 0, 0, 0);
        assertTrue(mView.onTouchEvent(down));
        // The second finger goes down and moves; the drag stays with the first.
        MotionEvent second = MotionEvent.obtain(now, now, MotionEvent.ACTION_POINTER_DOWN
            | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0);
        mView.onTouchEvent(second);
        coords[0].x = 100f;
        coords[1].x = 350f;
        MotionEvent move = MotionEvent.obtain(now, now, MotionEvent.ACTION_MOVE, 2, props, coords, 0, 0, 1f, 1f,
            0, 0, 0, 0);
        mView.onTouchEvent(move);
        // The first finger lifts: the drag ends unsent, whatever the second finger does after.
        MotionEvent firstUp = MotionEvent.obtain(now, now, MotionEvent.ACTION_POINTER_UP, 2, props, coords, 0, 0,
            1f, 1f, 0, 0, 0, 0);
        mView.onTouchEvent(firstUp);
        MotionEvent.PointerProperties[] one = {props[1]};
        MotionEvent.PointerCoords[] oneCoords = {coords[1]};
        MotionEvent up = MotionEvent.obtain(now, now, MotionEvent.ACTION_UP, 1, one, oneCoords, 0, 0, 1f, 1f,
            0, 0, 0, 0);
        mView.onTouchEvent(up);
        assertTrue(mControls.seeks.isEmpty());
        for (MotionEvent event : new MotionEvent[] {down, second, move, firstUp, up}) event.recycle();
    }

    @Test
    public void bufferingHoldsThePositionAndStopsTheTicker() {
        mView.dispatchWindowVisibilityChanged(View.VISIBLE);
        mView.setTicking(true);
        mView.setPlayback(track("a", true));
        assertTrue(mView.isTickPosted());
        mView.setPlayback(new TopPaneMediaState("com.music", "Title a", "Artist", "Music", null, 10_000L,
            LENGTH, true, 1L, 7, "a", true, 0f, true, true));
        assertFalse(mView.isTickPosted());
    }

    @Test
    public void clocksArePreparedBeforeDrawing() {
        // The label is ready as soon as the playback is set; onDraw only paints it.
        mView.setPlayback(track("a", true));
        assertEquals(MediaSeek.clock(10_000L), mView.elapsedLabel());
        mView.setPlayback(new TopPaneMediaState("com.music", "Title a", "Artist", "Music", null, 20_000L,
            LENGTH, false, 1L, 7, "a", true, 0f, true));
        assertEquals(MediaSeek.clock(20_000L), mView.elapsedLabel());
    }

    @Test
    public void unknownPositionDoesNotScheduleTicks() {
        mView.dispatchWindowVisibilityChanged(View.VISIBLE);
        mView.setTicking(true);
        mView.setPlayback(new TopPaneMediaState("com.music", "Title a", "Artist", "Music", null, -1L, 0L,
            true, 1L, 7, "a", false, 1f, false));
        assertFalse(mView.isTickPosted());
        // The first usable position starts the ticker.
        mView.setPlayback(new TopPaneMediaState("com.music", "Title a", "Artist", "Music", null, 5_000L, 0L,
            true, 2L, 7, "a", false, 1f, true));
        assertTrue(mView.isTickPosted());
    }

    @Test
    public void tickerFollowsWindowVisibilityAndLazyMode() {
        mView.setPlayback(track("a", true));
        // The test window is not shown on its own; the launcher's window is.
        mView.dispatchWindowVisibilityChanged(View.VISIBLE);
        mView.setTicking(true);
        assertTrue(mView.isTickPosted());
        assertEquals(MediaSeek.TICK_MS, mView.tickMs());
        mView.dispatchWindowVisibilityChanged(View.GONE);
        assertFalse(mView.isTickPosted());
        mView.dispatchWindowVisibilityChanged(View.VISIBLE);
        assertTrue(mView.isTickPosted());
        mView.setLazy(true);
        assertTrue(mView.isTickPosted());
        assertEquals(MediaSeek.TICK_MS * MediaSeek.LAZY_MULTIPLIER, mView.tickMs());
        mView.setTicking(false);
        assertFalse(mView.isTickPosted());
    }

    @Test
    public void accessibilitySetProgressSeeks() {
        mView.setPlayback(track("a", true));
        assertTrue(mView.isFocusable());
        AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain();
        mView.onInitializeAccessibilityNodeInfo(info);
        assertTrue(info.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS));
        assertEquals(LENGTH / 1000f, info.getRangeInfo().getMax(), 0f);
        Bundle args = new Bundle();
        args.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 30f);
        assertTrue(mView.performAccessibilityAction(
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(), args));
        assertEquals(Long.valueOf(30_000L), mControls.seeks.get(0));
        // A scroll forward steps on from where it now stands.
        assertTrue(mView.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null));
        assertEquals(Long.valueOf(30_000L + MediaSeek.stepMs(LENGTH)), mControls.seeks.get(1));
        // And the D-pad does the same.
        assertTrue(mView.onKeyDown(android.view.KeyEvent.KEYCODE_DPAD_LEFT,
            new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_DPAD_LEFT)));
        assertEquals(Long.valueOf(30_000L), mControls.seeks.get(2));
    }
}
