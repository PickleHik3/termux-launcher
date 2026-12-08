package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.os.Build;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockGrid;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/**
 * The top status bar stands in the chrome layer, which starts below the root's status-bar padding.
 * Where the layer starts is known only after layout; read at attach it was 0 and the bar stood the
 * whole padding too low under Android's status bar (pong, 12-02).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w412dp-h800dp-mdpi")
public class TopStatusBarViewPlacementTest {

    @Test public void theBarStandsByWhereTheLayerStartsOnceItIsLaidOut() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.get();
        int rootPadding = 5;
        FrameLayout root = new FrameLayout(activity);
        root.setPadding(0, rootPadding, 0, 0);
        FrameLayout layer = new FrameLayout(activity);
        root.addView(layer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TopStatusBarView bar = new TopStatusBarView(activity, new TopStatusBarView.Listener() {
            @Override public void onTopPage(int index) {}

            @Override public void onTopPlace() {}

            @Override public void onTopItem(@NonNull com.termux.app.controlbar.dock.DockBlock block, @NonNull Rect cell) {}
        });
        layer.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40));
        activity.setContentView(root);
        controller.setup();
        ShadowLooper.idleMainLooper();

        int[] at = new int[2];
        layer.getLocationInWindow(at);
        assertEquals("the layer starts below the root's padding", rootPadding, at[1], 0);
        float density = activity.getResources().getDisplayMetrics().density;
        int expected = TopStatusBar.topInLayerPx(0, 0, at[1], density);
        assertEquals("the bar is placed from where the layer stands, not from 0",
            expected, bar.getTranslationY(), 0f);
    }

    private static final int BAR_W = 388;

    private TopStatusBarView laidOut(@NonNull Activity activity) {
        TopStatusBarView bar = new TopStatusBarView(activity, new TopStatusBarView.Listener() {
            @Override public void onTopPage(int index) {}

            @Override public void onTopPlace() {}

            @Override public void onTopItem(@NonNull com.termux.app.controlbar.dock.DockBlock block, @NonNull Rect cell) {}
        });
        int height = Math.round(StatusPlacement.TOP_BAR_DP * activity.getResources().getDisplayMetrics().density);
        bar.measure(View.MeasureSpec.makeMeasureSpec(BAR_W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        bar.layout(0, 0, BAR_W, height);
        return bar;
    }

    /** A chip too narrow for "Home" gives the icon alone: no clipped label, the icon's own width. */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void homesBadgeIsTheIconAloneWhenItsSpanCannotHoldTheLabel() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TopStatusBarView bar = laidOut(activity);
        int cells = DockLayout.DEFAULT_CELLS;
        bar.setItems(java.util.Collections.singletonList(DockItem.block(DockBlock.PLACE, 0, 2)), cells);
        ControlBarRows home = ControlBarRows.of(ControlBarFront.home(3, 0));
        bar.setRows(home);
        float density = activity.getResources().getDisplayMetrics().density;
        float pad = TopStatusBar.endPadPx(bar.getHeight(), density);
        float span = new DockGrid(pad, BAR_W - pad, 0f, cells)
            .span(DockItem.block(DockBlock.PLACE, 0, 2)).length();
        assertTrue("the label does not fit the 2-cell span", bar.badgeFullWidth(home) > span);
        assertEquals(bar.badgeIconOnlyWidth(home), bar.badgeBounds().width(), 0.5f);
        assertFalse(bar.badgeLabelShown());
    }

    /** Many pages in a narrow Marks block: the strip ends with its span, so the next block's taps are its own. */
    @Test public void narrowMarksDoNotStealAdjacentTaps() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final int[] pages = {0};
        TopStatusBarView bar = new TopStatusBarView(activity, new TopStatusBarView.Listener() {
            @Override public void onTopPage(int index) { pages[0]++; }

            @Override public void onTopPlace() {}

            @Override public void onTopItem(@NonNull com.termux.app.controlbar.dock.DockBlock block, @NonNull Rect cell) {}
        });
        int height = Math.round(StatusPlacement.TOP_BAR_DP * activity.getResources().getDisplayMetrics().density);
        bar.measure(View.MeasureSpec.makeMeasureSpec(BAR_W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        bar.layout(0, 0, BAR_W, height);
        int cells = DockLayout.DEFAULT_CELLS;
        DockItem marks = DockItem.block(DockBlock.MARKS, 0, 1);
        DockItem reading = DockItem.block(DockBlock.CPU, 1, 1);
        bar.setItems(java.util.Arrays.asList(marks, reading), cells);
        bar.setRows(ControlBarRows.of(ControlBarFront.home(40, 0)));
        float pad = TopStatusBar.endPadPx(bar.getHeight(), activity.getResources().getDisplayMetrics().density);
        DockGrid.Span span = new DockGrid(pad, BAR_W - pad, 0f, cells).span(marks);
        // The cell next to the marks is the reading's.
        float x = span.to + 1f;
        long t = android.os.SystemClock.uptimeMillis();
        float y = bar.getHeight() / 2f;
        bar.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        bar.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, x, y, 0));
        assertEquals("no page was picked", 0, pages[0]);
    }

    /** The glass the dock's service grants is the bar's background; none grants the capsule's own fill. */
    @Test public void theBarWearsTheDocksGlassOrTheCapsuleFill() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TopStatusBarView bar = laidOut(activity);
        final Drawable glass = new ColorDrawable(0x80FFFFFF);
        final Drawable[] grant = {glass};
        final float[] radius = {-1f};
        final int[] letGo = {0};
        bar.setGlassSource(new TopStatusBarView.GlassSource() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                radius[0] = radiusPx;
                return grant[0];
            }

            @Override public void letGo(@NonNull View anchor) {
                letGo[0]++;
            }
        });
        // Hidden, it asks for none (the controller adds the bar hidden).
        bar.show(false);
        assertFalse(bar.wearsGlass());
        assertNull(bar.getBackground());
        bar.show(true);
        assertTrue(bar.wearsGlass());
        assertSame(glass, bar.getBackground());
        assertEquals("a capsule: round at half its height", bar.getHeight() / 2f, radius[0], 0f);
        // The glass is not granted (no frame yet): the capsule's own fill stands.
        grant[0] = null;
        bar.redressGlass();
        assertFalse(bar.wearsGlass());
        assertNull(bar.getBackground());
    }

    /** Hiding the bar (status moved to the Dock, or the dock is away) lets its glass go. */
    @Test public void hidingTheBarLetsItsGlassGo() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TopStatusBarView bar = laidOut(activity);
        final int[] letGo = {0};
        bar.setGlassSource(new TopStatusBarView.GlassSource() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                return new ColorDrawable(0x80FFFFFF);
            }

            @Override public void letGo(@NonNull View anchor) {
                letGo[0]++;
            }
        });
        bar.show(false);
        bar.show(true);
        assertTrue(bar.wearsGlass());
        int before = letGo[0];
        bar.show(false);
        assertEquals(before + 1, letGo[0]);
        assertFalse(bar.wearsGlass());
        assertNull(bar.getBackground());
        // Hiding it again changes nothing.
        bar.show(false);
        assertEquals(before + 1, letGo[0]);
    }

}
