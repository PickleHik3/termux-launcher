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

    // The selected widget's chrome (#506): its pill never leaves the pane, the bin and the gear are
    // its two buttons, the handles take a 48 dp square, and the size chip reads the span.

    @Test public void thePillStaysInsideThePaneForEdgeCells() {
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
            overlay.show(frame, true, true, java.util.Collections.emptyList(), true);
            overlay.setSpan(2, 2);
            assertInsidePane(overlay.pillBounds());
            assertInsidePane(overlay.sizeChipBounds());
        }
    }

    @Test public void anInteriorWidgetWearsItsPillAboveItsEnd() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        WidgetEditOverlayView overlay = laidOutOverlay(activity);
        Rect interior = new Rect(PANE / 4, PANE / 2, PANE / 2 + PANE / 4, PANE - px(activity, 8f));
        overlay.show(interior, true, true);
        android.graphics.RectF pill = overlay.pillBounds();
        assertTrue("above the frame", pill.bottom <= interior.top);
        assertEquals(interior.right + px(activity, WidgetEditChrome.RING_OFFSET_DP), pill.right, 1f);
    }

    @Test public void theBinAndTheGearAreThePillsTwoButtons() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        WidgetEditOverlayView overlay = laidOutOverlay(activity);
        RecordingListener listener = new RecordingListener();
        overlay.setListener(listener);
        Rect interior = new Rect(PANE / 4, PANE / 2, PANE / 2 + PANE / 4, PANE - px(activity, 8f));

        overlay.show(interior, true, true, java.util.Collections.emptyList(), true);
        android.graphics.RectF bin = overlay.binBounds();
        android.graphics.RectF gear = overlay.settingsBounds();
        assertTrue("the gear comes first, the bin last", gear.right <= bin.left);
        tap(overlay, bin.centerX(), bin.centerY());
        assertEquals(1, listener.removes);
        assertEquals(0, listener.configures);
        tap(overlay, gear.centerX(), gear.centerY());
        assertEquals(1, listener.configures);
        assertEquals("a tap on the gear removes nothing", 1, listener.removes);

        overlay.show(interior, true, true);
        assertFalse("a provider with no settings gets no gear", overlay.hasSettingsChip());
        bin = overlay.binBounds();
        tap(overlay, bin.centerX(), bin.centerY());
        assertEquals(2, listener.removes);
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
        int removes, configures;
        WidgetEditPolicy.Handle resized;
        @Override public void onMoveDragStart(float rawX, float rawY) {}
        @Override public void onMoveDragMove(float rawX, float rawY) {}
        @Override public void onMoveDragEnd(boolean canceled) {}
        @Override public void onResizeDrag(WidgetEditPolicy.Handle handle, int desiredEdgePx) {
            resized = handle;
        }
        @Override public void onResizeDragEnd() {}
        @Override public void onRemove() { removes++; }
        @Override public void onConfigure() { configures++; }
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
