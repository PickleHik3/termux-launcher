package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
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
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.app.window.WindowLayers;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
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
        mPages.addView(mWall, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        mPages.addView(mDesktop, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        mPages.addView(mDock, new FrameLayout.LayoutParams(WIDTH, 100));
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
    public void aFloatOverHomeIsServedTheSameWay() {
        OwningHost host = new OwningHost();
        TerminalPaneController controller = controller(host);
        Slot slot = slotIn(mWall);
        TerminalSession shell = terminal();
        TerminalPaneController.Window window = controller.openHostedFloat(shell, 2);

        controller.attachHostedFloat(window, slot.layoutIn(mPages));

        assertAboveDesktopBelowDock(host.overlay);
        assertTrue(host.overlay.getWidth() > 0 && host.overlay.getHeight() > 0);
        TerminalView view = focused(controller, shell);
        moveCursorAndRunAFrame(controller, view, host.overlay, 1, 1);
        int before = mPages.invalidations;
        moveCursorAndRunAFrame(controller, view, host.overlay, 15, 25);
        assertTrue("a cursor move repaints the overlay", mPages.invalidations > before);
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
        mPages.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        mPages.layout(0, 0, WIDTH, HEIGHT);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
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
        layout();
        TerminalView view = controller.getViewForSession(shell);
        controller.beginHostSurfaceResize();
        view.setTextSize(20);
        view.mEmulator = new TerminalEmulator(new SilentOutput(), false, 40, 12, 10,
            (int) view.getTerminalCellHeightPixels(), 100, null);
        controller.focusSession(shell);
        view.setCursorTrailEnabled(true);
        layout();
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

        @Override public boolean placeMotionOverlay(@NonNull View view) {
            overlay = (PaneMotionOverlayView) view;
            if (WindowLayers.standsAbove(mPages, mDesktop, view)) return true;
            return WindowLayers.standAbove(mPages, mDesktop, view,
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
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
    private static final class InvalidationCounter extends FrameLayout {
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
