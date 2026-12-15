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
        TerminalPaneController.Window window = controller.openHostedFloat(shell, 1);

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
        controller.attachHostedFloat(controller.openHostedFloat(terminal(), 4),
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
        Slot slot = slotIn(mDesktop);
        TerminalSession shell = terminal();
        controller.attachHostedFloat(controller.openHostedFloat(shell, 5), slot.layoutIn(mPages));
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
        controller.attachHostedFloat(controller.openHostedFloat(shellA, 6),
            slotIn(mDesktop).layoutIn(mPages));
        controller.attachHostedFloat(controller.openHostedFloat(shellB, 7),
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
        controller.attachHostedFloat(controller.openHostedFloat(shellA, 6),
            slotIn(mDesktop).layoutIn(mPages));
        controller.attachHostedFloat(controller.openHostedFloat(shellB, 7),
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
    public void theTrailsClipIsWhatTheKeyboardCoverLeavesOfThePane() {
        OwningHost host = new OwningHost();
        TerminalPaneController controller = controller(host);
        Slot slot = slotIn(mDesktop);
        TerminalSession shell = terminal();
        controller.attachHostedFloat(controller.openHostedFloat(shell, 9), slot.layoutIn(mPages));
        focused(controller, shell);
        PaneMotionOverlayView.CursorTarget whole = target(controller);
        assertTrue(whole.hasClip);

        // The keyboard-up cover shows a strip of the slot, as TilingDesktopView.applyClip sets it.
        slot.paneFrame.setClipBounds(new Rect(0, 300, WIDTH, 400));
        layout();
        PaneMotionOverlayView.CursorTarget cut = target(controller);

        assertEquals("the strip is 100 tall", 100f, cut.clipBottom - cut.clipTop, 0.75f);
        assertEquals(whole.clipTop + 300f, cut.clipTop, 0.75f);
        assertTrue(cut.clipBottom <= whole.clipBottom + 0.75f);

        slot.paneFrame.setClipBounds(new Rect(0, 0, 0, 0));
        layout();
        PaneMotionOverlayView.CursorTarget none = target(controller);
        assertTrue("nothing shows, nothing is drawn", none.clipRight - none.clipLeft <= 0.01f
            || none.clipBottom - none.clipTop <= 0.01f);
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
        TerminalPaneController.Window hosted = controller.openHostedFloat(terminal(), 3);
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

    private Slot slotIn(ViewGroup room) {
        FrameLayout frame = new FrameLayout(mActivity);
        room.addView(frame, new FrameLayout.LayoutParams(WIDTH, 400));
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

        @Override public boolean placeMotionOverlay(@NonNull View view) {
            overlay = (PaneMotionOverlayView) view;
            return MotionOverlayPlacement.place(mPages, mDesktop, view);
        }
        @Nullable @Override public Object placeInFront() { return place; }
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
        @Override public void onHostedFloatEnded(int widgetId) {}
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

    private static final class SilentOutput extends com.termux.terminal.TerminalOutput {
        @Override public void write(byte[] data, int offset, int count) {}
        @Override public void titleChanged(String oldTitle, String newTitle) {}
        @Override public void onCopyTextToClipboard(String text) {}
        @Override public void onPasteTextFromClipboard() {}
        @Override public void onBell() {}
        @Override public void onColorsChanged() {}
    }
}
