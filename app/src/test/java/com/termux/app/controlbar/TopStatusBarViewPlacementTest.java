package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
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

            @Override public void onTopStatus(@NonNull Rect cell, @Nullable ReadingKind glyph) {}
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
}
