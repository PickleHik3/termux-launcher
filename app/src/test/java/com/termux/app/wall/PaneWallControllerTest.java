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

/**
 * The controller's jobs on the wall's row (ADR 0008): which pages exist (Home always, the
 * Terminal page with or without a window, ADR 0016 section 6), the seam both ways,
 * where the home press and a cold start land, keeping the row position across an activity
 * recreate, and the display window standing as the Terminal's page while it is in front.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PaneWallControllerTest {

    /** A host with a number of Home pages and windows, each with one in front. */
    private static final class Host implements WallFacts, WallHome, WallDisplay,
            WallPose.Reader {
        final WallTerminal terminal = new WallTerminal() {
            @Override public int count() { return innerCount(PageKind.TERMINAL); }
            @Override public int index() { return innerIndex(PageKind.TERMINAL); }
            @Override public void show(int index) { showInnerPage(PageKind.TERMINAL, index); }
            @Override public boolean canStartShell() { return canStartTerminal(); }
            @Override public boolean startShell() { return startTerminalShell(); }
            @Override public void stepBegin(int steps) { onInnerStepBegin(PageKind.TERMINAL, steps); }
            @Override public void step(int steps, float fromPx) { onInnerStep(PageKind.TERMINAL, steps, fromPx); }
        };
        final WallLanding landing = new WallLanding() {
            @Override public void committed(PageKind page) { onWallPageChanged(page); }
            @Override public void landed(PageKind page) { onWallPageSettled(page); }
        };
        @Override public int count() { return innerCount(PageKind.HOME); }
        @Override public int index() { return innerIndex(PageKind.HOME); }
        @Override public void show(int index) { showInnerPage(PageKind.HOME, index); }
        @Override public void bindRun(int first, int last) { }
        @Override public int pressPage() { return homePress; }
        @Override public float shiftFraction() { return homeShift; }
        boolean reduced = true;
        boolean hasWindow = true;
        int homePages = 3;
        int homePage;
        int windows = 3;
        int current;
        Boolean terminalOffScreen;
        int stepBegun;
        int stepped;
        float steppedFrom;
        float homeShift;
        boolean canStart;
        int shellsStarted;
        /** The shell's window comes with its start; false: it has not arrived yet. */
        boolean windowArrives = true;
        UseAs useAs = UseAs.HOME;
        WallPages pages;
        int boundDisplay = -2;
        int landedDisplay = -1;
        final java.util.List<PageKind> changes = new java.util.ArrayList<>();
        final java.util.List<PageKind> settled = new java.util.ArrayList<>();

        @Override public boolean reducedMotion() { return reduced; }
        boolean homePagesOnly;
        boolean placeAfter;
        final java.util.List<Integer> passed = new java.util.ArrayList<>();
        @Override public boolean homePagesOnly() { return homePagesOnly; }
        @Override public boolean canPassPastEnd(PageKind page, int steps) {
            return placeAfter && page == PageKind.HOME && steps > 0;
        }
        @Override public boolean passPastEnd(PageKind page, int steps) {
            if (!canPassPastEnd(page, steps)) return false;
            passed.add(steps);
            return true;
        }
        int homePress;
        @Override public WallPages wallPages() { return pages; }
        @Override public void bind(int pageId) { boundDisplay = pageId; }
        @Override public void landed(int pageId) { landedDisplay = pageId; }
        public void onWallPageChanged(PageKind page) { changes.add(page); }
        public void onWallPageSettled(PageKind page) { settled.add(page); }
        @Override public UseAs useAs() { return useAs; }
        public boolean canStartTerminal() { return canStart; }
        public boolean startTerminalShell() {
            shellsStarted++;
            if (!windowArrives) return true;
            // The shell's window arrives with it, as the session client adds it.
            hasWindow = true;
            windows = 1;
            current = 0;
            return true;
        }
        @Override public boolean isPlankTiltEnabled() { return !reduced; }
        @Override public boolean hasWindow() { return hasWindow; }
        public int innerCount(PageKind page) {
            return page == PageKind.HOME ? homePages
                : page == PageKind.TERMINAL ? (hasWindow ? windows : 0) : 1;
        }
        public int innerIndex(PageKind page) {
            return page == PageKind.HOME ? homePage
                : page == PageKind.TERMINAL ? current : 0;
        }
        public void showInnerPage(PageKind page, int index) {
            if (page == PageKind.HOME) homePage = index;
            if (page == PageKind.TERMINAL) current = index;
        }
        public void onInnerStepBegin(PageKind page, int steps) { stepBegun = steps; }
        public void onInnerStep(PageKind page, int steps, float fromPx) {
            stepped = steps;
            steppedFrom = fromPx;
            current += steps;
        }
        @Override public void onWallPose(WallPose pose, int changed) {
            if ((changed & WallPose.OFF_SCREEN) != 0) terminalOffScreen = pose.terminalOffScreen();
        }
    }

    private Activity activity;
    private PaneWallLayout wall;
    private Host host;
    private PaneWallController controller;

    @Before public void build() {
        // A recycled velocity tracker can carry an earlier test's movements under Robolectric.
        FreshVelocityTrackers.drainPool();
        activity =Robolectric.buildActivity(Activity.class).setup().get();
        host = new Host();
        controller = newController(host);
        wall = controller.wall();
    }

    private PaneWallController newController(Host withHost) {
        PaneWallLayout layout = new PaneWallLayout(activity);
        View terminal = new FrameLayout(activity);
        View widgets = new FrameLayout(activity);
        layout.addView(widgets);
        layout.addView(terminal);
        PaneWallController made = new PaneWallController(layout, withHost);
        made.setTerminal(withHost.terminal);
        made.setLanding(withHost.landing);
        made.setHome(withHost);
        made.addPoseReader(withHost);
        made.setDisplay(withHost);
        made.attachTerminalPage(terminal);
        layout.setPageView(PageKind.HOME, widgets);
        layout.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        layout.layout(0, 0, 1080, 1800);
        return made;
    }

    @Test public void theEditorsSlideToAnEmptyTerminalStartsItsFirstShellAndLandsThere() {
        host.hasWindow = false;
        host.canStart = true;
        controller.refreshPages();
        controller.goHome(false);
        assertEquals(PageKind.HOME, wall.currentPage());

        assertTrue(controller.goToTerminal(false));

        assertEquals(1, host.shellsStarted);
        assertEquals("the wall stands on the new window", PageKind.TERMINAL,
            wall.currentPage());
    }

    @Test public void theHomePressFromTheTerminalLandsOnTheDefaultHomePage() {
        host.homePage = 2;
        controller.goTo(PageKind.TERMINAL, false);

        controller.goHome(false);

        assertEquals(PageKind.HOME, wall.currentPage());
        assertEquals(0, host.homePage);
    }

    @Test public void onlyAPressFromAnotherKindOfPageToAHomePageTurnsToIt() {
        controller.goTo(PageKind.TERMINAL, false);
        assertTrue("the Terminal to Home", controller.goHomeTurnsToHomePage());

        controller.goHome(false);
        assertFalse("on Home already", controller.goHomeTurnsToHomePage());

        controller.goTo(PageKind.TERMINAL, false);
        host.useAs = UseAs.TERMINAL;
        controller.refreshPages();
        assertFalse("Terminal only: the press lands on the Terminal",
            controller.goHomeTurnsToHomePage());
    }

    @Test public void theEditorsSlideToATerminalWithAWindowStartsNothing() {
        controller.goHome(false);
        assertTrue(controller.goToTerminal(false));
        assertEquals(0, host.shellsStarted);
        assertEquals(PageKind.TERMINAL, wall.currentPage());
    }

    @Test public void noShellToStartLeavesTheWallOnTheTerminalPagesCard() {
        host.hasWindow = false;
        host.canStart = false;
        controller.refreshPages();
        controller.goHome(false);
        assertTrue(controller.goToTerminal(false));
        assertEquals(0, host.shellsStarted);
        assertEquals("the empty Terminal page is a stop all the same", PageKind.TERMINAL,
            wall.currentPage());
    }

    @Test public void theWallsTerminalOffScreenSignalReachesTheHost() {
        assertEquals("the first layout reports the terminal on screen", Boolean.FALSE,
            host.terminalOffScreen);
        controller.goTo(PageKind.HOME, false);
        assertEquals(Boolean.TRUE, host.terminalOffScreen);
        controller.goTo(PageKind.TERMINAL, false);
        assertEquals(Boolean.FALSE, host.terminalOffScreen);
    }

    @Test public void theRowIsHomeThenTheTerminal() {
        assertEquals(Arrays.asList(PageKind.HOME, PageKind.TERMINAL), controller.cellKinds());

        // No window: the Terminal page stays on the row, a stop that starts its first shell.
        host.hasWindow = false;
        controller.refreshPages();
        assertEquals(Arrays.asList(PageKind.HOME, PageKind.TERMINAL),
            controller.cellKinds());
    }

    @Test public void terminalOnlyTakesHomeOffTheRowAndMovesTheWallOffIt() {
        controller.goHome(false);
        assertEquals(PageKind.HOME, controller.currentPage());
        host.current = 1;

        host.useAs = UseAs.TERMINAL;
        controller.refreshPages();

        assertEquals("the window in front stays in front", 1, host.current);
        assertEquals(Collections.singletonList(PageKind.TERMINAL), controller.cellKinds());
        assertEquals("the wall left the Home page it stood on", PageKind.TERMINAL,
            controller.currentPage());
        assertFalse("launcherctl's wall.go home is refused", controller.goTo("home"));
        assertFalse(controller.goTo("widgets"));
    }

    @Test public void terminalOnlyLandsTheHomePressAndAColdStartOnTheTerminal() {
        host.useAs = UseAs.TERMINAL;
        controller.refreshPages();
        controller.goHome(false);
        assertEquals(PageKind.TERMINAL, controller.currentPage());
        controller.landOnColdStart(WallRow.START_IN_HOME);
        assertEquals(PageKind.TERMINAL, controller.currentPage());
        controller.goToLastHomePage(false);
        assertEquals(PageKind.TERMINAL, controller.currentPage());
    }

    @Test public void terminalOnlyKeepsAnEmptyTerminalOnTheRowAndTheHomePressStartsAShell() {
        host.useAs = UseAs.TERMINAL;
        host.hasWindow = false;
        host.canStart = true;
        controller.refreshPages();
        assertEquals("never a Home page to fall back on",
            Collections.singletonList(PageKind.TERMINAL), controller.cellKinds());

        controller.goHome(false);

        assertEquals(1, host.shellsStarted);
        assertEquals(PageKind.TERMINAL, controller.currentPage());
    }

    @Test public void backToHomeScreenPutsHomeBackOnTheRow() {
        host.useAs = UseAs.TERMINAL;
        controller.refreshPages();
        host.useAs = UseAs.HOME;
        controller.refreshPages();
        assertEquals(Arrays.asList(PageKind.HOME, PageKind.TERMINAL), controller.cellKinds());
        controller.goHome(false);
        assertEquals(PageKind.HOME, controller.currentPage());
    }

    @Test public void homeNamedOutrightOpensOnTheHomePageAHomePressWould() {
        host.homePage = 2;
        controller.goTo(PageKind.TERMINAL, false);

        assertTrue("the extra keys' Home key", controller.goTo("widgets"));

        assertEquals(PageKind.HOME, controller.currentPage());
        assertEquals("the default Home page, not the page left", 0, host.homePage);
    }

    @Test public void aNeighbourKeepsTheHomePageItWasLeftOn() {
        host.homePage = 2;
        controller.goTo(PageKind.TERMINAL, false);

        assertTrue(controller.goTo("left"));

        assertEquals(PageKind.HOME, controller.currentPage());
        assertEquals(2, host.homePage);
    }

    @Test public void thePagesAreALineNotARing() {
        controller.goTo(PageKind.HOME, false);
        assertTrue(controller.goTo("left"));
        assertEquals("nothing is left of Home page 1", PageKind.HOME,
            controller.currentPage());
        assertFalse("display names a window, not a page", controller.goTo("display"));
        assertTrue(controller.goTo("right"));
        assertTrue(controller.goTo("right"));
        assertEquals("nothing is right of the Terminal", PageKind.TERMINAL,
            controller.currentPage());
        assertTrue(controller.goTo("home"));
        assertEquals(PageKind.HOME, controller.currentPage());
        assertFalse(controller.goTo("nowhere"));
        controller.returnToTerminal(false);
        assertEquals(PageKind.TERMINAL, controller.currentPage());
    }

    @Test public void theLastWindowClosingLandsOnTheLastHomePage() {
        controller.goTo(PageKind.TERMINAL, false);
        host.homePage = 0;
        host.hasWindow = false;
        controller.refreshPages();
        assertEquals(PageKind.HOME, controller.currentPage());
        assertEquals(2, host.homePage);
        assertFalse(controller.isTerminalShowing());
    }

    @Test public void aWindowLeavingElsewhereLeavesTheWallWhereItIs() {
        controller.goTo(PageKind.TERMINAL, false);
        host.current = 1;
        host.windows = 2;
        controller.refreshPages();
        assertEquals(PageKind.TERMINAL, controller.currentPage());
        assertEquals(1, host.current);
    }

    @Test public void theSeamLeavesHomeOnlyWhenTheRowGoesOn() {
        controller.goTo(PageKind.HOME, false);
        assertTrue(controller.homeSeam().canLeaveForward());

        host.hasWindow = false;
        controller.refreshPages();
        assertTrue("the empty Terminal page is a cell: the swipe goes on",
            controller.homeSeam().canLeaveForward());
        assertFalse("nothing before Home page 1", controller.homeSeam().canLeaveBackward());
    }

    @Test public void besideHomeSwipeEntersWorkspaceOne() {
        host.homePagesOnly = true;
        controller.refreshPages();
        controller.goTo(PageKind.HOME, false);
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
        assertEquals("a committed swipe enters Workspace 1", java.util.Collections.singletonList(1), host.passed);
        assertEquals(PageKind.HOME, controller.currentPage());
    }

    @Test public void theSeamFromHomeReachesTheFirstWindow() {
        controller.goTo(PageKind.HOME, false);
        host.current = 2;
        controller.homeSeam().begin();
        assertEquals("the Terminal turns to window 1 before it slides in", 0, host.current);
        controller.homeSeam().drag(-900f);
        controller.homeSeam().end(-3000f);
        assertEquals(PageKind.TERMINAL, controller.currentPage());
    }

    @Test public void aBorderDragBetweenWindowsStepsInsideTheTerminal() {
        controller.goTo(PageKind.TERMINAL, false);
        host.current = 1;
        wall.beginPlainDrag();
        wall.dragTo(-600f);
        wall.endDrag(-3000f);
        assertEquals("the wall stays on the Terminal", PageKind.TERMINAL,
            controller.currentPage());
        assertEquals(1, host.stepBegun);
        assertEquals(1, host.stepped);
        assertEquals("the next window comes in from where the drag left it", 480f,
            host.steppedFrom, 0.5f);
        assertEquals(2, host.current);
        assertEquals("and the wall is at rest", 0f, wall.offsetPx(), 0f);
    }

    @Test public void aBorderDragOffTheFirstWindowReachesHome() {
        controller.goTo(PageKind.TERMINAL, false);
        host.current = 0;
        wall.beginPlainDrag();
        wall.dragTo(700f);
        wall.endDrag(3000f);
        assertEquals(PageKind.HOME, controller.currentPage());
        assertEquals(0, host.stepped);
    }

    @Test public void aHomePageHasNoBorderToPageBy() {
        assertFalse(controller.isBorderPagingEnabled(PageKind.HOME));
        assertTrue(controller.isBorderPagingEnabled(PageKind.TERMINAL));
        assertFalse("Home's pages page inside the grid, never by the wall",
            controller.hasInnerPage(PageKind.HOME, 1));
    }

    @Test public void theHomePressLandsOnHomePageOne() {
        controller.goTo(PageKind.TERMINAL, false);
        host.homePage = 2;
        controller.goHome(false);
        assertEquals(PageKind.HOME, controller.currentPage());
        assertEquals(0, host.homePage);
    }

    @Test public void theLastWindowClosingShowsTheLastHomePage() {
        controller.goTo(PageKind.TERMINAL, false);
        host.homePage = 0;
        controller.goToLastHomePage(false);
        assertEquals(PageKind.HOME, controller.currentPage());
        assertEquals(2, host.homePage);
    }

    @Test public void aColdStartFollowsStartIn() {
        controller.goTo(PageKind.TERMINAL, false);
        host.homePage = 1;
        controller.landOnColdStart(WallRow.START_IN_HOME);
        assertEquals(PageKind.HOME, controller.currentPage());
        assertEquals(0, host.homePage);

        controller.landOnColdStart(WallRow.START_IN_TERMINAL);
        assertEquals(PageKind.TERMINAL, controller.currentPage());

        controller.landOnColdStart("nonsense");
        assertEquals(PageKind.HOME, controller.currentPage());
    }

    @Test public void aTerminalStartWaitsForItsWindow() {
        Host empty = new Host();
        empty.hasWindow = false;
        PaneWallController cold = newController(empty);
        empty.canStart = true;
        cold.landOnColdStart(WallRow.START_IN_TERMINAL);
        assertEquals("the wall waits on the Terminal page's card", PageKind.TERMINAL,
            cold.currentPage());
        assertEquals("a cold start is not a landing: no shell of its own", 0, empty.shellsStarted);

        empty.hasWindow = true;
        cold.refreshPages();
        assertEquals("the fresh window arrives and the wall goes to it", PageKind.TERMINAL,
            cold.currentPage());
    }

    @Test public void theRowPositionSurvivesARecreate() {
        controller.goTo(PageKind.HOME, false);
        host.homePage = 1;
        Bundle state = new Bundle();
        controller.onSaveInstanceState(state);
        assertEquals(WallRow.HALF_HOME, state.getString(PaneWallController.ARG_HALF));
        assertEquals(1, state.getInt(PaneWallController.ARG_INDEX));

        Host again = new Host();
        PaneWallController recreated = newController(again);
        recreated.goTo(PageKind.TERMINAL, false);
        assertTrue(recreated.restoreInstanceState(state));
        assertEquals(PageKind.HOME, recreated.currentPage());
        assertEquals(1, again.homePage);

        controller.goTo(PageKind.TERMINAL, false);
        host.current = 2;
        Bundle terminal = new Bundle();
        controller.onSaveInstanceState(terminal);
        assertEquals(WallRow.HALF_TERMINAL, terminal.getString(PaneWallController.ARG_HALF));
        assertEquals(2, terminal.getInt(PaneWallController.ARG_INDEX));
        recreated.goTo(PageKind.HOME, false);
        assertTrue(recreated.restoreInstanceState(terminal));
        assertEquals(PageKind.TERMINAL, recreated.currentPage());
    }

    @Test public void restoreToleratesNothingAndNonsense() {
        controller.goTo(PageKind.TERMINAL, false);
        assertFalse(controller.restoreInstanceState(null));
        assertFalse(controller.restoreInstanceState(new Bundle()));
        assertEquals(PageKind.TERMINAL, controller.currentPage());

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

    @Test public void aTerminalLeftOnScreenByACutSlideCountsAsShowingWhateverTheRecordSays() {
        controller.goTo(PageKind.TERMINAL, false);
        wall.setReducedMotion(false);
        assertTrue(controller.goTo(PageKind.HOME, true));
        wall.onDetachedFromWindow();
        assertEquals(PageKind.HOME, controller.currentPage());
        assertFalse(wall.isMoving());

        assertTrue(controller.isTerminalShowing());
        assertTrue(controller.isTerminalOnScreen());
        assertTrue(controller.describeState().contains("page=HOME"));

        wall.requestLayout();
        wall.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        wall.layout(0, 0, 1080, 1800);
        assertFalse(controller.isTerminalShowing());
        assertFalse(controller.isTerminalOnScreen());
    }

    /**
     * The drag back from the first window to Home, by touch through the wall as the phone sends
     * it (#77, emulator 10-16): Home left through the seam, then a sideways slide in the air
     * above the window, let go with no speed, lands on the last Home page. At the phone's
     * density, on a wall below the status bar, with Home's real frame on a window and the
     * slide's own spring running.
     */
    @Config(qualifiers = "xxhdpi")
    @Test public void aTopAirSlideOffTheFirstWindowReachesTheLastHomePage() {
        Host moving = new Host();
        moving.reduced = false;
        moving.windows = 1;
        PaneWallController row = laidOutOnAWindow(moving);
        PaneWallLayout layout = row.wall();
        View terminal = layout.pageView(PageKind.TERMINAL);
        enterTheFirstWindowBySeam(row, moving);

        // In the air between the bar and the window's top, sideways, and let go still.
        layout.dispatchTouchEvent(touch(android.view.MotionEvent.ACTION_DOWN, 150f, 12f, 0L));
        for (int i = 1; i <= 20; i++) {
            layout.dispatchTouchEvent(touch(android.view.MotionEvent.ACTION_MOVE, 150f + i * 40f,
                12f, i * 17L));
        }
        assertTrue("the slide off the top border is the wall's", layout.isDragging());
        assertTrue(terminal.getTranslationX() > 0f);
        layout.dispatchTouchEvent(touch(android.view.MotionEvent.ACTION_UP, 950f, 12f, 360L));
        assertEquals(PageKind.HOME, row.currentPage());
        idle();
        assertEquals(PageKind.HOME, row.currentPage());
        assertEquals(0f, layout.offsetPx(), 0f);
        assertEquals("Home arrives on its last page, the one beside the seam", 2,
            moving.homePage);
    }

    /** The same from the left border: held still past the hold, then drawn to the right. */
    @Config(qualifiers = "xxhdpi")
    @Test public void aHeldLeftBorderDragOffTheFirstWindowReachesTheLastHomePage() {
        Host moving = new Host();
        moving.reduced = false;
        moving.windows = 2;
        PaneWallController row = laidOutOnAWindow(moving);
        PaneWallLayout layout = row.wall();
        enterTheFirstWindowBySeam(row, moving);

        layout.dispatchTouchEvent(touch(android.view.MotionEvent.ACTION_DOWN, 6f, 700f, 0L));
        letTheHoldElapse();
        assertTrue("the hold claims the left border", layout.isDragging());
        for (int i = 1; i <= 20; i++) {
            layout.dispatchTouchEvent(touch(android.view.MotionEvent.ACTION_MOVE, 6f + i * 45f,
                700f, 1000L + i * 17L));
        }
        layout.dispatchTouchEvent(touch(android.view.MotionEvent.ACTION_UP, 906f, 700f, 1360L));
        idle();
        assertEquals(PageKind.HOME, row.currentPage());
        assertEquals("no step inside the Terminal", 0, moving.stepped);
        assertEquals(2, moving.homePage);
    }

    /**
     * The swipe back to Home, as a person makes it and as {@code adb shell input swipe} sends it:
     * a plain sideways drag off the first window's left border with no hold, let go with no
     * speed past the middle, lands Home on its last page.
     */
    @Config(qualifiers = "xxhdpi")
    @Test public void aSideBorderSwipeWithNoHoldReachesTheLastHomePage() {
        Host moving = new Host();
        moving.reduced = false;
        moving.windows = 1;
        PaneWallController row = laidOutOnAWindow(moving);
        PaneWallLayout layout = row.wall();
        enterTheFirstWindowBySeam(row, moving);

        layout.dispatchTouchEvent(touch(android.view.MotionEvent.ACTION_DOWN, 6f, 700f, 0L));
        for (int i = 1; i <= 20; i++) {
            layout.dispatchTouchEvent(touch(android.view.MotionEvent.ACTION_MOVE, 6f + i * 45f,
                700f, i * 70L));
        }
        assertTrue("the side border's slide is the wall's, no hold", layout.isDragging());
        layout.dispatchTouchEvent(touch(android.view.MotionEvent.ACTION_UP, 906f, 700f, 1400L));
        idle();
        assertEquals(PageKind.HOME, row.currentPage());
        assertEquals("no step inside the Terminal", 0, moving.stepped);
        assertEquals("Home arrives on its last page, the one beside the seam", 2,
            moving.homePage);
    }

    /**
     * A wall the size of the phone's below its status bar, the window standing in from it as the
     * frame puts it, Home's real frame on the wall, attached to a window and laid out.
     */
    private PaneWallController laidOutOnAWindow(Host withHost) {
        PaneWallLayout layout = new PaneWallLayout(activity);
        View terminal = new FrameLayout(activity);
        layout.addView(terminal);
        PaneWallController made = new PaneWallController(layout, withHost);
        made.setTerminal(withHost.terminal);
        made.setLanding(withHost.landing);
        made.setHome(withHost);
        made.addPoseReader(withHost);
        made.setDisplay(withHost);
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

    /** Home's last page, then its swipe on through the seam to the first window. */
    private static void enterTheFirstWindowBySeam(PaneWallController row, Host withHost) {
        row.goHome(false);
        withHost.homePage = 2;
        assertTrue(row.homeSeam().canLeaveForward());
        row.homeSeam().begin();
        row.homeSeam().drag(-800f);
        row.homeSeam().end(0f);
        idle();
        assertEquals(PageKind.TERMINAL, row.currentPage());
        assertEquals(0, withHost.current);
        // Away from Home, a Home that did not wait on its last page could be on any of them.
        withHost.homePage = 0;
    }

    private static android.view.MotionEvent touch(int action, float x, float y, long timeMs) {
        return android.view.MotionEvent.obtain(0L, timeMs, action, x, y, 0);
    }

    // ---- The row's live position, for the wallpaper's pan (slice 3) ---------------------------

    private static final float ROW_EPS = 0.01f;

    @Test public void eachPageRestsAtItsPlaceInTheRow() {
        // Three Home pages and three windows, the display window counted among them if it is up.
        assertEquals(6, controller.rowCount());
        controller.goTo(PageKind.HOME, false);
        host.homePage = 0;
        assertEquals(0f, controller.rowPosition(), ROW_EPS);
        host.homePage = 2;
        assertEquals(2f, controller.rowPosition(), ROW_EPS);
        controller.goTo(PageKind.TERMINAL, false);
        host.current = 1;
        assertEquals("window 2 comes after the three Home pages", 4f, controller.rowPosition(),
            ROW_EPS);
    }

    @Test public void anEmptyTerminalPageCountsAsOnePlaceOnTheRow() {
        host.hasWindow = false;
        controller.refreshPages();
        assertEquals("the Home pages and the Terminal page's card", 4, controller.rowCount());
    }

    @Test public void aTerminalWhoseWindowsAreNotKnownYetIsOnePage() {
        host.windows = 0;
        controller.refreshPages();
        assertEquals(4, controller.rowCount());
    }

    // ---- The empty Terminal page is a stop (ADR 0016 section 6) -------------------------------

    /** [Home 1][Home 2][Terminal 3][Display 4], the Terminal page with no window yet. */
    private void emptyTerminalBetweenHomeAndDisplay(boolean canStart) {
        displayPages();
        host.hasWindow = false;
        host.canStart = canStart;
        controller.refreshPages();
    }

    @Test public void theEmptyTerminalPageIsACellWhetherOrNotAShellCanStart() {
        emptyTerminalBetweenHomeAndDisplay(false);
        assertEquals(Arrays.asList(PageKind.HOME, PageKind.HOME,
            PageKind.TERMINAL, PageKind.DISPLAY), controller.cellKinds());
        assertTrue("the Terminal page keeps its cell", wall.indexOfCell(3) >= 0);
    }

    @Test public void theEmptyTerminalPageIsACellWhereOnlyTheKindsAreKnown() {
        host.hasWindow = false;
        controller.refreshPages();
        assertEquals(Arrays.asList(PageKind.HOME, PageKind.TERMINAL), controller.cellKinds());
    }

    @Test public void aSwipeFromHomeOntoTheEmptyTerminalPageStartsItsFirstShellOnLanding() {
        emptyTerminalBetweenHomeAndDisplay(true);
        controller.goHome(false);
        // The user's swipe turns Home to its last page.
        host.homePage = 1;
        controller.onHomePageTurned();
        assertTrue(controller.homeSeam().canLeaveForward());
        controller.homeSeam().begin();
        controller.homeSeam().drag(-900f);
        assertEquals("nothing is started while the finger drives it", 0, host.shellsStarted);
        controller.homeSeam().end(-3000f);
        assertEquals(PageKind.TERMINAL, controller.currentPage());
        assertEquals("the landing started one shell", 1, host.shellsStarted);
    }

    @Test public void aSlideFromADisplayPageOntoTheEmptyTerminalPageStartsItsFirstShell() {
        emptyTerminalBetweenHomeAndDisplay(true);
        assertTrue(controller.goTo(PageKind.DISPLAY, false));
        assertEquals(0, host.shellsStarted);
        assertTrue(wall.goBy(-1, false));
        assertEquals(PageKind.TERMINAL, controller.currentPage());
        assertEquals(1, host.shellsStarted);
    }

    @Test public void theCommitAloneStartsNoShellOnlyTheLandingDoes() {
        emptyTerminalBetweenHomeAndDisplay(true);
        controller.onWallPageChanged(PageKind.TERMINAL);
        assertEquals(0, host.shellsStarted);
    }

    @Test public void aLandingSettledTwiceBeforeItsWindowArrivesStartsOneShell() {
        displayPages();
        Host slow = new Host();
        slow.windowArrives = false;
        slow.pages = host.pages;
        slow.homePages = 2;
        slow.hasWindow = false;
        slow.canStart = true;
        PaneWallController row = newController(slow);
        row.onWallCellSettled(3, PageKind.TERMINAL);
        row.onWallCellSettled(3, PageKind.TERMINAL);
        assertEquals("one landing, one shell", 1, slow.shellsStarted);
        row.onWallCellSettled(1, PageKind.HOME);
        row.onWallCellSettled(3, PageKind.TERMINAL);
        assertEquals("a second landing asks again", 2, slow.shellsStarted);
    }

    @Test public void aFarJumpOntoTheEmptyTerminalPageStartsItsFirstShell() {
        emptyTerminalBetweenHomeAndDisplay(true);
        controller.goHome(false);
        assertTrue(controller.goTo("terminal"));
        assertEquals(PageKind.TERMINAL, controller.currentPage());
        assertEquals(1, host.shellsStarted);
    }

    @Test public void aFarJumpPastTheEmptyTerminalPageStartsNone() {
        emptyTerminalBetweenHomeAndDisplay(true);
        controller.goHome(false);
        assertTrue(controller.goTo(PageKind.DISPLAY, false));
        assertEquals(PageKind.DISPLAY, controller.currentPage());
        assertEquals(0, host.shellsStarted);
    }

    @Test public void aSwipeOntoTheEmptyTerminalPageThatSpringsBackStartsNone() {
        emptyTerminalBetweenHomeAndDisplay(true);
        controller.goHome(false);
        host.homePage = 1;
        controller.homeSeam().begin();
        controller.homeSeam().drag(-40f);
        controller.homeSeam().end(0f);
        assertEquals(PageKind.HOME, controller.currentPage());
        assertEquals(0, host.shellsStarted);
        assertTrue("the Terminal page stays a cell", wall.indexOfCell(3) >= 0);
    }

    @Test public void aColdStartOnTheEmptyTerminalPageStartsNone() {
        emptyTerminalBetweenHomeAndDisplay(true);
        controller.landOnColdStart(WallRow.START_IN_TERMINAL);
        assertEquals("a cold start is not a landing", 0, host.shellsStarted);
    }

    // ---- Display pages as wall slots (ADR 0015, A3b) --------------------------------------------

    /** [Home 1][Home 2][Terminal 3][Display 4], with the display's frame as the Display page. */
    private void displayPages() {
        host.pages = WallPagesMigration.seed("home", 0, "home", 2, true);
        host.homePages = 2;
        View frame = new FrameLayout(activity);
        wall.addView(frame);
        wall.setPageView(PageKind.DISPLAY, frame);
        controller.refreshPages();
    }

    @Test public void aDisplayPageIsAPageOfTheWallBesideTheTerminal() {
        displayPages();
        controller.goTo(PageKind.TERMINAL, false);
        assertEquals(Arrays.asList(PageKind.HOME, PageKind.HOME,
            PageKind.TERMINAL, PageKind.DISPLAY), controller.cellKinds());
        assertEquals("the display view is bound to the Display page", 4, host.boundDisplay);
        assertEquals("the Terminal page is the pane host alone", 3, host.innerCount(
            PageKind.TERMINAL));
        assertTrue(controller.goTo(PageKind.DISPLAY, false));
        assertEquals(PageKind.DISPLAY, controller.currentPage());
        assertEquals("landing tells the host which page", 4, host.landedDisplay);
        assertFalse("the Terminal page is not showing", controller.isTerminalShowing());
    }

    @Test public void aHomePageChangeInsideTheRunAnnouncesItselfAsASettle() {
        displayPages();
        controller.goHome(false);
        assertTrue(controller.goToHomePageAt(1, false));
        assertEquals(2, controller.wall().currentPageId());
        host.settled.clear();

        assertTrue("Back on Home 2 goes to Home 1", controller.goToHomePageOne(false));

        assertEquals(1, controller.wall().currentPageId());
        assertEquals("the change is told once, as a settle", Arrays.asList(PageKind.HOME),
            host.settled);
    }

    /** [Home 1][Assistant 4][Home 2][Terminal 3], the Assistant page as home. */
    private void assistantAsHome() {
        WallPages seeded = WallPagesMigration.seed("home", 0, "home", 2, false);
        WallPages.Result added = seeded.add(PageKind.ASSISTANT, 1, null);
        assertTrue(added.ok());
        WallPages.Result home = added.pages.setHome(added.page.id);
        assertTrue(home.ok());
        host.pages = home.pages;
        host.homePages = 2;
        controller.refreshPages();
    }

    @Test public void anAssistantPageBuiltBeforeTheRegistryIsRegisteredWithIt() {
        // The wall builds the Assistant's view as soon as it holds the page, before the activity
        // hands over its registry: the page must still be registered there, built on the
        // registry's host, or Back on the Assistant finds no front page and does nothing.
        WallPages seeded = WallPagesMigration.seed("home", 0, "home", 2, false);
        WallPages.Result added = seeded.add(PageKind.ASSISTANT, 1, null);
        assertTrue(added.ok());
        host.pages = added.pages;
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

    @Test public void aColdStartWithTheAssistantPageAsHomeLandsOnIt() {
        assistantAsHome();
        controller.goTo(PageKind.HOME, false);
        controller.landOnColdStart(WallRow.START_IN_ASSISTANT);
        assertEquals(PageKind.ASSISTANT, controller.currentPage());
    }

    @Test public void theHomePressLandsOnAnAssistantHome() {
        assistantAsHome();
        controller.goTo(PageKind.HOME, false);
        controller.goHome(false);
        assertEquals(PageKind.ASSISTANT, controller.currentPage());
    }

    @Test public void aColdStartWithAHomePageAsHomeStillLandsOnHome() {
        WallPages seeded = WallPagesMigration.seed("home", 0, "home", 2, false);
        host.pages = seeded.add(PageKind.ASSISTANT, 1, null).pages;
        controller.refreshPages();
        controller.landOnColdStart(WallRow.START_IN_HOME);
        assertEquals(PageKind.HOME, controller.currentPage());
    }

    @Test public void theHomePressLandsOnADisplayHome() {
        displayPages();
        WallPages.Result home = host.pages.setHome(4);
        assertTrue(home.ok());
        host.pages = home.pages;
        controller.goTo(PageKind.HOME, false);
        controller.goHome(false);
        assertEquals(PageKind.DISPLAY, controller.currentPage());
        assertEquals(4, controller.boundDisplayPage());
    }

    @Test public void theHomePressToAFarDisplayHomeNeitherPassesTheTerminalNorStartsAShell() {
        // [HomeA][D1][HomeB][T empty][D2 home], pressed from HomeA (W3).
        host.pages = new WallPages(Arrays.asList(
            new WallPages.Page(1, PageKind.HOME, null, null),
            new WallPages.Page(2, PageKind.DISPLAY, null, null),
            new WallPages.Page(3, PageKind.HOME, null, null),
            new WallPages.Page(4, PageKind.TERMINAL, null, null),
            new WallPages.Page(5, PageKind.DISPLAY, null, null)),
            Collections.<Integer>emptyList(), Collections.<WallPages.Page>emptyList(), 1, 6, false);
        host.homePages = 2;
        host.hasWindow = false;
        host.canStart = true;
        View frame = new FrameLayout(activity);
        wall.addView(frame);
        wall.setPageView(PageKind.DISPLAY, frame);
        controller.refreshPages();
        controller.goHome(false);
        assertEquals(1, controller.currentPageId());
        host.pages = host.pages.setHome(5).pages;
        host.changes.clear();
        controller.goHome(false);
        assertEquals(PageKind.DISPLAY, controller.currentPage());
        assertEquals(5, controller.boundDisplayPage());
        assertEquals("no Terminal shell starts on the way", 0, host.shellsStarted);
        assertFalse("the wall is never handed to the Terminal page",
            host.changes.contains(PageKind.TERMINAL));
    }

    @Test public void theHomePressToAHomePageOfAnotherRunSlidesThere() {
        // [Home1][T2][Home3], the wall on Home 3; the press goes to Home 1 (W9).
        host.pages = new WallPages(Arrays.asList(
            new WallPages.Page(1, PageKind.HOME, null, null),
            new WallPages.Page(2, PageKind.TERMINAL, null, null),
            new WallPages.Page(3, PageKind.HOME, null, null)),
            Collections.<Integer>emptyList(), Collections.<WallPages.Page>emptyList(), 1, 4, false);
        host.homePages = 2;
        controller.refreshPages();
        host.homePress = 1;
        controller.goHome(false);
        assertEquals(3, controller.currentPageId());
        host.homePress = 0;
        host.reduced = false;
        controller.refreshPages();
        controller.goHome(true);
        assertEquals(1, controller.currentPageId());
        assertEquals(PageKind.HOME, controller.currentPage());
        assertTrue("the run arrives with a slide", wall.isMoving());
        assertTrue("from the side it stands on", wall.offsetPx() < 0f);
        idle();
        assertEquals(0f, wall.offsetPx(), 0f);
    }

    @Test public void theHomePressFromTheTerminalPageLandsOnTheHomePageWhateverTheFrameShows() {
        // [Home1][Home8][T4]; Home 1 is the home page, the Home frame last stood on Home 8.
        host.pages = new WallPages(Arrays.asList(
            new WallPages.Page(1, PageKind.HOME, null, null),
            new WallPages.Page(8, PageKind.HOME, null, null),
            new WallPages.Page(4, PageKind.TERMINAL, null, null)),
            Collections.<Integer>emptyList(), Collections.<WallPages.Page>emptyList(), 1, 4, false);
        host.homePages = 2;
        controller.refreshPages();
        host.homePress = 1;
        controller.goHome(false);
        assertEquals(8, controller.currentPageId());
        controller.returnToTerminal(false);
        assertEquals(4, controller.currentPageId());
        host.homePress = 0;
        host.reduced = false;
        controller.refreshPages();
        host.homePage = 1;
        controller.goHome(true);
        assertTrue("the far press slides", wall.isMoving());
        assertEquals("the frame is bound to the target before the slide runs", 1,
            wall.boundPageId(PageKind.HOME));
        assertEquals("and turned to its page", 0, host.homePage);
        // Anything the chrome asks during the slide must not move the wall off its target.
        assertEquals(1, controller.currentPageId());
        assertEquals(PageKind.HOME, controller.kindAt(0));
        idle();
        assertEquals(1, controller.currentPageId());
        assertEquals(0, host.homePage);
        assertEquals(0f, wall.offsetPx(), 0f);
    }

    @Test public void theHomePressSlidesTheLiveFrameInNotTheHomePagesCard() {
        // [Home1][Home8][T4]; the frame paged from Home 1 to Home 8 by its own swipe (no picture
        // of Home 1 kept), then the wall went to the Terminal.
        host.pages = new WallPages(Arrays.asList(
            new WallPages.Page(1, PageKind.HOME, null, null),
            new WallPages.Page(8, PageKind.HOME, null, null),
            new WallPages.Page(4, PageKind.TERMINAL, null, null)),
            Collections.<Integer>emptyList(), Collections.<WallPages.Page>emptyList(), 1, 4, false);
        host.homePages = 2;
        controller.refreshPages();
        host.homePress = 0;
        controller.goHome(false);
        host.homePage = 1;
        controller.onHomePageTurned();
        assertEquals(8, controller.currentPageId());
        controller.returnToTerminal(false);
        assertEquals(4, controller.currentPageId());
        host.reduced = false;
        controller.refreshPages();
        controller.goHome(true);
        assertTrue(wall.isMoving());
        for (int frame = 0; frame < 40 && wall.isMoving(); frame++) {
            assertTrue("Home 1 is live at frame " + frame, wall.isLive(1));
            PageCardView card = wall.cardOf(1);
            assertTrue("no card over Home 1 at frame " + frame,
                card == null || card.getVisibility() != View.VISIBLE);
            org.robolectric.shadows.ShadowLooper.idleMainLooper(16,
                java.util.concurrent.TimeUnit.MILLISECONDS);
        }
    }

    /** [Home1][Home8][T4], Home 1 the home page. */
    private void twoHomePagesAndTheTerminal() {
        host.pages = new WallPages(Arrays.asList(
            new WallPages.Page(1, PageKind.HOME, null, null),
            new WallPages.Page(8, PageKind.HOME, null, null),
            new WallPages.Page(4, PageKind.TERMINAL, null, null)),
            Collections.<Integer>emptyList(), Collections.<WallPages.Page>emptyList(), 1, 4, false);
        host.homePages = 2;
        host.homePress = 0;
        controller.refreshPages();
    }

    @Test public void aHomePageTurnTheWallDidNotAskForNeverCarriesTheWallOffIt() {
        // Resting on Home 1, the frame's page index moves to Home 8 behind the wall's back (a
        // render, a restored index), and the ground strip reads the current cell (TLHomeCard,
        // 11-04: groundStop <- onWidgetPageRendered).
        twoHomePagesAndTheTerminal();
        controller.goHome(false);
        assertEquals(1, controller.currentPageId());
        host.homePage = 1;
        assertEquals(0, controller.currentCellIndex());
        assertEquals(1, controller.currentPageId());
        assertEquals(PageKind.HOME, controller.kindAt(0));
        assertEquals(1, wall.boundPageId(PageKind.HOME));
        // Only the user's own swipe moves the wall with the frame.
        controller.onHomePageTurned();
        assertEquals(8, controller.currentPageId());
        assertEquals(1, controller.currentCellIndex());
    }

    @Test public void theHomeKeyFromTheTerminalBindsTheFrameToTheHomePageBeforeTheSlide() {
        // The user swiped Home 1 -> Home 8, then went to the Terminal: the frame stays on Home 8.
        twoHomePagesAndTheTerminal();
        controller.goHome(false);
        host.homePage = 1;
        controller.onHomePageTurned();
        assertEquals(8, controller.currentPageId());
        controller.returnToTerminal(false);
        assertEquals(4, controller.currentPageId());
        assertEquals(8, wall.boundPageId(PageKind.HOME));
        host.reduced = false;
        controller.refreshPages();
        // The extra keys' Home key: wall.go home.
        assertTrue(controller.goTo("home"));
        assertTrue("the far key slides", wall.isMoving());
        assertEquals("the frame is bound to Home 1 before the slide", 1,
            wall.boundPageId(PageKind.HOME));
        assertEquals("and turned to its page", 0, host.homePage);
        assertTrue(wall.isLive(1));
        PageCardView card = wall.cardOf(1);
        assertTrue("no card over Home 1", card == null || card.getVisibility() != View.VISIBLE);
        idle();
        assertEquals(1, controller.currentPageId());
        assertEquals(0, host.homePage);
    }

    @Test public void theHomePressOnTheHomePageDoesNotMove() {
        host.pages = new WallPages(Arrays.asList(
            new WallPages.Page(1, PageKind.HOME, null, null),
            new WallPages.Page(8, PageKind.HOME, null, null),
            new WallPages.Page(4, PageKind.TERMINAL, null, null)),
            Collections.<Integer>emptyList(), Collections.<WallPages.Page>emptyList(), 1, 4, false);
        host.homePages = 2;
        controller.refreshPages();
        host.homePress = 0;
        host.reduced = false;
        controller.refreshPages();
        controller.goHome(false);
        assertEquals(1, controller.currentPageId());
        host.homePage = 1;
        controller.goHome(true);
        assertEquals(1, controller.currentPageId());
        assertFalse(wall.isMoving());
        assertEquals(0f, wall.offsetPx(), 0f);
    }

    @Test public void terminalOnlyKeepsTheDisplayPagesBesideTheTerminal() {
        displayPages();
        host.useAs = UseAs.TERMINAL;
        controller.refreshPages();
        assertEquals(Arrays.asList(PageKind.TERMINAL, PageKind.DISPLAY), controller.cellKinds());
    }

    @Test public void homesOwnSwipeMovesTheRowBetweenHomePages() {
        controller.goTo(PageKind.HOME, false);
        host.homePage = 1;
        // Home page 2 dragged 0.3 widths left: Home page 3 is coming in.
        host.homeShift = -0.3f;
        assertEquals(1.3f, controller.rowPosition(), ROW_EPS);
        // Committed: Home page 3 in front, entering from 0.7 widths to the right.
        host.homePage = 2;
        host.homeShift = 0.7f;
        assertEquals(1.3f, controller.rowPosition(), ROW_EPS);
    }

    @Test public void theSeamDragRunsFromTheLastHomePageIntoWindowOne() {
        controller.goTo(PageKind.HOME, false);
        host.homePage = 2;
        host.current = 2;
        controller.homeSeam().begin();
        controller.homeSeam().drag(-432f);
        assertEquals("0.4 of the way from Home page 3 to window 1", 2.4f,
            controller.rowPosition(), ROW_EPS);
        controller.homeSeam().end(-3000f);
        assertEquals(PageKind.TERMINAL, controller.currentPage());
        assertEquals(3f, controller.rowPosition(), ROW_EPS);
    }

    @Test public void aBorderDragBetweenWindowsMovesTheRowByOneWindow() {
        controller.goTo(PageKind.TERMINAL, false);
        host.current = 1;
        wall.beginPlainDrag();
        wall.dragTo(-324f);
        assertEquals(4.3f, controller.rowPosition(), ROW_EPS);
        wall.dragTo(324f);
        assertEquals(3.7f, controller.rowPosition(), ROW_EPS);
        wall.cancelDrag();
    }

    @Test public void aSlideAcrossTheRowStartsWhereTheWallLeftAndEndsWhereItLands() {
        controller.goTo(PageKind.TERMINAL, false);
        host.current = 2;
        host.reduced = false;
        controller.refreshPages();
        // The home press from window 3: the wall slides one view, the row runs from row 5 to 0.
        controller.goHome(true);
        assertEquals(PageKind.HOME, controller.currentPage());
        assertEquals(5f, controller.rowPosition(), 0.05f);
        idle();
        assertEquals(0f, controller.rowPosition(), ROW_EPS);
    }

    @Test public void aWindowArrivalPansFromTheWindowItLeft() {
        controller.goTo(PageKind.TERMINAL, false);
        host.current = 2;
        // The bar jumped from window 1 to window 3: the arrival starts a whole width out.
        controller.nudgeTerminalPage(1080f, 0, 300L, null, null);
        assertEquals(3f, controller.rowPosition(), ROW_EPS);
        idle();
        assertEquals(5f, controller.rowPosition(), ROW_EPS);
        // A step back to window 2, arriving from the left with no departure named, starts from
        // window 3 next door.
        host.current = 1;
        controller.nudgeTerminalPage(-540f, WallParallax.ADJACENT, 300L, null, null);
        assertEquals(4.5f, controller.rowPosition(), ROW_EPS);
        idle();
    }

    /**
     * A two-window jump from the bar (window 1 to window 3, row 3 to row 5) pans over both steps:
     * wherever the arriving window stands on its way in, the row stands as far along from the
     * departure, through window 2 at half way, never at the arrival before the window is there
     * (slice 3 pass, finding D). Each nudge is started at that point of the way in rather than
     * stepped frame by frame: under Robolectric the nudge's animator ends on its first frame.
     */
    @Test public void aTwoWindowJumpPansFromTheDepartureAcrossWindowTwoToTheArrival() {
        controller.goTo(PageKind.TERMINAL, false);
        host.current = 2;
        float[] leftToTravel = {1f, 0.75f, 0.5f, 0.25f};
        float[] rowAt = {3f, 3.5f, 4f, 4.5f};
        for (int i = 0; i < leftToTravel.length; i++) {
            controller.nudgeTerminalPage(1080f * leftToTravel[i], 0, 300L, null, null);
            assertEquals("a window " + leftToTravel[i] + " of a width out", rowAt[i],
                controller.rowPosition(), ROW_EPS);
        }
        idle();
        assertEquals(5f, controller.rowPosition(), ROW_EPS);
    }

    /**
     * A one-window jump from the bar, either way, in the order showWindowFromBar takes: the
     * departure is current, the arrival is made current, then the arrival is nudged in from a
     * width out naming the departure. The row runs from the departure to the arrival and never
     * steps outside them, so the wallpaper never starts the wrong way (slice 3 re-check).
     */
    @Test public void aOneWindowJumpEitherWayStaysBetweenTheDepartureAndTheArrival() {
        controller.goTo(PageKind.TERMINAL, false);
        int[][] jumps = {{1, 2}, {2, 1}};
        float[] leftToTravel = {1f, 0.5f, 0f};
        for (int[] jump : jumps) {
            int departure = jump[0];
            int arrival = jump[1];
            host.current = departure;
            assertEquals(3f + departure, controller.rowPosition(), ROW_EPS);
            host.current = arrival;
            float sign = arrival > departure ? 1f : -1f;
            float departureAt = 3f + departure;
            float arrivalAt = 3f + arrival;
            for (float left : leftToTravel) {
                controller.nudgeTerminalPage(sign * 1080f * left, departure, 300L, null, null);
                float at = controller.rowPosition();
                assertEquals(departure + " to " + arrival + ", " + left + " of a width out",
                    arrivalAt + (departureAt - arrivalAt) * left, at, ROW_EPS);
                assertTrue("never past the departure", (at - departureAt) * sign >= -ROW_EPS);
                assertTrue("never past the arrival", (arrivalAt - at) * sign >= -ROW_EPS);
            }
            idle();
            assertEquals(arrivalAt, controller.rowPosition(), ROW_EPS);
        }
    }

    private static void letTheHoldElapse() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(com.termux.view.HoldTiming.holdTimeoutMs() + 20L));
    }

    /** Lets every spring and slide run out. */
    @Test public void theTerminalCellsFrontIsTheStopsCurrentPageWhenTheWallRestsThere() {
        host.pages = WallPagesMigration.seed("home", 0, "home", 1);
        PaneWallController terminalOnly = newController(host);
        terminalOnly.refreshPages();
        java.util.concurrent.atomic.AtomicInteger asks = new java.util.concurrent.atomic.AtomicInteger();
        com.termux.app.page.Pages pages = new com.termux.app.page.Pages(
            com.termux.app.page.PageHost.NONE, asks::incrementAndGet);
        com.termux.app.page.Page window = new com.termux.app.page.Page() {
            @Override public com.termux.app.page.PageKind kind() { return com.termux.app.page.PageKind.TERMINAL; }
            @Override public View view() { return new View(activity); }
            @Override public com.termux.app.page.Rest rest(com.termux.app.page.Rest.Inputs in) { return null; }
            @Override public void onFront() { }
            @Override public void offFront() { }
            @Override public boolean onBack() { return false; }
        };
        terminalOnly.setPages(pages);
        terminalOnly.setTerminalStops(() -> window);
        terminalOnly.goToPageId(host.pages.terminal().id, false);
        idle();
        assertEquals(com.termux.app.page.PageKind.TERMINAL, pages.frontKind());
        assertSame(window, pages.front());
        assertTrue(asks.get() >= 1);
    }

    /** A Terminal seam that records what the wall asks of it, in order. */
    private static final class RecordingTerminal implements WallTerminal {
        final java.util.List<String> calls = new java.util.ArrayList<>();
        boolean canStart;
        int windows = 3;
        int shellsStarted;
        @Override public int count() { return windows; }
        @Override public int index() { return 1; }
        @Override public void stepBegin(int steps) { calls.add("stepBegin " + steps); }
        @Override public void step(int steps, float fromPx) { calls.add("step " + steps); }
        @Override public boolean canStartShell() { return canStart; }
        @Override public boolean startShell() { shellsStarted++; return true; }
    }

    @Test public void aLandingOnHomeTellsTheLandingOnceRecordsTheFrontAndStartsNoShell() {
        controller.goHome(false);
        com.termux.app.page.Pages registry =
            new com.termux.app.page.Pages(com.termux.app.page.PageHost.NONE, () -> { });
        controller.setPages(registry);
        RecordingTerminal terminal = new RecordingTerminal();
        terminal.canStart = true;
        controller.setTerminal(terminal);
        java.util.List<PageKind> landed = new java.util.ArrayList<>();
        controller.setLanding(new WallLanding() {
            @Override public void landed(PageKind page) { landed.add(page); }
        });
        int id = wall.currentPageId();

        controller.onWallCellSettled(id, PageKind.HOME);

        assertEquals(Collections.singletonList(PageKind.HOME), landed);
        assertEquals(id, registry.frontId());
        assertEquals(0, terminal.shellsStarted);
    }

    @Test public void aLandingOnTheEmptyTerminalPageStartsOneShellUntilTheWindowArrives() {
        host.hasWindow = false;
        controller.refreshPages();
        RecordingTerminal terminal = new RecordingTerminal();
        terminal.canStart = true;
        controller.setTerminal(terminal);
        int id = wall.currentPageId();

        controller.onWallCellSettled(id, PageKind.TERMINAL);
        assertEquals(1, terminal.shellsStarted);
        controller.onWallCellSettled(id, PageKind.TERMINAL);
        assertEquals("the window has not arrived: no second shell", 1, terminal.shellsStarted);
    }

    @Test public void aBorderStepOnTheTerminalBeginsThenStepsOnce() {
        controller.goTo(PageKind.TERMINAL, false);
        RecordingTerminal terminal = new RecordingTerminal();
        controller.setTerminal(terminal);

        wall.beginPlainDrag();
        wall.dragTo(-600f);
        wall.endDrag(-3000f);

        assertEquals(Arrays.asList("stepBegin 1", "step 1"), terminal.calls);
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

    // ---- The display's frame lent to a tiling window (#419) ------------------------------------

    /** A Display window on the tiling desktop, holding the frame the way the activity lends it. */
    private static com.termux.app.tiling.desktop.DisplayContent displayContentLending(
            PaneWallController row) {
        return new com.termux.app.tiling.desktop.DisplayContent(
            new com.termux.app.tiling.desktop.DisplayContent.Host() {
                @Override public View frame() { return row.lendDisplayWindow(); }
                @Override public void focus(boolean focused) { }
                @Override public void parked() { }
                @Override public boolean toggleMouseMode() { return false; }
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

    @Test public void aFrameLentFromAnOffscreenDisplayCellLosesItsWallOffset() {
        host.pages = WallPagesMigration.seed("home", 0, "home", 2, true);
        host.homePages = 2;
        com.termux.app.x11.X11PaneFrame frame =
            controller.attachDisplayWindow(new com.termux.app.x11.X11PaneFrame(activity));
        controller.refreshPages();
        controller.goTo(PageKind.TERMINAL, false);
        idle();
        assertEquals(4, host.boundDisplay);
        assertEquals("off screen, the wall hides the bound Display cell", View.INVISIBLE,
            frame.getVisibility());
        assertTrue("and slides it out", frame.getTranslationX() != 0f);

        assertSame(frame, controller.lendDisplayWindow());

        assertEquals(View.VISIBLE, frame.getVisibility());
        assertEquals(0f, frame.getTranslationX(), 0f);
    }

    private static void idle() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofMillis(3000L));
    }
}
