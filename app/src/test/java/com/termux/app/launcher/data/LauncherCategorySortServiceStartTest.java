package com.termux.app.launcher.data;

import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Looper;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowService;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import java.util.Collections;

/** A second start while a sort runs (the row tapped again) must leave the run and its service up. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class LauncherCategorySortServiceStartTest {

    private ServiceController<LauncherCategorySortService> controller;

    @After
    public void tearDown() {
        // onDestroy ends the run in the shared static state for the next test.
        if (controller != null) controller.destroy();
    }

    @Test
    public void secondStartDuringARun_doesNotStopTheService() {
        controller = Robolectric.buildService(LauncherCategorySortService.class).create();
        LauncherCategorySortService service = controller.get();

        // The main looper is paused, so the run cannot finish before the second start lands.
        service.onStartCommand(sortIntent(), 0, 1);
        assertTrue(LauncherCategorySortService.isRunning());

        service.onStartCommand(sortIntent(), 0, 2);

        ShadowService shadow = shadowOf(service);
        assertFalse("a second start stopped the service under its run", shadow.isStoppedBySelf());
        assertFalse("a second start dropped the run's foreground", shadow.isForegroundStopped());
        assertTrue(LauncherCategorySortService.isRunning());
    }

    @Test
    public void aRunEndingAfterTheServiceIsDestroyed_leavesTheDeadServiceAlone() throws Exception {
        controller = Robolectric.buildService(LauncherCategorySortService.class).create();
        LauncherCategorySortService service = controller.get();
        service.onStartCommand(sortIntent(), 0, 1);
        controller.destroy();
        controller = null;
        // Only the run's end, on the main thread, clears a cancel: the sign that it arrived.
        LauncherCategorySortService.cancel();

        long until = System.currentTimeMillis() + 20_000L;
        while (LauncherCategorySortService.isCancelRequested() && System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        assertFalse("the run's end never arrived", LauncherCategorySortService.isCancelRequested());

        ShadowService shadow = shadowOf(service);
        assertFalse("the run's end stopped a destroyed service's foreground", shadow.isForegroundStopped());
        assertFalse("the run's end stopped a destroyed service", shadow.isStoppedBySelf());
    }

    /** A sort for review that cannot run is kept with its reason, so the drawer can ask it again. */
    @Test
    public void aProposalThatFails_isKeptToAskAgain() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        ComponentName name = new ComponentName("com.example.audio", "com.example.audio.Main");
        ShadowPackageManager packages = shadowOf(app.getPackageManager());
        packages.addActivityIfNotPresent(name);
        packages.addIntentFilterForActivity(name, launcherFilter());
        LauncherAppDataProvider.getInstance(app).invalidate();
        controller = Robolectric.buildService(LauncherCategorySortService.class).create();

        controller.get().onStartCommand(LauncherCategoryAsk.everyApp().into(
            new Intent(LauncherCategorySortService.ACTION_PROPOSE)), 0, 1);
        assertTrue(LauncherCategorySortService.isProposing());

        awaitRunEnd();
        LauncherCategoryAsk kept = new LauncherCategoryReviewStore(app).asked();
        assertNotNull("the failed question was lost", kept);
        assertNotNull("its reason was lost", kept.error);
        assertNull(kept.fill);
    }

    /** Suggestions kept twice: the first sort read the older list, so its end answers only itself. */
    @Test
    public void everyAppAskedTwice_isTwoQuestions() {
        LauncherCategoryReviewStore store = new LauncherCategoryReviewStore(RuntimeEnvironment.getApplication());
        LauncherCategoryAsk first = LauncherCategoryAsk.everyApp();
        store.keepAsked(first);
        store.keepAsked(LauncherCategoryAsk.everyApp());

        store.dropAsked(first);

        assertNotNull(store.asked());
    }

    /** A delete during a fill: the fill's end must not take the newer question with it. */
    @Test
    public void aQuestionAskedDuringAnotherRun_outlivesThatRun() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        LauncherCategorySortService service =
            (controller = Robolectric.buildService(LauncherCategorySortService.class).create()).get();
        // No app to fill it with: the first run ends answered.
        service.onStartCommand(LauncherCategoryAsk.fill("no_such").into(
            new Intent(LauncherCategorySortService.ACTION_PROPOSE)), 0, 1);
        service.onStartCommand(LauncherCategoryAsk.deleted("games", Collections.singletonList("com.example.game"))
            .into(new Intent(LauncherCategorySortService.ACTION_PROPOSE)), 0, 2);

        awaitRunEnd();

        LauncherCategoryAsk kept = new LauncherCategoryReviewStore(app).asked();
        assertNotNull("the newer question was lost with the run", kept);
        assertEquals("games", kept.deleted);
    }

    private static void awaitRunEnd() throws InterruptedException {
        long until = System.currentTimeMillis() + 20_000L;
        while (LauncherCategorySortService.isRunning() && System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
    }

    private static IntentFilter launcherFilter() {
        IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
        filter.addCategory(Intent.CATEGORY_LAUNCHER);
        return filter;
    }

    private static Intent sortIntent() {
        return new Intent(LauncherCategorySortService.ACTION_SORT);
    }
}
