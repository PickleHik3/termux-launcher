package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.graphics.Rect;
import android.graphics.RectF;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.window.MotionOverlayPlacement;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.view.KittyCursorTrail;
import com.termux.view.TerminalView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

/**
 * The cursor trail's overlay stands where the panes are drawn. The Workspaces' windows and Home's
 * floats are drawn outside the pane host, whose render is the only thing that used to attach the
 * overlay, so the trail ran against a view with no parent and no size and drew nothing.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PaneMotionOverlayPlacementTest {

    private static final int WIDTH = 600;
    private static final int HEIGHT = 1000;

    private Activity mActivity;
    /** The pages layer's stand-in: the Workspaces, a dock above them, and the overlay between. */
    private InvalidationCounter mPages;
    private FrameLayout mWall;
    private FrameLayout mDesktop;
    private FrameLayout mDock;
    private FrameLayout mPaneHost;

    @Before
    public void setUp() {
        android.provider.Settings.Global.putFloat(context().getContentResolver(),
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        mActivity = Robolectric.buildActivity(Activity.class).setup().get();
        mPages = new InvalidationCounter(mActivity);
        mActivity.setContentView(mPages);
        mWall = new FrameLayout(mActivity);
        mDesktop = new FrameLayout(mActivity);
        mDock = new FrameLayout(mActivity);
        mPages.addView(mWall, new RelativeLayout.LayoutParams(WIDTH, HEIGHT));
        mPages.addView(mDesktop, new RelativeLayout.LayoutParams(WIDTH, HEIGHT));
        mPages.addView(mDock, new RelativeLayout.LayoutParams(WIDTH, 100));
        mPaneHost = new FrameLayout(mActivity);
        mWall.addView(mPaneHost, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
    }

    @Test
    public void aWorkspaceWindowStandsOverTheOverlayAttachedSizedAndInvalidatedByACursorMove() {
        OwningHost host = new OwningHost();
        TerminalPaneController controller = controller(host);
        Slot slot = slotIn(mDesktop);
        TerminalSession shell = terminal();
        TerminalPaneController.Window window = controller.openHostedFloat(shell, HostedOwner.terminalWidget(1));

        controller.attachHostedFloat(window, slot.layoutIn(mPages));

        assertNotNull("the host was asked to stand the overlay over the panes", host.overlay);
        assertAboveDesktopBelowDock(host.overlay);
        assertTrue("laid out over the Workspaces: " + host.overlay.getWidth(),
            host.overlay.getWidth() > 0 && host.overlay.getWidth() == mPages.getWidth()
                && host.overlay.getHeight() == mPages.getHeight());
        assertEquals("the pane host keeps none of it", 0, overlaysIn(mPaneHost));

        TerminalView view = focused(controller, shell);
        moveCursorAndRunAFrame(controller, view, host.overlay, 1, 1);
        int before = mPages.invalidations;
        moveCursorAndRunAFrame(controller, view, host.overlay, 20, 30);
        assertTrue("a cursor move repaints the overlay: " + (mPages.invalidations - before),
            mPages.invalidations > before);
    }

    @Test
    public void aFloatOverHomeIsServedTheSameWayByTheHomeFloatAttach() {
        OwningHost host = new OwningHost();
        TerminalPaneController controller = controller(host);
        HomeFloatLayer layer = new HomeFloatLayer(mActivity);
        mWall.addView(layer, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        controller.setHomeFloatLayer(layer);
        TerminalSession shell = terminal();

        TerminalPaneController.Window window = controller.openHomeFloat(shell, 0);

        assertNotNull("the real Home-float attach asked the host", host.overlay);
        assertAboveDesktopBelowDock(host.overlay);
        assertTrue(host.overlay.getWidth() > 0 && host.overlay.getHeight() > 0);
        assertEquals("the float is in Home's layer", layer, controller.homeFloatLayer());
        assertTrue(controller.focusedHomeFloat() == window);
    }

    @Test
    public void aRailBarLeavesTheOverlayAsTallAsTheWorkspaces() {
        OwningHost host = new OwningHost();
        TerminalPaneController controller = controller(host);
        View bar = new View(mActivity);
        bar.setId(R.id.control_bar);
        mPages.addView(bar, new RelativeLayout.LayoutParams(80, HEIGHT));
        // As installTilingDesktop leaves the desktop: above the bar, before the bar has a form.
        RelativeLayout.LayoutParams above = new RelativeLayout.LayoutParams(WIDTH, HEIGHT);
        above.addRule(RelativeLayout.ABOVE, R.id.control_bar);
        mDesktop.setLayoutParams(above);
        controller.attachHostedFloat(controller.openHostedFloat(terminal(), HostedOwner.terminalWidget(4)),
            slotIn(mDesktop).layoutIn(mPages));

        // Landscape: the bar is a rail, MATCH_PARENT tall from the top, and syncWorkspaces rewrites
        // the desktop's own rules to stand beside it.
        RelativeLayout.LayoutParams rail = new RelativeLayout.LayoutParams(80,
            ViewGroup.LayoutParams.MATCH_PARENT);
        rail.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        rail.topMargin = 16;
        bar.setLayoutParams(rail);
        RelativeLayout.LayoutParams beside = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        beside.addRule(RelativeLayout.RIGHT_OF, R.id.control_bar);
        mDesktop.setLayoutParams(beside);
        layout();
        controller.placeMotionOverlay();
        layout();

        assertTrue("the desktop has room: " + mDesktop.getHeight(), mDesktop.getHeight() > 0);
        assertEquals("as tall as the layer, whatever the bar does", mPages.getHeight(),
            host.overlay.getHeight());
        assertEquals(mPages.getWidth(), host.overlay.getWidth());
        assertEquals("still straight above the Workspaces", mPages.indexOfChild(mDesktop) + 1,
            mPages.indexOfChild(host.overlay));
        assertTrue("under the bar and the dock",
            mPages.indexOfChild(host.overlay) < mPages.indexOfChild(mDock)
                && mPages.indexOfChild(host.overlay) < mPages.indexOfChild(bar));
    }

    @Test
    public void aCursorTargetUnderAScaledShellLandsOnTheCursorCell() {
        OwningHost host = new OwningHost();
        TerminalPaneController controller = controller(host);
        // Off the layer's origin, so a missing 1/scale misses by tens of pixels.
        Slot slot = slotIn(mDesktop, 120, 200);
        TerminalSession shell = terminal();
        controller.attachHostedFloat(controller.openHostedFloat(shell, HostedOwner.terminalWidget(5)), slot.layoutIn(mPages));
        TerminalView view = focused(controller, shell);
        byte[] to = "\033[4;7H".getBytes();
        view.mEmulator.append(to, to.length);
        PaneMotionOverlayView.CursorTarget plain = target(controller);

        // Edit mode: the whole shell shrinks about its top centre.
        mPages.setPivotX(WIDTH / 2f);
        mPages.setPivotY(0f);
        mPages.setScaleX(0.8f);
        mPages.setScaleY(0.8f);
        PaneMotionOverlayView.CursorTarget scaled = target(controller);

        float expectedLeft = unitsFromPagesOrigin(view, true) + view.getPointX(view.mEmulator.getCursorCol());
        float expectedTop = unitsFromPagesOrigin(view, false) + view.getRowTopPixels(
            view.mEmulator.getCursorRow());
        assertTrue("the slot stands off the origin: " + expectedLeft, expectedLeft >= 120f);
        assertEquals(expectedLeft, scaled.left, 0.75f);
        assertEquals(expectedTop, scaled.top, 0.75f);
        assertEquals("the same cell in the overlay's own units, scaled or not", plain.left,
            scaled.left, 0.75f);
        assertEquals(plain.top, scaled.top, 0.75f);
    }

    @Test
    public void switchingTheWorkspaceInFrontSnapsTheTrail() {
        OwningHost host = new OwningHost();
        TerminalPaneController controller = controller(host);
        TerminalSession shellA = terminal();
        TerminalSession shellB = terminal();
        controller.attachHostedFloat(controller.openHostedFloat(shellA, HostedOwner.terminalWidget(6)),
            slotIn(mDesktop).layoutIn(mPages));
        controller.attachHostedFloat(controller.openHostedFloat(shellB, HostedOwner.terminalWidget(7)),
            slotIn(mDesktop).layoutIn(mPages));
        TerminalView a = focused(controller, shellA, true);
        moveCursorAndRunAFrame(controller, a, host.overlay, 1, 1);
        moveCursorAndRunAFrame(controller, a, host.overlay, 1, 1);

        // Another Workspace in front: the focus change that follows is a discontinuity.
        host.place = 2;
        TerminalView b = focused(controller, shellB, false);
        moveCursorAndRunAFrame(controller, b, host.overlay, 3, 3);

        assertFalse("a Workspace switch draws no streak", moveStarted(host.overlay));
    }

    @Test
    public void anotherPaneOfTheSameWorkspaceStillFliesTheTrail() {
        OwningHost host = new OwningHost();
        TerminalPaneController controller = controller(host);
        TerminalSession shellA = terminal();
        TerminalSession shellB = terminal();
        controller.attachHostedFloat(controller.openHostedFloat(shellA, HostedOwner.terminalWidget(6)),
            slotIn(mDesktop).layoutIn(mPages));
        controller.attachHostedFloat(controller.openHostedFloat(shellB, HostedOwner.terminalWidget(7)),
            slotIn(mDesktop).layoutIn(mPages));
        TerminalView a = focused(controller, shellA, true);
        moveCursorAndRunAFrame(controller, a, host.overlay, 1, 1);
        moveCursorAndRunAFrame(controller, a, host.overlay, 1, 1);

        // The place stays: the same focus change is a move from one pane to the other.
        TerminalView b = focused(controller, shellB, false);
        moveCursorAndRunAFrame(controller, b, host.overlay, 3, 3);

        assertTrue("a move between panes of one Workspace is a flight", moveStarted(host.overlay));
    }

    @Test
    public void everyStylesTrailStaysInsideWhatTheKeyboardCoverLeavesOfThePane() {
        for (CursorTrailStyle style : CursorTrailStyle.values()) {
            RecordingCanvas canvas = inPaneFlightDrawnInto(style, new Rect(0, 300, WIDTH, 400));
            assertTrue(style + " drew something to clip: " + canvas.draws, canvas.draws > 0);
            assertEquals(style + " drew outside the strip: " + canvas.outside, 0,
                canvas.outside.size());
        }
    }

    @Test
    public void whenNothingOfThePaneShowsNothingIsDrawnInAnyStyle() {
        for (CursorTrailStyle style : CursorTrailStyle.values()) {
            RecordingCanvas canvas = inPaneFlightDrawnInto(style, new Rect(0, 0, 0, 0));
            assertEquals(style + " drew into an empty clip: " + canvas.outside, 0,
                canvas.draws - canvas.hidden);
        }
    }

    @Test
    public void aFlightBetweenTwoPanesIsBoundedByTheTwoPanesVisibleBoxNotTheDesktop() {
        for (CursorTrailStyle style : CursorTrailStyle.values()) {
            reset();
            CrossRig rig = crossRig(style);
            rig.flyToB();
            assertTrue(style + " flew", moveStarted(rig.host.overlay));

            RecordingCanvas canvas = rig.drawn(new RectF(rig.boxA.left, rig.boxA.top,
                rig.boxB.right, rig.boxB.bottom));

            assertTrue(style + " drew something: " + canvas.draws, canvas.draws > 0);
            assertEquals(style + " drew outside the two panes' box: " + canvas.outside, 0,
                canvas.outside.size());
            assertTrue(style + " crosses the gap, not cut to the pane it landed in",
                canvas.largestClipHeight > rig.boxB.height() + 1f);
        }
    }

    @Test
    public void aFlightFromARowTheKeyboardCoverHidesDrawsNothingAboveTheVisibleStrip() {
        for (CursorTrailStyle style : CursorTrailStyle.values()) {
            reset();
            CrossRig rig = crossRig(style);
            // The cover leaves a strip at the bottom of A; the cursor sits on row 1, above it.
            Rect strip = new Rect(0, 130, 300, 250);
            rig.slotA.paneFrame.setClipBounds(strip);
            RectF visibleA = new RectF(rig.boxA.left, rig.boxA.top + 130, rig.boxA.right,
                rig.boxA.bottom);
            rig.flyToB();
            assertTrue(style + " flew", moveStarted(rig.host.overlay));

            RecordingCanvas canvas = rig.drawn(new RectF(visibleA.left, visibleA.top,
                rig.boxB.right, rig.boxB.bottom));

            assertTrue(style + " drew something: " + canvas.draws, canvas.draws > 0);
            assertEquals(style + " drew above the visible strip or outside the panes: "
                + canvas.outside, 0, canvas.outside.size());
        }
    }

    @Test
    public void aFullyHiddenSourceLeavesTheFlightInTheOtherPaneAndTwoHiddenDrawNothing() {
        for (CursorTrailStyle style : CursorTrailStyle.values()) {
            reset();
            CrossRig rig = crossRig(style);
            rig.slotA.paneFrame.setClipBounds(new Rect(0, 0, 0, 0));
            rig.flyToB();
            assertTrue(style + " flew", moveStarted(rig.host.overlay));
            RecordingCanvas canvas = rig.drawn(rig.boxB);
            assertTrue(style + " drew something: " + canvas.draws, canvas.draws > 0);
            assertEquals(style + " stays in the destination: " + canvas.outside, 0,
                canvas.outside.size());

            reset();
            rig = crossRig(style);
            rig.slotA.paneFrame.setClipBounds(new Rect(0, 0, 0, 0));
            rig.slotB.paneFrame.setClipBounds(new Rect(0, 0, 0, 0));
            rig.flyToB();
            canvas = rig.drawn(null);
            assertEquals(style + " drew into two empty clips", 0, canvas.draws - canvas.hidden);
        }
    }

    @Test
    public void aFlightIntoAPaneBusyWithOutputIsStillBoundedByBothPanes() {
        reset();
        CrossRig rig = crossRig(CursorTrailStyle.DEFAULT);
        TerminalView b = rig.focusB();
        // B's cursor moved a moment ago: the focus lands on one frame, the trail takes the new
        // target only after its delay, on a later one.
        byte[] to = "\033[3;3H".getBytes();
        b.mEmulator.append(to, to.length);
        TerminalView.CursorTrailListener listener =
            ReflectionHelpers.getField(b, "mCursorTrailListener");
        listener.onCursorMayHaveMoved(b);
        runFrameAt(rig.host.overlay, System.nanoTime());
        assertFalse("the delay gate held the move", moveStarted(rig.host.overlay));
        runFrameAt(rig.host.overlay, System.nanoTime() + 200_000_000L);
        assertTrue("then it flew", moveStarted(rig.host.overlay));

        RecordingCanvas canvas = rig.drawn(null);

        assertTrue("not cut to the landing pane", canvas.largestClipHeight > rig.boxB.height() + 1f);
    }

    @Test
    public void anInPaneJumpAfterAFlightBetweenPanesIsCutToItsPaneAgain() {
        for (CursorTrailStyle style : CursorTrailStyle.values()) {
            reset();
            CrossRig rig = crossRig(style);
            rig.flyToB();
            assertTrue(style + " flew", moveStarted(rig.host.overlay));
            Rect strip = new Rect(0, 100, 250, 150);
            rig.slotB.paneFrame.setClipBounds(strip);
            layout(false);
            moveCursorAndRunAFrame(rig.controller, rig.b, rig.host.overlay, 10, 20);
            assertTrue(style + " jumped", moveStarted(rig.host.overlay));
            PaneMotionOverlayView.CursorTarget cut = target(rig.controller);

            RecordingCanvas canvas = rig.drawn(new RectF(cut.clipLeft, cut.clipTop,
                cut.clipRight, cut.clipBottom));

            assertTrue(style + " drew something: " + canvas.draws, canvas.draws > 0);
            assertEquals(style + " cut to its pane: " + canvas.outside, 0, canvas.outside.size());
        }
    }

    @Test
    public void closingTheFrontWorkspacesLastPaneSnapsTheTrailWhateverNumberTheNextOneCarries() {
        OwningHost host = new OwningHost();
        TerminalPaneController controller = controller(host);
        TerminalSession shellA = terminal();
        TerminalSession shellB = terminal();
        controller.attachHostedFloat(controller.openHostedFloat(shellA, HostedOwner.terminalWidget(6)),
            slotIn(mDesktop).layoutIn(mPages));
        controller.attachHostedFloat(controller.openHostedFloat(shellB, HostedOwner.terminalWidget(7)),
            slotIn(mDesktop).layoutIn(mPages));
        host.place = Long.valueOf(100L);
        TerminalView a = focused(controller, shellA, true);
        moveCursorAndRunAFrame(controller, a, host.overlay, 1, 1);
        moveCursorAndRunAFrame(controller, a, host.overlay, 1, 1);

        // Workspace 2 came to the front as Workspace 1: another identity under the same number.
        host.place = Long.valueOf(200L);
        TerminalView b = focused(controller, shellB, false);
        moveCursorAndRunAFrame(controller, b, host.overlay, 3, 3);

        assertFalse(moveStarted(host.overlay));
    }

    @Test
    public void aWorkspaceRenumberedBehindTheFrontOneLeavesItsPaneMovesFlying() {
        OwningHost host = new OwningHost();
        TerminalPaneController controller = controller(host);
        TerminalSession shellA = terminal();
        TerminalSession shellB = terminal();
        controller.attachHostedFloat(controller.openHostedFloat(shellA, HostedOwner.terminalWidget(6)),
            slotIn(mDesktop).layoutIn(mPages));
        controller.attachHostedFloat(controller.openHostedFloat(shellB, HostedOwner.terminalWidget(7)),
            slotIn(mDesktop).layoutIn(mPages));
        host.place = Long.valueOf(100L);
        TerminalView a = focused(controller, shellA, true);
        moveCursorAndRunAFrame(controller, a, host.overlay, 1, 1);
        moveCursorAndRunAFrame(controller, a, host.overlay, 1, 1);

        // The same Workspace, now carrying another number: the host still names the same identity.
        host.place = Long.valueOf(100L);
        TerminalView b = focused(controller, shellB, false);
        moveCursorAndRunAFrame(controller, b, host.overlay, 3, 3);

        assertTrue(moveStarted(host.overlay));
    }

    @Test
    public void aKeystrokeWhileTheNewWorkspaceIsStillSlidingStartsNoFlight() {
        OwningHost host = new OwningHost();
        TerminalPaneController controller = controller(host);
        TerminalSession shellA = terminal();
        TerminalSession shellB = terminal();
        Slot slotA = slotIn(mDesktop);
        Slot slotB = slotIn(mDesktop);
        controller.attachHostedFloat(controller.openHostedFloat(shellA, HostedOwner.terminalWidget(6)), slotA);
        controller.attachHostedFloat(controller.openHostedFloat(shellB, HostedOwner.terminalWidget(7)), slotB);
        TerminalView a = focused(controller, shellA, true);
        moveCursorAndRunAFrame(controller, a, host.overlay, 1, 1);
        moveCursorAndRunAFrame(controller, a, host.overlay, 1, 1);

        // The switch starts: another Workspace, its pane at the start of the slide.
        host.place = 2;
        host.moving = true;
        shift(slotB, 300);
        TerminalView b = focused(controller, shellB, false);
        runFrame(host.overlay);
        // The page travels on and the user types during the slide.
        shift(slotB, 150);
        moveCursorAndRunAFrame(controller, b, host.overlay, 3, 3);
        assertFalse("no flight while the pages move", moveStarted(host.overlay));
        // And right after it rests.
        shift(slotB, 0);
        host.moving = false;
        moveCursorAndRunAFrame(controller, b, host.overlay, 4, 4);
        assertFalse("none across the rest of the slide either", moveStarted(host.overlay));
        // A later move in the same pane flies again.
        moveCursorAndRunAFrame(controller, b, host.overlay, 10, 30);
        assertTrue("an ordinary move flies once the pages rest", moveStarted(host.overlay));
    }

    @Test
    public void aKeystrokeWhileAHomePageTurnsStartsNoFlight() {
        OwningHost host = new OwningHost();
        TerminalPaneController controller = controller(host);
        TerminalSession shellA = terminal();
        TerminalSession shellB = terminal();
        Slot slotA = slotIn(mDesktop);
        Slot slotB = slotIn(mDesktop);
        controller.attachHostedFloat(controller.openHostedFloat(shellA, HostedOwner.terminalWidget(6)), slotA);
        controller.attachHostedFloat(controller.openHostedFloat(shellB, HostedOwner.terminalWidget(7)), slotB);
        TerminalView a = focused(controller, shellA, true);
        moveCursorAndRunAFrame(controller, a, host.overlay, 1, 1);
        moveCursorAndRunAFrame(controller, a, host.overlay, 1, 1);

        // Another Home page turns in: the Workspaces are still, the wall's pager is not.
        host.place = 2;
        host.wallTurning = true;
        TerminalView b = focused(controller, shellB, false);
        runFrame(host.overlay);
        moveCursorAndRunAFrame(controller, b, host.overlay, 3, 3);
        assertFalse("no flight while a Home page turns", moveStarted(host.overlay));
        host.wallTurning = false;
        moveCursorAndRunAFrame(controller, b, host.overlay, 4, 4);
        assertFalse("none across the rest of the turn either", moveStarted(host.overlay));
        moveCursorAndRunAFrame(controller, b, host.overlay, 10, 30);
        assertTrue("an ordinary move flies once the page rests", moveStarted(host.overlay));
    }

    @Test
    public void switchingTheWindowInFrontLeavesExactlyOneOverlay() {
        OwningHost host = new OwningHost();
        TerminalPaneController controller = controller(host);
        FrameLayout paneHost = new FrameLayout(mActivity);
        mWall.addView(paneHost, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        TerminalPaneController own = new TerminalPaneController(host, paneHost,
            LayoutInflater.from(context()));
        Slot slot = slotIn(mDesktop);
        TerminalPaneController.Window hosted = controller.openHostedFloat(terminal(), HostedOwner.terminalWidget(3));
        controller.attachHostedFloat(hosted, slot.layoutIn(mPages));
        TerminalPaneController.Window first = own.newWindow(terminal());
        TerminalPaneController.Window second = own.newWindow(terminal());

        own.showWindow(first);
        layout();
        own.showWindow(second);
        own.showWindow(first);
        controller.attachHostedFloat(hosted, slot);

        assertEquals("one overlay for the controller whose panes are hosted", 1,
            overlaysIn(mPages) - 1);
        assertEquals("a render of the pane host attaches nothing there while the host owns it", 0,
            overlaysIn(paneHost));
    }

    @Test
    public void withNoOwnerThePaneHostStillCarriesItAsItsLastChild() {
        TerminalPaneController controller = controller(new TerminalPaneController.Host() {
            @Override public TerminalSession createShell(String cwd) { return terminal(); }
            @Override public void configurePaneView(TerminalView view) {}
            @Override public void configureAttachedPaneView(TerminalView view,
                TerminalSession session, int pinnedFontSize) {}
            @Override public void removeShell(TerminalSession session) {}
            @Override public void onActivePaneChanged() {}
            @Override public void onTreesChanged() {}
            @Override public String defaultCwd() { return "/"; }
        });
        TerminalPaneController.Window a = controller.newWindow(terminal());
        TerminalPaneController.Window b = controller.newWindow(terminal());

        controller.showWindow(a);
        controller.showWindow(b);
        controller.showWindow(a);

        assertEquals(1, overlaysIn(mPaneHost));
        assertTrue(mPaneHost.getChildAt(mPaneHost.getChildCount() - 1)
            instanceof PaneMotionOverlayView);
    }

    // --- helpers ---------------------------------------------------------------------------

    private void assertAboveDesktopBelowDock(@NonNull View overlay) {
        layout();
        assertSame(mPages, overlay.getParent());
        assertEquals("straight above the Workspaces", mPages.indexOfChild(mDesktop) + 1,
            mPages.indexOfChild(overlay));
        assertTrue("under the dock", mPages.indexOfChild(overlay) < mPages.indexOfChild(mDock));
        assertEquals("one overlay in the layer", 1, overlaysIn(mPages));
    }

    private void layout() {
        layout(true);
    }

    private void layout(boolean idle) {
        mPages.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        mPages.layout(0, 0, WIDTH, HEIGHT);
        if (idle) Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private TerminalPaneController controller(TerminalPaneController.Host host) {
        return new TerminalPaneController(host, mPaneHost, LayoutInflater.from(context()));
    }

    /** A desktop smaller than the pages layer, its top 100 down, holding panes smaller still. */
    private CrossRig crossRig(CursorTrailStyle style) {
        mPages.removeView(mDesktop);
        RelativeLayout.LayoutParams desktop = new RelativeLayout.LayoutParams(WIDTH, 800);
        desktop.topMargin = 100;
        mPages.addView(mDesktop, 1, desktop);
        CrossRig rig = new CrossRig();
        rig.host = new OwningHost();
        rig.controller = controller(rig.host);
        TerminalSession shellA = terminal();
        TerminalSession shellB = terminal();
        rig.slotA = slotAt(mDesktop, 20, 50, 300, 250);
        rig.slotB = slotAt(mDesktop, 240, 450, 300, 250);
        rig.boxA = new RectF(20, 150, 320, 400);
        rig.boxB = new RectF(240, 550, 540, 800);
        rig.controller.attachHostedFloat(rig.controller.openHostedFloat(shellA, HostedOwner.terminalWidget(6)), rig.slotA);
        rig.controller.attachHostedFloat(rig.controller.openHostedFloat(shellB, HostedOwner.terminalWidget(7)), rig.slotB);
        rig.shellB = shellB;
        rig.a = focused(rig.controller, shellA, true);
        rig.host.overlay.setCursorTrailStyle(style);
        return rig;
    }

    private final class CrossRig {
        OwningHost host;
        TerminalPaneController controller;
        Slot slotA, slotB;
        RectF boxA, boxB;
        TerminalView a, b;
        TerminalSession shellB;

        TerminalView focusB() {
            // A's cursor settles first, under whatever clip the test put on A.
            layout();
            moveCursorAndRunAFrame(controller, a, host.overlay, 1, 1);
            moveCursorAndRunAFrame(controller, a, host.overlay, 1, 1);
            b = focused(controller, shellB, false);
            return b;
        }

        void flyToB() {
            focusB();
            moveCursorAndRunAFrame(controller, b, host.overlay, 3, 3);
        }

        /** The flight a little later, drawn into a canvas that records what clips each draw. */
        RecordingCanvas drawn(@Nullable RectF allowed) {
            RecordingCanvas canvas = new RecordingCanvas(allowed);
            runFrameLater(host.overlay, 25);
            host.overlay.draw(canvas);
            return canvas;
        }
    }

    private static void runFrameAt(PaneMotionOverlayView overlay, long frameNanos) {
        ReflectionHelpers.callInstanceMethod(overlay, "onFrame",
            ReflectionHelpers.ClassParameter.from(long.class, frameNanos));
    }

    private Slot slotAt(ViewGroup room, int left, int top, int width, int height) {
        FrameLayout frame = new FrameLayout(mActivity);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height);
        params.leftMargin = left;
        params.topMargin = top;
        room.addView(frame, params);
        return new Slot(frame, room);
    }

    private Slot slotIn(ViewGroup room) {
        return slotIn(room, 0, 0);
    }

    /** A slot whose frame stands {@code left} and {@code top} from the room's origin. */
    private Slot slotIn(ViewGroup room, int left, int top) {
        FrameLayout frame = new FrameLayout(mActivity);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(WIDTH - left, 400);
        params.leftMargin = left;
        params.topMargin = top;
        room.addView(frame, params);
        return new Slot(frame, room);
    }

    /** Gives the pane a real size and a cursor, focuses it, and returns its view. */
    private TerminalView focused(TerminalPaneController controller, TerminalSession shell) {
        return focused(controller, shell, true);
    }

    /**
     * As above; without {@code idle} no queued frame runs, for a pane whose focus starts a flight
     * (frames then run only when the test runs one, as a flight never ends on a paused clock).
     */
    private TerminalView focused(TerminalPaneController controller, TerminalSession shell,
                                 boolean idle) {
        layout(idle);
        TerminalView view = controller.getViewForSession(shell);
        controller.beginHostSurfaceResize();
        view.setTextSize(20);
        view.mEmulator = new TerminalEmulator(new SilentOutput(), false, 40, 12, 10,
            (int) view.getTerminalCellHeightPixels(), 100, null);
        controller.focusSession(shell);
        view.setCursorTrailEnabled(true);
        layout(idle);
        return view;
    }

    /** Moves the emulator's cursor, reports it the way the view's draw does, and runs the frame. */
    private void moveCursorAndRunAFrame(TerminalPaneController controller, TerminalView view,
                                        PaneMotionOverlayView overlay, int row, int col) {
        byte[] to = ("\033[" + row + ";" + col + "H").getBytes();
        view.mEmulator.append(to, to.length);
        TerminalView.CursorTrailListener listener =
            ReflectionHelpers.getField(view, "mCursorTrailListener");
        listener.onCursorMayHaveMoved(view);
        // The frame the Choreographer would deliver, at a vsync past the kitty start delay.
        long frameNanos = System.nanoTime() + 200_000_000L;
        ReflectionHelpers.callInstanceMethod(overlay, "onFrame",
            ReflectionHelpers.ClassParameter.from(long.class, frameNanos));
        // A frame the window drew, so the next change asks its parent for a repaint as it does live.
        overlay.draw(new android.graphics.Canvas());
    }

    /** One far jump inside one pane drawn into a recording canvas, the strip cut by the cover. */
    private RecordingCanvas inPaneFlightDrawnInto(CursorTrailStyle style, Rect strip) {
        reset();
        OwningHost host = new OwningHost();
        TerminalPaneController controller = controller(host);
        Slot slot = slotIn(mDesktop);
        TerminalSession shell = terminal();
        controller.attachHostedFloat(controller.openHostedFloat(shell, HostedOwner.terminalWidget(9)), slot.layoutIn(mPages));
        TerminalView view = focused(controller, shell);
        host.overlay.setCursorTrailStyle(style);
        // The keyboard-up cover shows a strip of the slot, as TilingDesktopView.applyClip sets it.
        slot.paneFrame.setClipBounds(strip);
        layout();
        moveCursorAndRunAFrame(controller, view, host.overlay, 1, 1);
        moveCursorAndRunAFrame(controller, view, host.overlay, 1, 1);
        moveCursorAndRunAFrame(controller, view, host.overlay, 10, 30);
        assertTrue(style + " flew", moveStarted(host.overlay));
        PaneMotionOverlayView.CursorTarget cut = target(controller);
        RecordingCanvas canvas = new RecordingCanvas(new RectF(cut.clipLeft, cut.clipTop,
            cut.clipRight, cut.clipBottom));
        runFrameLater(host.overlay, 25);
        host.overlay.draw(canvas);
        return canvas;
    }

    /** A fresh pages layer for a second flight in the same test. */
    private void reset() {
        mPages.removeAllViews();
        mWall.removeAllViews();
        mPages.addView(mWall, new RelativeLayout.LayoutParams(WIDTH, HEIGHT));
        mDesktop = new FrameLayout(mActivity);
        mDock = new FrameLayout(mActivity);
        mPages.addView(mDesktop, new RelativeLayout.LayoutParams(WIDTH, HEIGHT));
        mPages.addView(mDock, new RelativeLayout.LayoutParams(WIDTH, 100));
        mPaneHost = new FrameLayout(mActivity);
        mWall.addView(mPaneHost, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
    }

    /** Moves a slot's frame sideways, as the page's slide does. */
    private void shift(Slot slot, int left) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) slot.paneFrame.getLayoutParams();
        params.leftMargin = left;
        params.width = WIDTH - left;
        slot.paneFrame.setLayoutParams(params);
        layout(false);
    }

    /** A frame {@code ms} after the last one, so a move that just started has aged a little. */
    private static void runFrameLater(PaneMotionOverlayView overlay, long ms) {
        long last = ReflectionHelpers.getField(overlay, "mFrameMs");
        ReflectionHelpers.callInstanceMethod(overlay, "onFrame",
            ReflectionHelpers.ClassParameter.from(long.class, (last + ms) * 1_000_000L));
    }

    private static void runFrame(PaneMotionOverlayView overlay) {
        long frameNanos = System.nanoTime() + 200_000_000L;
        ReflectionHelpers.callInstanceMethod(overlay, "onFrame",
            ReflectionHelpers.ClassParameter.from(long.class, frameNanos));
    }

    private PaneMotionOverlayView.CursorTarget target(TerminalPaneController controller) {
        PaneMotionOverlayView.CursorTarget out = new PaneMotionOverlayView.CursorTarget();
        boolean has = ReflectionHelpers.callInstanceMethod(controller, "provideCursorTarget",
            ReflectionHelpers.ClassParameter.from(PaneMotionOverlayView.CursorTarget.class, out));
        assertTrue("a cursor target", has);
        return out;
    }

    private static boolean moveStarted(PaneMotionOverlayView overlay) {
        KittyCursorTrail trail = ReflectionHelpers.getField(overlay, "mCursorTrail");
        return trail.moveStartedOnLastUpdate();
    }

    /** The view's offset in the pages layer's own units, from its parents' places in them. */
    private float unitsFromPagesOrigin(View view, boolean horizontal) {
        float sum = 0f;
        for (View at = view; at != mPages; at = (View) at.getParent()) {
            sum += horizontal ? at.getLeft() : at.getTop();
        }
        return sum;
    }

    private static int overlaysIn(ViewGroup group) {
        int count = 0;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof PaneMotionOverlayView) count++;
            else if (child instanceof ViewGroup) count += overlaysIn((ViewGroup) child);
        }
        return count;
    }

    private static Context context() {
        return RuntimeEnvironment.getApplication();
    }

    private static TerminalSession terminal() {
        return new TerminalSession("/bin/sh", "/", new String[0], new String[0], 2000, null);
    }

    /** The activity's placement, over the stand-in layer. */
    private final class OwningHost implements TerminalPaneController.Host {
        PaneMotionOverlayView overlay;
        /** The place in front, which a test moves to switch Workspace. */
        Object place = 1;
        /** The pages are sliding: a Workspace switch that has not yet come to rest. */
        boolean moving;
        /** The wall's pager is turning a Home page (the activity's wall owner answers this). */
        boolean wallTurning;

        @Override public boolean placeMotionOverlay(@NonNull View view) {
            overlay = (PaneMotionOverlayView) view;
            return MotionOverlayPlacement.place(mPages, mDesktop, view);
        }
        @Nullable @Override public Object placeInFront() { return place; }
        @Override public boolean pagesAreMoving() {
            return com.termux.app.wall.PaneWallPolicy.pagesAreMoving(moving, wallTurning);
        }
        @Override public TerminalSession createShell(String cwd) { return terminal(); }
        @Override public void configurePaneView(TerminalView view) {}
        @Override public void configureAttachedPaneView(TerminalView view, TerminalSession session,
                                                        int pinnedFontSize) {}
        @Override public void removeShell(TerminalSession session) {}
        @Override public void onActivePaneChanged() {}
        @Override public void onTreesChanged() {}
        @Override public String defaultCwd() { return "/"; }
        @Override public void onHomeFloatFocusReleased() {}
        @Override public void onHomeFloatsChanged() {}
        @Override public void onHostedFloatEnded(HostedOwner owner) {}
    }

    private static final class Slot implements HostedFloatSlot {
        final FrameLayout paneFrame;
        final ViewGroup room;

        Slot(FrameLayout paneFrame, ViewGroup room) {
            this.paneFrame = paneFrame;
            this.room = room;
        }

        Slot layoutIn(View root) { return this; }

        @Override @NonNull public FrameLayout paneFrame() { return paneFrame; }
        @Override @NonNull public View liftTarget() { return paneFrame; }
        @Override public float cornerRadiusPx() { return 24f; }
        @Override public int groundAlpha() { return 255; }
    }

    /** Counts the repaints the overlay asks of its parent. */
    private static final class InvalidationCounter extends RelativeLayout {
        int invalidations;

        InvalidationCounter(Context context) { super(context); }

        @Override
        public android.view.ViewParent invalidateChildInParent(int[] location,
                                                               android.graphics.Rect dirty) {
            invalidations++;
            return super.invalidateChildInParent(location, dirty);
        }

        @Override
        public void onDescendantInvalidated(@NonNull View child, @NonNull View target) {
            if (target instanceof PaneMotionOverlayView) invalidations++;
            super.onDescendantInvalidated(child, target);
        }
    }

    /**
     * Records the clip each draw call stands under, as the intersection of its clipRect calls
     * (a clip-out only ever narrows, so it is left out). A draw with no clipRect above it is
     * recorded as unbounded.
     */
    private static final class RecordingCanvas extends android.graphics.Canvas {
        private final java.util.ArrayDeque<RectF> mStack = new java.util.ArrayDeque<>();
        private RectF mClip = new RectF(-1e6f, -1e6f, 1e6f, 1e6f);
        @Nullable private final RectF mAllowed;
        int draws;
        /** Draws under an empty clip, which show nothing. */
        int hidden;
        final java.util.List<RectF> outside = new java.util.ArrayList<>();
        final java.util.List<RectF> clips = new java.util.ArrayList<>();
        float largestClipHeight;

        RecordingCanvas() { this(null); }

        RecordingCanvas(@Nullable RectF allowed) { mAllowed = allowed; }

        private void record() {
            draws++;
            RectF clip = new RectF(mClip);
            clips.add(clip);
            largestClipHeight = Math.max(largestClipHeight, clip.height());
            if (clip.width() <= 0f || clip.height() <= 0f) {
                hidden++;
                return;
            }
            if (mAllowed != null && !(mAllowed.contains(clip)
                || (Math.abs(clip.left - mAllowed.left) < 0.75f
                && Math.abs(clip.top - mAllowed.top) < 0.75f
                && Math.abs(clip.right - mAllowed.right) < 0.75f
                && Math.abs(clip.bottom - mAllowed.bottom) < 0.75f))) outside.add(clip);
        }

        @Override public int save() { mStack.push(new RectF(mClip)); return mStack.size(); }
        @Override public void restore() { if (!mStack.isEmpty()) mClip = mStack.pop(); }
        @Override public boolean clipRect(float l, float t, float r, float b) {
            RectF next = new RectF(l, t, Math.max(l, r), Math.max(t, b));
            if (!next.intersect(mClip)) next.set(0f, 0f, 0f, 0f);
            mClip = next;
            return !mClip.isEmpty();
        }
        @Override public boolean clipRect(RectF rect) {
            return clipRect(rect.left, rect.top, rect.right, rect.bottom);
        }
        @Override public boolean clipOutRect(float l, float t, float r, float b) { return true; }
        @Override public void drawPath(android.graphics.Path p, android.graphics.Paint paint) { record(); }
        @Override public void drawLine(float a, float b, float c, float d, android.graphics.Paint p) { record(); }
        @Override public void drawLines(float[] pts, android.graphics.Paint p) { record(); }
        @Override public void drawLines(float[] pts, int o, int c, android.graphics.Paint p) { record(); }
        @Override public void drawRect(float l, float t, float r, float b, android.graphics.Paint p) { record(); }
        @Override public void drawRect(RectF r, android.graphics.Paint p) { record(); }
        @Override public void drawRoundRect(RectF r, float rx, float ry, android.graphics.Paint p) { record(); }
        @Override public void drawCircle(float x, float y, float r, android.graphics.Paint p) { record(); }
        @Override public void drawOval(RectF r, android.graphics.Paint p) { record(); }
        @Override public void drawArc(RectF r, float s, float w, boolean c, android.graphics.Paint p) { record(); }
        @Override public void drawPoints(float[] pts, android.graphics.Paint p) { record(); }
        @Override public void drawPoints(float[] pts, int o, int c, android.graphics.Paint p) { record(); }
        @Override public void drawPoint(float x, float y, android.graphics.Paint p) { record(); }
        @Override public void drawPaint(android.graphics.Paint p) { record(); }
        @Override public void drawVertices(android.graphics.Canvas.VertexMode m, int c, float[] v, int vo,
            float[] t, int to, int[] col, int co, short[] i, int io, int ic, android.graphics.Paint p) { record(); }
        @Override public void drawBitmap(android.graphics.Bitmap b, float l, float t, android.graphics.Paint p) { record(); }
        @Override public void drawBitmap(android.graphics.Bitmap b, android.graphics.Rect s, RectF d, android.graphics.Paint p) { record(); }
        @Override public void drawBitmap(android.graphics.Bitmap b, android.graphics.Matrix m, android.graphics.Paint p) { record(); }
    }

    private static final class SilentOutput extends com.termux.terminal.TerminalOutput {
        @Override public void write(byte[] data, int offset, int count) {}
        @Override public void titleChanged(String oldTitle, String newTitle) {}
        @Override public void onCopyTextToClipboard(String text) {}
        @Override public void onPasteTextFromClipboard() {}
        @Override public void onBell() {}
        @Override public void onColorsChanged() {}
    }
}
