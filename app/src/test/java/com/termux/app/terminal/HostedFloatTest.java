package com.termux.app.terminal;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Hosted Home floats: the Home float a Terminal widget is the frame of. It is a window (a shell
 * finds it, no adoption makes another), takes focus and the keyboard like a Home float, rises over
 * the keyboard with its widget, and is counted nowhere a Home float is: no chip, no pill, no
 * float layer, no status bar.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class HostedFloatTest {

    private static final int WIDGET_ID = 7;
    private static final int SCREEN_WIDTH = 600;
    private static final int SCREEN_HEIGHT = 1000;
    /** The grid's top padding: a lifted widget is clipped above it. */
    private static final int GRID_TOP = 100;
    /** Where the widget's cell is laid out in the grid, and how big. */
    private static final int CELL_TOP = 500;
    private static final int CELL_HEIGHT = 300;

    private RecordingHost mHost;
    private TerminalPaneController mController;
    private HomeFloatLayer mLayer;
    private FrameLayout mGrid;
    private FrameLayout mCell;
    private Slot mSlot;

    @Before
    public void setUp() {
        android.provider.Settings.Global.putFloat(context().getContentResolver(),
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        mHost = new RecordingHost();
        mController = new TerminalPaneController(mHost, new FrameLayout(context()),
            LayoutInflater.from(context()));
        // A Home page in a real window, so its views have places on screen: the grid with its
        // padding, one widget cell low on it, and the float layer over the whole page.
        android.app.Activity activity =
            Robolectric.buildActivity(android.app.Activity.class).setup().get();
        FrameLayout page = new FrameLayout(activity);
        activity.setContentView(page);
        mGrid = new FrameLayout(activity);
        mGrid.setPadding(0, GRID_TOP, 0, 0);
        mGrid.setClipToPadding(true);
        page.addView(mGrid, new FrameLayout.LayoutParams(SCREEN_WIDTH, SCREEN_HEIGHT));
        mCell = new FrameLayout(activity);
        FrameLayout.LayoutParams cellParams = new FrameLayout.LayoutParams(SCREEN_WIDTH, CELL_HEIGHT);
        cellParams.topMargin = CELL_TOP - GRID_TOP;
        mGrid.addView(mCell, cellParams);
        FrameLayout paneFrame = new FrameLayout(activity);
        mCell.addView(paneFrame, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mSlot = new Slot(paneFrame, mCell);
        mLayer = new HomeFloatLayer(activity);
        page.addView(mLayer, new FrameLayout.LayoutParams(SCREEN_WIDTH, SCREEN_HEIGHT));
        idle();
        mController.setHomeFloatLayer(mLayer);
        mController.setHomeFloatObstructions(onScreen(page) + 80, onScreen(page) + 880, -1);
    }

    @Test
    public void aWorkspacePaneAndAWidgetWithTheSameNumberHostSeparateTerminals() {
        TerminalPaneController.Window widget =
            mController.openHostedFloat(terminal(), HostedOwner.terminalWidget(-1));
        TerminalPaneController.Window pane =
            mController.openHostedFloat(terminal(), HostedOwner.workspacePane(1));

        assertNotSame(widget, pane);
        assertTrue(widget.isTerminalWidgetFloat());
        assertFalse(widget.isWorkspacePaneFloat());
        assertTrue(pane.isWorkspacePaneFloat());
        assertFalse(pane.isTerminalWidgetFloat());
        assertSame(widget, mController.hostedFloatFor(HostedOwner.terminalWidget(-1)));
        assertSame(pane, mController.hostedFloatFor(HostedOwner.workspacePane(1)));
        assertNull(mController.hostedFloatFor(HostedOwner.workspacePane(-1)));
        assertNull(mController.hostedFloatFor(HostedOwner.terminalWidget(1)));
    }

    @Test
    public void aWidgetsTerminalIsAWindowButNoHomeFloatAnythingCounts() {
        TerminalSession shell = terminal();
        TerminalPaneController.Window window = mController.openHostedFloat(shell, HostedOwner.terminalWidget(WIDGET_ID));

        assertTrue(window.isHostedFloat());
        assertTrue("a Home float, hosted by its widget", window.isHostedFloat());
        assertEquals(WIDGET_ID, window.hostedOwner().widgetKey());
        assertSame("a shell finds it as a window, so nothing adopts it again",
            window, mController.windowOf(shell));
        assertSame(window, mController.hostedFloatFor(HostedOwner.terminalWidget(WIDGET_ID)));
        assertSame(window, mController.hostedFloatOf(shell));
        assertEquals("never in the float layer", 0, mLayer.getChildCount());
        assertNull("not focused until its widget shows it", mController.focusedHomeFloat());
        assertSame("one float per widget", window, mController.openHostedFloat(terminal(), HostedOwner.terminalWidget(WIDGET_ID)));
    }

    @Test
    @Config(sdk = android.os.Build.VERSION_CODES.TIRAMISU)
    public void aWidgetKeepsItsOwnScreenEffectAndAFloatFollowsTheOneTheTerminalsShare() {
        TerminalSession inWidget = terminal();
        TerminalSession inFloat = terminal();
        FrameLayout floatFrame = new FrameLayout(mCell.getContext());
        mCell.addView(floatFrame);
        mSlot.effect = PaneRetroStyle.NONE;
        mController.attachHostedFloat(mController.openHostedFloat(inWidget,
            HostedOwner.terminalWidget(WIDGET_ID)), mSlot);
        mController.attachHostedFloat(mController.openHostedFloat(inFloat,
            HostedOwner.workspacePane(1)), new Slot(floatFrame, mCell));

        mController.setRetroEffectPreference("crt_green");
        assertEquals("not asked for", PaneRetroStyle.NONE, effectOn(mSlot.paneFrame));
        assertEquals(PaneRetroStyle.CRT_GREEN, effectOn(floatFrame));

        // Chosen in the widget's settings: it is dressed again in place.
        mSlot.effect = PaneRetroStyle.TFT;
        mController.attachHostedFloat(mController.hostedFloatFor(
            HostedOwner.terminalWidget(WIDGET_ID)), mSlot);
        assertEquals(PaneRetroStyle.TFT, effectOn(mSlot.paneFrame));
        mController.setRetroEffectPreference("none");
        assertEquals("its own outlasts the shared one", PaneRetroStyle.TFT, effectOn(mSlot.paneFrame));
        assertEquals(PaneRetroStyle.NONE, effectOn(floatFrame));
    }

    @NonNull
    private static PaneRetroStyle effectOn(@NonNull ViewGroup slot) {
        for (int i = 0; i < slot.getChildCount(); i++) {
            View child = slot.getChildAt(i);
            if (child instanceof PaneContentFrame) return ((PaneContentFrame) child).retroStyle();
            if (child instanceof ViewGroup) return effectOn((ViewGroup) child);
        }
        throw new AssertionError("no pane in the slot");
    }

    @Test
    public void itsPaneIsDrawnInItsWidgetAndLeavesWithIt() {
        TerminalSession shell = terminal();
        TerminalPaneController.Window window = mController.openHostedFloat(shell, HostedOwner.terminalWidget(WIDGET_ID));
        mController.attachHostedFloat(window, mSlot);

        assertTrue(mController.isHostedFloatInSlot(window));
        assertTrue("its terminal is in the widget", holdsShell(mSlot.paneFrame, shell));
        assertEquals(0, mLayer.getChildCount());

        mController.detachHostedFloat(window, mSlot);
        assertFalse(mController.isHostedFloatInSlot(window));
        assertEquals("the widget left the screen: nothing drawn for it", 0,
            mSlot.paneFrame.getChildCount());
        assertSame("the shell keeps running as the widget's", window, mController.windowOf(shell));

        mController.attachHostedFloat(window, mSlot);
        assertTrue("back with the widget, the same shell", holdsShell(mSlot.paneFrame, shell));
    }

    /** Floated, a pane kept its cursor while the keys went to the next terminal in the window. */
    @Test
    public void thePaneTypedInKeepsTheKeysInItsNewFrame() {
        TerminalSession typedIn = terminal();
        TerminalPaneController.Window window =
            mController.openHostedFloat(typedIn, HostedOwner.workspacePane(1));
        mController.attachHostedFloat(window, mSlot);
        TerminalSession other = terminal();
        FrameLayout beside = new FrameLayout(mCell.getContext());
        beside.setFocusable(true);
        mGrid.addView(beside, new FrameLayout.LayoutParams(SCREEN_WIDTH, CELL_HEIGHT));
        mController.attachHostedFloat(mController.openHostedFloat(other, HostedOwner.workspacePane(2)),
            new Slot(beside, beside));
        idle();
        mController.focusSession(typedIn);
        assertTrue(mController.getViewForSession(typedIn).isFocused());

        FrameLayout floated = new FrameLayout(mCell.getContext());
        mGrid.addView(floated, new FrameLayout.LayoutParams(SCREEN_WIDTH, CELL_HEIGHT));
        mCell.removeView(mSlot.paneFrame);
        assertFalse(mController.getViewForSession(typedIn).isFocused());
        mController.attachHostedFloat(window, new Slot(floated, floated));
        idle();
        assertTrue(mController.getViewForSession(typedIn).isFocused());

        android.widget.EditText field = new android.widget.EditText(mCell.getContext());
        mGrid.addView(field, new FrameLayout.LayoutParams(SCREEN_WIDTH, CELL_HEIGHT));
        field.requestFocus();
        mGrid.removeView(floated);
        mCell.addView(mSlot.paneFrame);
        mController.attachHostedFloat(window, mSlot);
        idle();
        assertTrue("a name being typed is not cut short", field.isFocused());
    }

    @Test
    public void aTapFocusesItAndATapBesideOrThePageTurningGivesFocusBack() {
        TerminalSession shell = terminal();
        TerminalPaneController.Window window = mController.openHostedFloat(shell, HostedOwner.terminalWidget(WIDGET_ID));
        mController.focusHomeFloat(window, com.termux.app.terminal.TerminalFocus.Cause.TAP);
        assertNull("off screen it takes no focus", mController.focusedHomeFloat());

        mController.attachHostedFloat(window, mSlot);
        mController.focusSession(shell);
        assertSame(window, mController.focusedHomeFloat());
        assertSame("its pane is the one typing reaches", shell, mController.getActiveSession());

        // The float layer is over the grid and reports every press that misses its own floats:
        // one on the widget is a press on it.
        pressLayerAt(mCell, 20, 20);
        assertSame(window, mController.focusedHomeFloat());
        assertEquals(0, mHost.focusReleased);

        pressLayerAt(mGrid, 20, GRID_TOP + 20);
        assertNull("a press on Home beside it gives focus back", mController.focusedHomeFloat());
        assertEquals("the keyboard it raised goes with it", 1, mHost.focusReleased);

        mController.focusSession(shell);
        mController.detachHostedFloat(window, mSlot);
        assertNull("its page turned away: Home has the focus", mController.focusedHomeFloat());
        assertEquals(2, mHost.focusReleased);
    }

    /**
     * The pong regression of 11-25: a press beside a focused widget terminal is not a tap until it
     * lifts, so the first frames of Home's page swipe do not give focus back and close the
     * keyboard before it can ride with its page.
     */
    @Test
    public void aSwipeStartingBesideAFocusedWidgetTerminalKeepsItsFocus() {
        TerminalPaneController.Window window = focusedWidgetTerminal();
        int[] at = new int[2];
        mGrid.getLocationOnScreen(at);
        float x = at[0] + 300f, y = at[1] + GRID_TOP + 20f;
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
        mLayer.dispatchTouchEvent(down);
        down.recycle();
        assertSame("a press is not a tap until it lifts", window, mController.focusedHomeFloat());
        assertEquals(0, mHost.focusReleased);
        // The pane hands the rest of the gesture on: the finger travels, the wall takes it.
        MotionEvent move = MotionEvent.obtain(now, now + 16, MotionEvent.ACTION_MOVE, x - 200, y, 0);
        mLayer.onPaneTouch(move);
        move.recycle();
        MotionEvent up = MotionEvent.obtain(now, now + 32, MotionEvent.ACTION_UP, x - 240, y, 0);
        mLayer.onPaneTouch(up);
        up.recycle();
        assertSame("a swipe is no tap", window, mController.focusedHomeFloat());
        assertEquals(0, mHost.focusReleased);
        assertEquals(0, mHost.tapsBeside);
    }

    @Test
    public void aPressBesideAFocusedWidgetTerminalTheWallTakesIsNoTap() {
        TerminalPaneController.Window window = focusedWidgetTerminal();
        int[] at = new int[2];
        mGrid.getLocationOnScreen(at);
        float x = at[0] + 300f, y = at[1] + GRID_TOP + 20f;
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
        mLayer.dispatchTouchEvent(down);
        down.recycle();
        MotionEvent cancel = MotionEvent.obtain(now, now + 16, MotionEvent.ACTION_CANCEL, x, y, 0);
        mLayer.onPaneTouch(cancel);
        cancel.recycle();
        MotionEvent up = MotionEvent.obtain(now, now + 32, MotionEvent.ACTION_UP, x, y, 0);
        mLayer.onPaneTouch(up);
        up.recycle();
        assertSame(window, mController.focusedHomeFloat());
        assertEquals(0, mHost.focusReleased);
        assertEquals(0, mHost.tapsBeside);
    }

    @NonNull
    private TerminalPaneController.Window focusedWidgetTerminal() {
        TerminalSession shell = terminal();
        TerminalPaneController.Window window =
            mController.openHostedFloat(shell, HostedOwner.terminalWidget(WIDGET_ID));
        mController.attachHostedFloat(window, mSlot);
        mController.focusSession(shell);
        assertSame(window, mController.focusedHomeFloat());
        return window;
    }

    /**
     * A pinch in a Trmx window sizes that window's shell alone: the focused Home float's pane takes
     * the size, not the Terminal window's, and nothing is written as the default.
     */
    @Test
    public void aPinchSizesTheFocusedFloatsPaneAlone() {
        TerminalSession shell = terminal();
        TerminalPaneController.Window window = mController.openHostedFloat(shell, HostedOwner.terminalWidget(WIDGET_ID));
        mController.attachHostedFloat(window, mSlot);
        mController.focusSession(shell);
        assertSame(window, mController.focusedHomeFloat());
        assertEquals("it follows the default until sized", 0, mController.getActivePaneFontSize());

        assertTrue(mController.setActivePaneFontSize(31));

        assertEquals(31, mController.getActivePaneFontSize());
        assertSame("its own view is stamped at its own size", shell, mHost.stampedSession);
        assertEquals(31, mHost.stampedSize);

        // Review P3-3: the font toggle acts on the same pane.
        assertTrue(mController.toggleActivePaneCompact(12));
        assertEquals(12, mController.getActivePaneFontSize());
        assertTrue(mController.toggleActivePaneCompact(12));
        assertEquals("back to its own size", 31, mController.getActivePaneFontSize());
    }

    @Test
    public void aFocusedWidgetsTerminalRisesOverTheKeyboardNoHigherThanTheGridAndSettlesBack() {
        TerminalSession shell = terminal();
        TerminalPaneController.Window window = mController.openHostedFloat(shell, HostedOwner.terminalWidget(WIDGET_ID));
        mController.attachHostedFloat(window, mSlot);
        idle();
        TerminalView view = mController.getViewForSession(shell);
        // The test's shell has no process: a held grid keeps the text size from sizing it, and the
        // emulator, its cursor on the last row, is the test's.
        mController.beginHostSurfaceResize();
        view.setTextSize(20);
        int rows = Math.max(2, (int) (view.getHeight() / view.getTerminalCellHeightPixels()));
        view.mEmulator = new TerminalEmulator(new SilentOutput(), false, 40, rows, 10,
            (int) view.getTerminalCellHeightPixels(), 100, null);
        byte[] toLastRow = ("\033[" + rows + ";1H").getBytes();
        view.mEmulator.append(toLastRow, toLastRow.length);
        mController.focusSession(shell);

        int page = onScreen(mGrid);
        // A keyboard whose top is well above the widget's bottom: the widget rises, but never
        // above the grid's top, where the grid would clip it.
        mController.setHomeFloatObstructions(page + 80, page + 880, page + 450);
        float lift = -mCell.getTranslationY();
        assertTrue("risen: " + lift, lift > 0f);
        assertTrue("no higher than the grid's top", CELL_TOP - lift >= GRID_TOP);

        // Told again while the page still slides in from below: it is lifted for where it will rest,
        // not by what the slide has left, which would stand it over the pane above it.
        mController.setHomeFloatObstructions(page + 80, page + 880, -1);
        mGrid.setTranslationY(700f);
        mController.setHomeFloatObstructions(page + 80, page + 880, page + 450);
        assertEquals("the same lift part-way through a slide", -lift, mCell.getTranslationY(), 0f);
        mGrid.setTranslationY(0f);

        mController.setHomeFloatObstructions(page + 80, page + 880, -1);
        assertEquals("the keyboard down: back where the grid put it", 0f,
            mCell.getTranslationY(), 0f);

        // A Workspace's tiled pane has its room above the keyboard: a lift would throw it too high.
        mSlot.tiled = true;
        mController.setHomeFloatObstructions(page + 80, page + 880, page + 450);
        assertEquals("a tile: not lifted too", 0f, mCell.getTranslationY(), 0f);
        mController.setHomeFloatObstructions(page + 80, page + 880, -1);
        mSlot.tiled = false;

        mController.setHomeFloatObstructions(page + 80, page + 880, page + 450);
        assertTrue(mCell.getTranslationY() < 0f);
        mController.releaseHomeFloatFocus(com.termux.app.terminal.TerminalFocus.Cause.TAPPED_BESIDE);
        assertEquals("unfocused: back where the grid put it", 0f, mCell.getTranslationY(), 0f);
    }

    /** Android's keyboard shortened a Workspace's pane, and for a frame it jumped up over the one above. */
    @Test
    public void aTerminalMadeToEndOverTheKeyboardIsNotLiftedForItsOldRows() {
        TerminalSession shell = terminal();
        TerminalPaneController.Window window = mController.openHostedFloat(shell, HostedOwner.terminalWidget(WIDGET_ID));
        mController.attachHostedFloat(window, mSlot);
        idle();
        TerminalView view = mController.getViewForSession(shell);
        mController.beginHostSurfaceResize();
        view.setTextSize(20);
        int rows = Math.max(2, (int) (view.getHeight() / view.getTerminalCellHeightPixels()));
        view.mEmulator = new TerminalEmulator(new SilentOutput(), false, 40, rows, 10,
            (int) view.getTerminalCellHeightPixels(), 100, null);
        byte[] toLastRow = ("\033[" + rows + ";1H").getBytes();
        view.mEmulator.append(toLastRow, toLastRow.length);
        mController.focusSession(shell);

        mCell.getLayoutParams().height = mCell.getHeight() / 2;
        mCell.requestLayout();
        idle();
        int cellBottom = onScreen(mCell) + mCell.getHeight();
        int page = onScreen(mGrid);
        mController.setHomeFloatObstructions(page + 80, page + 880, cellBottom);
        assertEquals("it ends on the keyboard already", 0f, mCell.getTranslationY(), 0f);
    }

    @Test
    public void aWidgetsTerminalResizedWhileTheGridIsHeldIsSizedWhenTheHoldEnds() {
        // The system keyboard holds the grid while the window resizes; the widget's cell is laid
        // out at its new height meanwhile. A size discarded at the end of the hold leaves the
        // shell's rows those of the old cell, and the rows below the new one, the prompt's among
        // them, are cut off.
        TerminalSession shell = terminal();
        TerminalPaneController.Window window = mController.openHostedFloat(shell, HostedOwner.terminalWidget(WIDGET_ID));
        mController.attachHostedFloat(window, mSlot);
        idle();
        TerminalView view = mController.getViewForSession(shell);
        int[] sized = {0};
        view.setSizeUpdateObserverForTests(v -> sized[0]++);

        mController.beginHostSurfaceResize();
        ViewGroup.LayoutParams cellParams = mCell.getLayoutParams();
        cellParams.height = CELL_HEIGHT / 2;
        mCell.setLayoutParams(cellParams);
        idle();
        assertTrue("laid out in the shorter cell: " + view.getHeight(),
            view.getHeight() > 0 && view.getHeight() <= CELL_HEIGHT / 2);
        assertEquals("held while the grid is held", 0, sized[0]);

        mController.finishHostSurfaceResizeKeepingBottom();
        idle();
        assertTrue("the widget's shell is sized once the hold ends", sized[0] > 0);
    }

    @Test
    public void theHostResizeLeaseNestsAndTheLastFinishResumesThePane() {
        TerminalSession shell = terminal();
        TerminalPaneController.Window window = mController.openHostedFloat(shell, HostedOwner.terminalWidget(WIDGET_ID));
        mController.attachHostedFloat(window, mSlot);
        idle();
        TerminalView view = mController.getViewForSession(shell);

        mController.beginHostSurfaceResize();
        mController.beginHostSurfaceResize();
        assertTrue(org.robolectric.util.ReflectionHelpers.<Boolean>getField(view, "mTerminalSizeUpdatesPaused"));

        mController.finishHostSurfaceResizeKeepingBottom();
        assertTrue("the inner owner's finish must not resume the pane",
            org.robolectric.util.ReflectionHelpers.<Boolean>getField(view, "mTerminalSizeUpdatesPaused"));
        mController.finishHostSurfaceResizeKeepingBottom();
        assertFalse(org.robolectric.util.ReflectionHelpers.<Boolean>getField(view, "mTerminalSizeUpdatesPaused"));

        // A finish with no lease out is ignored, and does not leave the depth negative.
        mController.finishHostSurfaceResizeKeepingBottom();
        mController.beginHostSurfaceResize();
        assertTrue(org.robolectric.util.ReflectionHelpers.<Boolean>getField(view, "mTerminalSizeUpdatesPaused"));
        mController.finishHostSurfaceResizeKeepingBottom();
        assertFalse(org.robolectric.util.ReflectionHelpers.<Boolean>getField(view, "mTerminalSizeUpdatesPaused"));
    }

    @Test
    public void aFloatMadeWhileTheHostResizeLeaseIsOutStartsPausedAndResumesAtTheFinish() {
        mController.beginHostSurfaceResize();
        TerminalSession shell = terminal();
        TerminalPaneController.Window window = mController.openHostedFloat(shell, HostedOwner.terminalWidget(WIDGET_ID));
        mController.attachHostedFloat(window, mSlot);
        idle();
        TerminalView view = mController.getViewForSession(shell);
        assertTrue("a pane made under the lease starts held",
            org.robolectric.util.ReflectionHelpers.<Boolean>getField(view, "mTerminalSizeUpdatesPaused"));

        mController.finishHostSurfaceResizeKeepingBottom();
        assertFalse("the finish resumes it",
            org.robolectric.util.ReflectionHelpers.<Boolean>getField(view, "mTerminalSizeUpdatesPaused"));
    }

    @Test
    public void itsShellEndingLeavesTheWidgetStandingAndSaysWhichWidget() {
        TerminalSession shell = terminal();
        TerminalPaneController.Window window = mController.openHostedFloat(shell, HostedOwner.terminalWidget(WIDGET_ID));
        mController.attachHostedFloat(window, mSlot);
        mController.focusSession(shell);

        assertEquals(TerminalPaneController.FINISHED_PANE, mController.onSessionFinished(shell));
        assertEquals(WIDGET_ID, mHost.endedWidget);
        assertNull(mController.windowOf(shell));
        assertNull(mController.hostedFloatFor(HostedOwner.terminalWidget(WIDGET_ID)));
        assertNull(mController.focusedHomeFloat());
        assertEquals("nothing left in the widget", 0, mSlot.paneFrame.getChildCount());
        assertEquals("and no Home float came or went", 0, mHost.floatsChanged);
    }

    /** Pong, 12-24: typing `exit` filled the pane with static, which is for a shell something killed. */
    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void aShellLeftWithExitSwitchesItsPaneOffBeforeItGoes() throws Exception {
        ViewGroup page = (ViewGroup) mGrid.getParent();
        page.addView(org.robolectric.util.ReflectionHelpers.<FrameLayout>getField(mController, "mHostView"));
        mController.setRetroEffectPreference("crt");
        TerminalSession shell = terminal();
        mController.attachHostedFloat(mController.openHostedFloat(shell, HostedOwner.workspacePane(1)), mSlot);
        FakeTerminalHost host = new FakeTerminalHost(context(), FakeTerminalHost.testProperties()) {
            @Override public TerminalPaneController paneController() { return mController; }
        };
        com.termux.shared.termux.shell.TermuxShellManager.init(context());
        host.service = Robolectric.buildService(com.termux.app.TermuxService.class).create().get();
        org.robolectric.util.ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class,
            "setDurationScale", org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class, 1f));
        try {
            new TermuxTerminalSessionActivityClient(context(), host).onSessionFinished(shell);

            assertEquals(PaneScreenEvent.Kind.POWER_OFF, playingOn(shell));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(
                java.time.Duration.ofMillis(PaneScreenEvent.Kind.POWER_OFF.durationMs));
            assertNull("and then it goes", mController.windowOf(shell));
        } finally {
            org.robolectric.util.ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class,
                "setDurationScale", org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class, 0f));
        }
    }

    /** A shell closed as the theme changed ended after the rebuild, and its old activity closed the new one. */
    @Test
    public void aShellThatEndsAfterItsActivityClosesNoActivity() throws Exception {
        FakeTerminalHost host = new FakeTerminalHost(context(), FakeTerminalHost.testProperties()) {
            @Override public boolean isHostAlive() { return false; }
        };

        new TermuxTerminalSessionActivityClient(context(), host).onSessionFinished(terminal());

        assertFalse(host.calls.contains("finishActivityIfNotFinishing"));
    }

    /** The screen event playing on {@code shell}'s pane, or null. */
    @Nullable
    private PaneScreenEvent.Kind playingOn(@NonNull TerminalSession shell) {
        java.util.Map<TerminalSession, PaneContentFrame> frames =
            org.robolectric.util.ReflectionHelpers.getField(mController, "mPaneFrames");
        Object effect = org.robolectric.util.ReflectionHelpers.getField(frames.get(shell), "mRetroEffect");
        PaneScreenEvent.Slot slot = org.robolectric.util.ReflectionHelpers.getField(effect, "mEvent");
        PaneScreenEvent live = slot.live(android.os.SystemClock.uptimeMillis());
        return live == null ? null : live.kind;
    }

    @Test
    public void aWorkspacePanesShellEndingReportsItsPaneOwner() {
        TerminalSession shell = terminal();
        HostedOwner owner = HostedOwner.workspacePane(1);
        TerminalPaneController.Window window = mController.openHostedFloat(shell, owner);
        mController.attachHostedFloat(window, mSlot);
        mController.focusSession(shell);

        assertEquals(TerminalPaneController.FINISHED_PANE, mController.onSessionFinished(shell));
        assertEquals(owner, mHost.endedOwner);
        assertEquals("no widget was reported", Integer.MIN_VALUE, mHost.endedWidget);
        assertNull(mController.hostedFloatFor(owner));
    }

    @Test
    public void removingItsWindowEndsItWithNoFloatsAnnounced() {
        TerminalSession shell = terminal();
        TerminalPaneController.Window window = mController.openHostedFloat(shell, HostedOwner.terminalWidget(WIDGET_ID));
        mController.attachHostedFloat(window, mSlot);

        assertEquals(java.util.Collections.singletonList(shell), mController.removeWindow(window));
        assertTrue(mController.hostedFloats().isEmpty());
        assertEquals(0, mSlot.paneFrame.getChildCount());
        assertEquals(0, mHost.floatsChanged);
        assertEquals("ended by its widget's removal, not on its own", Integer.MIN_VALUE,
            mHost.endedWidget);
    }

    @Test
    public void theLiftIsTheCursorRowsOvershootCappedAtTheCeiling() {
        assertEquals("keyboard down", 0, HomeFloatPolicy.hostedLiftPx(false, 900, 600, 500, 100));
        assertEquals("no keyboard top", 0, HomeFloatPolicy.hostedLiftPx(true, 900, -1, 500, 100));
        assertEquals("the row clears it already", 0,
            HomeFloatPolicy.hostedLiftPx(true, 580, 600, 500, 100));
        assertEquals("the row's overshoot", 120, HomeFloatPolicy.hostedLiftPx(true, 720, 600, 500, 100));
        assertEquals("capped at the ceiling", 400, HomeFloatPolicy.hostedLiftPx(true, 1100, 600, 500, 100));
        assertEquals("a widget at the ceiling stays", 0,
            HomeFloatPolicy.hostedLiftPx(true, 900, 600, 100, 100));
    }

    @Test
    public void theGroundIsThePalettesBackgroundAtTheCardsOpacity() {
        assertEquals(0xFF102030, HomeFloatPolicy.hostedGround(0xFF102030, 255));
        assertEquals(0x80102030, HomeFloatPolicy.hostedGround(0x00102030, 128));
        assertEquals("clamped", 0xFF102030, HomeFloatPolicy.hostedGround(0x40102030, 300));
        assertEquals(0x00102030, HomeFloatPolicy.hostedGround(0xFF102030, -5));
    }

    // --- helpers ---

    /**
     * A tap on the float layer over {@code target}, at a point inside it: the press goes down on
     * the layer and its lift reaches it through the pane. The layer holds no float, so it reports
     * the tap as beside them, by its raw point: the event is made at the screen point, which is
     * what a fresh event reports as raw.
     */
    private void pressLayerAt(@NonNull View target, int dx, int dy) {
        int[] at = new int[2];
        target.getLocationOnScreen(at);
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN,
            at[0] + dx, at[1] + dy, 0);
        mLayer.dispatchTouchEvent(down);
        down.recycle();
        MotionEvent up = MotionEvent.obtain(now, now + 10, MotionEvent.ACTION_UP,
            at[0] + dx, at[1] + dy, 0);
        mLayer.onPaneTouch(up);
        up.recycle();
    }

    private static int onScreen(@NonNull View view) {
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        return at[1];
    }

    private static boolean holdsShell(@NonNull View view, @Nullable TerminalSession shell) {
        if (view instanceof TerminalView) return ((TerminalView) view).getCurrentSession() == shell;
        if (!(view instanceof ViewGroup)) return false;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++)
            if (holdsShell(group.getChildAt(i), shell)) return true;
        return false;
    }

    /** A slide holds the cursor as it is: a blinker started meanwhile still shows its cursor at once. */
    @Test
    public void aBlinkerStartedInASlideShowsTheCursor() {
        TerminalView view = new TerminalView(FakeTerminalHost.testContext(), null);
        view.setTerminalViewClient(new com.termux.shared.termux.terminal.TermuxTerminalViewClientBase());
        view.mEmulator = new TerminalEmulator(new SilentOutput(), false, 40, 10, 10, 20, 100, null);
        view.setTerminalCursorBlinkerRate(500);
        view.mEmulator.setCursorBlinkState(false);
        view.holdBlink(true);

        view.setTerminalCursorBlinkerState(true);

        assertTrue(view.mEmulator.shouldCursorBeVisible());
        view.setTerminalCursorBlinkerState(false);
    }

    /** A Workspace attaches its panes at every pass; only one with something new to show is drawn. */
    @Test
    public void aPaneAttachedWhereItStandsIsDrawnAgainOnlyForOutputItMissed() {
        TerminalSession shell = terminal();
        TerminalPaneController.Window window =
            mController.openHostedFloat(shell, HostedOwner.workspacePane(1));
        mController.attachHostedFloat(window, mSlot);
        TerminalView view = mController.getViewForSession(shell);
        view.mEmulator = new TerminalEmulator(new SilentOutput(), false, 40, 10, 10, 20, 100, null);
        idle();

        Shadows.shadowOf(view).clearWasInvalidated();
        mController.attachHostedFloat(window, mSlot);
        assertFalse("nothing new", Shadows.shadowOf(view).wasInvalidated());

        view.noteScreenMissed();
        mController.attachHostedFloat(window, mSlot);
        assertTrue("output came while it was out of sight", Shadows.shadowOf(view).wasInvalidated());

        Shadows.shadowOf(view).clearWasInvalidated();
        mController.detachHostedFloat(window, mSlot);
        mController.attachHostedFloat(window, mSlot);
        assertTrue("it came back", Shadows.shadowOf(view).wasInvalidated());
    }

    /**
     * Pong 12-23: the next Workspace waits laid out past the edge of the one in front, under the
     * Dock, and every press on the Dock tipped its terminal.
     */
    @Test
    public void aPressTipsOnlyAPaneThatShowsUnderTheFinger() {
        mController.setSurfaceStyle(new PaneRimBorderTest.Style(false));
        mController.attachHostedFloat(mController.openHostedFloat(terminal(),
            HostedOwner.workspacePane(1)), mSlot);
        idle();
        View pane = mSlot.paneFrame.findViewById(R.id.terminal_pane_glass);
        while (!(pane instanceof PaneContentFrame)) pane = (View) pane.getParent();
        int[] at = new int[2];

        mCell.setTranslationY(-CELL_TOP);
        pane.getLocationOnScreen(at);
        press(at[0] + 10f, at[1] + 10f);
        assertTrue("in sight it tips", pane.getRotationY() != 0f);
        mController.cancelPaneGlassTouch();
        idleFor(1500);

        mCell.setTranslationY(SCREEN_HEIGHT);
        pane.getLocationOnScreen(at);
        press(at[0] + 10f, at[1] + 10f);
        assertEquals("past the page's edge it does not", 0f, pane.getRotationY(), 0f);
    }

    private void press(float x, float y) {
        MotionEvent down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, x, y, 0);
        mController.dispatchPaneGlassTouch(down, false);
        down.recycle();
        idleFor(200);
    }

    private static void idleFor(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static Context context() {
        return RuntimeEnvironment.getApplication();
    }

    @NonNull
    private static TerminalSession terminal() {
        return new TerminalSession("/bin/sh", "/", new String[0], new String[0], 2000, null);
    }

    /** The text is held to read on what the window shows: its ground, over what lies behind it where that shows. */
    @Test
    public void aTerminalIsToldWhatItsTextStandsOnAsItsWindowPutsOnItsGround() {
        TerminalSession shell = terminal();
        mSlot.alpha = 128;
        mSlot.behind = 0xFFF0EEE6;
        mController.attachHostedFloat(mController.openHostedFloat(shell, HostedOwner.workspacePane(1)), mSlot);
        TerminalView view = mController.getViewForSession(shell);
        int ground = 128 << 24 | com.termux.terminal.TerminalColors.COLOR_SCHEME
            .mDefaultColors[com.termux.terminal.TextStyle.COLOR_INDEX_BACKGROUND] & 0xFFFFFF;
        assertEquals(com.termux.view.ContrastFloor.composite(ground, 0xFFF0EEE6), view.contrastBackdrop());

        mSlot.behind = 0xFF14181C;
        mController.layGroundsAgain();
        assertEquals("another wallpaper", com.termux.view.ContrastFloor.composite(ground, 0xFF14181C),
            view.contrastBackdrop());

        mSlot.behind = 0;
        mController.layGroundsAgain();
        assertEquals("nothing known behind it: the palette's own background", 0, view.contrastBackdrop());

        mSlot.alpha = 255;
        mController.layGroundsAgain();
        assertEquals("a whole ground", ground | 0xFF000000, view.contrastBackdrop());
    }

    /** A widget's slot: its pane frame, and the cell the grid lays it out in. */
    private static final class Slot implements HostedFloatSlot {
        final FrameLayout paneFrame;
        final View cell;
        /** Its own screen effect; null for a slot that has none of its own. */
        @Nullable PaneRetroStyle effect;
        /** A tile of a Workspace. */
        boolean tiled;
        int alpha = 255;
        /** What lies behind its ground; 0 while nothing is known of it. */
        int behind;

        Slot(@NonNull FrameLayout paneFrame, @NonNull View cell) {
            this.paneFrame = paneFrame;
            this.cell = cell;
        }

        @Override @NonNull public FrameLayout paneFrame() { return paneFrame; }
        @Override @NonNull public View liftTarget() { return cell; }
        @Override public boolean tiled() { return tiled; }
        @Override @Nullable public PaneRetroStyle ownScreenEffect() { return effect; }
        @Override public float cornerRadiusPx() { return 24f; }
        @Override public int groundAlpha() { return alpha; }
        @Override public int behindGround(int foreground) { return behind; }
    }

    private static final class RecordingHost implements TerminalPaneController.Host {
        int focusReleased;
        int tapsBeside;
        int floatsChanged;
        int endedWidget = Integer.MIN_VALUE;
        @Nullable HostedOwner endedOwner;
        @Nullable TerminalSession stampedSession;
        int stampedSize;

        @Override public void configurePaneView(TerminalView view) {}
        @Override public void configureAttachedPaneView(TerminalView view, TerminalSession session,
                                                        int pinnedFontSize) {
            stampedSession = session;
            stampedSize = pinnedFontSize;
        }
        @Override public void onActivePaneChanged() {}
        @Override public void onTerminalFocusGivenUp(
            com.termux.app.terminal.TerminalFocus.Change change) {
            if (com.termux.app.terminal.inappkeyboard.KeyboardOwner.eventFor(change.cause)
                == com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event.HOME_TERMINAL_PUT_AWAY)
                focusReleased++;
        }
        @Override public void onTapBesideHomeFloats() { tapsBeside++; }
        @Override public void onHostedFloatEnded(HostedOwner owner) {
            endedOwner = owner;
            if (owner.isTerminalWidget()) endedWidget = owner.widgetKey();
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
