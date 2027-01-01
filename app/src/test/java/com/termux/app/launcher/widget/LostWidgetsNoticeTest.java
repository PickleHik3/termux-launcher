package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.launcher.model.AppRef;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;

/**
 * Home's widgets are gone because Android forgot them, and the user is told. They go as the launcher starts, before
 * there is a picture and often with a Workspace in front: what is said waits for somebody to see it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class LostWidgetsNoticeTest {
    private final WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
    private ActivityController<ComponentActivity> window;
    private LauncherWidgetHostController widgets;
    private WidgetPaneView pane;
    private WidgetPaneController home;
    private boolean homeInFront;

    /** Two widgets of Android's whose numbers this phone does not know, and the launcher starting. */
    private void start(boolean onHome, long firstLayoutMs) { start(onHome, firstLayoutMs, 1f); }

    private void start(boolean onHome, long firstLayoutMs, float alpha) {
        if (storage.value == null) {
            LauncherWidgetRepository before = new LauncherWidgetRepository(storage);
            for (int id = 5; id < 7; id++) {
                before.putRecord(new LauncherWidgetRecord(id, WidgetTestFixtures.PROVIDER, 0,
                    LauncherWidgetRecord.State.ACTIVE, new WidgetCellRect(id - 5, 0, id - 4, 1), new Bundle(), null));
            }
        }
        homeInFront = onHome;
        window = Robolectric.buildActivity(ComponentActivity.class).create();
        ComponentActivity activity = window.get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        widgets = new LauncherWidgetHostController(activity, new LauncherWidgetRepository(storage),
            new WidgetTestFixtures.Platform(activity));
        pane = new WidgetPaneView(activity);
        pane.addView(new SlowOnce(activity, firstLayoutMs));
        activity.setContentView(pane);
        pane.setVisibility(onHome ? View.VISIBLE : View.INVISIBLE);
        pane.setAlpha(alpha);
        home = new WidgetPaneController(pane, widgets, new WidgetPaneController.Host() {
            @Override public boolean reducedMotion() { return true; }
            @Override public boolean isWidgetSurfaceShowing() { return homeInFront; }
            @Override public void captureWidgetSurfaceOrigin() { }
            @Override public void restoreWidgetSurfaceOrigin() { }
        });
        window.start().postCreate(null);
        widgets.onStart();
        home.onStart();
        window.resume().visible();
        frame();
    }

    @After public void tearDown() {
        if (home == null) return;
        home.destroy();
        window.pause().stop().destroy();
    }

    @Test public void openedInAWorkspaceItWaitsForHome() {
        start(false, 0);
        pass(60_000);
        assertSaid(false);
        goHome();
        assertSaid(true);
        pass(3000);
        assertSaid(true);
        pass(1000);
        assertSaid(false);
        // Seen once is enough: not on the next visit, and not after a restart.
        leaveHome();
        goHome();
        assertSaid(false);
        restart(true);
        assertSaid(false);
    }

    @Test public void itsTimeRunsFromTheFirstPicture() {
        start(true, 5000);
        assertSaid(true);
        pass(3000);
        assertSaid(true);
        pass(1000);
        assertSaid(false);
    }

    @Test public void leftBeforeItWasReadItIsSaidAgain() {
        start(true, 0);
        assertSaid(true);
        pass(500);
        leaveHome();
        pass(10_000);
        goHome();
        assertSaid(true);
        // Another app in front of it, then a restart.
        pass(500);
        home.onStop();
        pass(10_000);
        home.onStart();
        frame();
        assertSaid(true);
        restart(false);
        goHome();
        assertSaid(true);
    }

    @Test public void behindTheSetupPagesItWaits() {
        start(true, 0, 0f);
        pass(60_000);
        pane.setAlpha(1f);
        frame();
        assertSaid(true);
        pass(3000);
        assertSaid(true);
        pass(1000);
        assertSaid(false);
    }

    @Test public void thePhonesOwnStoreKeepsItOwed() {
        Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        LauncherWidgetRepository before = LauncherWidgetRepository.create(context);
        before.putRecord(new LauncherWidgetRecord(5, WidgetTestFixtures.PROVIDER, 0,
            LauncherWidgetRecord.State.ACTIVE, new WidgetCellRect(0, 0, 1, 1), new Bundle(), null));
        assertFalse(before.lossUntold());
        assertTrue(before.removeAppWidgets());
        LauncherWidgetRepository after = LauncherWidgetRepository.create(context);
        assertTrue(after.lossUntold());
        after.lossTold();
        assertFalse(LauncherWidgetRepository.create(context).lossUntold());
    }

    @Test public void anotherMessageDoesNotTakeItsPlaceForGood() {
        start(true, 0);
        pane.showNotice("No room on this page");
        pass(4000);
        assertEquals(View.GONE, notice().getVisibility());
        leaveHome();
        goHome();
        assertSaid(true);
    }

    @Test public void nothingIsSaidWhereNothingWasLost() {
        WidgetCellRect corner = new WidgetCellRect(0, 0, 1, 1);
        assertTrue(new LauncherWidgetRepository(storage)
            .addAppAt(new AppRef("com.example", "Main"), 0, corner, new Bundle()) != null);
        start(true, 0);
        assertSaid(false);
        leaveHome();
        goHome();
        assertSaid(false);
    }

    private void restart(boolean onHome) {
        tearDown();
        start(onHome, 0);
    }

    private void goHome() {
        homeInFront = true;
        pane.setVisibility(View.VISIBLE);
        home.onWallPageShown(true);
        frame();
    }

    private void leaveHome() {
        homeInFront = false;
        home.onWallPageLeaving();
        pane.setVisibility(View.INVISIBLE);
        frame();
    }

    private void pass(long ms) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }

    private void frame() {
        pane.invalidate();
        pane.requestLayout();
        pass(20);
    }

    @NonNull private TextView notice() { return pane.findViewById(R.id.widget_pane_notice); }

    private void assertSaid(boolean said) {
        TextView notice = notice();
        boolean stands = notice.isShown()
            && pane.getContext().getString(R.string.widget_wall_reset).contentEquals(notice.getText());
        if (said) assertTrue("it stands on Home", stands);
        else assertFalse("it does not stand", stands);
    }

    /** A page whose first layout takes its time, as on a busy phone. */
    private static final class SlowOnce extends View {
        private long ms;
        SlowOnce(Context context, long ms) { super(context); this.ms = ms; }
        @Override protected void onMeasure(int width, int height) {
            super.onMeasure(width, height);
            if (ms > 0) ShadowSystemClock.advanceBy(Duration.ofMillis(ms));
            ms = 0;
        }
    }
}
