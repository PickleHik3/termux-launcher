package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;

import androidx.annotation.Nullable;

import com.termux.app.launcher.icon.NewIconBounce;
import com.termux.app.launcher.items.ItemTarget;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Duration;

/** Add to Home: the new icon is seen arriving, growing into its place, not just appearing. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class HomeAddArrivalTest {
    private static final AppRef CLOCK = new AppRef("com.clock", "com.clock.Main");
    private static final AppRef MAPS = new AppRef("com.maps", "com.maps.Main");

    @Test public void theAddedIconGrowsInFromNothingAndSettles() {
        WidgetPaneController controller = controller(false);
        View cell = add(controller);

        assertEquals("it starts from nothing", 0f, cell.getScaleX(), 1e-3f);
        assertEquals(0f, cell.getAlpha(), 1e-3f);
        advance(NewIconBounce.GROW_MS * 2);
        assertEquals("then rests at its size", 1f, cell.getScaleX(), 1e-3f);
        assertEquals(1f, cell.getAlpha(), 1e-3f);
    }

    @Test public void withReducedMotionItFadesInAtItsSize() {
        WidgetPaneController controller = controller(true);
        View cell = add(controller);

        assertEquals(1f, cell.getScaleX(), 1e-3f);
        assertEquals("it fades in", 0f, cell.getAlpha(), 1e-3f);
        advance(NewIconBounce.GROW_MS * 2);
        assertEquals(1f, cell.getAlpha(), 1e-3f);
    }

    @Test public void anArrivalCutShortLeavesTheIconAtRestAndOnlyItsOwnMovesBounce() {
        WidgetPaneController controller = controller(false);
        View cell = add(controller);

        cell.animate().cancel();

        assertEquals("never left small", 1f, cell.getScaleX(), 1e-3f);
        assertEquals("never left faint", 1f, cell.getAlpha(), 1e-3f);
        assertTrue("its later moves ease as before",
            cell.animate().getInterpolator() instanceof android.view.animation.AccelerateDecelerateInterpolator);
    }

    private WidgetPaneView pane;

    private WidgetPaneController controller(boolean reducedMotion) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        LauncherWidgetRepository repository = WidgetTestFixtures.repository();
        Bundle label = new Bundle();
        label.putString(LauncherWidgetRecord.APP_LABEL, "Clock");
        assertNotNull(repository.addAppAt(CLOCK, 0, HomeDockMoveTest.cell(0, 0), label));
        LauncherWidgetHostController widgets = new LauncherWidgetHostController(activity,
            repository, new WidgetTestFixtures.Platform(activity));
        pane = new WidgetPaneView(activity);
        activity.setContentView(pane);
        WidgetPaneController controller = new WidgetPaneController(pane, widgets,
            new WidgetPaneController.Host() {
                @Override public boolean reducedMotion() { return reducedMotion; }
                @Override public boolean isWidgetSurfaceShowing() { return true; }
                @Override public void captureWidgetSurfaceOrigin() { }
                @Override public void restoreWidgetSurfaceOrigin() { }
                @Override @Nullable public ItemTarget dockTarget() { return null; }
            });
        controller.onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.IGNORED);
        View root = activity.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1080, 2200);
        shadowOf(Looper.getMainLooper()).idle();
        return controller;
    }

    private View add(WidgetPaneController controller) {
        shadowOf(Looper.getMainLooper()).pause();
        int before = pane.grid().getChildCount();
        assertTrue(controller.addAppShowing(new LauncherAppEntry(MAPS, "Maps", null)) >= 0);
        View added = null;
        for (int i = 0; i < pane.grid().getChildCount(); i++) {
            View child = pane.grid().getChildAt(i);
            if (child instanceof WidgetCellView && child.getAlpha() < 1f) added = child;
        }
        assertNotNull("a new icon is arriving (" + before + " cells before)", added);
        return added;
    }

    private static void advance(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }
}
