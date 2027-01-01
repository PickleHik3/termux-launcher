package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.pin.HomePinTarget;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/**
 * A widget is on its way to Home while another app's screen is in front: Android asks whether Home may have it, or
 * the widget's own setup is open. The window behind it may be rebuilt, and apps may come and go, before the answer.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetAddUnderwayTest {
    private static final int ASKED = 4714;
    private static final int SETUP = 4715;

    /** Home as the phone keeps it, and Android's own widget service: both outlive a window. */
    private final WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
    private WidgetTestFixtures.Platform platform;
    private ActivityController<ComponentActivity> window;
    private LauncherWidgetRepository repository;
    private LauncherWidgetHostController widgets;
    private WidgetPaneView pane;
    private WidgetPaneController home;

    @Before
    public void setUp() {
        window = Robolectric.buildActivity(ComponentActivity.class).create();
        platform = new WidgetTestFixtures.Platform(window.get());
        build();
    }

    /** What the launcher makes in a new window: in onCreate, then onStart. */
    private void build() {
        ComponentActivity activity = window.get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        repository = new LauncherWidgetRepository(storage);
        widgets = new LauncherWidgetHostController(activity, repository, platform);
        pane = new WidgetPaneView(activity);
        activity.setContentView(pane);
        home = new WidgetPaneController(pane, widgets, new WidgetPaneController.Host() {
            @Override public boolean reducedMotion() { return true; }
            @Override public boolean isWidgetSurfaceShowing() { return true; }
            @Override public void captureWidgetSurfaceOrigin() { }
            @Override public void restoreWidgetSurfaceOrigin() { }
        });
        window.start().postCreate(null).resume().visible();
        widgets.onStart();
        idle();
    }

    /** Android rebuilds the window, as for dark mode or a larger font, and hands it what it kept. */
    private void rebuild() {
        Bundle kept = new Bundle();
        window.pause().stop().saveInstanceState(kept);
        home.destroy();
        window.destroy();
        window = Robolectric.buildActivity(ComponentActivity.class).create(kept);
        build();
    }

    /** An app asks to pin its widget to Home. */
    @NonNull
    private Card pin(boolean withSetup) {
        Card card = new Card();
        AppWidgetProviderInfo info = WidgetTestFixtures.info(withSetup);
        info.minWidth = info.minHeight = 100;
        home.pinTarget().placeWidget(info, card);
        idle();
        assertNotNull("the widget is on its way", repository.pending());
        return card;
    }

    private void answer(int screen, boolean yes) { answer(screen, yes, screen == SETUP); }

    private void answer(int screen, boolean yes, boolean withSetup) {
        WidgetAddTransaction pending = repository.pending();
        int id = pending == null ? platform.nextId - 1 : pending.appWidgetId;
        if (yes) platform.info.put(id, WidgetTestFixtures.info(withSetup));
        assertTrue(widgets.handleActivityResult(screen, yes ? Activity.RESULT_OK : Activity.RESULT_CANCELED,
            new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)));
        idle();
    }

    private void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        pane.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        pane.layout(0, 0, 1080, 1800);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** Every cell of page {@code page} taken by an app. */
    private void fill(int page) {
        WidgetGridDefinition grid = repository.gridDefinition();
        for (int row = 0; row < grid.rows; row++) for (int column = 0; column < grid.columns; column++)
            assertNotNull(repository.addAppAt(new AppRef("com.app" + page + "." + row + "." + column, "Main"), page,
                new WidgetCellRect(column, row, column + 1, row + 1), new Bundle()));
        idle();
    }

    /** What Home's notice says, or null while none is up. */
    @Nullable
    private String notice() {
        TextView notice = pane.findViewById(R.id.widget_pane_notice);
        return notice.getVisibility() == View.VISIBLE ? notice.getText().toString() : null;
    }

    private static final class Card implements HomePinTarget.WidgetResult {
        boolean failed;
        boolean placed;
        boolean newPage;

        @Override public void onPlaced(int appWidgetId, boolean made) {
            placed = true;
            newPage = made;
        }

        @Override public void onFailed() { failed = true; }
    }

    /** Home is full, so the pin makes a page; the user says no: the page goes again. */
    @Test
    public void aRefusedPinLeavesNoBlankPage() {
        fill(0);
        Card card = pin(false);
        assertEquals("the pin made a page", 2, repository.pageCount());
        answer(ASKED, false);
        assertTrue("the card hears it", card.failed);
        assertEquals("and the page is gone", 1, repository.pageCount());
    }

    @Test
    public void aPinWithAYesStandsOnThePageItMade() {
        fill(0);
        Card card = pin(false);
        answer(ASKED, true);
        assertTrue("the card hears it", card.placed && card.newPage);
        assertEquals(2, repository.pageCount());
        assertEquals(1, repository.recordsOnPage(1).size());
    }

    /** The same no, with the pages in another order by then. */
    @Test
    public void aRefusedPinTakesItsOwnPageWhereverItStandsNow() {
        fill(0);
        int first = repository.pageIdAt(0);
        pin(false);
        int blank = repository.addFreshPage();
        int own = repository.pageIdAt(blank);
        assertTrue("the user's own blank page moves before the pin's", repository.movePage(blank, 1));
        answer(ASKED, false);
        assertEquals("the user's blank page stays, the pin's goes", Arrays.asList(first, own), repository.pageIds());
    }

    @Test
    public void aNoIsSaidAfterTheWindowWasRebuilt() {
        fill(0);
        pin(false);
        assertFalse("no app comes from the drawer meanwhile", home.canTakeAppDrop());
        rebuild();
        assertNull("nothing is over yet", notice());
        assertFalse("nor in the new window", home.canTakeAppDrop());
        answer(ASKED, false);
        assertEquals(window.get().getString(R.string.widget_add_failed), notice());
        assertTrue("Home takes apps again", home.canTakeAppDrop());
        assertEquals("and keeps no blank page", 1, repository.pageCount());
    }

    @Test
    public void aYesBringsTheWidgetAfterTheWindowWasRebuilt() {
        pin(false);
        rebuild();
        answer(ASKED, true);
        assertEquals("the widget stands on Home", 1, repository.records().size());
        assertNull(notice());
    }

    /** A widget's app is updated while Android asks. */
    @Test
    public void aYesBringsTheWidgetThoughAppsChangedMeanwhile() {
        Card card = pin(false);
        widgets.onProvidersChanged();
        idle();
        assertNull("nothing is over yet", notice());
        answer(ASKED, true);
        assertTrue("the card hears it", card.placed);
        assertEquals("the widget stands on Home", 1, repository.records().size());
    }

    /** A yes, then the widget's own setup, and the window is rebuilt during either. */
    @Test
    public void aWidgetWithASetupComesAfterTheWindowWasRebuiltTwice() {
        pin(true);
        rebuild();
        platform.info.put(repository.pending().appWidgetId, WidgetTestFixtures.info(true));
        assertTrue(widgets.handleActivityResult(ASKED, Activity.RESULT_OK,
            new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, repository.pending().appWidgetId)));
        idle();
        assertEquals("its setup opens once", 1, platform.configureLaunches);
        rebuild();
        assertEquals("and not again", 1, platform.configureLaunches);
        answer(SETUP, true);
        assertEquals("the widget stands on Home", 1, repository.records().size());
    }

    /** Pins, answers, rebuilt windows, apps updated and pages moved, in any order: Home and the add agree after each. */
    @Test
    public void inAnyOrderHomeKnowsWhetherAWidgetIsOnItsWay() {
        for (int seed = 0; seed < 40; seed++) {
            if (seed > 0) {
                home.destroy();
                window.pause().stop().destroy();
                storage.value = null;
                platform.info.clear();
                window = Robolectric.buildActivity(ComponentActivity.class).create();
                build();
            }
            Random random = new Random(seed);
            if (random.nextBoolean()) fill(0);
            Set<Integer> own = new HashSet<>();
            int placed = 0;
            int opened = platform.configureLaunches;
            boolean waiting = false, setup = false, inSetup = false;
            StringBuilder log = new StringBuilder("seed " + seed + ":");
            for (int step = 0; step < 20; step++) {
                int what = random.nextInt(8);
                if (what < 2 && !waiting) {
                    setup = random.nextBoolean();
                    log.append(setup ? " pin with a setup;" : " pin;");
                    pin(setup);
                    waiting = true;
                    inSetup = false;
                } else if (what < 4 && waiting) {
                    boolean yes = random.nextInt(3) > 0;
                    log.append(yes ? " yes;" : " no;");
                    answer(inSetup ? SETUP : ASKED, yes, setup);
                    inSetup = yes && setup && !inSetup;
                    if (inSetup) opened++;
                    else waiting = false;
                    if (yes && !inSetup) placed++;
                    assertEquals(log + " a no is said", !yes, notice() != null);
                } else if (what == 4) {
                    log.append(" window rebuilt;");
                    rebuild();
                    assertNull(log + " nothing is said", notice());
                } else if (what == 5) {
                    log.append(" an app updated;");
                    widgets.onProvidersChanged();
                    idle();
                } else if (what == 6) {
                    log.append(" a page added;");
                    own.add(repository.pageIdAt(repository.addFreshPage()));
                    idle();
                } else {
                    int pages = repository.pageCount();
                    int from = random.nextInt(pages), to = random.nextInt(pages);
                    log.append(" page ").append(from + 1).append(" to ").append(to + 1).append(';');
                    repository.movePage(from, to);
                    idle();
                }
                assertEquals(log + " waiting", waiting, widgets.awaitsAnswer());
                assertEquals(log + " in the store", waiting, repository.pending() != null);
                assertEquals(log + " apps from the drawer", !waiting, home.canTakeAppDrop());
                assertEquals(log + " setups opened", opened, platform.configureLaunches);
                int widgetsThere = 0;
                for (LauncherWidgetRecord record : repository.records()) if (record.hasPlatformId()) widgetsThere++;
                assertEquals(log + " widgets", placed, widgetsThere);
                for (int page = 0; page < repository.pageCount() && repository.pageCount() > 1; page++) {
                    boolean held = !repository.recordsOnPage(page).isEmpty() || waiting && repository.pending().page == page;
                    if (held) own.remove(repository.pageIdAt(page));
                    assertTrue(log + " blank page " + repository.pageIdAt(page), held || own.contains(repository.pageIdAt(page)));
                }
                assertTrue(log + " the user's blank pages " + own, repository.pageIds().containsAll(own));
                // A notice goes after three and a half seconds.
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
            }
        }
    }

    /** The launcher starts anew and Android has nothing to answer: what was on its way is let go, without a word. */
    @Test
    public void aQuestionNobodyAnswersIsLetGoAtTheNextStart() {
        pin(false);
        startAnew();
        assertNull("nothing waits", repository.pending());
        assertNull("and nothing is said", notice());
        assertTrue(home.canTakeAppDrop());
    }

    /** The phone restarts while the widget's own setup is open. */
    @Test
    public void aSetupNobodyFinishesIsLetGoAtTheNextStart() {
        pin(true);
        answer(ASKED, true, true);
        assertEquals("its setup opens", 1, platform.configureLaunches);
        int id = repository.pending().appWidgetId;
        startAnew();
        assertNull("nothing waits", repository.pending());
        assertEquals("nor opens again", 1, platform.configureLaunches);
        assertTrue("Android has its number back", platform.deleted.contains(id));
        assertNull("and nothing is said", notice());
        pin(false);
        answer(ASKED, true, false);
        assertEquals("the next one comes", 1, repository.records().size());
    }

    private void startAnew() {
        home.destroy();
        window.pause().stop().destroy();
        window = Robolectric.buildActivity(ComponentActivity.class).create();
        build();
    }
}
