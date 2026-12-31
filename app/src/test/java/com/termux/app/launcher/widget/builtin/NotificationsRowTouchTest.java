package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A row's touch handling in the live (not picker) widget. The widget cell's long press for the
 * edit mode is watched in the cell's own dispatch, from the press until the finger has moved
 * past the touch slop, so the row must leave a press alone until then: it claims a drag only
 * once it is past the slop and more across than down, and asks the parent for the gesture only
 * from half the slop, sideways. That the cell's timer and this hand-over sit well together is
 * argued here from the thresholds, not run against a cell.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class NotificationsRowTouchTest {
    private static final float DENSITY = 2.625f;
    private static final int DISALLOW_INTERCEPT = 0x80000;

    private static final BuiltinWidgetServices.Host HOST = new BuiltinWidgetServices.Host() {
        @Override public void requestCalendarPermission() { }
        @Override public boolean openCommandWindow(@NonNull List<String> command, String title) {
            return false;
        }
        @Override public android.graphics.Typeface monoTypeface() { return null; }
    };

    private Context context;
    private float slop;
    private NotificationsWidgetView.RowLayer row;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        metrics.density = DENSITY;
        metrics.scaledDensity = DENSITY;
        metrics.densityDpi = 420;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        // The apps are listed already, so the widget does not read again over the row shown below.
        com.termux.app.launcher.data.LauncherAppDataProvider.getInstance(context).loadBlockingForTest();
        BuiltinWidgetServices services = new BuiltinWidgetServices(context, HOST);
        BuiltinWidgetStyle style = BuiltinWidgetStyle.resolve(context,
            BuiltinWidgetStyle.Numerals.values()[0], false, null);
        BuiltinWidgetView view = BuiltinWidgetFactory.create(context,
            BuiltinWidgetKind.NOTIFICATIONS, services, style);
        view.setCells(2, 3);
        view.bind(null);
        int w = Math.round(178 * DENSITY), h = Math.round(314 * DENSITY);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.addContentView(view, new ViewGroup.LayoutParams(w, h));
        layOut(view, w, h);
        NotificationsWidgetData.Item item = new NotificationsWidgetData.Item("1", "pkg", "Chat",
            "Mum", "Hello", System.currentTimeMillis(), WidgetIcons.MESSAGE, 0xFF1F9D55, true, true);
        ((NotificationsWidgetView) view).showForReport(
            new NotificationsWidgetData.Snapshot(Arrays.asList(item), 1));
        layOut(view, w, h);
        ShadowLooper.idleMainLooper();
        layOut(view, w, h);
        List<View> found = new ArrayList<>();
        find(view, found);
        assertFalse("a row is drawn", found.isEmpty());
        row = (NotificationsWidgetView.RowLayer) found.get(0);
        assertNotNull(row.getParent());
    }

    private static void find(View root, List<View> out) {
        if (root.getClass().getSimpleName().equals("RowLayer")) out.add(root);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) find(group.getChildAt(i), out);
        }
    }

    private static void layOut(View view, int w, int h) {
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, w, h);
    }

    private boolean send(int action, float dx, float dy) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, 40f + dx, 40f + dy, 0);
        boolean handled = row.dispatchTouchEvent(event);
        event.recycle();
        return handled;
    }

    private boolean parentAskedNotToIntercept() throws Exception {
        java.lang.reflect.Field flags = ViewGroup.class.getDeclaredField("mGroupFlags");
        flags.setAccessible(true);
        return (flags.getInt(row.getParent()) & DISALLOW_INTERCEPT) != 0;
    }

    @Test public void aPressThatStaysPutIsNotClaimed() throws Exception {
        send(MotionEvent.ACTION_DOWN, 0f, 0f);
        send(MotionEvent.ACTION_MOVE, slop * 0.3f, 0f);
        assertEquals("not moved", 0f, row.contentTranslation(), 0f);
        assertFalse("the parent keeps the gesture", parentAskedNotToIntercept());
        send(MotionEvent.ACTION_CANCEL, slop * 0.3f, 0f);
        assertEquals(0f, row.contentTranslation(), 0f);
    }

    @Test public void aDragIsNotClaimedBeforeTheSlopThoughTheParentIsAskedFromHalfOfIt()
            throws Exception {
        send(MotionEvent.ACTION_DOWN, 0f, 0f);
        send(MotionEvent.ACTION_MOVE, -slop * 0.8f, 0f);
        assertEquals("the press is not yet a drag", 0f, row.contentTranslation(), 0f);
        assertTrue("sideways past half the slop asks the pager to stay out",
            parentAskedNotToIntercept());
        send(MotionEvent.ACTION_CANCEL, -slop * 0.8f, 0f);
    }

    @Test public void aClearlySidewaysDragMovesTheRow() throws Exception {
        send(MotionEvent.ACTION_DOWN, 0f, 0f);
        send(MotionEvent.ACTION_MOVE, -slop * 3f, slop * 0.2f);
        assertTrue("the row follows", Math.abs(row.contentTranslation()) > 0f);
        assertTrue(parentAskedNotToIntercept());
        send(MotionEvent.ACTION_CANCEL, -slop * 3f, 0f);
    }

    /** The first finger's lift settles the row; one still on it does not drag it on. */
    @Test public void aSecondFingerDoesNotTakeTheRow() {
        com.termux.app.touch.Fingers fingers = new com.termux.app.touch.Fingers(row)
            .down(0, 200f, 40f).move(0, 200f - slop * 2f, 40f).down(1, 20f, 40f);
        float held = row.contentTranslation();
        assertTrue("the row follows the first", held < 0f);
        fingers.up(0).move(1, 10f, 40f);
        assertTrue("and goes no further with the second: " + held + " to " + row.contentTranslation(),
            row.contentTranslation() >= held);
        fingers.up(1);
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        assertEquals("it is back", 0f, row.contentTranslation(), 0f);
    }

    @Test public void aVerticalDragIsGivenBackToTheParent() throws Exception {
        send(MotionEvent.ACTION_DOWN, 0f, 0f);
        send(MotionEvent.ACTION_MOVE, slop * 0.6f, slop * 0.4f);
        send(MotionEvent.ACTION_MOVE, slop * 0.7f, slop * 3f);
        assertEquals("never claimed", 0f, row.contentTranslation(), 0f);
        assertFalse("the parent may take it", parentAskedNotToIntercept());
    }
}
