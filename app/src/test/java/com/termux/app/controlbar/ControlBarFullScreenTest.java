package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.desktop.TilingDesktop;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.Collections;
import java.util.List;

/** Full screen on the control bar (#426): the handle, the raise, the way back, #452's bring-up. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ControlBarFullScreenTest {

    private Activity activity;
    private boolean fullScreen;
    private int leaveCalls;
    private boolean surface;
    private List<TilingPane> frontPanes = Collections.emptyList();
    private List<ControlBarFront.FoldTab> foldTabs = Collections.emptyList();
    private Place front = Place.workspace(1);
    private final java.util.List<Boolean> changes = new java.util.ArrayList<>();
    private ControlBar bar;
    @Nullable private Drawable glass;
    private final java.util.List<View> letGo = new java.util.ArrayList<>();

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        bar = new ControlBar(activity, new FakeHost(), new FakeDesktop());
        DockTestRows.installShipped(bar);
        bar.setFullScreenHost(new ControlBar.FullScreenHost() {
            @Override public void onFullScreenChanged(boolean full) { changes.add(full); }
            @Override public boolean reducedMotion() { return true; }
            @Override public boolean surfaceOpen() { return surface; }
        });
    }

    /** The activity built again (a switch to dark): the pane was full screen before the bar's layout listened. */
    @Test public void aBarBuiltOverAFullScreenPaneTellsItsLayoutSo() {
        fullScreen = true;
        ControlBar again = new ControlBar(activity, new FakeHost(), new FakeDesktop());
        DockTestRows.installShipped(again);
        frameByFrame();
        again.onFrontChanged();
        assertEquals("nothing goes down over a pane that was full screen all along",
            View.GONE, again.view().getVisibility());
        List<Boolean> told = new java.util.ArrayList<>();
        again.setFullScreenHost(new ControlBar.FullScreenHost() {
            @Override public void onFullScreenChanged(boolean full) { told.add(full); }
            @Override public boolean reducedMotion() { return true; }
            @Override public boolean surfaceOpen() { return false; }
        });
        again.onFrontChanged();
        assertEquals(Collections.singletonList(true), told);
    }

    /** A move takes its time: without this the clock runs a whole one in its first frame. */
    private static void frameByFrame() {
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
    }

    private void enterFullScreen() {
        fullScreen = true;
        bar.onFrontChanged();
    }

    private void raiseByHandle() {
        bar.handleView().performClick();
    }

    private boolean barShown() { return bar.view().getVisibility() == View.VISIBLE; }

    private boolean handleShown() { return bar.handleView().getVisibility() == View.VISIBLE; }

    /** Round 4: the page's keyboard swipe took the handle's slide; a stream on the handle is the handle's. */
    @Test public void theHandleClaimsAStreamThatStartsOnItOnlyWhileItShows() {
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        activity.setContentView(root);
        root.addView(bar.handleView(), new android.widget.FrameLayout.LayoutParams(400, 100));
        root.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 800, 800);
        int[] at = new int[2];
        bar.handleView().getLocationOnScreen(at);
        assertFalse("no handle out of full screen", bar.handleClaims(at[0] + 200f, at[1] + 50f));
        enterFullScreen();
        root.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 800, 800);
        bar.handleView().getLocationOnScreen(at);
        assertTrue(bar.handleClaims(at[0] + 200f, at[1] + 50f));
        assertFalse("beside the band", bar.handleClaims(at[0] + 600f, at[1] + 50f));
    }

    @Test public void fullScreenHidesTheBarDownToTheHandle() {
        assertTrue(barShown());
        assertFalse(handleShown());
        enterFullScreen();
        assertFalse(barShown());
        assertTrue(handleShown());
        assertEquals(Collections.singletonList(true), changes);
        assertEquals(FullScreenBar.Mode.HIDDEN_HANDLE, bar.fullScreenMode());
    }

    @Test public void aSlideUpOnTheHandleRaisesTheBarOverThePane() {
        enterFullScreen();
        View handle = bar.handleView();
        handle.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY));
        handle.layout(0, 0, 400, 100);
        long now = SystemClock.uptimeMillis();
        handle.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 200f, 80f, 0));
        assertFalse(barShown());
        handle.dispatchTouchEvent(MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_MOVE, 200f, 0f, 0));
        assertTrue(barShown());
        assertFalse(handleShown());
        assertEquals(FullScreenBar.Mode.RAISED, bar.fullScreenMode());
        // The pane is still full screen under it.
        assertTrue(bar.isFullScreen());
    }

    /** Round 3: only Back brought the bar back; a tap on the handle raises it as a slide does. */
    @Test public void aTapOnTheHandleRaisesTheBar() {
        enterFullScreen();
        View handle = bar.handleView();
        handle.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY));
        handle.layout(0, 0, 400, 100);
        long now = SystemClock.uptimeMillis();
        handle.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 200f, 80f, 0));
        handle.dispatchTouchEvent(MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_UP, 200f, 78f, 0));
        assertTrue(barShown());
        assertFalse(handleShown());
        assertEquals(FullScreenBar.Mode.RAISED, bar.fullScreenMode());
    }

    @Test public void aSidewaysDragOnTheHandleIsNoTap() {
        enterFullScreen();
        View handle = bar.handleView();
        handle.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY));
        handle.layout(0, 0, 400, 100);
        long now = SystemClock.uptimeMillis();
        handle.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 100f, 80f, 0));
        handle.dispatchTouchEvent(MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_MOVE, 300f, 80f, 0));
        handle.dispatchTouchEvent(MotionEvent.obtain(now, now + 40, MotionEvent.ACTION_UP, 300f, 80f, 0));
        assertFalse(barShown());
        assertTrue(handleShown());
    }

    @Test public void theRaisedBarDropsBackAfterAToolIsUsed() {
        enterFullScreen();
        raiseByHandle();
        bar.onTool(ControlBarTool.SEARCH);
        assertFalse(barShown());
        assertTrue(handleShown());
    }

    /** Raises the bar with its view attached and laid out 800 x 120 at the top of a root; returns its screen origin. */
    private int[] raiseAttachedBar() {
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        activity.setContentView(root);
        root.addView(bar.view(), new android.widget.FrameLayout.LayoutParams(800, 120));
        enterFullScreen();
        raiseByHandle();
        root.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 800, 800);
        assertTrue(barShown());
        int[] at = new int[2];
        bar.view().getLocationOnScreen(at);
        return at;
    }

    @Test public void aTapOutsideALaidOutRaisedBarDropsItBack() {
        int[] at = raiseAttachedBar();
        bar.onWindowTouchDown(at[0] + 400f, at[1] + 500f);
        assertFalse(barShown());
        assertTrue(handleShown());
    }

    @Test public void aTapOnALaidOutRaisedBarKeepsItUp() {
        int[] at = raiseAttachedBar();
        bar.onWindowTouchDown(at[0] + 400f, at[1] + 60f);
        assertTrue(barShown());
        assertFalse(handleShown());
        assertTrue(bar.raisedBarClaims(at[0] + 400f, at[1] + 60f));
        assertFalse(bar.raisedBarClaims(at[0] + 400f, at[1] + 500f));
    }

    @Test public void aTouchWhileTheBarIsNotOnScreenDecidesNothing() {
        enterFullScreen();
        raiseByHandle();
        // The bar was never attached here: with no extent to test against there is no decision.
        bar.onWindowTouchDown(5f, 5f);
        assertTrue(barShown());
        assertFalse(handleShown());
    }

    @Test public void aTapOutsideDoesNothingWhileTheBarIsNotRaised() {
        enterFullScreen();
        bar.onWindowTouchDown(5f, 5f);
        assertTrue(handleShown());
        assertFalse(barShown());
    }

    @Test public void theRaisedBarDropsBackAfterTheIdleTime() {
        enterFullScreen();
        raiseByHandle();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FullScreenBar.IDLE_MS - 100));
        assertTrue(barShown());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
        assertFalse(barShown());
        assertTrue(handleShown());
    }

    @Test public void aTouchOnTheRaisedBarKeepsItUpAnotherIdleTime() {
        enterFullScreen();
        raiseByHandle();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FullScreenBar.IDLE_MS - 500));
        long now = SystemClock.uptimeMillis();
        bar.view().dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 1f, 1f, 0));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FullScreenBar.IDLE_MS - 500));
        assertTrue(barShown());
    }

    @Test public void backLeavesFullScreenAndRestoresTheBar() {
        enterFullScreen();
        assertTrue(bar.leaveFullScreen());
        assertEquals(1, leaveCalls);
        // The desktop answered with the new front: the bar is in its place again.
        bar.onFrontChanged();
        assertTrue(barShown());
        assertFalse(handleShown());
        assertEquals(java.util.Arrays.asList(true, false), changes);
    }

    @Test public void backWithNoFullScreenIsNotSpent() {
        assertFalse(bar.leaveFullScreen());
        assertEquals(0, leaveCalls);
    }

    @Test public void theControlBarCardBringsAHiddenBarUpAndPutsItBack() {
        enterFullScreen();
        assertTrue(bar.raise());
        assertTrue(barShown());
        assertFalse(handleShown());
        bar.lower();
        assertFalse(barShown());
        assertTrue(handleShown());
    }

    @Test public void theIdleDropWaitsWhileAPinnedAppMenuIsUpAndResumesAfter() {
        enterFullScreen();
        raiseByHandle();
        surface = true;
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FullScreenBar.IDLE_MS * 3));
        assertTrue(barShown());
        bar.onWindowTouchDown(5f, 5f);
        assertTrue("a tap outside does not close what the bar opened", barShown());
        surface = false;
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FullScreenBar.IDLE_MS * 2));
        assertFalse(barShown());
        assertTrue(handleShown());
    }

    @Test public void theIdleDropWaitsWhileTheWorkspaceMenuIsUp() {
        // The menu opens on a Workspace that holds a pane.
        frontPanes = com.termux.app.tiling.TilingStack.firstStart(0, "/home").workspace(1).panes();
        enterFullScreen();
        raiseByHandle();
        bar.onPlaceHeld();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FullScreenBar.IDLE_MS * 3));
        assertTrue(barShown());
    }

    @Test public void theCardBringUpWhileRaisedKeepsTheBarUpUntilItCloses() {
        enterFullScreen();
        raiseByHandle();
        assertTrue(bar.raise());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FullScreenBar.IDLE_MS * 3));
        bar.onWindowTouchDown(5f, 5f);
        assertTrue(barShown());
        bar.lower();
        assertTrue("still raised, with its idle time again", barShown());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FullScreenBar.IDLE_MS + 100));
        assertFalse(barShown());
        assertTrue(handleShown());
    }

    /** The bar goes down as its pane goes full screen, no further than the keyboard under it, and nothing of it shows there. */
    @Test public void theBarGoesDownUnderTheKeyboardAndComesBackFromThere() {
        android.widget.FrameLayout host = new android.widget.FrameLayout(activity);
        activity.setContentView(host);
        host.addView(bar.view(), new android.widget.FrameLayout.LayoutParams(-1, 100));
        bar.setFullScreenHost(new ControlBar.FullScreenHost() {
            @Override public void onFullScreenChanged(boolean full) {}
            @Override public boolean reducedMotion() { return false; }
            @Override public boolean surfaceOpen() { return false; }
            @Override public int keyboardGapPx() { return 8; }
        });
        org.robolectric.shadows.ShadowLooper main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
        main.idle();
        View dock = bar.view();
        assertEquals(100, dock.getHeight());
        frameByFrame();
        boolean[] aside = new boolean[1];
        bar.setOnShownChanged(() -> aside[0] = bar.steppedAside());

        for (boolean goes : new boolean[] {true, false}) {
            fullScreen = goes;
            bar.onFrontChanged();
            assertTrue("drawn all the way", barShown());
            assertTrue("on its way its glass is no sheet behind the keys", aside[0] && bar.steppedAside());
            float last = dock.getTranslationY();
            assertEquals(goes ? 0f : 108f, last, 1f);
            for (int i = 0; i < 12; i++) {
                main.idleFor(java.time.Duration.ofMillis(16));
                float ty = dock.getTranslationY();
                assertTrue(ty + " after " + last, goes ? ty >= last : ty <= last);
                assertTrue("under the keyboard's top, 108 below the bar's place", ty == 0f
                    || dock.getClipBounds().bottom + ty <= 109f);
                last = ty;
                if (i == 6) assertTrue("half way: " + ty, ty > 4f && ty < 104f);
            }
            main.idleFor(java.time.Duration.ofSeconds(1));
            assertEquals(!goes, barShown());
            assertEquals("the pill stands in for it", goes, handleShown());
            assertEquals(0f, dock.getTranslationY(), 0f);
            assertNull(dock.getClipBounds());
            assertFalse(aside[0] || bar.steppedAside());
        }
    }

    /**
     * Emulator 12-26, the title bar at the bottom: turned sideways the line was drawn over the side
     * Dock's top, across Android's status icons, and the window's own bar stayed blank.
     */
    @Config(qualifiers = "land")
    @Test public void aSideDockCarriesNoTitleLine() {
        Runnable settle = dockInItsWindow(800, 360);
        settle.run();
        assertTrue("a rail in landscape", bar.form().isRail());
        assertEquals("the window wears its own bar", Collections.singletonList(null), dockLines);
    }

    /** Emulator 12-26: folded, the tabs stood over the line on the Dock, and the window's own bar stayed blank. */
    @Test public void theFoldedTabsTakeTheTitleLinesPlaceOnTheDock() {
        Runnable settle = dockInItsWindow(1080, 2340);
        settle.run();
        android.graphics.Rect line = dockLines.get(dockLines.size() - 1);
        org.junit.Assert.assertNotNull("a Dock under one window carries its line", line);

        foldTabs = java.util.Arrays.asList(
            new ControlBarFront.FoldTab(1, 1, com.termux.app.tiling.PaneKind.SHELL, "", com.termux.app.terminal.WindowStateMark.NONE, true),
            new ControlBarFront.FoldTab(2, 2, com.termux.app.tiling.PaneKind.SHELL, "", com.termux.app.terminal.WindowStateMark.NONE));
        settle.run();
        assertNull("the window wears its own bar", dockLines.get(dockLines.size() - 1));

        foldTabs = Collections.emptyList();
        settle.run();
        assertEquals("unfolded, the line is back", line, dockLines.get(dockLines.size() - 1));
    }

    /** Where the Dock said a title line stands, in the order told; null for nowhere. */
    private final List<android.graphics.Rect> dockLines = new java.util.ArrayList<>();

    /** The bar in a window of {@code width} by {@code height}, the title bar at the bottom; run it to settle a change. */
    @NonNull private Runnable dockInItsWindow(int width, int height) {
        RelativeLayout host = new RelativeLayout(activity);
        activity.setContentView(host);
        View stack = new View(activity);
        host.addView(stack, new RelativeLayout.LayoutParams(-1, 0));
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, null, new LayoutHost() {});
        host.addView(bar.view(), layout.firstParams());
        bar.setTitleLineHeightPx(40);
        bar.setTitleLineListener((band, corner, atBottom) -> { if (atBottom) dockLines.add(band); });
        View decor = activity.getWindow().getDecorView();
        return () -> {
            bar.onFrontChanged();
            for (int i = 0; i < 3; i++) {
                layout.sync();
                bar.setTitleLine(Collections.<TitleLine.Content>emptyList(), true, true);
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
                lay(decor, width, height);
            }
            bar.setTitleLine(Collections.<TitleLine.Content>emptyList(), true, true);
        };
    }

    private void railLaid(ControlBarLayout layout, View decor) {
        bar.onFrontChanged();
        for (int i = 0; i < 3; i++) {
            layout.sync();
            shadowOf(Looper.getMainLooper()).idle();
            lay(decor, 800, 360);
            decor.getViewTreeObserver().dispatchOnGlobalLayout();
        }
    }

    private static TitleLine.Content plainTitle() {
        return new TitleLine.Content() {
            @Override public void drawLine(@androidx.annotation.NonNull android.graphics.Canvas canvas,
                                           @androidx.annotation.NonNull View on, int bandTopPx, int ink) { }
            @Override public boolean wantsAttention() { return false; }
            @Override public void watchLine(@androidx.annotation.Nullable View on) { }
        };
    }

    /** Emulator, 12-26: sideways the first capsule stood behind the top bar, and the title line over the second. */
    @Config(qualifiers = "land")
    @Test public void aRailsCapsulesStartUnderTheTopBarWithTheTitleLineBesideThem() {
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayoutDefaults.sets(false, StatusPlacement.TOP,
            false, false));
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        activity.setContentView(root);
        RelativeLayout host = new RelativeLayout(activity);
        root.addView(host);
        android.widget.FrameLayout layer = new android.widget.FrameLayout(activity);
        root.addView(layer);
        bar.attachTopBar(layer);
        bar.setTitleLineHeightPx(40);
        View stack = new View(activity);
        host.addView(stack, new RelativeLayout.LayoutParams(-1, 0));
        ControlBarPlacement.RailSide[] side = new ControlBarPlacement.RailSide[1];
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, null, new LayoutHost() {
            @Override public ControlBarPlacement.RailSide railSide() { return side[0]; }
        });
        host.addView(bar.view(), layout.firstParams());
        bar.view().setId(View.generateViewId());
        host.addView(bar.foldRowView(), layout.foldRowParams());
        View decor = activity.getWindow().getDecorView();
        bar.onFrontChanged();
        layout.setWorkspaceTopPx(90);
        // Where the line under the top row stands, across the window.
        android.graphics.Rect[] line = new android.graphics.Rect[1];
        bar.setTitleLineListener((band, corner, atBottom) -> { if (!atBottom) line[0] = band; });
        bar.setTitleLine(java.util.Collections.singletonList(plainTitle()), false, true);
        bar.followTitleLine(1f, true);
        for (ControlBarPlacement.RailSide at : ControlBarPlacement.RailSide.values()) {
            side[0] = at;
            foldTabs = Collections.emptyList();
            railLaid(layout, decor);
            int alone = line[0].width();
            foldTabs = java.util.Arrays.asList(
                new ControlBarFront.FoldTab(1, 1, com.termux.app.tiling.PaneKind.SHELL, "~",
                    com.termux.app.terminal.WindowStateMark.NONE, true),
                new ControlBarFront.FoldTab(2, 2, com.termux.app.tiling.PaneKind.SHELL, "~",
                    com.termux.app.terminal.WindowStateMark.NONE));
            railLaid(layout, decor);
            View column = bar.foldRowView();
            assertTrue("a rail in landscape", bar.form().isRail());
            assertTrue("the capsules stand", column.isShown() && column.getWidth() > 0);
            assertEquals("level with the windows", 90, column.getTop());
            if (at == ControlBarPlacement.RailSide.LEFT) assertTrue(line[0] + "", line[0].left >= column.getRight());
            else assertTrue(line[0] + "", line[0].right <= column.getLeft());
            assertTrue("one pane has the column's room too", alone > line[0].width());
        }
    }

    /** Beside the pages the bar was gone, and there again, in one frame. */
    @Config(qualifiers = "land")
    @Test public void aRailLeavesThroughItsOwnSideAndComesBackFromThere() {
        RelativeLayout host = new RelativeLayout(activity);
        host.setPadding(30, 0, 50, 0);
        activity.setContentView(host);
        View stack = new View(activity);
        host.addView(stack, new RelativeLayout.LayoutParams(-1, 0));
        ControlBarPlacement.RailSide[] side = new ControlBarPlacement.RailSide[1];
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, null, new LayoutHost() {
            @Override public ControlBarPlacement.RailSide railSide() { return side[0]; }
        });
        host.addView(bar.view(), layout.firstParams());
        bar.setFullScreenHost(new ControlBar.FullScreenHost() {
            @Override public void onFullScreenChanged(boolean full) {}
            @Override public boolean reducedMotion() { return false; }
            @Override public boolean surfaceOpen() { return false; }
            @Override public int railAwayPx() { return layout.railAwayPx(); }
        });
        org.robolectric.shadows.ShadowLooper main = shadowOf(Looper.getMainLooper());
        View rail = bar.view();
        View decor = activity.getWindow().getDecorView();
        bar.onFrontChanged();
        frameByFrame();
        for (ControlBarPlacement.RailSide at : ControlBarPlacement.RailSide.values()) {
            side[0] = at;
            for (int i = 0; i < 2; i++) { layout.sync(); main.idle(); lay(decor, 800, 360); }
            assertTrue("a rail in landscape", bar.form().isRail());
            boolean left = at == ControlBarPlacement.RailSide.LEFT;
            // Its far edge on the screen's.
            float gone = left ? -rail.getRight() : 800 - rail.getLeft();
            for (boolean goes : new boolean[] {true, false}) {
                fullScreen = goes;
                bar.onFrontChanged();
                assertTrue("drawn all the way", barShown());
                assertEquals(at + " " + goes, goes ? 0f : gone, rail.getTranslationX(), 1f);
                for (int i = 0; i < 6; i++) main.idleFor(Duration.ofMillis(16));
                float half = rail.getTranslationX() / gone;
                assertTrue("on its way: " + half, half > 0.02f && half < 0.98f);
                assertEquals("sideways alone", 0f, rail.getTranslationY(), 0f);
                assertEquals("the folded tabs' column beside it", rail.getTranslationX(),
                    ((ControlBarView) rail).foldRow().getTranslationX(), 0f);
                main.idleFor(Duration.ofSeconds(1));
                assertEquals(!goes, barShown());
                assertEquals(0f, rail.getTranslationX(), 0f);
            }
        }
    }

    /** The A-Z letters are a view over the bar, not in it: they went down over the keys. */
    @Test public void theLettersGoUnderTheKeyboardWithTheBar() {
        android.widget.FrameLayout host = new android.widget.FrameLayout(activity);
        activity.setContentView(host);
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayoutDefaults.sets(
            com.termux.app.wall.UseAs.TERMINAL_HOME, StatusPlacement.TOP, false, true));
        bar.onFrontChanged();
        float density = activity.getResources().getDisplayMetrics().density;
        host.addView(bar.view(), new android.widget.FrameLayout.LayoutParams(-1, Math.round(bar.layoutDp(true) * density)));
        View letters = new View(activity);
        host.addView(letters, new android.widget.FrameLayout.LayoutParams(-1, 10));
        bar.setAzRow(letters);
        bar.setFullScreenHost(new ControlBar.FullScreenHost() {
            @Override public void onFullScreenChanged(boolean full) {}
            @Override public boolean reducedMotion() { return false; }
            @Override public boolean surfaceOpen() { return false; }
            @Override public int keyboardGapPx() { return 8; }
        });
        org.robolectric.shadows.ShadowLooper main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
        main.idle();
        assertEquals("the Dock has its letters", View.VISIBLE, letters.getVisibility());
        frameByFrame();
        int keys = bar.view().getHeight() + 8;

        for (boolean goes : new boolean[] {true, false}) {
            fullScreen = goes;
            bar.onFrontChanged();
            boolean cut = false;
            for (int i = 0; i < 12; i++) {
                android.graphics.Rect clip = letters.getClipBounds();
                float top = letters.getTop() + letters.getTranslationY();
                assertTrue("above the keys: " + top + " " + clip,
                    top + (clip == null ? letters.getHeight() : clip.bottom) <= keys + 1f || clip != null && clip.isEmpty());
                cut |= clip != null && clip.bottom < letters.getHeight();
                main.idleFor(java.time.Duration.ofMillis(16));
            }
            assertTrue("they reach the keys on the way", cut);
            for (int i = 0; i < 25; i++) main.idleFor(java.time.Duration.ofMillis(16));
            assertNull("whole at rest", letters.getClipBounds());
        }
    }

    @Test public void theBarTurnsRoundWhereItIs() {
        android.widget.FrameLayout host = new android.widget.FrameLayout(activity);
        activity.setContentView(host);
        host.addView(bar.view(), new android.widget.FrameLayout.LayoutParams(-1, 100));
        bar.setFullScreenHost(new ControlBar.FullScreenHost() {
            @Override public void onFullScreenChanged(boolean full) {}
            @Override public boolean reducedMotion() { return false; }
            @Override public boolean surfaceOpen() { return false; }
            @Override public int keyboardGapPx() { return 8; }
        });
        org.robolectric.shadows.ShadowLooper main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
        main.idle();
        frameByFrame();
        View dock = bar.view();

        for (boolean back : new boolean[] {true, false}) {
            fullScreen = back;
            bar.onFrontChanged();
            for (int i = 0; i < 7; i++) main.idleFor(java.time.Duration.ofMillis(16));
            float there = dock.getTranslationY();
            assertTrue("half way: " + there, there > 4f && there < 104f);
            fullScreen = !back;
            bar.onFrontChanged();
            assertEquals("from there", there, dock.getTranslationY(), 1f);
            for (int i = 0; i < 25; i++) main.idleFor(java.time.Duration.ofMillis(16));
            assertEquals("in its place, or gone", back, barShown());
            assertEquals(!back, handleShown());
            assertEquals(0f, dock.getTranslationY(), 0f);
            assertNull(dock.getClipBounds());
            assertFalse(bar.steppedAside());
            fullScreen = true;
            bar.onFrontChanged();
            for (int i = 0; i < 25; i++) main.idleFor(java.time.Duration.ofMillis(16));
        }
    }

    /** Home has no top row: the Workspace's flashed over its clock as the Dock came back, and faded out. */
    @Test public void homeFromFullScreenDoesNotShowTheWorkspacesTopRow() {
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        android.widget.FrameLayout layer = new android.widget.FrameLayout(activity);
        activity.setContentView(root);
        root.addView(layer);
        root.addView(bar.view());
        bar.attachTopBar(layer);
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayoutDefaults.sets(false, StatusPlacement.TOP,
            false, false));
        org.robolectric.shadows.ShadowLooper main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
        front = Place.workspace(1);
        bar.onFrontChanged();
        main.idleFor(java.time.Duration.ofSeconds(1));
        assertEquals("a Workspace has one", View.VISIBLE, bar.topBarView().getVisibility());
        enterFullScreen();
        main.idleFor(java.time.Duration.ofSeconds(1));
        assertFalse("not in full screen", bar.topBarView().getVisibility() == View.VISIBLE);

        front = Place.home(0);
        fullScreen = false;
        bar.onFrontChanged();
        assertFalse("nor on Home", bar.topBarView().getVisibility() == View.VISIBLE);

        front = Place.workspace(1);
        bar.onFrontChanged();
        assertEquals("back on the Workspace", View.VISIBLE, bar.topBarView().getVisibility());
    }

    /** The numbers went blank in the first frame of the row's fade, for all of its way out. */
    @Test public void theReadingsStayUntilTheirRowHasGone() {
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        android.widget.FrameLayout layer = new android.widget.FrameLayout(activity);
        activity.setContentView(root);
        root.addView(layer);
        root.addView(bar.view());
        boolean[] sampled = new boolean[1];
        bar.attachReadings(new ReadingSlot.Host() {
            @Override public boolean shown() { return true; }
            @Override public boolean fahrenheit() { return false; }
            @Override public void samplerWanted(boolean wanted, boolean hardware, boolean card, boolean processes) {
                sampled[0] = wanted;
            }
            @Override public void weatherWanted() { }
        });
        bar.attachTopBar(layer);
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayoutDefaults.sets(false, StatusPlacement.TOP,
            false, false));
        org.robolectric.shadows.ShadowLooper main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
        front = Place.workspace(1);
        bar.onFrontChanged();
        main.idleFor(java.time.Duration.ofSeconds(1));
        assertTrue("a Workspace's row reads them", sampled[0]);

        fullScreen = true;
        bar.onFrontChanged();
        assertTrue("still on its way out", bar.topBarLeaving());
        assertTrue("with its numbers", sampled[0]);
        main.idleFor(java.time.Duration.ofSeconds(1));
        assertFalse(bar.topBarLeaving());
        assertFalse("nothing is read with no row", sampled[0]);
    }

    /** The strip under the bar was gone in the first frame, and the bar with it stood its height lower. */
    @Test public void theBarAndItsKeyboardStripStartFromWhereTheyStand() {
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 0);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, new LayoutHost());
        host.addView(bar.view(), layout.firstParams());
        host.addView(bar.keyboardPeekView(), layout.keyboardPeekParams());
        bar.setFullScreenHost(new ControlBar.FullScreenHost() {
            @Override public void onFullScreenChanged(boolean full) { layout.setFullScreen(full); }
            @Override public boolean surfaceOpen() { return false; }
            @Override public boolean reducedMotion() { return false; }
        });
        bar.onFrontChanged();
        org.robolectric.shadows.ShadowLooper main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
        for (int i = 0; i < 2; i++) { layout.sync(); main.idle(); }
        layout.ride(0f);
        View strip = bar.keyboardPeekView();
        assertEquals("the strip stands", View.VISIBLE, strip.getVisibility());
        frameByFrame();
        float barAbove = host.getHeight() - bar.view().getBottom() - bar.view().getTranslationY();
        float stripAbove = host.getHeight() - strip.getTop() - strip.getTranslationY();

        enterFullScreen();
        lay(host, host.getWidth(), host.getHeight());
        layout.ride(0f);
        assertEquals("the strip is still there", View.VISIBLE, strip.getVisibility());
        assertEquals("the bar", barAbove,
            host.getHeight() - bar.view().getBottom() - bar.view().getTranslationY(), 1f);
        assertEquals("the strip", stripAbove,
            host.getHeight() - strip.getTop() - strip.getTranslationY(), 1f);
        for (int i = 0; i < 8; i++) main.idleFor(java.time.Duration.ofMillis(16));
        float gone = barAbove - (host.getHeight() - bar.view().getBottom() - bar.view().getTranslationY());
        assertTrue("on its way: " + gone, gone > 5f);
        assertEquals("together", gone,
            stripAbove - (host.getHeight() - strip.getTop() - strip.getTranslationY()), 1f);
        main.idleFor(java.time.Duration.ofSeconds(1));
        assertFalse(strip.getVisibility() == View.VISIBLE);
        assertFalse(barShown());
    }

    /** They came back a keyboard handle too tall, their last row under the Dock, until the pass after. */
    @Test public void leavingFullScreenGivesTheWorkspacesTheirHeightInOnePass() {
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 0);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, new LayoutHost());
        host.addView(bar.view(), layout.firstParams());
        bar.setFullScreenHost(new ControlBar.FullScreenHost() {
            @Override public void onFullScreenChanged(boolean full) { layout.setFullScreen(full); }
            @Override public boolean surfaceOpen() { return false; }
            @Override public boolean reducedMotion() { return true; }
        });
        bar.onFrontChanged();
        layout.sync();
        lay(host);
        assertTrue(bar.keyboardHandleShown());
        int height = workspaces.getHeight();

        enterFullScreen();
        layout.sync();
        lay(host);
        assertTrue(workspaces.getHeight() > height);
        fullScreen = false;
        bar.onFrontChanged();
        lay(host);
        assertEquals(height, workspaces.getHeight());
    }

    /**
     * The palette in the bar's glass (control bar refinement, wave 3): the bar's bounds grow over
     * the palette's height and the panes keep their size; they follow the bar's room once it
     * shuts. Opening search sends the shell no size change.
     */
    @Test public void openingThePaletteInTheBarNeverResizesTheWorkspaces() {
        android.provider.Settings.Global.putFloat(activity.getContentResolver(),
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        int[] resized = {0};
        workspaces.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot) resized[0]++;
        });
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        // The stack stands at the host's bottom, as the accessory stack does.
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 100);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, new LayoutHost());
        host.addView(bar.view(), layout.firstParams());
        bar.onFrontChanged();
        lay(host);
        // Laid out once more on the stack as it now stands.
        layout.sync();
        lay(host);
        int height = workspaces.getHeight();
        int barHeight = bar.view().getHeight();
        View room = layout.roomAnchor();
        assertEquals("at rest the room ends where the bar does", bar.view().getBottom(), room.getBottom());
        assertEquals("at rest the room is the bar", bar.view().getTop(), room.getTop());
        resized[0] = 0;
        int pageInset = layout.pageTopInsetPx(0, false);
        int topAbove = layout.topAbovePx();

        bar.setPalette(600f);
        layout.sync();
        lay(host);
        assertTrue("the bar holds the palette", bar.paletteOpen());
        assertEquals("one row under it", ControlBarForm.ONE_ROW, bar.form());
        float density = activity.getResources().getDisplayMetrics().density;
        assertEquals("its bounds are its row and the palette",
            Math.round(bar.layoutDp(bar.typing()) * density) + 600, bar.view().getHeight());
        assertEquals("the windows keep their size", height, workspaces.getHeight());
        assertEquals("the palette's part stands above the row",
            bar.view().getHeight() - Math.round(bar.layoutDp(bar.typing()) * density),
            bar.rowTopPx(), 0.5f);

        bar.setPalette(420f);
        layout.sync();
        lay(host);
        assertEquals("typing resizes nothing", height, workspaces.getHeight());
        assertEquals("no resize while it is open", 0, resized[0]);
        assertEquals("Home's pages keep their room under the palette", pageInset, layout.pageTopInsetPx(0, false));
        assertEquals("and what ends at the bar's top keeps its place", topAbove, layout.topAbovePx());

        bar.setPalette(0f);
        layout.sync();
        lay(host);
        assertEquals("shut, the bar is its rows again", barHeight, bar.view().getHeight());
        assertEquals("and the windows end on them as before", height, workspaces.getHeight());
        assertEquals("Home's pages follow the bar again", pageInset, layout.pageTopInsetPx(0, false));
    }

    /** The chat opening in the Dock cut the panes to their new height at once, over a card that had yet to grow. */
    @Test public void thePanesGiveUpTheFieldsRoomOnceTheCardHasCoveredIt() {
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 100);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, new LayoutHost());
        host.addView(bar.view(), layout.firstParams());
        DockFieldHolder line = new DockFieldHolder(activity, bar.barView(), bar::fieldSized);
        bar.setPlaceLine(line, () -> { });
        bar.onFrontChanged();
        lay(host);
        layout.sync();
        lay(host);
        int[] told = {0};
        bar.setMorphListener(() -> told[0]++);
        int whole = workspaces.getHeight();

        line.addView(new View(activity));
        line.layout(0, 0, 400, 200);
        bar.fieldSized();
        layout.sync();
        lay(host);
        assertTrue("the card is on its way", bar.barView().fieldSets());
        assertEquals("the panes keep their room", whole, workspaces.getHeight());
        assertEquals(0, layout.assistantTakesPx(false));
        int asked = told[0];

        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
        assertFalse(bar.barView().fieldSets());
        assertTrue("the layout is asked for the room then", told[0] > asked);
        layout.sync();
        lay(host);
        int over = workspaces.getHeight();
        assertTrue("and end on it once it stands: " + over, over <= whole - 150);
        assertEquals("and are told whose room it is", whole - over, layout.assistantTakesPx(false));

        line.layout(0, 0, 400, 60);
        bar.fieldSized();
        layout.sync();
        lay(host);
        assertTrue("it shrinks", bar.barView().fieldSets());
        assertTrue("and they take that room at once", workspaces.getHeight() > over + 100);
    }

    @Test public void theWorkspacesReachOverTheBarsRoomInFullScreenAndBackAgain() {
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        host.addView(stack, new RelativeLayout.LayoutParams(-1, 100));
        bar.view().setId(View.generateViewId());
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, new LayoutHost());
        host.addView(bar.view(), layout.firstParams());
        host.addView(bar.handleView(), layout.handleParams());
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) workspaces.getLayoutParams();
        // Above a row they end on the bar's room (its rest), not its bounds (the palette's part).
        int room = layout.roomAnchor().getId();
        assertEquals(room, params.getRules()[RelativeLayout.ABOVE]);

        layout.setFullScreen(true);
        params = (RelativeLayout.LayoutParams) workspaces.getLayoutParams();
        assertEquals(0, params.getRules()[RelativeLayout.ABOVE]);
        assertTrue(params.getRules()[RelativeLayout.ALIGN_PARENT_BOTTOM] != 0);

        layout.setFullScreen(false);
        params = (RelativeLayout.LayoutParams) workspaces.getLayoutParams();
        assertEquals(room, params.getRules()[RelativeLayout.ABOVE]);
        assertEquals(0, params.getRules()[RelativeLayout.ALIGN_PARENT_BOTTOM]);
    }

    /**
     * pong 12-23: the bar leaves the keyboard's peek card behind as it hides, and the handle was
     * carried down with it, off the bottom of the screen.
     */
    @Test public void inFullScreenTheHandleIsDrawnClearOfAndroidsGesture() {
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 48);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        LayoutHost gestures = new LayoutHost() {
            @Override public int keptBottomPx() { return 0; }
            @NonNull @Override public KeyboardHandle.Navigation navigation() { return new KeyboardHandle.Navigation(84, 0); }
        };
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, gestures);
        host.addView(bar.view(), layout.firstParams());
        View handle = bar.handleView();
        host.addView(handle, layout.handleParams());
        bar.onFrontChanged();
        assertTrue(bar.keyboardHandleShown());
        for (int i = 0; i < 2; i++) { layout.sync(); lay(host); }
        layout.ride(0f);
        int height = workspaces.getHeight();
        android.graphics.Rect given = new android.graphics.Rect();
        layout.fullScreenGrowth(given);
        int growth = given.bottom;
        assertTrue("the bar's room", growth > 0);

        fullScreen = true;
        bar.onFrontChanged();
        layout.setFullScreen(true);
        lay(host);
        layout.ride(0f);
        assertEquals("told ahead as it comes out", height + growth, workspaces.getHeight());
        assertTrue(handleShown());
        assertEquals("the handle's foot stands on Android's gesture", host.getHeight() - 84,
            handle.getBottom() + handle.getTranslationY(), 0.5f);

        // Left and entered again: laid out at the same place, with nothing drawn or laid out to say so.
        fullScreen = false;
        bar.onFrontChanged();
        layout.setFullScreen(false);
        lay(host);
        layout.ride(0f);
        fullScreen = true;
        bar.onFrontChanged();
        layout.setFullScreen(true);
        lay(host);
        assertEquals("and the second time", host.getHeight() - 84,
            handle.getBottom() + handle.getTranslationY(), 0.5f);
    }

    /** emulator 12-23: the keyboard put away in full screen left the handle where the keyboard had held it. */
    @Test public void theHandleComesDownWithTheKeyboardInFullScreen() {
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 700);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        KeyboardHost keyboard = new KeyboardHost(600);
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, keyboard);
        host.addView(bar.view(), layout.firstParams());
        View handle = bar.handleView();
        host.addView(handle, layout.handleParams());
        keyboard.downLaidOutPx = 600;
        layout.sync();
        lay(host);
        host.getViewTreeObserver().dispatchOnGlobalLayout();
        fullScreen = true;
        bar.onFrontChanged();
        layout.setFullScreen(true);
        layout.ride(600f);
        lay(host);
        host.getViewTreeObserver().dispatchOnGlobalLayout();
        float down = handle.getBottom() + handle.getTranslationY();

        keyboard.shown = true;
        keyboard.downLaidOutPx = 0;
        layout.sync();
        layout.ride(0f);
        lay(host);
        host.getViewTreeObserver().dispatchOnGlobalLayout();
        assertEquals("over the keyboard", down - 600, handle.getBottom() + handle.getTranslationY(), 0.5f);

        // The last frame of the fall is drawn, and the pass after it lays the handle out down there.
        keyboard.shown = false;
        keyboard.downLaidOutPx = 600;
        layout.ride(600f);
        layout.sync();
        lay(host);
        host.getViewTreeObserver().dispatchOnGlobalLayout();
        assertEquals("back at the foot", down, handle.getBottom() + handle.getTranslationY(), 0.5f);
    }

    /**
     * 12-29: the app drawer opening with its keyboard squeezed the panes behind it, which jumped in
     * the first frames of its slide, and gave them their room back as it closed.
     */
    @Test public void theDrawersKeyboardNeverResizesTheWorkspacesItCovers() {
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 100);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        KeyboardHost keyboard = new KeyboardHost(600);
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, keyboard);
        host.addView(bar.view(), layout.firstParams());
        lay(host);
        layout.sync();
        lay(host);
        int height = workspaces.getHeight();

        keyboard.shown = true;
        keyboard.drawerSearch = true;
        stackParams.height = 700;
        stack.setLayoutParams(stackParams);
        // The bar hears of the keyboard in one pass and the room follows in the next.
        for (int pass = 0; pass < 2; pass++) {
            layout.sync();
            lay(host);
        }
        assertEquals("under the drawer the panes keep their size", height, workspaces.getHeight());

        // The phone turned round under the open drawer: they lie clear of the camera's new side.
        host.setPadding(0, 0, 90, 0);
        layout.sync();
        lay(host);
        assertEquals("turned, the panes are laid out again", -90,
            ((RelativeLayout.LayoutParams) workspaces.getLayoutParams()).rightMargin);
        assertEquals("with the room they have once the drawer is gone", height, workspaces.getHeight());
        host.setPadding(0, 0, 0, 0);
        layout.sync();

        // The same keyboard, yours: they make room for it.
        keyboard.drawerSearch = false;
        for (int pass = 0; pass < 2; pass++) {
            layout.sync();
            lay(host);
        }
        assertTrue("a keyboard of yours takes its room", workspaces.getHeight() < height);
    }

    /**
     * 12-16: a trip to Home and back resized every pane (office: 46 rows on a Workspace, 44 after
     * Home, whose Dock is taller). The Workspaces keep the room a Workspace's Dock leaves them
     * while Home is in front; Home's pages end on Home's own.
     */
    @Test public void aTripHomeAndBackNeverResizesTheWorkspaces() {
        android.provider.Settings.Global.putFloat(activity.getContentResolver(),
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        int[] resized = {0};
        workspaces.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot || r - l != or - ol) resized[0]++;
        });
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 100);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, new LayoutHost());
        host.addView(bar.view(), layout.firstParams());
        bar.onFrontChanged();
        layout.sync();
        lay(host);
        layout.sync();
        lay(host);
        int height = workspaces.getHeight();
        int workspaceBar = bar.view().getHeight();
        int workspacePages = layout.pageTopInsetPx(0, false);
        resized[0] = 0;

        front = Place.home(0);
        bar.onFrontChanged();
        layout.sync();
        lay(host);
        assertTrue(bar.homeInFront());
        assertTrue("Home's Dock is not a Workspace's", bar.view().getHeight() != workspaceBar);
        assertEquals("Home's pages stood on Home's own Dock all along, out of sight",
            layout.pageTopInsetPx(0, false), workspacePages);
        assertEquals("the Workspaces keep their size on Home", height, workspaces.getHeight());
        int homePages = layout.pageTopInsetPx(0, false);
        bar.setPalette(600f);
        layout.sync();
        lay(host);
        assertEquals("the palette on Home keeps Home's room, not the Workspaces'",
            homePages, layout.pageTopInsetPx(0, false));
        bar.setPalette(0f);
        layout.sync();
        lay(host);

        front = Place.workspace(1);
        bar.onFrontChanged();
        layout.sync();
        lay(host);
        assertFalse(bar.homeInFront());
        assertEquals("and back on the Workspace", height, workspaces.getHeight());
        assertEquals("not one resize on the trip", 0, resized[0]);
    }

    /** Home's Dock thicker than a Workspace's, as three rows against one. */
    private void thickHome() {
        com.termux.app.controlbar.dock.DockLayouts set = com.termux.app.controlbar.dock.DockLayoutDefaults.sets(
            false, StatusPlacement.TOP, false, false);
        com.termux.app.controlbar.dock.DockLayoutKind kind = com.termux.app.controlbar.dock.DockLayoutKind.HOME;
        List<com.termux.app.controlbar.dock.DockRow> rows = new java.util.ArrayList<>(set.of(kind).rows());
        com.termux.app.controlbar.dock.DockRow last = rows.get(rows.size() - 1);
        rows.add(last);
        rows.add(last);
        bar.setDockLayouts(set.with(kind, new com.termux.app.controlbar.dock.DockLayout(rows)));
        bar.onFrontChanged();
    }

    /** Sideways the Docks are rails of their own widths: a trip Home moves neither place's pages. */
    @Config(qualifiers = "w800dp-h360dp-land-mdpi")
    @Test public void sidewaysATripHomeAndBackMovesNoPane() {
        SideTrip trip = new SideTrip(800, 360);
        int width = trip.workspaces.getWidth();
        int beside = trip.beside[1];
        assertEquals("they end at the rail", bar.view().getLeft(), trip.workspaces.getRight());
        front = Place.home(0);
        int rail = bar.view().getWidth();
        trip.pass();
        assertTrue("Home's rail is not a Workspace's", bar.view().getWidth() != rail);
        assertEquals("the Workspaces keep their width", width, trip.workspaces.getWidth());
        assertEquals("Home's pages stood clear of Home's rail all along", beside, trip.beside[1]);
        assertEquals(800 - bar.view().getLeft(), beside);
    }

    /** Turned on its side on Home, the Workspaces take a Workspace's room there, a full-screen one all of it. */
    @Test public void turnedOnHomeTheWorkspacesStandAsTheNextVisitFindsThem() {
        for (boolean full : new boolean[] {false, true}) {
            front = Place.workspace(1);
            org.robolectric.RuntimeEnvironment.setQualifiers("w360dp-h800dp-port-mdpi");
            SideTrip trip = new SideTrip(360, 800);
            trip.layout.setFullScreen(full);
            trip.pass();
            front = Place.home(0);
            trip.layout.setFullScreen(false);
            trip.pass();

            org.robolectric.RuntimeEnvironment.setQualifiers("w800dp-h360dp-land-mdpi");
            trip.width = 800;
            trip.height = 360;
            trip.pass();
            assertTrue("sideways, on Home", bar.homeInFront() && bar.form().isRail());
            int width = trip.workspaces.getWidth();
            int height = trip.workspaces.getHeight();
            front = Place.workspace(1);
            trip.layout.setFullScreen(full);
            trip.pass();
            assertEquals("full " + full, width, trip.workspaces.getWidth());
            assertEquals("full " + full, height, trip.workspaces.getHeight());
            trip.layout.setFullScreen(false);
            trip.host.removeView(bar.view());
        }
    }

    /** A wide screen's Home has a rail where its Workspaces have a row: each keeps to its own. */
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    @Test public void onAWideScreenTheFirstVisitMovesNoPane() {
        front = Place.home(0);
        // The Assistant's page lent its field, which stands in a row of the Dock and never in a rail.
        DockFieldHolder field = new DockFieldHolder(activity, bar.barView(), bar::fieldSized);
        field.addView(new View(activity));
        bar.setField(field, () -> { }, alone -> { });
        field.layout(0, 0, 400, 96);
        SideTrip trip = new SideTrip(1280, 800);
        assertTrue("a rail on Home", bar.form().isRail());
        int width = trip.workspaces.getWidth();
        int height = trip.workspaces.getHeight();
        int beside = trip.beside[1];
        int assistant = trip.assistantBeside;
        assertTrue("the Assistant's rail has its buttons", assistant > 40);
        com.termux.app.tiling.KeyboardFold.Reserve reserve = trip.reserve;
        front = Place.workspace(1);
        trip.pass();
        assertFalse("a row on a Workspace", bar.form().isRail());
        assertEquals(width, trip.workspaces.getWidth());
        assertEquals(height, trip.workspaces.getHeight());
        assertEquals("a folded one keeps the room a row's tabs take", reserve, trip.reserve);
        assertEquals("Home's pages stay beside its rail", beside, trip.beside[1]);
        assertEquals("and the Assistant's beside its own", assistant, trip.assistantBeside);
        assertTrue(beside > 0 && trip.layout.besideHomePages());
    }

    /** Workspaces, stack and Dock in one host, laid out as the activity does. */
    private final class SideTrip {
        final RelativeLayout host = new RelativeLayout(activity);
        final View workspaces = new View(activity);
        final int[] beside = {-1, -1};
        int assistantBeside = -1;
        int width, height;
        final ControlBarLayout layout;
        com.termux.app.tiling.KeyboardFold.Reserve reserve;

        SideTrip(int width, int height) {
            this.width = width;
            this.height = height;
            thickHome();
            View stack = new View(activity);
            host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
            RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 0);
            stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            host.addView(stack, stackParams);
            bar.view().setId(View.generateViewId());
            layout = new ControlBarLayout(bar, host, stack, workspaces, new LayoutHost() {
                @Override public void pagesBesideBar(int leftPx, int rightPx, int assistantLeftPx, int assistantRightPx) {
                    beside[0] = leftPx;
                    beside[1] = rightPx;
                    assistantBeside = assistantRightPx;
                }
                @Override public void foldReserveChanged(
                        @NonNull com.termux.app.tiling.KeyboardFold.Reserve told) {
                    reserve = told;
                }
            });
            host.addView(bar.view(), layout.firstParams());
            lay(host, width, height);
            pass();
        }

        void pass() {
            bar.onFrontChanged();
            for (int i = 0; i < 2; i++) {
                layout.sync();
                lay(host, width, height);
            }
        }
    }

    /**
     * pong 12-23: a lone terminal lost two rows in the middle of the first slide, when the title
     * line's place under a Workspace's row was first known.
     */
    @Test public void onHomeTheTitleLineIsToldWhereAWorkspacesRowWillPutIt() {
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayoutDefaults.sets(false, StatusPlacement.TOP,
            false, false));
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        android.widget.FrameLayout layer = new android.widget.FrameLayout(activity);
        activity.setContentView(root);
        root.addView(layer);
        bar.attachTopBar(layer);
        bar.setTitleLineHeightPx(40);
        final java.util.List<android.graphics.Rect> told = new java.util.ArrayList<>();
        bar.setTitleLineListener((band, corner, atBottom) -> { if (!atBottom) told.add(band); });
        front = Place.home(0);
        bar.onFrontChanged();
        View decor = activity.getWindow().getDecorView();
        lay(decor);
        decor.getViewTreeObserver().dispatchOnGlobalLayout();
        assertFalse("told while Home is in front", told.isEmpty());
        android.graphics.Rect ahead = told.get(told.size() - 1);
        told.clear();
        front = Place.workspace(1);
        bar.onFrontChanged();
        lay(decor);
        decor.getViewTreeObserver().dispatchOnGlobalLayout();
        for (android.graphics.Rect band : told) assertEquals("the first visit finds it there", ahead, band);
    }

    /** Full screen sends the top row away: the title line under it hopped to the row's place, and was laid out against there. */
    @Test public void aTitleLineLeavesForFullScreenWhereItStands() {
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayoutDefaults.sets(false, StatusPlacement.TOP,
            false, false));
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        android.widget.FrameLayout layer = new android.widget.FrameLayout(activity);
        activity.setContentView(root);
        root.addView(layer);
        bar.attachTopBar(layer);
        bar.setTitleLineHeightPx(40);
        View decor = activity.getWindow().getDecorView();
        TitleLine.Content title = new TitleLine.Content() {
            @Override public void drawLine(@androidx.annotation.NonNull android.graphics.Canvas canvas,
                                           @androidx.annotation.NonNull View on, int bandTopPx, int ink) { }
            @Override public boolean wantsAttention() { return false; }
            @Override public void watchLine(@androidx.annotation.Nullable View on) { }
        };
        bar.setTitleLine(java.util.Collections.singletonList(title), false, true);
        bar.followTitleLine(1f, true);
        bar.onFrontChanged();
        for (int i = 0; i < 3; i++) {
            lay(decor);
            decor.getViewTreeObserver().dispatchOnGlobalLayout();
            shadowOf(Looper.getMainLooper()).idle();
        }
        TitleLineView line = find(decor, TitleLineView.class);
        assertTrue("under the row", line.place().joined);
        float stood = line.getTranslationY();
        final java.util.List<android.graphics.Rect> told = new java.util.ArrayList<>();
        bar.setTitleLineListener((band, corner, atBottom) -> { if (!atBottom) told.add(band); });
        told.clear();

        for (float share : new float[] {1f, 0.5f, 0f}) {
            fullScreen = true;
            bar.onFrontChanged();
            bar.followTitleLine(share, true);
            lay(decor);
            decor.getViewTreeObserver().dispatchOnGlobalLayout();
            assertEquals("where it stood, at " + share, stood, line.getTranslationY(), 0f);
        }
        assertTrue("no window is laid out for another place: " + told, told.isEmpty());
        fullScreen = false;
        bar.onFrontChanged();
        bar.followTitleLine(0.5f, true);
        lay(decor);
        decor.getViewTreeObserver().dispatchOnGlobalLayout();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("and comes back there", stood, line.getTranslationY(), 0f);
    }

    /**
     * A window that landed bare gives its own title to the line in that frame, told before the line's
     * share of the screen is; one that comes in with a move fades in, as the bar does.
     */
    @Test public void aTitleTakenOverFromItsPaneShowsWithoutAFade() {
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        android.widget.FrameLayout layer = new android.widget.FrameLayout(activity);
        activity.setContentView(root);
        root.addView(layer);
        bar.attachTopBar(layer);
        bar.setTitleLineHeightPx(40);
        View decor = activity.getWindow().getDecorView();
        bar.onFrontChanged();
        bar.followTitleLine(0f, false);
        lay(decor);
        decor.getViewTreeObserver().dispatchOnGlobalLayout();
        TitleLineView line = find(decor, TitleLineView.class);
        assertNotNull(line);
        TitleLine.Content title = new TitleLine.Content() {
            @Override public void drawLine(@androidx.annotation.NonNull android.graphics.Canvas canvas,
                                           @androidx.annotation.NonNull View on, int bandTopPx, int ink) { }
            @Override public boolean wantsAttention() { return false; }
            @Override public void watchLine(@androidx.annotation.Nullable View on) { }
        };
        for (boolean atOnce : new boolean[] {true, false}) {
            bar.setTitleLine(java.util.Collections.singletonList(title), false, atOnce);
            bar.followTitleLine(1f, false);
            assertEquals("shown", View.VISIBLE, line.getVisibility());
            assertEquals("at once " + atOnce, atOnce ? 1f : 0f, line.getAlpha(), 0f);
            bar.setTitleLine(java.util.Collections.<TitleLine.Content>emptyList(), false, true);
            bar.followTitleLine(0f, false);
            assertFalse("gone at once", line.getVisibility() == View.VISIBLE);
        }
        // Told so while it shows already, it changes nothing: the next move away fades as ever.
        for (int i = 0; i < 2; i++) {
            bar.setTitleLine(java.util.Collections.singletonList(title), false, true);
            bar.followTitleLine(1f, false);
        }
        bar.followTitleLine(0f, false);
        assertEquals("fades out", View.VISIBLE, line.getVisibility());
    }

    @androidx.annotation.Nullable private static <T extends View> T find(View view, Class<T> type) {
        if (type.isInstance(view)) return type.cast(view);
        if (!(view instanceof ViewGroup)) return null;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            T found = find(((ViewGroup) view).getChildAt(i), type);
            if (found != null) return found;
        }
        return null;
    }

    /**
     * pong 12-23: after a start on Home the Workspaces stood on Home's taller Dock, so the first
     * slide to one resized every pane (31 rows to 33) in the middle of the move.
     */
    @Test public void theFirstVisitAfterAStartOnHomeResizesNoWorkspace() {
        android.provider.Settings.Global.putFloat(activity.getContentResolver(),
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        front = Place.home(0);
        bar.onFrontChanged();
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 100);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, new LayoutHost());
        host.addView(bar.view(), layout.firstParams());
        layout.sync();
        lay(host);
        layout.sync();
        lay(host);
        assertTrue(bar.homeInFront());
        int homeBar = bar.view().getHeight();
        int height = workspaces.getHeight();

        front = Place.workspace(1);
        bar.onFrontChanged();
        layout.sync();
        lay(host);
        assertFalse(bar.homeInFront());
        assertTrue("Home's Dock is not a Workspace's", bar.view().getHeight() != homeBar);
        assertEquals("the Workspaces stood at their own size from the start", height, workspaces.getHeight());
    }

    /** Going Home leaves full screen before the bar's rows say Home; nothing rides again after. */
    @Test public void homesDockStandsOnItsOwnFloorAfterAFullScreenWorkspace() {
        android.provider.Settings.Global.putFloat(activity.getContentResolver(),
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 48);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, new LayoutHost());
        host.addView(bar.view(), layout.firstParams());
        host.addView(bar.handleView(), layout.handleParams());
        bar.setFullScreenHost(new ControlBar.FullScreenHost() {
            @Override public void onFullScreenChanged(boolean full) { layout.setFullScreen(full); }
            @Override public boolean reducedMotion() { return true; }
            @Override public boolean surfaceOpen() { return false; }
        });
        front = Place.home(0);
        bar.onFrontChanged();
        for (int i = 0; i < 2; i++) { layout.sync(); lay(host); }
        layout.ride(0f);
        float before = bar.view().getBottom() + bar.view().getTranslationY();

        front = Place.workspace(1);
        fullScreen = true;
        bar.onFrontChanged();
        lay(host);
        front = Place.home(0);
        fullScreen = false;
        bar.onFrontChanged();
        assertTrue(bar.homeInFront());
        assertEquals("Home's Dock is drawn where it stood", before,
            bar.view().getBottom() + bar.view().getTranslationY(), 0.5f);
    }

    /**
     * Review of fix/workspaces-keep-size-home: Home from a full-screen pane. The bar leaves full
     * screen before its rows say Home, and that change laid the Workspaces out above the room, so
     * every pane shrank on the way Home and grew back on the way back.
     */
    @Test public void aTripHomeFromAFullScreenPaneNeverResizesTheWorkspaces() {
        android.provider.Settings.Global.putFloat(activity.getContentResolver(),
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        int[] resized = {0};
        workspaces.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot || r - l != or - ol) resized[0]++;
        });
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 100);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, new LayoutHost());
        host.addView(bar.view(), layout.firstParams());
        // As the activity does: the bar's change lays the Workspaces out in the same pass.
        bar.setFullScreenHost(new ControlBar.FullScreenHost() {
            @Override public void onFullScreenChanged(boolean full) { layout.setFullScreen(full); }
            @Override public boolean reducedMotion() { return true; }
            @Override public boolean surfaceOpen() { return false; }
        });
        fullScreen = true;
        bar.onFrontChanged();
        layout.sync();
        lay(host);
        layout.sync();
        lay(host);
        int height = workspaces.getHeight();
        resized[0] = 0;

        front = Place.home(0);
        fullScreen = false;
        bar.onFrontChanged();
        lay(host);
        layout.sync();
        lay(host);
        assertTrue(bar.homeInFront());
        assertEquals("the full-screen pane keeps its size on Home", height, workspaces.getHeight());

        front = Place.workspace(1);
        fullScreen = true;
        bar.onFrontChanged();
        lay(host);
        layout.sync();
        lay(host);
        assertEquals("and back on its Workspace", height, workspaces.getHeight());
        assertEquals("not one resize on the trip", 0, resized[0]);
    }

    /** After a reload the last activity's pass dressed the next one's keyboard, which then held that activity. */
    @Test
    public void aPassStillPostedAsTheActivityGoesTouchesNothing() {
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 700);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        KeyboardHost keyboard = new KeyboardHost(600);
        keyboard.shown = true;
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, keyboard);
        host.addView(bar.view(), layout.firstParams());
        lay(host);
        layout.sync();
        lay(host);
        int height = workspaces.getHeight();

        keyboard.headingUp = false;
        layout.post();
        layout.release();
        keyboard.runPosted();
        lay(host);
        assertEquals(height, workspaces.getHeight());
    }

    /**
     * Pong 12-16: Full screen from the palette reached the shell as two sizes (69, 60, 85 rows).
     * The palette puts away the keyboard it raised as the action runs, and the keyboard is still
     * standing, on its way down, when the pane goes full screen: the Workspaces stood on it, then
     * grew again as it landed. They stand where it is going, so they are laid out once.
     */
    @Test public void fullScreenAsTheKeyboardGoesDownLaysTheWorkspacesOutOnce() {
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        int[] resized = {0};
        workspaces.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot) resized[0]++;
        });
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        // The stack as tall as the keyboard-up stack: rows over a keyboard of 600 keys.
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 700);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        KeyboardHost keyboard = new KeyboardHost(600);
        keyboard.shown = true;
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, keyboard);
        host.addView(bar.view(), layout.firstParams());
        lay(host);
        resized[0] = 0;

        // The keyboard has been told to go down and is on its way: still shown, heading down.
        keyboard.headingUp = false;
        layout.setFullScreen(true);
        lay(host);
        int full = workspaces.getHeight();

        // It lands: laid out but down, its keys' height under the screen.
        keyboard.shown = false;
        keyboard.downLaidOutPx = 600;
        layout.sync();
        lay(host);
        assertEquals("the Workspaces stood where the keyboard was going", full, workspaces.getHeight());
        assertEquals("one resize into full screen", 1, resized[0]);
    }

    /** The panes start on their way with the keyboard's first frame: they are told the room before it is laid out. */
    @Test public void theRoomTheKeyboardTakesAndGivesIsToldAheadAsItIsLaidOut() {
        for (int turn = 0; turn < 4; turn++) {
            boolean full = turn % 2 == 1;
            boolean search = turn > 1;
            RelativeLayout host = new RelativeLayout(activity);
            View stack = new View(activity);
            View workspaces = new View(activity);
            host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
            RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 610);
            stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            host.addView(stack, stackParams);
            activity.setContentView(host);
            if (bar.view().getParent() != null) ((android.view.ViewGroup) bar.view().getParent()).removeView(bar.view());
            bar.view().setId(View.generateViewId());
            KeyboardHost keyboard = new KeyboardHost(600);
            keyboard.downLaidOutPx = 600;
            ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, keyboard);
            host.addView(bar.view(), layout.firstParams());
            layout.setFullScreen(full);
            if (search) {
                View strip = new View(activity);
                host.addView(strip, new RelativeLayout.LayoutParams(-1, 40));
                layout.setSearch(strip, 40, 10);
            }
            lay(host);
            layout.sync();
            lay(host);
            int down = workspaces.getHeight();

            keyboard.shown = true;
            int told = layout.keyboardRoomChangePx(true);
            layout.sync();
            lay(host);
            assertTrue("full screen " + full + " search " + search, workspaces.getHeight() < down - 400);
            int up = workspaces.getHeight();
            assertEquals("up, full screen " + full + " search " + search, up - down, told);

            keyboard.headingUp = false;
            told = layout.keyboardRoomChangePx(false);
            layout.sync();
            lay(host);
            assertEquals("down, full screen " + full + " search " + search, workspaces.getHeight() - up, told);
        }
    }

    /**
     * Pong 12-19: closing the keyboard over a Workspace, the panes stood at the keyboard-up room
     * over bare wallpaper while the keys fell, and grew only once they had landed. Above a row
     * the Workspaces end on the bar's room; a keyboard on its way down counts at the rest it is
     * going to there too, so they take the room back as it starts to fall, and the room
     * comes back if it turns round.
     */
    @Test public void aKeyboardGoingDownGivesTheWorkspacesAboveARowTheirRoomAsItStartsToFall() {
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 700);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        KeyboardHost keyboard = new KeyboardHost(600);
        keyboard.shown = true;
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, keyboard);
        host.addView(bar.view(), layout.firstParams());
        lay(host);
        layout.sync();
        lay(host);
        int keyboardUp = workspaces.getHeight();

        // The move begins: still shown, on its way down; its first frame.
        keyboard.headingUp = false;
        layout.ride(0f);
        keyboard.runPosted();
        lay(host);
        assertEquals("the Workspaces stand where the keyboard is going", keyboardUp + 600,
            workspaces.getHeight());

        // Turned round before it landed: they end on it again.
        keyboard.headingUp = true;
        layout.ride(0f);
        keyboard.runPosted();
        lay(host);
        assertEquals("they end on the keyboard again", keyboardUp, workspaces.getHeight());

        // Down again, and it lands.
        keyboard.headingUp = false;
        layout.ride(0f);
        keyboard.runPosted();
        lay(host);

        // It lands: nothing moves again.
        keyboard.shown = false;
        keyboard.downLaidOutPx = 600;
        layout.sync();
        lay(host);
        assertEquals("the landing resizes nothing", keyboardUp + 600, workspaces.getHeight());
    }

    /**
     * A row that shows with the keyboard down only came once the keyboard had landed: the panes gave
     * its room up at once and bare wallpaper stood above the Dock while it grew.
     */
    @Test public void aRowOfTheKeyboardDownOpensInTheRoomTheKeyboardLeaves() {
        assertRowsRide(com.termux.app.controlbar.dock.DockRow.Show.KEYBOARD_DOWN);
    }

    @Test public void aTypingRowClosesAsTheKeyboardGoes() {
        assertRowsRide(com.termux.app.controlbar.dock.DockRow.Show.TYPING);
    }

    /** The Dock's top is where the panes end on every frame of a keyboard going down, turned round and gone. */
    private void assertRowsRide(com.termux.app.controlbar.dock.DockRow.Show show) {
        boolean downOnly = show == com.termux.app.controlbar.dock.DockRow.Show.KEYBOARD_DOWN;
        List<com.termux.app.controlbar.dock.DockRow> rows = new java.util.ArrayList<>();
        rows.add(DockButtonRowsTest.keyRow(show));
        rows.add(DockButtonRowsTest.keyRow(com.termux.app.controlbar.dock.DockRow.Show.ALWAYS));
        com.termux.app.controlbar.dock.DockLayout dock = com.termux.app.controlbar.dock.DockLayout.of(rows);
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayouts.linked(dock, dock));
        bar.onFrontChanged();
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 700);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        KeyboardHost keyboard = new KeyboardHost(600);
        keyboard.shown = true;
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, keyboard);
        host.addView(bar.view(), layout.firstParams());
        View tabs = bar.foldRowView();
        host.addView(tabs, layout.foldRowParams());
        lay(host);
        layout.sync();
        lay(host);
        layout.ride(0f);
        float tabsOff = tabsBottomAbovePx(host, tabs) - layout.drawnOutlineTopAbovePx();
        int up = workspaces.getHeight();
        float upTop = layout.drawnOutlineTopAbovePx();
        int told = layout.keyboardRoomChangePx(false);

        keyboard.headingUp = false;
        frame(host, layout, keyboard, 1f);
        int down = workspaces.getHeight();
        assertEquals("the panes were told their room as it began", down - up, told);
        assertTrue("the row counts in it", downOnly ? told < 600 : told > 600);
        boolean opened = false;
        for (float offset : new float[] {1f, 100f, 300f, 480f, 560f, 590f, 560f, 300f, 20f, 300f, 580f, 600f}) {
            frame(host, layout, keyboard, offset);
            assertEquals("the Dock's top at " + offset,
                upTop - KeyboardMove.roomLeftPx(offset, told, 600f), layout.drawnOutlineTopAbovePx(), 1.01f);
            assertEquals("no other layout on the way", down, workspaces.getHeight());
            assertEquals("the folded tabs over it at " + offset, tabsOff,
                tabsBottomAbovePx(host, tabs) - layout.drawnOutlineTopAbovePx(), 1.01f);
            opened |= bar.typing() != downOnly;
        }
        assertTrue(opened);

        float landing = layout.drawnOutlineTopAbovePx();
        keyboard.shown = false;
        keyboard.downLaidOutPx = 600;
        layout.sync();
        lay(host);
        layout.ride(600f);
        assertFalse(bar.typing());
        assertEquals("the landing moves nothing", landing, layout.drawnOutlineTopAbovePx(), 1.01f);
        assertEquals("and resizes nothing", down, workspaces.getHeight());
        assertEquals("nor the folded tabs", tabsOff,
            tabsBottomAbovePx(host, tabs) - layout.drawnOutlineTopAbovePx(), 1.01f);

        told = layout.keyboardRoomChangePx(true);
        assertEquals("coming back up", up - down, told);
    }

    private static float tabsBottomAbovePx(View host, View tabs) {
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) tabs.getLayoutParams();
        return params.bottomMargin - tabs.getTranslationY();
    }

    /** One frame of the keyboard's way, {@code offsetPx} below its up rest, and the pass it asks for. */
    private void frame(RelativeLayout host, ControlBarLayout layout, KeyboardHost keyboard, float offsetPx) {
        layout.ride(offsetPx);
        keyboard.runPosted();
        lay(host);
        layout.ride(offsetPx);
    }

    /**
     * Review of 515013b04f: a keyboard turned round on its way down never stops counting as up,
     * so only the move's frames can tell the Workspaces it is coming back. They stand on it again.
     */
    @Test public void aKeyboardTurnedRoundOnItsWayDownStandsTheWorkspacesOnItAgain() {
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(-1, 700);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(stack, stackParams);
        activity.setContentView(host);
        bar.view().setId(View.generateViewId());
        KeyboardHost keyboard = new KeyboardHost(600);
        keyboard.shown = true;
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, keyboard);
        host.addView(bar.view(), layout.firstParams());
        layout.setFullScreen(true);
        lay(host);
        // Laid out once more on the stack as it now stands.
        layout.sync();
        lay(host);
        int onTheKeyboard = workspaces.getHeight();

        // On its way down: a frame of the move.
        keyboard.headingUp = false;
        layout.ride(0f);
        keyboard.runPosted();
        lay(host);
        assertEquals("they stand where it is going", onTheKeyboard + 600, workspaces.getHeight());

        // Turned round before it landed: up again, never having counted as down.
        keyboard.headingUp = true;
        layout.ride(0f);
        keyboard.runPosted();
        lay(host);
        assertEquals("they stand on the keyboard again", onTheKeyboard, workspaces.getHeight());
    }

    /**
     * Decided 2026-11-28 (reversing round 5's clip): edit mode lifts the bar by its translation,
     * and the Workspaces end above the bar as drawn, so the panes shrink above the bar and the
     * strip. They are laid out once on entering (a lift asked again changes nothing) and once on
     * leaving; nothing is clipped.
     */
    @Test public void theWorkspacesShrinkAboveTheLiftedBarOnceOnEnteringAndOnceOnLeaving() {
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        View workspaces = new View(activity);
        int[] resized = {0};
        workspaces.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot) resized[0]++;
        });
        host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
        host.addView(stack, new RelativeLayout.LayoutParams(-1, 100));
        bar.view().setId(View.generateViewId());
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, new LayoutHost());
        host.addView(bar.view(), host.indexOfChild(stack), layout.firstParams());
        lay(host);
        int height = workspaces.getHeight();
        resized[0] = 0;
        assertEquals("at rest they end on the bar's top", bar.view().getTop(), workspaces.getBottom());

        float rest = bar.view().getTranslationY();
        layout.setEditLift(150);
        lay(host);
        layout.setEditLift(150);
        lay(host);
        assertEquals("the bar is lifted by its translation", rest - 150f, bar.view().getTranslationY(), 0f);
        assertEquals("the Workspaces end as far above the bar's laid-out top as it is lifted",
            bar.view().getTop() - 150, workspaces.getBottom());
        assertEquals("the windows shrink by the lift", height - 150, workspaces.getHeight());
        assertNull("nothing is clipped", workspaces.getClipBounds());
        assertEquals("one resize on entering", 1, resized[0]);

        layout.setEditLift(0);
        lay(host);
        assertEquals(rest, bar.view().getTranslationY(), 0f);
        assertEquals(bar.view().getTop(), workspaces.getBottom());
        assertEquals(height, workspaces.getHeight());
        assertEquals("one more on leaving", 2, resized[0]);
    }

    private static void lay(@NonNull View host) {
        lay(host, 1080, 2340);
    }

    private static void lay(@NonNull View host, int width, int height) {
        host.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        host.layout(0, 0, width, height);
    }

    /** Pong 12-10: the top bar stays while typing, and the panes' room under it stays put. */
    @Test public void theTopBarAndThePanesRoomUnderItStayWhileTyping() {
        // Status at the top, as it ships.
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayoutDefaults.sets(false, StatusPlacement.TOP, false, false));
        bar.attachTopBar(new android.widget.FrameLayout(activity));
        // The Workspace in front: Home's Dock holds no top row.
        bar.onFrontChanged();
        final int[] told = {0};
        bar.setTopHeldListener(() -> told[0]++);
        assertTrue("the shipped Workspace Dock has a top row", bar.workspaceTopHeld());
        assertEquals(View.VISIBLE, bar.topBarView().getVisibility());
        bar.setTyping(true);
        assertEquals("the bar stays", View.VISIBLE, bar.topBarView().getVisibility());
        assertTrue("the room stays", bar.workspaceTopHeld());
        bar.setTyping(false);
        assertEquals(View.VISIBLE, bar.topBarView().getVisibility());
        assertEquals("the keyboard moves nothing at the top", 0, told[0]);
    }

    /** Review 12-10: the rail is as wide as its columns, and the pages beside it keep off all of it. */
    @Config(qualifiers = "land")
    @Test public void thePagesBesideTheRailKeepOffItsWholeWidth() {
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        final int[] beside = {-1, -1};
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, null, new LayoutHost() {
            @Override public void pagesBesideBar(int leftPx, int rightPx, int assistantLeftPx, int assistantRightPx) {
                beside[0] = leftPx;
                beside[1] = rightPx;
            }
        });
        host.addView(bar.view(), layout.firstParams());
        layout.sync();
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) bar.view().getLayoutParams();
        assertTrue("a rail in landscape", bar.form().isRail());
        assertEquals(0, beside[0]);
        assertEquals(params.rightMargin + params.width, beside[1]);
    }

    /** Sideways with the camera on the Dock's edge, the window's root already pads for the camera. */
    @Config(qualifiers = "land")
    @Test public void aRailCountsTheCamerasRoomOnce() {
        RelativeLayout host = new RelativeLayout(activity);
        host.setPadding(0, 0, 136, 0);
        bar.attachTopBar(new android.widget.FrameLayout(activity));
        View stack = new View(activity);
        host.addView(stack, new RelativeLayout.LayoutParams(-1, 0));
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, null, new LayoutHost() {
            @Override public int cutoutClearPx(int cutoutPx) { return 136 + 11; }
            @Override public int marginDp() { return 0; }
        });
        host.addView(bar.view(), layout.firstParams());
        lay(host, 800, 360);
        layout.sync();
        lay(host, 800, 360);
        assertTrue("a rail in landscape", bar.form().isRail());
        assertEquals("clear of the camera by its room", host.getWidth() - 136 - 11,
            bar.view().getRight());
        assertEquals("the top bar, as wide as the window, ends beside it",
            host.getWidth() - bar.view().getLeft(),
            ((android.view.ViewGroup.MarginLayoutParams) bar.topBarView().getLayoutParams()).rightMargin);
    }

    /**
     * The Workspaces go on under a camera at the screen's side, where the panes' frames run to its edge; not on the
     * Dock's side, but there too once a pane is full screen, which is told ahead ({@link ControlBarLayout#fullScreenGrowth}).
     */
    @Config(qualifiers = "land")
    @Test public void theWorkspacesGoOnUnderTheCameraButNotUnderTheDock() {
        for (ControlBarPlacement.RailSide side : ControlBarPlacement.RailSide.values()) {
            setUp();
            fullScreen = false;
            RelativeLayout host = new RelativeLayout(activity);
            host.setPadding(30, 0, 50, 0);
            View stack = new View(activity);
            View workspaces = new View(activity);
            host.addView(workspaces, new RelativeLayout.LayoutParams(-1, -1));
            host.addView(stack, new RelativeLayout.LayoutParams(-1, 0));
            ControlBarLayout layout = new ControlBarLayout(bar, host, stack, workspaces, new LayoutHost() {
                @NonNull @Override public ControlBarPlacement.RailSide railSide() { return side; }
            });
            host.addView(bar.view(), layout.firstParams());
            bar.onFrontChanged();
            for (int i = 0; i < 2; i++) { layout.sync(); lay(host, 800, 360); }
            assertTrue("a rail in landscape", bar.form().isRail());
            boolean left = side == ControlBarPlacement.RailSide.LEFT;
            int start = workspaces.getLeft();
            int end = workspaces.getRight();
            if (left) assertEquals("to the screen's edge", 800, end);
            else assertEquals("to the screen's edge", 0, start);
            assertTrue("clear of the Dock", left ? start >= bar.view().getRight() : end <= bar.view().getLeft());

            android.graphics.Rect given = new android.graphics.Rect();
            layout.fullScreenGrowth(given);
            fullScreen = true;
            bar.onFrontChanged();
            layout.setFullScreen(true);
            lay(host, 800, 360);
            assertEquals(0, workspaces.getLeft());
            assertEquals(800, workspaces.getRight());
            assertEquals("told ahead", new android.graphics.Rect(start, 0, 800 - end, 0), given);

            // Turned right over, the camera has changed sides.
            fullScreen = false;
            bar.onFrontChanged();
            layout.setFullScreen(false);
            host.setPadding(50, 0, 30, 0);
            layout.sync();
            lay(host, 800, 360);
            assertEquals(left ? 800 : 0, left ? workspaces.getRight() : workspaces.getLeft());
        }
    }

    /** Beside the camera a strip of bare wallpaper stood between the Docked Dock and the screen's edge. */
    @Config(qualifiers = "land")
    @Test public void aDockedRailsGlassRunsOnUnderTheCamera() {
        for (boolean docked : new boolean[] {true, false}) {
            setUp();
            RelativeLayout host = new RelativeLayout(activity);
            host.setPadding(0, 0, 136, 0);
            View stack = new View(activity);
            host.addView(stack, new RelativeLayout.LayoutParams(-1, 0));
            ControlBarLayout layout = new ControlBarLayout(bar, host, stack, null, new LayoutHost() {
                @Override public int marginDp() { return 0; }
                @NonNull @Override public ControlBarLayout.Stack stack() {
                    return new ControlBarLayout.Stack() {
                        @Override public boolean docked() { return docked; }
                    };
                }
            });
            host.addView(bar.view(), layout.firstParams());
            for (int i = 0; i < 2; i++) { layout.sync(); lay(host, 800, 360); }
            assertTrue("a rail in landscape", bar.form().isRail());
            assertEquals("its buttons stay clear", 800 - 136, bar.view().getRight());
            assertEquals(docked ? 136 : 0, ((ControlBarView) bar.view()).footPx());
        }
    }

    /** Three buttons down the Dock's side: the host and the top bar's layer both stand clear of them already. */
    @Config(qualifiers = "land")
    @Test public void theTopBarEndsAtTheRailBesideAndroidsButtons() {
        android.widget.FrameLayout window = new android.widget.FrameLayout(activity);
        window.setPadding(0, 0, 126, 0);
        RelativeLayout host = new RelativeLayout(activity);
        View stack = new View(activity);
        host.addView(stack, new RelativeLayout.LayoutParams(-1, 0));
        android.widget.FrameLayout layer = new android.widget.FrameLayout(activity);
        window.addView(host);
        window.addView(layer);
        activity.setContentView(window);
        bar.attachTopBar(layer);
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, null, new LayoutHost() {
            @Override public int marginDp() { return 0; }
        });
        host.addView(bar.view(), layout.firstParams());
        View decor = activity.getWindow().getDecorView();
        lay(decor, 800, 360);
        layout.sync();
        lay(decor, 800, 360);
        assertTrue("a rail in landscape", bar.form().isRail());
        assertEquals(800 - 126, host.getWidth());
        assertEquals("no second room for the buttons", host.getWidth() - bar.view().getLeft(),
            ((android.view.ViewGroup.MarginLayoutParams) bar.topBarView().getLayoutParams()).rightMargin);
    }

    /** Sideways it stopped at the rail and left Android's own icons on the bare wallpaper. */
    @Config(qualifiers = "land")
    @Test public void aDockedTopBarSpansTheScreenAndTheRailStartsUnderIt() {
        RelativeLayout host = new RelativeLayout(activity);
        android.widget.FrameLayout window = new android.widget.FrameLayout(activity);
        android.widget.FrameLayout layer = new android.widget.FrameLayout(activity);
        window.addView(host);
        window.addView(layer);
        activity.setContentView(window);
        bar.attachTopBar(layer);
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayoutDefaults.sets(false, StatusPlacement.TOP,
            false, false));
        bar.onFrontChanged();
        View stack = new View(activity);
        host.addView(stack, new RelativeLayout.LayoutParams(-1, 0));
        ControlBarLayout layout = new ControlBarLayout(bar, host, stack, null, new LayoutHost() {
            @NonNull @Override public ControlBarLayout.Stack stack() {
                return new ControlBarLayout.Stack() {
                    @Override public boolean docked() { return true; }
                };
            }
        });
        host.addView(bar.view(), layout.firstParams());
        View decor = activity.getWindow().getDecorView();
        lay(decor, 800, 360);
        layout.sync();
        lay(decor, 800, 360);
        assertTrue("a rail in landscape", bar.form().isRail());
        View top = bar.topBarView();
        assertTrue(top.getHeight() > 0);
        assertEquals(0, top.getLeft());
        assertEquals(800, top.getRight());
        int[] at = new int[2];
        top.getLocationInWindow(at);
        int bottom = at[1] + top.getHeight();
        bar.view().getLocationInWindow(at);
        assertTrue("the rail's top " + at[1] + " is under " + bottom, at[1] > bottom);
    }

    private class LayoutHost implements ControlBarLayout.Host {
        @Override public int keptBottomPx() { return 48; }
        @Override public int keyboardDownLaidOutPx() { return 0; }
        @Override public boolean launcherKeyboardShown() { return false; }
        @Override public boolean phoneKeyboardShown() { return false; }
        @Override public boolean terminalMode() { return false; }
        @NonNull @Override public ControlBarPlacement.RailSide railSide() { return ControlBarPlacement.RailSide.RIGHT; }
        @Override public int cutoutClearPx(int cutoutPx) { return 0; }
        @Override public int marginDp() { return 6; }
        @Override public void pagesBesideBar(int leftPx, int rightPx, int assistantLeftPx, int assistantRightPx) { }
        @Override public void post(@NonNull Runnable work) { }
    }

    /** {@link LayoutHost} with the launcher's keyboard in the stack: up, down or on its way. */
    private final class KeyboardHost extends LayoutHost {
        private final int keysPx;
        boolean shown;
        boolean headingUp = true;
        int downLaidOutPx;
        boolean drawerSearch;

        final java.util.List<Runnable> posted = new java.util.ArrayList<>();

        KeyboardHost(int keysPx) { this.keysPx = keysPx; }

        @Override public void post(@NonNull Runnable work) { posted.add(work); }

        void runPosted() {
            java.util.List<Runnable> work = new java.util.ArrayList<>(posted);
            posted.clear();
            for (Runnable r : work) r.run();
        }

        @Override public int keyboardDownLaidOutPx() { return downLaidOutPx; }
        @Override public boolean launcherKeyboardShown() { return shown; }
        @NonNull @Override public ControlBarLayout.Stack stack() {
            return new ControlBarLayout.Stack() {
                @Override public int keyboardKeysPx() { return keysPx; }
                @Override public boolean keyboardGoingDown() { return shown && !headingUp; }
                @Override public boolean drawerSearchHasKeyboard() { return drawerSearch; }
            };
        }
    }

    private final class FakeDesktop implements ControlBar.Desktop {
        @Override public void setFrontListener(@Nullable TilingDesktop.FrontListener listener) { }
        @NonNull @Override public Place front() { return front; }
        @NonNull @Override public List<TilingPane> frontPanes() { return frontPanes; }
        @Nullable @Override public TilingPane frontMainPane() { return null; }
        @Override public long frontFocusedPaneId() { return -1; }
        @NonNull @Override public List<ControlBarFront.FoldTab> frontFoldTabs() { return foldTabs; }
        @Override public boolean focusPane(long paneId) { return true; }
        @Override public void split() { }
        @Override public void newTerminal() { }
        @Override public boolean toggleFrontKeyboard() { return false; }
        @Override public boolean toggleFrontMouseMode() { return false; }
        @Override public boolean frontFullScreen() { return fullScreen; }
        @Override public boolean setFrontFullScreen(boolean value) {
            if (value) return false;
            leaveCalls++;
            fullScreen = false;
            return true;
        }
    }

    private final class FakeHost implements ControlBar.Host {
        @Override public int homePageCount() { return 1; }
        @Override public int homePageInFront() { return 0; }
        @Override public void showHomePage(int page) { }
        @NonNull @Override public List<ControlBarView.PinnedApp> pinnedApps() { return Collections.emptyList(); }
        @Override public void openPinnedApp(int index) { }
        @Override public void holdPinnedApp(int index, @NonNull View anchor) { }
        @Override public void openSearch() { }
        @Override public void openDrawer() { }
        @Override public void openOverview() { }
        @Override public boolean drawerToolShown() { return false; }
        @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return glass; }
        @NonNull @Override public KeyboardHandle.Listener keyboardHandle() {
            return new KeyboardHandle.Listener() {
                @Override public void onSwiped(@NonNull KeyboardHandle.Swipe swipe) { }
                @Override public void letGlassGo(@NonNull View anchor) { letGo.add(anchor); }
            };
        }
        @Override public float cornerRadiusPx() { return 0f; }
        @Override public int ink() { return 0xFFFFFFFF; }
        @Override public int accent() { return 0xFF00FF00; }
    }

    @Test public void theHandleIsDressedWithTheSchemesInkTheFirstTimeItShows() {
        enterFullScreen();
        android.graphics.drawable.Drawable pill = bar.handleView() instanceof android.view.ViewGroup
            ? ((android.view.ViewGroup) bar.handleView()).getChildAt(0).getBackground() : null;
        assertTrue(pill instanceof android.graphics.drawable.GradientDrawable);
        assertEquals(0xFFFFFFFF & 0x00FFFFFF,
            ((android.graphics.drawable.GradientDrawable) pill).getColor().getDefaultColor() & 0x00FFFFFF);
    }

    /** The Linux pill stayed on for the frame before a terminal's glass was cut. */
    @Test public void theHandleFirstShowsInTheSchemesInkOverATerminalAfterALinuxWindow() {
        com.termux.app.tiling.TilingStack stack = com.termux.app.tiling.TilingStack.firstStart(0, "/home");
        List<TilingPane> terminal = new java.util.ArrayList<>(stack.workspace(1).panes());
        frontPanes = Collections.singletonList(stack.pane(
            stack.open(com.termux.app.tiling.PaneSpec.linuxApp("org.xfce.mousepad", "Mousepad"))));
        bar.onFrontChanged();
        frontPanes = terminal;
        enterFullScreen();
        Drawable pill = ((android.view.ViewGroup) bar.handleView()).getChildAt(0).getBackground();
        assertEquals(0x99FFFFFF, ((android.graphics.drawable.GradientDrawable) pill).getColor().getDefaultColor());
    }

    /** The row under the top bar is a card of its own: kept out of a new look, the bar stood in two shades. */
    @Test public void aNewLookReachesTheTitleLineUnderTheTopBar() {
        android.widget.FrameLayout layer = new android.widget.FrameLayout(activity);
        activity.setContentView(layer);
        glass = new android.graphics.drawable.ColorDrawable(0x33FFFFFF);
        bar.attachTopBar(layer);
        bar.setTitleLineHeightPx(40);
        View decor = activity.getWindow().getDecorView();
        bar.setTitleLine(java.util.Collections.singletonList(plainTitle()), false, true);
        bar.followTitleLine(1f, true);
        bar.onFrontChanged();
        for (int i = 0; i < 3; i++) {
            lay(decor);
            decor.getViewTreeObserver().dispatchOnGlobalLayout();
            shadowOf(Looper.getMainLooper()).idle();
        }
        TitleLineView line = find(decor, TitleLineView.class);
        Drawable before = line.getBackground();
        assertTrue("dressed", before != null);
        bar.restyle();
        assertTrue("dressed again", line.getBackground() != null && line.getBackground() != before);
    }

    /** The handle's glass, recording a Linux window beneath it, kept the window off its own layer (ADR 0058). */
    @Test public void theHandleWearsGlassOverATerminalAndLetsItGoOverALinuxWindow() {
        com.termux.app.tiling.TilingStack stack = com.termux.app.tiling.TilingStack.firstStart(0, "/home");
        List<TilingPane> terminal = new java.util.ArrayList<>(stack.workspace(1).panes());
        long id = stack.open(com.termux.app.tiling.PaneSpec.linuxApp("org.xfce.mousepad", "Mousepad"));
        List<TilingPane> app = Collections.singletonList(stack.pane(id));
        View pill = ((android.view.ViewGroup) bar.handleView()).getChildAt(0);
        pill.layout(0, 0, 64, 6);
        glass = new android.graphics.drawable.ColorDrawable(0x33FFFFFF);

        frontPanes = terminal;
        enterFullScreen();
        assertEquals(glass, pill.getBackground());

        frontPanes = app;
        bar.onFrontChanged();
        assertTrue(letGo.contains(pill));
        assertTrue(pill.getBackground() instanceof android.graphics.drawable.GradientDrawable);
        bar.restyle();
        assertTrue("a new look keeps it plain", pill.getBackground() instanceof android.graphics.drawable.GradientDrawable);

        frontPanes = terminal;
        bar.onFrontChanged();
        assertEquals(glass, pill.getBackground());
    }
}
