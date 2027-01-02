package com.termux.app.wall;

import com.termux.app.look.WallPagesMigration;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import android.app.Application;
import com.termux.app.page.PageKind;
import com.termux.app.page.StartInPolicy;
import com.termux.app.page.UseAs;

/**
 * The controller's jobs on the wall's row: which pages stand on it, the seam out of
 * Home both ways, where the home press and a cold start land, keeping the page across an activity
 * recreate, and lending the display's frame to its window.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PaneWallControllerTest {

    /** A host with a number of Home pages, one in front. */
    private static final class Host implements WallFacts, WallHome {
        final WallLanding landing = new WallLanding() {
            @Override public void landed(PageKind page) { settled.add(page); }
        };
        boolean reduced = true;
        int homePages = 3;
        int homePage;
        int homePress;
        float homeShift;
        boolean aiPage;
        UseAs useAs = UseAs.HOME;
        WallPages pages;
        boolean placeAfter;
        final java.util.List<Integer> passed = new java.util.ArrayList<>();
        final java.util.List<PageKind> settled = new java.util.ArrayList<>();

        @Override public int count() { return homePages; }
        @Override public int index() { return homePage; }
        @Override public void show(int index) { homePage = index; }
        @Override public int pressPage() { return homePress; }
        @Override public float shiftFraction() { return homeShift; }
        @Override public boolean reducedMotion() { return reduced; }
        @Override public boolean aiPage() { return aiPage; }
        @Override public boolean canPassPastEnd(PageKind page, int steps) {
            return placeAfter && page == PageKind.HOME && steps > 0;
        }
        @Override public boolean passPastEnd(PageKind page, int steps) {
            if (!canPassPastEnd(page, steps)) return false;
            passed.add(steps);
            return true;
        }
        @Override public WallPages wallPages() { return pages; }
        @Override public UseAs useAs() { return useAs; }
        @Override public boolean isPlankTiltEnabled() { return !reduced; }
    }

    private Activity activity;
    private PaneWallLayout wall;
    private Host host;
    private PaneWallController controller;

    @Before public void build() {
        // A recycled velocity tracker can carry an earlier test's movements under Robolectric.
        FreshVelocityTrackers.drainPool();
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        host = new Host();
        controller = newController(host);
        wall = controller.wall();
    }

    private PaneWallController newController(Host withHost) {
        PaneWallLayout layout = new PaneWallLayout(activity);
        View terminal = new FrameLayout(activity);
        View widgets = new FrameLayout(activity);
        layout.addView(terminal);
        layout.addView(widgets);
        PaneWallController made = new PaneWallController(layout, withHost);
        made.setLanding(withHost.landing);
        made.setHome(withHost);
        made.attachTerminalPage(terminal);
        layout.setPageView(PageKind.HOME, widgets);
        made.refreshPages();
        layout.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        layout.layout(0, 0, 1080, 1800);
        return made;
    }

    /** The AI page left of {@code count} Home pages, ids from 1. */
    private void aiPageAndHomes(int count) {
        host.pages = WallPagesMigration.seed("home", 0, "home", count);
        host.homePages = count;
        host.aiPage = true;
        controller.refreshPages();
    }

    /** Slides at full motion from here on. */
    private void moving() {
        host.reduced = false;
        controller.refreshPages();
    }

    // ---- Used as a terminal only ---------------------------------------------------------------

    @Test public void terminalOnlyTakesHomeOffTheWallAndHomeScreenBringsItBack() {
        aiPageAndHomes(2);
        controller.goHome(false);
        assertEquals(PageKind.HOME, controller.currentPage());

        host.useAs = UseAs.TERMINAL;
        controller.refreshPages();

        assertEquals("nor the AI page", Collections.singletonList(PageKind.TERMINAL),
            controller.cellKinds());
        assertEquals(PageKind.TERMINAL, controller.currentPage());
        assertFalse("launcherctl's wall.go home is refused", controller.goTo("home"));
        assertFalse(controller.goTo("widgets"));
        controller.goHome(false);
        controller.landOnColdStart(StartInPolicy.START_IN_HOME);
        assertEquals(PageKind.TERMINAL, controller.currentPage());

        host.useAs = UseAs.HOME;
        controller.refreshPages();
        assertEquals(Arrays.asList(PageKind.ASSISTANT, PageKind.HOME, PageKind.HOME),
            controller.cellKinds());
        controller.goHome(false);
        assertEquals(PageKind.HOME, controller.currentPage());
    }

    // ---- Where the names and the home press go -------------------------------------------------

    @Test public void onlyAPressFromAnotherKindOfPageToAHomePageTurnsToIt() {
        aiPageAndHomes(2);
        controller.goToAssistantPage(false);
        assertTrue("the AI page to Home", controller.goHomeTurnsToHomePage());

        controller.goHome(false);
        assertFalse("on Home already", controller.goHomeTurnsToHomePage());

        host.useAs = UseAs.TERMINAL;
        controller.refreshPages();
        assertFalse("Terminal only: the press stays with the Workspaces",
            controller.goHomeTurnsToHomePage());
    }

    @Test public void thePagesAreALineNotARing() {
        aiPageAndHomes(1);
        controller.goHome(false);
        assertFalse("nothing is right of Home's last page", controller.goTo("right"));
        assertTrue(controller.goTo("left"));
        assertEquals(PageKind.ASSISTANT, controller.currentPage());
        assertFalse("nothing is left of the AI page", controller.goTo("left"));
        assertFalse(controller.goTo("nowhere"));
        assertFalse(controller.goTo((String) null));
        assertEquals(PageKind.ASSISTANT, controller.currentPage());
    }

    // ---- Leaving Home by its own swipe ---------------------------------------------------------

    @Test public void theSeamLeavesHomeOnlyWhereTheWallGoesOn() {
        controller.goHome(false);
        assertFalse(controller.homeSeam().canLeaveForward());
        assertFalse(controller.homeSeam().canLeaveBackward());
        aiPageAndHomes(1);
        assertTrue("the AI page", controller.homeSeam().canLeaveBackward());
        assertFalse(controller.homeSeam().canLeaveForward());
    }

    @Test public void besideHomeSwipeEntersWorkspaceOne() {
        controller.goHome(false);
        assertFalse("Home alone, nothing after it", controller.homeSeam().canLeaveForward());

        host.placeAfter = true;
        assertTrue("Workspace 1 follows Home's last page", controller.homeSeam().canLeaveForward());
        controller.homeSeam().begin();
        controller.homeSeam().drag(-40f);
        controller.homeSeam().end(0f);
        assertTrue("a short swipe stays on Home", host.passed.isEmpty());

        controller.homeSeam().begin();
        controller.homeSeam().drag(-900f);
        controller.homeSeam().end(-3000f);
        assertEquals("a committed swipe enters Workspace 1", Collections.singletonList(1), host.passed);
        assertEquals(PageKind.HOME, controller.currentPage());
    }

    @Test public void onlyTheAiPageHasABorderToPageBy() {
        assertFalse(controller.isBorderPagingEnabled(PageKind.HOME));
        assertTrue(controller.isBorderPagingEnabled(PageKind.ASSISTANT));
    }

    /**
     * The slide from the AI page to Home by touch, as the phone sends it: held still on the
     * border past the hold, drawn to the left and let go with no speed past the middle.
     */
    @Config(qualifiers = "xxhdpi")
    @Test public void aHeldBorderDragOffTheAiPageReachesHome() {
        Host moving = new Host();
        moving.reduced = false;
        moving.pages = WallPagesMigration.seed("home", 0, "home", 1);
        moving.homePages = 1;
        moving.aiPage = true;
        PaneWallController row = laidOutOnAWindow(moving);
        PaneWallLayout layout = row.wall();
        assertTrue(row.goToAssistantPage(false));
        idle();

        float edge = layout.getWidth() - 6f;
        layout.dispatchTouchEvent(touch(android.view.MotionEvent.ACTION_DOWN, edge, 700f, 0L));
        letTheHoldElapse();
        assertTrue("the hold claims the border", layout.isDragging());
        for (int i = 1; i <= 20; i++) {
            layout.dispatchTouchEvent(touch(android.view.MotionEvent.ACTION_MOVE, edge - i * 40f,
                700f, 1000L + i * 17L));
        }
        layout.dispatchTouchEvent(touch(android.view.MotionEvent.ACTION_UP, edge - 800f, 700f, 1360L));
        idle();
        assertEquals(PageKind.HOME, row.currentPage());
        assertEquals(0f, layout.offsetPx(), 0f);
    }

    /** A wall the size of the phone's, Home's real frame on it, attached to a window and laid out. */
    private PaneWallController laidOutOnAWindow(Host withHost) {
        PaneWallLayout layout = new PaneWallLayout(activity);
        View terminal = new FrameLayout(activity);
        layout.addView(terminal);
        PaneWallController made = new PaneWallController(layout, withHost);
        made.setLanding(withHost.landing);
        made.setHome(withHost);
        made.attachTerminalPage(terminal);
        made.attachWidgetsPage(LayoutInflater.from(activity));
        android.view.ViewGroup.MarginLayoutParams margins =
            (android.view.ViewGroup.MarginLayoutParams) terminal.getLayoutParams();
        margins.setMargins(22, 20, 22, 300);
        terminal.setLayoutParams(margins);
        activity.setContentView(layout);
        layout.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1500, View.MeasureSpec.EXACTLY));
        layout.layout(0, 0, 1080, 1500);
        made.refreshPages();
        idle();
        return made;
    }

    private static android.view.MotionEvent touch(int action, float x, float y, long timeMs) {
        return android.view.MotionEvent.obtain(0L, timeMs, action, x, y, 0);
    }

    private static void letTheHoldElapse() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(com.termux.view.HoldTiming.holdTimeoutMs() + 20L));
    }

    // ---- Cold start and recreation -------------------------------------------------------------

    @Test public void aColdStartOnHomeGoesToThePressPageAndOneInAWorkspaceMovesNothing() {
        aiPageAndHomes(3);
        controller.goToAssistantPage(false);
        controller.landOnColdStart(StartInPolicy.START_IN_TERMINAL);
        assertEquals(PageKind.ASSISTANT, controller.currentPage());

        host.homePage = 1;
        controller.landOnColdStart(StartInPolicy.START_IN_HOME);
        assertEquals(PageKind.HOME, controller.currentPage());
        assertEquals(0, host.homePage);

        controller.goToAssistantPage(false);
        controller.landOnColdStart("nonsense");
        assertEquals(PageKind.HOME, controller.currentPage());
    }

    @Test public void thePageInFrontSurvivesARecreate() {
        aiPageAndHomes(3);
        controller.goToHomePageAt(1, false);
        Bundle home = new Bundle();
        controller.onSaveInstanceState(home);
        controller.goToAssistantPage(false);
        Bundle assistant = new Bundle();
        controller.onSaveInstanceState(assistant);

        Host again = new Host();
        again.pages = host.pages;
        again.aiPage = true;
        PaneWallController recreated = newController(again);
        assertTrue(recreated.restoreInstanceState(home));
        assertEquals(PageKind.HOME, recreated.currentPage());
        assertEquals(2, recreated.wall().currentPageId());
        assertEquals(1, again.homePage);
        assertTrue(recreated.restoreInstanceState(assistant));
        assertEquals(PageKind.ASSISTANT, recreated.currentPage());
    }

    @Test public void restoreToleratesNothingAndNonsense() {
        aiPageAndHomes(3);
        controller.goToAssistantPage(false);
        assertFalse(controller.restoreInstanceState(null));
        assertFalse(controller.restoreInstanceState(new Bundle()));
        assertEquals(PageKind.ASSISTANT, controller.currentPage());

        // The old place names are not read; an unknown half falls back to Home page 1.
        Bundle stale = new Bundle();
        stale.putString(PaneWallController.ARG_HALF, "TERMINAL");
        host.homePage = 2;
        assertTrue(controller.restoreInstanceState(stale));
        assertEquals(PageKind.HOME, controller.currentPage());
        assertEquals(0, host.homePage);
    }

    @Test public void theSidePagesAreBuiltOnlyWhenAskedForAndOnlyOnce() {
        PaneWallLayout bare = new PaneWallLayout(activity);
        View terminal = new FrameLayout(activity);
        bare.addView(terminal);
        PaneWallController built = new PaneWallController(bare, new Host());
        built.attachTerminalPage(terminal);
        assertFalse(built.hasWidgetsPage());
        assertNull(built.displayWindow());
        assertNull("registered on the wall only once built", bare.pageView(PageKind.HOME));

        LayoutInflater inflater = LayoutInflater.from(activity);
        built.attachWidgetsPage(inflater);
        assertTrue(built.hasWidgetsPage());
        View widgets = bare.pageView(PageKind.HOME);
        assertNotNull(widgets);
        assertEquals("added as the leftmost child", widgets, bare.getChildAt(0));

        built.attachWidgetsPage(inflater);
        assertSame("a second call does not rebuild the grid", widgets,
            bare.pageView(PageKind.HOME));
        assertEquals(2, bare.getChildCount());
    }

    // ---- The row's live position, for the wallpaper's pan --------------------------------------

    private static final float ROW_EPS = 0.01f;

    @Test public void eachPageRestsAtItsPlaceInTheRow() {
        assertEquals("three Home pages", 3, controller.rowCount());
        controller.goHome(false);
        assertEquals(0f, controller.rowPosition(), ROW_EPS);
        host.homePage = 2;
        assertEquals(2f, controller.rowPosition(), ROW_EPS);

        aiPageAndHomes(3);
        assertEquals("the AI page stands before them", 4, controller.rowCount());
        controller.goToHomePageAt(2, false);
        assertEquals(3f, controller.rowPosition(), ROW_EPS);
        controller.goToAssistantPage(false);
        assertEquals(0f, controller.rowPosition(), ROW_EPS);
    }

    @Test public void homesOwnSwipeMovesTheRowBetweenHomePages() {
        controller.goHome(false);
        host.homePage = 1;
        // Home page 2 dragged 0.3 widths left: Home page 3 is coming in.
        host.homeShift = -0.3f;
        assertEquals(1.3f, controller.rowPosition(), ROW_EPS);
        // Committed: Home page 3 in front, entering from 0.7 widths to the right.
        host.homePage = 2;
        host.homeShift = 0.7f;
        assertEquals(1.3f, controller.rowPosition(), ROW_EPS);
    }

    @Test public void theSeamDragRunsFromHomePageOneToTheAiPage() {
        aiPageAndHomes(3);
        controller.goHome(false);
        controller.homeSeam().begin();
        controller.homeSeam().drag(432f);
        assertEquals("0.4 of the way from Home page 1 to the AI page", 0.6f,
            controller.rowPosition(), ROW_EPS);
        controller.homeSeam().end(3000f);
        assertEquals(PageKind.ASSISTANT, controller.currentPage());
        assertEquals(0f, controller.rowPosition(), ROW_EPS);
    }

    @Test public void aSlideAcrossTheRowStartsWhereTheWallLeftAndEndsWhereItLands() {
        aiPageAndHomes(3);
        controller.goToAssistantPage(false);
        moving();
        // The home press set to Home page 3: the wall slides one view, the row runs from 0 to 3.
        host.homePress = 2;
        controller.goHome(true);
        assertEquals(PageKind.HOME, controller.currentPage());
        assertEquals(0f, controller.rowPosition(), 0.05f);
        idle();
        assertEquals(3f, controller.rowPosition(), ROW_EPS);
    }

    // ---- Home's pages --------------------------------------------------------------------------

    @Test public void aHomePageChangeInsideTheRunAnnouncesItselfAsASettle() {
        aiPageAndHomes(2);
        controller.goHome(false);
        assertTrue(controller.goToHomePageAt(1, false));
        assertEquals(2, controller.wall().currentPageId());
        host.settled.clear();

        assertTrue("Back on Home 2 goes to Home 1", controller.goToHomePageOne(false));

        assertEquals(1, controller.wall().currentPageId());
        assertEquals("the change is told once, as a settle", Arrays.asList(PageKind.HOME),
            host.settled);
        assertFalse("already there", controller.goToHomePageOne(false));
    }

    @Test public void aHomePageTurnTheWallDidNotAskForNeverCarriesTheWallOffIt() {
        // Resting on Home 1, the frame's page is Home 2 and the wall has not heard it yet, and the ground
        // strip reads the current cell (TLHomeCard, 11-04: groundStop <- onWidgetPageRendered).
        aiPageAndHomes(2);
        controller.goHome(false);
        assertEquals(1, controller.wall().currentPageId());
        host.homePage = 1;
        assertEquals(1, controller.currentCellIndex());
        assertEquals(1, controller.wall().currentPageId());
        assertEquals(PageKind.HOME, controller.kindAt(0));
        assertEquals(1, wall.boundPageId(PageKind.HOME));
        // Told which page came in front, the wall goes with the frame.
        controller.onHomePageInFront(2);
        assertEquals(2, controller.wall().currentPageId());
        assertEquals(2, controller.currentCellIndex());
    }

    @Test public void theHomePressSlidesTheLiveFrameInNotTheHomePagesCard() {
        // The frame paged from Home 1 to Home 2 by its own swipe (no picture of Home 1 kept), then
        // the wall went to the AI page.
        aiPageAndHomes(2);
        controller.goHome(false);
        host.homePage = 1;
        controller.onHomePageInFront(2);
        controller.goToAssistantPage(false);
        assertEquals(2, wall.boundPageId(PageKind.HOME));
        moving();

        controller.goHome(true);

        assertTrue(wall.isMoving());
        assertEquals("the frame is bound to the target before the slide runs", 1,
            wall.boundPageId(PageKind.HOME));
        assertEquals("and turned to its page", 0, host.homePage);
        for (int frame = 0; frame < 40 && wall.isMoving(); frame++) {
            assertTrue("Home 1 is live at frame " + frame, wall.isLive(1));
            PageCardView card = wall.cardOf(1);
            assertTrue("no card over Home 1 at frame " + frame,
                card == null || card.getVisibility() != View.VISIBLE);
            org.robolectric.shadows.ShadowLooper.idleMainLooper(16,
                java.util.concurrent.TimeUnit.MILLISECONDS);
        }
        idle();
        assertEquals(1, controller.wall().currentPageId());
        assertEquals(0, host.homePage);
        assertEquals(0f, wall.offsetPx(), 0f);
    }

    @Test public void theHomePressOnTheHomePageDoesNotMove() {
        aiPageAndHomes(2);
        moving();
        controller.goHome(false);
        assertEquals(1, controller.wall().currentPageId());
        controller.goHome(true);
        assertEquals(1, controller.wall().currentPageId());
        assertFalse(wall.isMoving());
        assertEquals(0f, wall.offsetPx(), 0f);
    }

    // ---- The AI page ---------------------------------------------------------------------------

    @Test public void anAssistantPageBuiltBeforeTheRegistryIsRegisteredWithIt() {
        // The wall builds the Assistant's view as soon as it holds the page, before the activity
        // hands over its registry: the page must still be registered there, built on the
        // registry's host, or Back on the Assistant finds no front page and does nothing.
        WallPages seeded = WallPagesMigration.seed("home", 0, "home", 2, false);
        WallPages.Result added = seeded.add(PageKind.ASSISTANT, 1, null);
        assertTrue(added.ok());
        host.pages = added.pages;
        host.aiPage = true;
        controller.refreshPages();
        assertNotNull("the view is built before the registry", controller.assistantView());

        com.termux.app.page.Pages registry =
            new com.termux.app.page.Pages(com.termux.app.page.PageHost.NONE, () -> { });
        controller.setPages(registry);

        com.termux.app.page.Page page = registry.page(added.page.id);
        assertNotNull("the Assistant page is registered under its id", page);
        assertEquals(PageKind.ASSISTANT, page.kind());
        assertSame("the registered page is the one the wall shows", controller.assistantView(),
            page.view());
        registry.landed(added.page.id, PageKind.ASSISTANT);
        assertSame(page, registry.front());
    }

    @Test public void theDockHasThePagesOneViewUntilThePageIsGoneTo() {
        aiPageAndHomes(2);
        controller.goTo(PageKind.HOME, false);
        View page = controller.assistantView();
        assertSame(wall, page.getParent());
        FrameLayout dock = new FrameLayout(activity);
        int[] asked = {0};
        View lent = controller.lendAssistant(() -> {
            asked[0]++;
            dock.removeAllViews();
            controller.takeBackAssistant();
        });
        assertSame(page, lent);
        assertNull("it is off the wall", page.getParent());
        assertEquals(View.VISIBLE, page.getVisibility());
        dock.addView(page);
        assertTrue(controller.isAssistantLent());

        controller.goToAssistantPage(false);
        assertEquals("the wall asked for it once", 1, asked[0]);
        assertFalse(controller.isAssistantLent());
        assertSame(wall, page.getParent());
        assertEquals(PageKind.ASSISTANT, controller.currentPage());
    }

    /** Every way onto the page: a swipe on Home, one from the Dock or the top row, the page keys, by name. */
    @Test public void whateverLeadsToThePageBringsItsViewBack() {
        java.util.List<Runnable> ways = java.util.Arrays.asList(
            () -> {
                controller.homeSeam().begin();
                assertFalse("it is there as the wall starts to move", controller.isAssistantLent());
                controller.homeSeam().drag(432f);
                controller.homeSeam().end(3000f);
            },
            () -> {
                PagesDrag drag = controller.homePagesDrag(() -> null);
                assertTrue(drag.begin(-1));
                assertFalse("it is there as the wall starts to move", controller.isAssistantLent());
                drag.follow(432f);
                drag.end(-1, 432f, 3000f);
            },
            () -> assertTrue(controller.goTo("left")),
            () -> assertTrue(controller.goTo(PageKind.ASSISTANT, false)));
        aiPageAndHomes(2);
        FrameLayout dock = new FrameLayout(activity);
        for (int i = 0; i < ways.size(); i++) {
            controller.goTo(PageKind.HOME, false);
            dock.addView(controller.lendAssistant(() -> {
                dock.removeAllViews();
                controller.takeBackAssistant();
            }));
            ways.get(i).run();
            assertEquals("way " + i, PageKind.ASSISTANT, controller.currentPage());
            assertFalse("way " + i, controller.isAssistantLent());
            assertSame("way " + i, wall, controller.assistantView().getParent());
        }
    }

    @Test public void aPageTurnedOffWhileItIsLentIsLetGoOf() {
        aiPageAndHomes(2);
        controller.goTo(PageKind.HOME, false);
        FrameLayout dock = new FrameLayout(activity);
        dock.addView(controller.lendAssistant(() -> {
            dock.removeAllViews();
            controller.takeBackAssistant();
        }));
        host.aiPage = false;
        controller.refreshPages();
        assertEquals(0, dock.getChildCount());
        assertFalse(controller.isAssistantLent());
        assertNull(controller.lendAssistant(() -> { }));
    }

    @Test public void theHomePressAndAColdStartLandOnTheAiPageWhereItIsHome() {
        WallPages.Result added = WallPagesMigration.seed("home", 0, "home", 2, false)
            .add(PageKind.ASSISTANT, 1, null);
        host.pages = added.pages.setHome(added.page.id).pages;
        host.homePages = 2;
        host.aiPage = true;
        controller.refreshPages();
        controller.goTo(PageKind.HOME, false);
        assertFalse(controller.goHomeTurnsToHomePage());
        controller.goHome(false);
        assertEquals(PageKind.ASSISTANT, controller.currentPage());
        controller.goTo(PageKind.HOME, false);
        controller.landOnColdStart(StartInPolicy.START_IN_HOME);
        assertEquals(PageKind.ASSISTANT, controller.currentPage());
    }

    // ---- The registry's front ------------------------------------------------------------------

    @Test public void aLandingTellsTheLandingOnceAndRecordsTheFront() {
        controller.goHome(false);
        com.termux.app.page.Pages registry =
            new com.termux.app.page.Pages(com.termux.app.page.PageHost.NONE, () -> { });
        controller.setPages(registry);
        host.settled.clear();
        int id = wall.currentPageId();

        controller.onWallCellSettled(id, PageKind.HOME);

        assertEquals(Collections.singletonList(PageKind.HOME), host.settled);
        assertEquals(id, registry.frontId());
    }

    @Test public void theRegistryHoldsTheCommittedKindWhenTheLandingHearsItAndBeforeTheOffFront() {
        com.termux.app.page.Pages registry =
            new com.termux.app.page.Pages(com.termux.app.page.PageHost.NONE, () -> { });
        controller.setPages(registry);
        int[] off = new int[1];
        com.termux.app.page.Page applied = new com.termux.app.page.Page() {
            @Override public PageKind kind() { return PageKind.HOME; }
            @Override public View view() { return new View(activity); }
            @Override public com.termux.app.page.Rest rest(com.termux.app.page.Rest.Inputs in) { return null; }
            @Override public void onFront() { }
            @Override public void offFront() { off[0]++; }
            @Override public boolean onBack() { return false; }
        };
        final int appliedId = 9999;
        registry.put(appliedId, applied);
        registry.landed(appliedId, PageKind.HOME);
        registry.applyFront();
        java.util.List<String> seen = new java.util.ArrayList<>();
        controller.setLanding(new WallLanding() {
            @Override public void committed(PageKind page) {
                seen.add(page + " home=" + registry.isCommitted(PageKind.HOME)
                    + " terminal=" + registry.isCommitted(PageKind.TERMINAL) + " off=" + off[0]);
            }
        });

        controller.onWallCellChanged(wall.currentPageId() + 1, PageKind.TERMINAL);
        assertEquals("TERMINAL home=false terminal=true off=0", seen.get(0));
        assertEquals("the off-front runs after the landing heard the commit", 1, off[0]);

        registry.landed(appliedId, PageKind.HOME);
        registry.applyFront();
        controller.onWallCellChanged(appliedId, PageKind.HOME);
        assertEquals("HOME home=true terminal=false off=1", seen.get(1));
    }

    /** The Dock's pages follow the wall by this alone (#564): before a commit, before a rest, and as the pages are read. */
    @Test public void theWallSaysThatItsFrontMayHaveChangedBeforeItCommitsAndLands() {
        java.util.List<String> told = new java.util.ArrayList<>();
        controller.setLanding(new WallLanding() {
            @Override public void frontChanged() { told.add("front"); }
            @Override public void committed(PageKind page) { told.add("committed"); }
            @Override public void landed(PageKind page) { told.add("landed"); }
        });

        controller.onWallCellChanged(wall.currentPageId(), PageKind.HOME);
        controller.onWallCellSettled(wall.currentPageId(), PageKind.HOME);
        assertEquals(java.util.Arrays.asList("front", "committed", "front", "landed"), told);

        told.clear();
        controller.refreshPages();
        assertEquals("the Assistant's page may have come or gone", java.util.Collections.singletonList("front"), told);
    }

    // ---- The display's frame lent to a tiling window (#419) ------------------------------------

    /** A Display window on the tiling desktop, holding the frame the way the activity lends it. */
    private static com.termux.app.tiling.desktop.DisplayContent displayContentLending(
            PaneWallController row) {
        return new com.termux.app.tiling.desktop.DisplayContent(
            new com.termux.app.tiling.desktop.DisplayContent.Host() {
                @Override public View frame() { return row.lendDisplayWindow(); }
                @Override public void focus(boolean focused) { }
                @Override public void parked() { }
                @Override public boolean toggleKeyboard() { return false; }
            });
    }

    /** A tiling window's frame on the activity's window, as the desktop holds its windows. */
    private FrameLayout tileOnTheWindow() {
        FrameLayout tile = new FrameLayout(activity);
        activity.addContentView(tile, new FrameLayout.LayoutParams(1000, 900));
        return tile;
    }

    @Test public void aFrameLentToItsWindowIsShownThereAndItsSurfaceComesUp() {
        PaneWallController row = laidOutOnAWindow(host);
        com.termux.app.x11.X11PaneFrame frame =
            row.attachDisplayWindow(new com.termux.app.x11.X11PaneFrame(activity));
        idle();
        // The row has no Display cell (the tiling desktop's), so the wall puts the frame away.
        assertEquals(View.GONE, frame.getVisibility());
        FrameLayout tile = tileOnTheWindow();

        assertTrue(displayContentLending(row).attach(7L, 7L, tile));

        assertSame(tile, frame.getParent());
        assertEquals(View.VISIBLE, frame.getVisibility());
        assertEquals(0f, frame.getTranslationX(), 0f);
        assertTrue(frame.isShown());
        frame.applyRunning(true);
        assertEquals("the X view's surface is up in the window", View.VISIBLE,
            com.termux.app.x11.X11PaneFrameTestAccess.displaySurfaceVisibility(frame));
        tile.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY));
        tile.layout(0, 0, 1000, 900);
        assertEquals("the frame fills its window", 1000, frame.getWidth());
        assertEquals(900, frame.getHeight());
    }

    @Test public void aParkedFrameLeavesItsWindowAndComesBackShownOnTheNextOpen() {
        PaneWallController row = laidOutOnAWindow(host);
        com.termux.app.x11.X11PaneFrame frame =
            row.attachDisplayWindow(new com.termux.app.x11.X11PaneFrame(activity));
        idle();
        com.termux.app.tiling.desktop.DisplayContent content = displayContentLending(row);
        assertTrue(content.attach(7L, 7L, tileOnTheWindow()));
        frame.applyRunning(true);

        content.park(7L, 7L);
        assertNull("parked, the frame stands nowhere", frame.getParent());
        assertSame("and stays the controller's display window", frame, row.displayWindow());
        // The wall's Display page holds no view: nothing the wall places is the lent frame.
        row.refreshPages();
        idle();
        assertNull(frame.getParent());

        FrameLayout next = tileOnTheWindow();
        assertTrue(content.attach(8L, 8L, next));
        assertSame(next, frame.getParent());
        assertEquals(View.VISIBLE, frame.getVisibility());
        assertEquals(View.VISIBLE,
            com.termux.app.x11.X11PaneFrameTestAccess.displaySurfaceVisibility(frame));
    }

    /** Lets every spring and slide run out. */
    private static void idle() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofMillis(3000L));
    }
}
