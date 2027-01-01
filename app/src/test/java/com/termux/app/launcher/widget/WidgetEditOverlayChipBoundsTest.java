package com.termux.app.launcher.widget;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WidgetEditOverlayChipBoundsTest {
    private static final int PANE = 400;

    // The selected widget's chrome (#506): its size chip never leaves the pane, the handles take a
    // 48 dp square, and the chip reads the span. Its bin and gear live on the edit bar.

    @Test public void theChipStaysInsideThePaneForEdgeCells() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        WidgetEditOverlayView overlay = laidOutOverlay(activity);
        int pad = px(activity, 6f);
        Rect[] frames = {
            new Rect(PANE / 2, pad, PANE - pad, PANE / 2),
            new Rect(pad, pad, PANE / 2, PANE / 2),
            new Rect(PANE / 2, PANE / 2, PANE - pad, PANE - pad),
            new Rect(pad, pad, PANE - pad, PANE - pad),
        };
        for (Rect frame : frames) {
            overlay.show(frame, true, true);
            overlay.setSpan(2, 2);
            assertInsidePane(overlay.sizeChipBounds());
        }
    }

    @Test public void aHandleIsGrabbedFromItsFortyEightDpSquare() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        WidgetEditOverlayView overlay = laidOutOverlay(activity);
        RecordingListener listener = new RecordingListener();
        overlay.setListener(listener);
        Rect frame = new Rect(PANE / 4, PANE / 4, PANE / 2 + PANE / 4, PANE / 2 + PANE / 4);
        overlay.show(frame, true, true);
        float ring = px(activity, WidgetEditChrome.RING_OFFSET_DP);
        // 20 dp out from the ring and 20 dp along it: well off the 7 x 30 dp bar, inside the square.
        float x = frame.left - ring - px(activity, 20f);
        float y = frame.centerY() + px(activity, 20f);
        assertTrue(overlay.wantsPoint(x, y));
        drag(overlay, x, y, x - 10f, y);
        assertEquals(WidgetEditPolicy.Handle.LEFT, listener.resized);

        listener.resized = null;
        float far = frame.left - ring - px(activity, 26f);
        drag(overlay, far, frame.centerY(), far - 10f, frame.centerY());
        assertEquals("past the square is not the handle", null, listener.resized);
    }

    @Test public void theSizeChipReadsTheSpanItIsGiven() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        WidgetEditOverlayView overlay = laidOutOverlay(activity);
        overlay.show(new Rect(PANE / 4, PANE / 2, PANE / 2, PANE - 20), true, true);
        overlay.setSpan(3, 3);
        assertEquals("3 \u00d7 3", overlay.sizeLabel());
        float narrow = overlay.sizeChipBounds().width();
        overlay.setSpan(12, 3);
        assertEquals("12 \u00d7 3", overlay.sizeLabel());
        assertTrue(overlay.sizeChipBounds().width() > narrow);
    }

    @Test public void theGridShowsADotOnEveryCrossing() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        WidgetEditOverlayView overlay = laidOutOverlay(activity);
        overlay.setGrid(new Rect(0, 0, PANE, PANE), 6, 8);
        assertEquals(7 * 9, overlay.gridDotCount());
        overlay.setGrid(new Rect(), 6, 8);
        assertEquals(0, overlay.gridDotCount());
    }

    // A move or resize the page refuses tints the widgets that would not make room.

    @Test public void aRefusalTintsItsBlockersUntilTheFingerLetsGoThenFades() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        WidgetEditOverlayView overlay = laidOutOverlay(activity);
        overlay.show(new Rect(0, 0, PANE / 2, PANE / 2), true, true);
        Rect blocker = new Rect(0, PANE / 2, PANE / 2, PANE);

        overlay.showRefusal(java.util.Collections.singletonList(blocker));
        assertEquals(java.util.Collections.singletonList(blocker), overlay.refusalBounds());
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            WidgetEditOverlayView.REFUSAL_FADE_MS * 2, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals("held while the finger still asks", 1, overlay.refusalBounds().size());

        overlay.flashRefusal();
        assertEquals("the fade starts from the full tint", 1, overlay.refusalBounds().size());
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            WidgetEditOverlayView.REFUSAL_FADE_MS + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertTrue(overlay.refusalBounds().isEmpty());
    }

    @Test public void anAskThatIsGrantedClearsTheTint() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        WidgetEditOverlayView overlay = laidOutOverlay(activity);
        overlay.show(new Rect(0, 0, PANE / 2, PANE / 2), true, true);
        overlay.showRefusal(java.util.Collections.singletonList(new Rect(0, 200, 200, 400)));

        overlay.showRefusal(java.util.Collections.emptyList());
        assertTrue(overlay.refusalBounds().isEmpty());

        overlay.flashRefusal();
        assertTrue("nothing refused, nothing flashes", overlay.refusalBounds().isEmpty());

        overlay.showRefusal(java.util.Collections.singletonList(new Rect(0, 200, 200, 400)));
        overlay.hide();
        assertTrue("leaving edit mode takes the tint with it", overlay.refusalBounds().isEmpty());
    }

    /** The first finger's lift ends the resize where it stood; one still down does not take the edge. */
    @Test public void aSecondFingerDoesNotTakeTheHandle() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        WidgetEditOverlayView overlay = laidOutOverlay(activity);
        RecordingListener listener = new RecordingListener();
        overlay.setListener(listener);
        Rect frame = new Rect(PANE / 4, PANE / 4, PANE / 2 + PANE / 4, PANE / 2 + PANE / 4);
        overlay.show(frame, true, true);
        float x = frame.left - px(activity, WidgetEditChrome.RING_OFFSET_DP);
        float y = frame.centerY();
        new com.termux.app.touch.Fingers(overlay).down(0, x, y).move(0, x - 10f, y)
            .down(1, PANE - 5f, y).up(0).move(1, PANE - 1f, y).up(1);
        assertEquals(WidgetEditPolicy.Handle.LEFT, listener.resized);
        assertEquals(Math.round(x - 10f), listener.edge);
        assertEquals(1, listener.resizesEnded);
    }

    private static void drag(View view, float x, float y, float toX, float toY) {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        android.view.MotionEvent move = android.view.MotionEvent.obtain(now, now + 20,
            android.view.MotionEvent.ACTION_MOVE, toX, toY, 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 40,
            android.view.MotionEvent.ACTION_UP, toX, toY, 0);
        view.dispatchTouchEvent(down);
        view.dispatchTouchEvent(move);
        view.dispatchTouchEvent(up);
        down.recycle();
        move.recycle();
        up.recycle();
    }

    private static void tap(View view, float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 50,
            android.view.MotionEvent.ACTION_UP, x, y, 0);
        view.dispatchTouchEvent(down);
        view.dispatchTouchEvent(up);
        down.recycle();
        up.recycle();
    }

    private static final class RecordingListener implements WidgetEditOverlayView.Listener {
        WidgetEditPolicy.Handle resized;
        int edge;
        int resizesEnded;
        @Override public void onMoveDragStart(float rawX, float rawY) {}
        @Override public void onMoveDragMove(float rawX, float rawY) {}
        @Override public void onMoveDragEnd(boolean canceled) {}
        @Override public void onResizeDrag(WidgetEditPolicy.Handle handle, int desiredEdgePx) {
            resized = handle;
            edge = desiredEdgePx;
        }
        @Override public void onResizeDragEnd() { resizesEnded++; }
        @Override public void onSelectWidget(int appWidgetId, float rawX, float rawY) {}
        @Override public void onDismiss() {}
    }

    private static WidgetEditOverlayView laidOutOverlay(Activity activity) {
        WidgetEditOverlayView overlay = new WidgetEditOverlayView(activity);
        int spec = View.MeasureSpec.makeMeasureSpec(PANE, View.MeasureSpec.EXACTLY);
        overlay.measure(spec, spec);
        overlay.layout(0, 0, PANE, PANE);
        return overlay;
    }

    private static void assertInsidePane(android.graphics.RectF rect) {
        assertTrue(rect + " inside the pane", rect.left >= 0f && rect.top >= 0f
            && rect.right <= PANE && rect.bottom <= PANE);
    }

    private static int px(Activity activity, float dp) {
        return Math.round(dp * activity.getResources().getDisplayMetrics().density);
    }
}
