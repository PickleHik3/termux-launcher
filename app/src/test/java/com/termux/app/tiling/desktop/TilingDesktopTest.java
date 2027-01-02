package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.graphics.Canvas;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.BareGround;
import com.termux.app.terminal.PaneRequest;
import com.termux.app.terminal.TerminalPaneController;
import com.termux.app.tiling.HomePlacePolicy;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.SavedWorkspace;
import com.termux.app.tiling.SavedWorkspaceStore;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.TilingDesktopStore;
import com.termux.app.terminal.HostedOwner;
import com.termux.app.tiling.PaneOutcome;
import com.termux.app.tiling.SplitOutcome;
import com.termux.app.tiling.TilingInput;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TileGroup;
import com.termux.app.tiling.TilingWorkspace;
import com.termux.app.tiling.PaneKind;
import com.termux.app.tiling.PaneSpec;
import com.termux.app.tiling.Windows;
import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The tiling tracer end to end (#418) with a real pane controller and real views: Home first with
 * Workspace 1's terminal ready below it, moves between places and panes, a new terminal as the
 * column after the focused one, and a restart that brings every pane back with its shell.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// A phone: the 1000 px view is 500 dp, one window wide (ADR 0048's wide views start at two 480 dp windows).
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "xhdpi")
public class TilingDesktopTest {

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private Activity activity;
    private FrameLayout root;
    private FakeHost host;
    private SilentPaneHost paneHost;
    private TilingDesktopStore store;
    private final List<TilingDesktop> started = new ArrayList<>();

    @Before public void setUp() {
        android.provider.Settings.Global.putFloat(
            org.robolectric.RuntimeEnvironment.getApplication().getContentResolver(),
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new FrameLayout(activity);
        // Live pane residency's budgets at pong's tier (12 GiB), whatever the test JVM reports.
        com.termux.app.chrome.LiveBlurSwitch.setRamForTest(12L * 1024L * 1024L * 1024L, false);
        activity.setContentView(root);
        host = new FakeHost();
        store = new TilingDesktopStore(new File(folder.getRoot(), "tiling.json"));
        TilingDesktop.forgetProcessCopy();
    }

    @After public void tearDown() {
        SavedWorkspaces.forgetProcessState();
        for (TilingDesktop desktop : started) desktop.onDestroy();
        TilingDesktop.forgetProcessCopy();
    }

    /**
     * A Terminal widget is a built-in widget, keyed from -1 downward. Its terminal tapped on Home
     * keeps the focus and the keyboard when the room changes under the rising keyboard: the
     * desktop once read the widget's float as its own Home window (pane 1 and the first widget
     * were both hosted as -1), found no pane of its own focused and handed the focus back to
     * Home, putting the keyboard down a moment after the tap raised it. A terminal's owner says
     * which it is, so the widget's float is never a Workspace pane's.
     */
    @Test public void aTerminalWidgetsTerminalKeepsTheFocusWhenTheRoomChanges() {
        TilingDesktop desktop = start();
        TerminalPaneController.Window workspaceOnes =
            host.panes.hostedFloatFor(HostedOwner.workspacePane(1));
        assertNotNull(workspaceOnes);
        int firstBuiltinWidgetId = -1;

        TerminalPaneController.Window widget =
            host.panes.openHostedFloat(newShell(), HostedOwner.terminalWidget(firstBuiltinWidgetId));
        assertNotSame("the widget has a float of its own", workspaceOnes, widget);
        FrameLayout cell = new FrameLayout(activity);
        root.addView(cell, new FrameLayout.LayoutParams(1000, 600));
        host.panes.attachHostedFloat(widget, new WidgetSlot(cell));
        host.panes.focusHomeFloat(widget, com.termux.app.terminal.TerminalFocus.Cause.TAP);
        idle();
        assertSame(widget, host.panes.focusedHomeFloat());

        desktop.onRoomChanged();
        idle();

        assertSame("the tapped widget keeps the keyboard", widget, host.panes.focusedHomeFloat());
        assertSame(workspaceOnes, host.panes.hostedFloatFor(HostedOwner.workspacePane(1)));
        assertSame(widget, host.panes.hostedFloatFor(HostedOwner.terminalWidget(firstBuiltinWidgetId)));
    }

    /** What a picture leaves out of every pane, the ones out of sight too, but of a terminal that may be read. */
    @Test public void everyPanesContentIsKnownButOfTheTerminalsThatMayBeRead() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.stack().focusedPaneId();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertEquals(3, desktop.contentsBut(shell -> false).size());
        assertEquals(0, desktop.contentsBut(shell -> true).size());
        com.termux.terminal.TerminalSession one = host.panes.hostedFloatFor(HostedOwner.workspacePane(first)).shell();
        assertNotNull(one);
        List<View> others = desktop.contentsBut(shell -> shell == one);
        assertEquals(2, others.size());
        desktop.goTo(com.termux.app.tiling.Place.home(0));
        idle();
        assertEquals("from Home as well", 3, desktop.contentsBut(shell -> false).size());
    }

    /** A look at another Workspace, or at Home, leaves "the Workspace you were last in" and the Home page as they were. */
    @Test public void aLookElsewhereLeavesNothingBehind() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        startWorkspace(desktop);
        idle();
        desktop.goTo(com.termux.app.tiling.Place.workspace(1));
        idle();
        int[] walls = new int[1];
        Runnable back = desktop.stand(() -> walls[0]++);
        com.termux.app.window.AtOnce.run(() -> desktop.unseen(() -> desktop.goTo(com.termux.app.tiling.Place.workspace(2))));
        assertEquals(com.termux.app.tiling.Place.workspace(2), desktop.front());
        assertEquals("the place itself counts it as visited", 2, desktop.lastWorkspace());
        com.termux.app.window.AtOnce.run(() -> desktop.unseen(back));
        assertEquals(com.termux.app.tiling.Place.workspace(1), desktop.front());
        assertEquals(1, desktop.lastWorkspace());
        assertEquals(1, walls[0]);

        desktop.goTo(com.termux.app.tiling.Place.home(0));
        idle();
        int page = desktop.stack().homePage();
        Runnable home = desktop.stand(() -> walls[0]++);
        com.termux.app.window.AtOnce.run(() -> {
            desktop.unseen(() -> desktop.goTo(com.termux.app.tiling.Place.workspace(2)));
            desktop.unseen(home);
        });
        assertTrue(desktop.front().isHome());
        assertEquals("going to the Workspaces still leads to the first", 1, desktop.lastWorkspace());
        assertEquals(page, desktop.stack().homePage());
    }

    /**
     * The seam the widget bug came through: a render re-decided focus from the stack's own record.
     * The stack names pane 1 and its float is on screen, so every render found "pane 1 should
     * hold focus" and took it from the terminal tapped since. A render is no news: the terminal
     * focused by a tap keeps it through a room change and a render, and the pane the stack newly
     * names (navigation) still takes it.
     */
    @Test public void aRenderNeverTakesFocusFromATerminalFocusedByATap() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TerminalPaneController.Window paneOne =
            host.panes.hostedFloatFor(HostedOwner.workspacePane(1));
        assertSame(paneOne, host.panes.focusedHomeFloat());
        TerminalPaneController.Window widget =
            host.panes.openHostedFloat(newShell(), HostedOwner.terminalWidget(-1));
        FrameLayout cell = new FrameLayout(activity);
        root.addView(cell, new FrameLayout.LayoutParams(1000, 600));
        host.panes.attachHostedFloat(widget, new WidgetSlot(cell));
        host.panes.focusHomeFloat(widget, com.termux.app.terminal.TerminalFocus.Cause.TAP);
        idle();
        assertSame(widget, host.panes.focusedHomeFloat());

        desktop.onRoomChanged();
        idle();
        desktop.onRoomChanged();
        idle();

        assertSame("the room changed twice; the tapped terminal keeps focus", widget,
            host.panes.focusedHomeFloat());

        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        long fresh = desktop.stack().focusedPaneId();
        assertNotEquals(1L, fresh);
        assertSame("a pane the stack newly names takes focus", host.panes.hostedFloatFor(
            HostedOwner.workspacePane(fresh)), host.panes.focusedHomeFloat());
    }

    /** Workspace 1's pane focused, then a Terminal widget tapped: the widget has the focus. */
    @NonNull
    private TerminalPaneController.Window focusAWidgetOverPaneOne(@NonNull TilingDesktop desktop) {
        desktop.run(TilingInput.Command.DOWN);
        idle();
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(1)),
            host.panes.focusedHomeFloat());
        TerminalPaneController.Window widget =
            host.panes.openHostedFloat(newShell(), HostedOwner.terminalWidget(-1));
        FrameLayout cell = new FrameLayout(activity);
        root.addView(cell, new FrameLayout.LayoutParams(1000, 600));
        host.panes.attachHostedFloat(widget, new WidgetSlot(cell));
        host.panes.focusHomeFloat(widget, com.termux.app.terminal.TerminalFocus.Cause.TAP);
        idle();
        assertSame(widget, host.panes.focusedHomeFloat());
        return widget;
    }

    @Test public void aReleaseLetsTheStacksPaneTakeFocusAtTheNextRender() {
        TilingDesktop desktop = start();
        focusAWidgetOverPaneOne(desktop);

        host.panes.releaseHomeFloatFocus(com.termux.app.terminal.TerminalFocus.Cause.LEFT_SLOT);
        idle();
        desktop.onRoomChanged();
        idle();

        assertSame("with no terminal focused, the pane the stack names takes focus again",
            host.panes.hostedFloatFor(HostedOwner.workspacePane(1)), host.panes.focusedHomeFloat());
    }

    @Test public void onlyATouchThatMovedFocusToAnotherPaneIsTold() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long other = desktop.stack().focusedPaneId();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertNotEquals(other, desktop.stack().focusedPaneId());

        desktop.onPanePressed(other, 100L);
        idle();
        assertEquals(other, desktop.stack().focusedPaneId());
        assertTrue("the press that switched panes", desktop.touchMovedFocus(100L));

        desktop.onPanePressed(other, 300L);
        idle();
        assertFalse("a press on the pane already focused", desktop.touchMovedFocus(300L));
        assertFalse(desktop.touchMovedFocus(TilingDesktop.NO_TOUCH));
    }

    @Test public void aPressOnTheFocusedPaneTakesFocusBackFromATappedWidget() {
        TilingDesktop desktop = start();
        focusAWidgetOverPaneOne(desktop);
        assertEquals(1L, desktop.stack().focusedPaneId());

        desktop.onPanePressed(1, TilingDesktop.NO_TOUCH);
        idle();

        assertSame("a press on the pane the stack already names takes focus back",
            host.panes.hostedFloatFor(HostedOwner.workspacePane(1)), host.panes.focusedHomeFloat());
    }

    /** A Terminal widget's cell: the pane fills it, and it is what rises over the keyboard. */
    private static final class WidgetSlot implements com.termux.app.terminal.HostedFloatSlot {
        private final FrameLayout cell;

        WidgetSlot(@NonNull FrameLayout cell) { this.cell = cell; }

        @Override @NonNull public FrameLayout paneFrame() { return cell; }
        @Override @NonNull public View liftTarget() { return cell; }
        @Override public float cornerRadiusPx() { return 24f; }
        @Override public int groundAlpha() { return 255; }
    }

    @Test public void theFirstStartIsHomeWithWorkspaceOnesTerminalReadyBelow() {
        TilingDesktop desktop = start();

        assertFalse(desktop.isWorkspaceInFront());
        assertEquals(Place.home(0), desktop.stack().current());
        assertEquals(1, desktop.stack().workspace(1).panes().size());
        assertTrue("an empty Workspace waits below", desktop.stack().workspace(2).isEmpty());
        assertEquals("Workspace 1 is Home's neighbour, so its shell is ready", 1, host.created.size());
        assertNotNull(host.panes.hostedFloatFor(HostedOwner.workspacePane(1)));
        assertNull("Home keeps the keyboard", host.panes.focusedHomeFloat());
        assertEquals("nothing of it shows on Home", View.INVISIBLE, desktop.view().getVisibility());
    }

    @Test public void downIsWorkspaceOneWhoseTerminalTakesTheKeyboard() {
        TilingDesktop desktop = start();

        desktop.run(TilingInput.Command.DOWN);
        idle();

        assertTrue(desktop.isWorkspaceInFront());
        assertEquals(Place.workspace(1), desktop.stack().current());
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(1)), host.panes.focusedHomeFloat());
        assertEquals(View.VISIBLE, desktop.view().getVisibility());
        assertTrue("its shell is drawn", shown(desktop.view(), host.created.get(0)));
    }

    @Test public void upFromWorkspaceOneIsHomeAndTheKeyboardGoesBack() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();

        desktop.run(TilingInput.Command.UP);
        idle();

        assertFalse(desktop.isWorkspaceInFront());
        assertNull(host.panes.focusedHomeFloat());
        assertEquals(View.INVISIBLE, desktop.view().getVisibility());
    }

    @Test public void aWorkspaceHasNoGroundOfItsOwnAndHomeLeavesAsItComesIn() {
        TilingDesktop desktop = start();
        assertFalse("Home stands at rest", host.homeAway);
        assertEquals(0f, host.homeTravel, 0f);

        desktop.run(TilingInput.Command.DOWN);
        idle();

        android.graphics.drawable.Drawable ground = ((TilingDesktopView) desktop.view()).pageAt(1).getBackground();
        assertTrue("the wallpaper shows between and around the windows", ground == null
            || (ground instanceof android.graphics.drawable.ColorDrawable
                && ((android.graphics.drawable.ColorDrawable) ground).getAlpha() == 0));
        assertTrue("Home is wholly away behind a Workspace", host.homeAway);

        desktop.run(TilingInput.Command.UP);
        idle();

        assertFalse(host.homeAway);
        assertEquals(0f, host.homeTravel, 0f);
    }

    /** Round 4: Home's Terminal on the bar opened a Workspace a tap; it goes to the terminal that is open. */
    @Test public void fromHomeTheTerminalGoesToTheOneOpenAndOpensNothing() {
        TilingDesktop desktop = start();
        int panes = desktop.stack().workspace(1).panes().size();
        int workspaces = desktop.stack().workspaceCount();

        assertTrue(desktop.hasTerminal());
        assertTrue(desktop.showTerminal());
        idle();
        assertTrue(desktop.showTerminal());
        idle();

        assertEquals(Place.workspace(1), desktop.stack().current());
        assertEquals(panes, desktop.stack().workspace(1).panes().size());
        assertEquals(workspaces, desktop.stack().workspaceCount());
    }

    @Test public void aNewTerminalSplitsTheFocusedPaneAlongItsLongerSide() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.UP);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();

        assertEquals(3, desktop.stack().workspace(1).groups().size());
        assertEquals(3, desktop.stack().focusedPaneId());
        assertEquals(3, host.created.size());
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(3)), host.panes.focusedHomeFloat());
        // ADR 0050: the top pane had focus, so it is the one that splits (this room's top half
        // is taller than wide: one over the other); the bottom one keeps its half.
        int[] top = bounds(frame(desktop, 1));
        int[] added = bounds(frame(desktop, 3));
        int[] bottom = bounds(frame(desktop, 2));
        assertEquals(top[0], added[0]);
        assertEquals(top[2], added[2]);
        assertTrue(top[1] + top[3] <= added[1]);
        assertTrue(added[1] + added[3] <= bottom[1]);
        assertEquals(top[3] + added[3], bottom[3], 16);
    }

    // ---- round 3: adding, splitting, resizing and moving panes -------------------------------------

    @Test public void theFourthPaneOpensANewWindowToTheRightAndTheViewMovesToIt() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();

        int[] first = bounds(frame(desktop, 1));
        int[] fourth = bounds(frame(desktop, 4));
        assertTrue("to the right of the first bay", fourth[0] > first[0] + first[2]);
        assertEquals("alone, it fills its bay", first[2], fourth[2]);
        assertEquals("the view rests on the new bay", -fourth[0], ((View) frame(desktop, 4).getParent()).getTranslationX(), 1f);
        assertEquals(4, desktop.frontFocusedPaneId());
    }

    @Test public void leaderShiftEnterOpensAFullScreenPaneRightOfTheOneInFront() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();

        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_WINDOW_NEW));
        idle();

        assertEquals(3, desktop.stack().focusedPaneId());
        int[] first = bounds(frame(desktop, 1));
        int[] added = bounds(frame(desktop, 3));
        assertTrue("to the right of the first bay", added[0] > first[0] + first[2]);
        assertEquals("alone, it fills its bay", first[2], added[2]);
        assertTrue("full height", added[3] > first[3]);
    }

    @Test public void theWelcomePlaysInAWindowsFirstTwoTerminals() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_WINDOW_NEW));
        idle();
        assertEquals("the first, its split, one more, a new window", List.of(true, true, false, true), host.welcomes);
    }

    @Test public void withPanesFoldedTheWelcomePlaysInANewWorkspaceOnly() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(foldingLook());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_WINDOW_NEW));
        idle();
        assertEquals(List.of(true, false, false), host.welcomes);
    }

    /** A saved Workspace opens with all its panes in place before any of their shells starts. */
    @Test public void theWelcomePlaysInTwoTerminalsOfAWindowThatOpensWithThree() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, null);
        for (int i = 0; i < 2; i++) stack.openIn(Place.workspace(1), PaneSpec.shell(null), false);
        store.save(TilingDesktopStore.encode(stack, new HashMap<>()));
        start().run(TilingInput.Command.DOWN);
        idle();
        assertEquals(List.of(true, true, false), host.welcomes);
    }

    @Test public void terminalsThatComeBackKeepTheWelcomeStill() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, null);
        stack.openIn(Place.workspace(1), PaneSpec.shell(null), false);
        Map<Long, String> shells = new HashMap<>();
        shells.put(1L, "ended-1");
        shells.put(2L, "ended-2");
        store.save(TilingDesktopStore.encode(stack, shells));
        start().run(TilingInput.Command.DOWN);
        idle();
        assertEquals(List.of(false, false), host.welcomes);
    }

    @Test public void withAutoTileOffANewTerminalIsAFullScreenWindowAndTheSwitchIsKept() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        assertTrue(desktop.isAutoTile(1));
        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_WORKSPACE_AUTO_TILE));
        assertFalse(desktop.isAutoTile(1));
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();

        int[] first = bounds(frame(desktop, 1));
        int[] added = bounds(frame(desktop, 2));
        assertTrue("to the right of the first bay", added[0] > first[0] + first[2]);
        assertEquals(first[2], added[2]);
        assertEquals(first[3], added[3]);
        assertTrue("the saved form keeps it",
            desktop.stack().toJson().toString().contains("\"autoTile\":false"));
        assertTrue(desktop.setAutoTile(1, true));
        assertFalse("no change, nothing to do", desktop.setAutoTile(1, true));
    }

    /** A solid look whose panes shorten above the keyboard (fold tabs off), as pong has it. */
    @NonNull private static PaneLook.Source shorteningLook() {
        return new PaneLook.Source() {
            @Override public int gapDp() { return 4; }
            @Override public int cornerDp() { return 4; }
            @Override public int glassOpacity() { return 100; }
            @Override public int glassBlurDp() { return 0; }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @NonNull @Override public com.termux.app.tiling.KeyboardFold.Mode keyboardMode() {
                return com.termux.app.tiling.KeyboardFold.Mode.SHORTEN;
            }
        };
    }

    /** The same solid look with Fold panes into tabs on. */
    @NonNull private static PaneLook.Source foldingLook() {
        PaneLook.Source solid = shorteningLook();
        return new PaneLook.Source() {
            @Override public int gapDp() { return solid.gapDp(); }
            @Override public int cornerDp() { return solid.cornerDp(); }
            @Override public int glassOpacity() { return solid.glassOpacity(); }
            @Override public int glassBlurDp() { return solid.glassBlurDp(); }
            @Override public boolean rimOn() { return solid.rimOn(); }
            @NonNull @Override public String rimColour() { return solid.rimColour(); }
            @Override public int unfocusedDimPercent() { return solid.unfocusedDimPercent(); }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @NonNull @Override public com.termux.app.tiling.KeyboardFold.Mode keyboardMode() {
                return com.termux.app.tiling.KeyboardFold.Mode.FOLD;
            }
        };
    }

    /**
     * Review of feat/fold-mode-capsules: folded, up focused the hidden pane above in the same window
     * and swapped the capsule. Up and down stay the Workspaces'.
     */
    @Test public void foldedUpGoesToThePlaceAboveNotToAHiddenPane() {
        TilingDesktop desktop = twoRows();
        assertEquals(2, desktop.stack().focusedPaneId());
        desktop.setPaneLook(foldingLook());
        idle();
        assertFalse("folded", desktop.frontFoldTabs().isEmpty());
        desktop.run(TilingInput.Command.UP);
        idle();
        assertNotEquals("up left Workspace 1", Place.workspace(1), desktop.stack().current());
        assertEquals("its focused pane is still the one in front",
            2L, desktop.stack().workspace(1).focusedPane().id());
    }

    /**
     * Review of feat/fold-mode-capsules: the capsules' room was the Workspaces' shared bottom. It is
     * a folded Workspace's own: its focused pane ends short of it and a one-pane Workspace keeps its
     * whole room.
     */
    @Test public void theCapsulesReserveShortensOnlyAFoldedWorkspacesFocusedPane() {
        TilingDesktop one = start();
        one.setPaneLook(foldingLook());
        idle();
        int lone = bounds(frame(one, 1))[3];
        one.setFoldReserve(new com.termux.app.tiling.KeyboardFold.Reserve(0f, 0f, 100f));
        idle();
        assertEquals("a lone pane keeps the whole room", lone, bounds(frame(one, 1))[3]);

        TilingDesktop two = twoRows();
        two.setPaneLook(foldingLook());
        idle();
        int folded = bounds(frame(two, 2))[3];
        two.setFoldReserve(new com.termux.app.tiling.KeyboardFold.Reserve(0f, 0f, 100f));
        idle();
        assertEquals("the folded pane ends short of the capsules", folded - 100, bounds(frame(two, 2))[3], 2);
    }

    /**
     * At 450 dpi the 8 dp air round the room is 22.5 px: the room stood 23 px in and its bare window
     * 22 back, so the window hung a px past the Workspaces' bottom and the wallpaper showed in a
     * dark line over the Dock.
     */
    @Test public void aBareWindowFillsTheScreenWhereTheAirIsHalfAPixel() {
        activity.getResources().getDisplayMetrics().density = 450f / 160f;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook(foldingLook()));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        int[] room = new int[2];
        int[] window = new int[2];
        desktop.view().getLocationOnScreen(room);
        View pane = frame(desktop, desktop.stack().focusedPaneId());
        pane.getLocationOnScreen(window);
        assertEquals("its left", room[0], window[0]);
        assertEquals("its top", room[1], window[1]);
        assertEquals("its right", room[0] + desktop.view().getWidth(), window[0] + pane.getWidth());
        assertEquals("its bottom", room[1] + desktop.view().getHeight(), window[1] + pane.getHeight());
    }

    /** The colour under a lone window starts where it ends: a swipe to the next Workspace took it off screen. */
    @Test public void aLoneWindowsBottomStaysWhereItRestsWhileItsWorkspaceSlides() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, null);
        stack.openIn(Place.workspace(2), PaneSpec.shell(null), false);
        stack.goTo(Place.home(1));
        store.save(TilingDesktopStore.encode(stack, new HashMap<>()));
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook(foldingLook()));
        assertTrue("none on Home", Float.isNaN(desktop.loneBottomOnScreen()));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        int[] room = new int[2];
        desktop.view().getLocationOnScreen(room);
        float rest = room[1] + desktop.view().getHeight();
        assertEquals(rest, desktop.loneBottomOnScreen(), 1f);

        com.termux.app.touch.ScreenDrag screen = desktop.screenDrag();
        assertTrue(screen.begin(false, 1));
        screen.follow(-600f, screen.commitPx());
        float[] outlines = new float[8 * TilingDesktopView.OUTLINE_STRIDE];
        desktop.windowOutlinesOnScreen(outlines);
        assertEquals("the window is on its way up", rest - 600f, outlines[3], 2f);
        assertEquals(rest, desktop.loneBottomOnScreen(), 1f);
    }

    /** The keyboard's first frame: the wallpaper showed between the cut window and the colour under it. */
    @Test public void aLoneWindowEndsWhereItsRoomDoesBeforeItIsLaidOutAgain() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook(foldingLook()));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        View view = desktop.view();
        int[] room = new int[2];
        view.getLocationOnScreen(room);
        view.setBottom(view.getTop() + 1200);
        assertTrue("the window is still tall", frame(desktop, desktop.stack().focusedPaneId()).getHeight() > 1200);
        assertEquals(room[1] + 1200, desktop.loneBottomOnScreen(), 1f);
        // Office emulator, 12-25: nor does the glass round it leave the wallpaper bare where the window was.
        float[] outlines = new float[8 * TilingDesktopView.OUTLINE_STRIDE];
        assertEquals(1, desktop.windowOutlinesOnScreen(outlines));
        assertEquals(room[1] + 1200, outlines[3], 1f);
    }

    /** Emulator, 12-29: between the app drawer and its keyboard the wallpaper stood bare where a cut window was. */
    @Test public void theTintIsWholeBelowWhereTheDrawerCutsTheWindows() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        View view = desktop.view();
        int[] room = new int[2];
        view.getLocationOnScreen(room);
        view.setClipBounds(new android.graphics.Rect(0, 0, view.getWidth(), 900));

        float[] outlines = new float[8 * TilingDesktopView.OUTLINE_STRIDE];
        assertEquals(1, desktop.windowOutlinesOnScreen(outlines));

        assertEquals(room[1] + 900, outlines[3], 1f);
    }

    /** Emulator, 12-28: sharp wallpaper flashed beside the Dock as the keyboard closed over a folded window. */
    @Test public void aLoneWindowsTintClosesUpToTheKeyboardOnItsWay() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook(foldingLook()));
        boolean[] up = {true};
        desktop.setKeyboardUp(() -> up[0]);
        desktop.run(TilingInput.Command.DOWN);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        idle();
        int[] room = new int[2];
        desktop.view().getLocationOnScreen(room);
        float[] outlines = new float[8 * TilingDesktopView.OUTLINE_STRIDE];

        up[0] = false;
        desktop.beginKeyboardMove(false, 800, 800);
        desktop.keyboardMoveFrame(0f);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 2000));
        idle();
        for (float fallen : new float[] {100f, 400f, 700f}) {
            desktop.keyboardMoveFrame(fallen);
            assertEquals("fallen " + fallen, 1, desktop.windowOutlinesOnScreen(outlines));
            assertEquals("fallen " + fallen, room[1] + 1200 + fallen, outlines[3], 1f);
            // So do the lines of a screen effect, which leave the window's own screen out.
            assertEquals("its screen, fallen " + fallen, 1, desktop.bareScreens(outlines));
            assertEquals("its screen, fallen " + fallen, room[1] + 1200 + fallen, outlines[3], 1f);
        }
        desktop.endKeyboardMove(false);
        idle();
        assertEquals(1, desktop.windowOutlinesOnScreen(outlines));
        assertEquals("landed", room[1] + 2000, outlines[3], 1f);
    }

    /**
     * 12-17: folded, a bare window's pane reaches down under the capsules, its grid kept above
     * them (the prompt never stands under them), and its band there shows a scrolled-back
     * transcript's lines below the screen, as the one under the top row shows those above it.
     */
    @Test public void aBarePaneFoldedAloneReachesUnderTheCapsulesItsGridAbove() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook(foldingLook()));
        // Two windows of one pane each: both bare.
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.focusPane(2);
        idle();
        assertFalse("folded", desktop.frontFoldTabs().isEmpty());
        long front = desktop.stack().focusedPaneId();
        TilingDesktopView.PaneFrame bare = frame(desktop, front);
        assertTrue("the other folded away", frame(desktop, front == 1 ? 2 : 1).hiddenByCover());
        int[] open = bounds(bare);
        assertEquals("no capsules' room, nothing under them", 0, bare.textBottomInsetPx());
        desktop.setFoldReserve(new com.termux.app.tiling.KeyboardFold.Reserve(0f, 0f, 100f));
        idle();
        int[] reserved = bounds(bare);
        assertTrue("bare: " + bare.glassWearsNoEdge() + " tab bar " + bare.hasTabBar(), bare.glassWearsNoEdge());
        assertEquals("it still reaches the room's bottom, under the capsules", open[1] + open[3],
            reserved[1] + reserved[3], 1);
        assertEquals("its grid stops above them", 100, bare.textBottomInsetPx());
    }

    /** Emulator, 12-26: a Float in focus took the capsules away and tiled every pane behind it. */
    @Test public void aFloatInFocusLeavesThePanesBehindItFolded() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook(foldingLook()));
        desktop.setFoldReserve(new com.termux.app.tiling.KeyboardFold.Reserve(0f, 0f, 100f));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        long front = desktop.stack().focusedPaneId();
        TilingDesktopView.PaneFrame behind = frame(desktop, front);
        int width = behind.getWidth();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        long floated = desktop.stack().focusedPaneId();
        desktop.run(TilingInput.Command.FLOAT);
        idle();
        assertEquals("the Float has the focus", floated, desktop.stack().focusedPaneId());
        assertEquals("the others keep their capsules", 3, desktop.frontFoldTabs().size());
        long lit = 0;
        for (com.termux.app.tiling.KeyboardFold.Tab tab : desktop.frontFoldTabs()) if (tab.focused) lit = tab.paneId;
        assertEquals("the pane focused last stands behind it", front, lit);
        assertEquals("at full width", width, frame(desktop, front).getWidth());
        assertNull("and whole", frame(desktop, front).getClipBounds());
    }

    /** Folded behind another, a terminal is told it is out of sight, through a sideways swipe that goes back too. */
    @Test public void aTerminalFoldedAwayIsOutOfSight() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook(foldingLook()));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long behind = desktop.stack().focusedPaneId();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        com.termux.view.TerminalView terminal = host.panes().getViewForSession(desktop.paneShell(behind));
        assertFalse(terminal.isPaneOnScreen());
        com.termux.app.touch.ScreenDrag screen = desktop.screenDrag();
        assertTrue(screen.begin(true, -1));
        screen.follow(40f, screen.commitPx());
        screen.cancel();
        idle();
        assertFalse("after a swipe that went back", terminal.isPaneOnScreen());
        desktop.focusPane(behind);
        idle();
        assertTrue("its turn came", terminal.isPaneOnScreen());
    }

    /** Beside a rail the title line lost the capsules' column twice: its menu pill stood a column's width short of its end. */
    @Test public void aFoldedPanesTitleLineReachesTheCapsulesColumn() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook(foldingLook()));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.setTitleLineBand(new android.graphics.Rect(0, 60, 1000, 100), 0f, false);
        idle();
        float[] pads = lineEnds(desktop, 0, 1000);
        for (boolean onLeft : new boolean[] {false, true}) {
            desktop.setFoldReserve(new com.termux.app.tiling.KeyboardFold.Reserve(onLeft ? 100f : 0f, onLeft ? 0f : 100f, 0f));
            int left = onLeft ? 110 : 0;
            int right = onLeft ? 1000 : 890;
            desktop.setTitleLineBand(new android.graphics.Rect(left, 60, right, 100), 0f, false);
            idle();
            assertArrayEquals("rail left " + onLeft, pads, lineEnds(desktop, left, right), 1f);
        }
    }

    /** How far in from a title line's ends the front pane's name starts and its menu pill ends. */
    private float[] lineEnds(TilingDesktop desktop, int left, int right) {
        TilingDesktopView.PaneFrame front = frame(desktop, desktop.stack().focusedPaneId());
        assertTrue("wears the line", front.inLine());
        int[] at = new int[2];
        front.getLocationInWindow(at);
        android.graphics.Rect name = new android.graphics.Rect();
        front.mTabBar.tabBounds(0, name);
        return new float[] {at[0] + name.left - left, right - at[0] - front.mTabBar.pillBox().right};
    }

    /**
     * The developer, 12-26: folded, every pane is its own full-width pane. New terminal still splits
     * the window behind the capsules, and each of its panes stood framed, short of them.
     */
    @Test public void aSplitPaneFoldedAloneIsAsBareAsALoneOne() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook(foldingLook()));
        desktop.setFoldReserve(new com.termux.app.tiling.KeyboardFold.Reserve(0f, 0f, 100f));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.run(TilingInput.Command.SPLIT);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        TilingDesktopView.PaneFrame lone = frame(desktop, desktop.stack().focusedPaneId());
        int width = lone.getWidth();
        int height = lone.getHeight();
        assertEquals("a window of two, and one of one", 3, desktop.frontFoldTabs().size());
        for (com.termux.app.tiling.KeyboardFold.Tab tab : new ArrayList<>(desktop.frontFoldTabs())) {
            desktop.focusPane(tab.paneId);
            idle();
            TilingDesktopView.PaneFrame front = frame(desktop, tab.paneId);
            assertTrue("no frame on " + tab.paneId, front.glassWearsNoEdge());
            assertEquals("as wide as a lone one", width, front.getWidth());
            assertEquals("and as tall, under the capsules", height, front.getHeight());
            assertNull("nothing of it cut", front.getClipBounds());
            assertEquals("its grid above them", 100, front.textBottomInsetPx());
            // All in one place, only the one in front is there to a finger and in the title line.
            TilingDesktopView.Page page = ((TilingDesktopView) desktop.view()).pageAt(1);
            List<TilingDesktopView.PaneFrame> lined = new ArrayList<>();
            page.linedFrames(lined);
            for (TilingDesktopView.PaneFrame named : lined) assertSame(front, named);
            for (com.termux.app.tiling.KeyboardFold.Tab other : desktop.frontFoldTabs())
                assertEquals("found: " + other.paneId, other.paneId == tab.paneId,
                    page.shows(other.paneId, 200f, 200f));
            // Each pane went back to its split size as another took its place: two programs redrew for a tap.
            for (com.termux.app.tiling.KeyboardFold.Tab other : desktop.frontFoldTabs()) {
                TilingDesktopView.PaneFrame behind = frame(desktop, other.paneId);
                assertEquals("shows: " + other.paneId, other.paneId != tab.paneId, behind.hiddenByCover());
                assertArrayEquals("its size waits for it: " + other.paneId, bounds(front), bounds(behind));
                // An empty clip alone left a bare one drawn whole over the pane in front (emulator, 12-26).
                if (behind != front) behind.draw(new Canvas(android.graphics.Bitmap.createBitmap(10, 10,
                    android.graphics.Bitmap.Config.ARGB_8888)) {
                    @Override public boolean isHardwareAccelerated() {
                        return true;
                    }

                    @Override public int save() {
                        throw new AssertionError("drawn behind the pane in front: " + other.paneId);
                    }
                });
                assertEquals("found by a screen reader: " + other.paneId, behind != front,
                    behind.getImportantForAccessibility() == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                assertEquals(100, behind.textBottomInsetPx());
            }
        }
    }

    /**
     * 12-17, pong: the capsules showed the wallpaper bare, the Dock beside them the Workspace's tint.
     * A pane folded into a capsule shows nothing, yet stood in the tint as a hole where its frame
     * lay, under the capsules: only what shows is a window the tint leaves out.
     */
    @Test public void aPaneFoldedIntoACapsuleIsNoHoleInTheWorkspacesTint() {
        TilingDesktop desktop = twoRows();
        desktop.setPaneLook(foldingLook());
        desktop.setFoldReserve(new com.termux.app.tiling.KeyboardFold.Reserve(0f, 0f, 100f));
        idle();
        assertTrue("pane 1 folded away", frame(desktop, 1).hiddenByCover());
        float[] outlines = new float[8 * TilingDesktopView.OUTLINE_STRIDE];
        int count = desktop.windowOutlinesOnScreen(outlines);
        int[] at = new int[2];
        TilingDesktopView.PaneFrame shown = frame(desktop, 2);
        shown.getLocationOnScreen(at);
        assertEquals("only the shown pane is a hole", 1, count);
        assertEquals("the hole ends where the shown pane does, above the capsules",
            at[1] + shown.getHeight(), outlines[3], 1f);
    }

    /**
     * Sideways the Workspaces stand beside the camera: the window next to the one in front lies out
     * there unseen, and stood in the tint as a hole beside the camera.
     */
    @Test public void aWindowPastTheWorkspacesSideIsNoHoleBesideTheCamera() {
        TilingDesktop desktop = start();
        FrameLayout.LayoutParams beside = new FrameLayout.LayoutParams(1000, 2000);
        beside.leftMargin = 136;
        desktop.view().setLayoutParams(beside);
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        int[] at = new int[2];
        desktop.view().getLocationOnScreen(at);
        float[] outlines = new float[8 * TilingDesktopView.OUTLINE_STRIDE];

        TilingDesktopView.Page page = pageOf(frame(desktop, 2));
        assertNotNull(page);
        page.swipeBegin();
        page.swipeTo(500f);
        assertEquals("both on the way", 2, desktop.windowOutlinesOnScreen(outlines));
        assertEquals("the one coming in starts where the panes are cut", at[0] + ((TilingDesktopView) desktop.view()).cutLeftPx(1),
            Math.min(outlines[0], outlines[TilingDesktopView.OUTLINE_STRIDE]), 0.5f);

        page.swipeTo(0f);
        assertEquals("back in front, it alone", 1, desktop.windowOutlinesOnScreen(outlines));
    }

    /**
     * With the keyboard up and the panes shortened above it, the gap between them still drags,
     * from where it shows: the render once gave the page no edges while the keyboard was up, so
     * a finger on the gap did nothing.
     */
    @Test public void theGapBetweenShortenedPanesDragsWhileTheKeyboardIsUp() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        int downHeight = bounds(frame(desktop, 1))[3];
        up[0] = true;
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        idle();
        desktop.onRoomChanged();
        idle();
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
        int[] topBefore = bounds(top);
        int[] bottomBefore = bounds(bottom);
        assertTrue("the panes shortened above the keyboard", topBefore[3] < downHeight);
        assertTrue("both still show", topBefore[1] + topBefore[3] <= bottomBefore[1]);
        int[] at = inRoot(top);
        int[] below = inRoot(bottom);
        float x = at[0] + top.getWidth() / 2f;
        float y = (at[1] + top.getHeight() + below[1]) / 2f;
        float[] handle = new float[1];

        drag(x, y, 0f, 60f, 6, () -> {
            float[] centre = view.gapHandleCentre();
            assertNotNull("a finger on the gap shows the handle", centre);
            handle[0] = centre[1];
        });

        float travel = 60f - slop();
        assertEquals("the handle followed the finger", y + travel, handle[0], 6f);
        assertEquals("the top pane grew by the finger's travel", topBefore[3] + travel, bounds(top)[3], 3);
        assertEquals("the bottom one slid down by it", bottomBefore[1] + travel, bounds(bottom)[1], 3);
    }

    @Test public void splitGoesPastTheLoopInsideTheWindowDownToTheLeastPane() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        for (int i = 0; i < 3; i++) {
            desktop.split();
            idle();
        }
        // Four panes, all in the one window: a manual split is not the loop.
        int windowLeft = bounds(frame(desktop, 1))[0];
        for (long id = 1; id <= 4; id++) {
            assertEquals("window " + id + " in the first bay", windowLeft, bounds(frame(desktop, id))[0], bounds(frame(desktop, 1))[2]);
        }
        assertEquals(4, desktop.frontFocusedPaneId());
        // Splitting on and on is refused once a half would fall under the least pane.
        int panes = desktop.stack().workspace(1).panes().size();
        for (int i = 0; i < 12; i++) desktop.split();
        idle();
        assertTrue("refused before every pane shrank to nothing", desktop.stack().workspace(1).panes().size() < panes + 12);
    }

    /**
     * A bare window's first split moves as one motion: the
     * window keeps its bare look while its frame slides to its half, and wears its frame once it
     * lands; the way back lands bare.
     */
    @Test public void aFirstSplitKeepsTheBareLookUntilTheWindowLands() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(new PaneLook.Source() {
            @Override public int gapDp() { return 4; }
            @Override public int cornerDp() { return 12; }
            @Override public int glassOpacity() { return 100; }
            @Override public int glassBlurDp() { return 0; }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @Override public boolean frameSinglePane() { return false; }
        });
        desktop.run(TilingInput.Command.DOWN);
        idle();
        assertTrue("one tile stands bare", fieldOf(frame(desktop, 1), "mBare") == Boolean.TRUE);

        desktop.split();
        assertFalse("the split moves", slides(desktop).isEmpty());
        assertTrue("bare while it moves", fieldOf(frame(desktop, 1), "mBare") == Boolean.TRUE);
        assertEquals("its sides still the Workspaces' own", desktop.view(), frame(desktop, 1).bareRoom());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(LandingSlide.BACKSTOP_MS + 50L));
        assertTrue("the motion ended", slides(desktop).isEmpty());
        assertTrue("framed once it lands", fieldOf(frame(desktop, 1), "mBare") == Boolean.FALSE);
    }

    /**
     * Turned back mid-way (the split closed again while it still moves), the window goes on from
     * where it stands: one motion, its frame's box as the first left it, and it lands bare again.
     */
    @Test public void aSecondFlipMidSlideGoesOnFromWhereTheWindowStands() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(new PaneLook.Source() {
            @Override public int gapDp() { return 4; }
            @Override public int cornerDp() { return 12; }
            @Override public int glassOpacity() { return 100; }
            @Override public int glassBlurDp() { return 0; }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @Override public boolean frameSinglePane() { return false; }
        });
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.split();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        float startWidth = (Float) fieldOf(window, "mDragWidth");
        // Held half-way: the slide's animator paused at its middle (here animators end at once).
        android.animation.ValueAnimator motion =
            (android.animation.ValueAnimator) fieldOf(slides(desktop).get(0), "mAnimator");
        motion.pause();
        motion.setCurrentFraction(0.5f);
        float midWidth = (Float) fieldOf(window, "mDragWidth");
        float midX = window.getTranslationX();
        assertTrue("mid-way it stands in a box, narrower than at the start",
            midWidth > 0f && midWidth < startWidth - 1f);

        desktop.run(TilingInput.Command.CLOSE);
        assertEquals("one motion", 1, slides(desktop).size());
        assertEquals("on from the box it stood in", midWidth, (Float) fieldOf(window, "mDragWidth"), 1f);
        assertEquals("where it stood", midX, window.getTranslationX(), 1f);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(LandingSlide.BACKSTOP_MS + 50L));
        assertTrue("the motion ended", slides(desktop).isEmpty());
        assertTrue("bare again", fieldOf(window, "mBare") == Boolean.TRUE);
        assertTrue("laid out whole", (Float) fieldOf(window, "mDragWidth") < 0f);
        assertEquals("no shift left", 0f, window.getTranslationX(), 0.01f);
    }

    /**
     * Pong, 12-24: closing a pane never showed its switch-off, the pane was gone before it could play.
     * The slide starts at the line the picture is down to, and Close again on the way is the same close.
     */
    @Test @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void aClosedPaneSwitchesOffAndThePaneBesideItTakesItsRoomAtTheLine() {
        host.motion = true;
        TilingDesktop desktop = start();
        paneHost.desktop = desktop;
        root.addView(org.robolectric.util.ReflectionHelpers.<FrameLayout>getField(host.panes, "mHostView"));
        host.panes.setRetroEffectPreference("crt");
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.split();
        landSlides();
        long closing = desktop.stack().focusedPaneId();
        assertNotEquals(1L, closing);
        android.provider.Settings.Global.putFloat(activity.getContentResolver(),
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        animatorScale(1f);
        try {
            desktop.run(TilingInput.Command.CLOSE);
            desktop.run(TilingInput.Command.CLOSE);
            assertNotNull("it stands while it switches off", desktop.stack().pane(closing));
            assertTrue(host.killed.isEmpty());

            Shadows.shadowOf(Looper.getMainLooper()).idleFor(
                java.time.Duration.ofMillis(com.termux.app.terminal.PaneScreenEvent.OFF_LINE_MS));
            assertNull(desktop.stack().pane(closing));
            assertNotNull("one close", desktop.stack().pane(1));
            assertEquals(1, host.killed.size());
        } finally {
            animatorScale(0f);
        }
    }

    /** Opening a pane stopped playing its switch-on when the old pane tree went (12-15), and nothing said so. */
    @Test @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void aPaneOpenedBesideAnotherSwitchesOnAndTheOtherDoesNot() {
        host.motion = true;
        TilingDesktop desktop = start();
        root.addView(org.robolectric.util.ReflectionHelpers.<FrameLayout>getField(host.panes, "mHostView"));
        host.panes.setRetroEffectPreference("crt");
        desktop.run(TilingInput.Command.DOWN);
        idle();
        android.provider.Settings.Global.putFloat(activity.getContentResolver(),
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        animatorScale(1f);
        try {
            assertEquals(Collections.emptyList(), screenEvents());
            desktop.split();
            idle();
            assertEquals(Collections.singletonList(com.termux.app.terminal.PaneScreenEvent.Kind.POWER_ON),
                screenEvents());
        } finally {
            animatorScale(0f);
        }
    }

    /** The screen events playing now, over every pane. */
    private List<Object> screenEvents() {
        Map<?, ?> frames = org.robolectric.util.ReflectionHelpers.getField(host.panes, "mPaneFrames");
        List<Object> playing = new ArrayList<>();
        for (Object frame : frames.values()) {
            Object effect = org.robolectric.util.ReflectionHelpers.getField(frame, "mRetroEffect");
            Object slot = effect == null ? null : org.robolectric.util.ReflectionHelpers.getField(effect, "mEvent");
            Object event = slot == null ? null : org.robolectric.util.ReflectionHelpers.callInstanceMethod(slot, "live",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(long.class, android.os.SystemClock.uptimeMillis()));
            if (event != null) playing.add(org.robolectric.util.ReflectionHelpers.getField(event, "kind"));
        }
        return playing;
    }

    private static void landSlides() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(LandingSlide.BACKSTOP_MS + 50L));
    }

    /**
     * Every split moves, not a window's first alone: with [1 | 2] on screen, 3 opens out of 2, the
     * pane it is split off, while 1, which keeps its place, stands still.
     */
    @Test public void aLaterSplitOpensOutOfThePaneItIsSplitOff() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.split();
        landSlides();
        assertTrue("nothing slides at rest", slides(desktop).isEmpty());
        long second = desktop.frontFocusedPaneId();

        desktop.split();
        long third = desktop.frontFocusedPaneId();
        assertEquals("one motion", 1, slides(desktop).size());
        LandingSlide slide = slides(desktop).get(0);
        assertTrue("the split pane gives way", slide.holds(frame(desktop, second)));
        assertTrue("the new one opens", slide.holds(frame(desktop, third)));
        assertFalse("the other keeps its place", slide.holds(frame(desktop, 1)));
        float[] box = new float[4];
        assertTrue(slide.carriedBox(box, 0f));
        assertTrue("from a line", box[2] - box[0] < 1f || box[3] - box[1] < 1f);
        landSlides();
        assertTrue("the motion ended", slides(desktop).isEmpty());
    }

    /** A closed pane's room is taken in one motion, with others left in the window. */
    @Test public void thePanesLeftSlideIntoAClosedPanesRoom() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.split();
        long second = desktop.frontFocusedPaneId();
        desktop.split();
        landSlides();
        TilingDesktopView.PaneFrame closing = frame(desktop, desktop.frontFocusedPaneId());
        TilingDesktopView.PaneFrame left = frame(desktop, second);
        boolean beside = Math.abs(closing.getTop() - left.getTop()) < 1;
        int end = beside ? closing.getRight() : closing.getBottom();

        desktop.run(TilingInput.Command.CLOSE);
        assertEquals("one motion", 1, slides(desktop).size());
        assertTrue("its neighbour takes the room", slides(desktop).get(0).holds(left));
        android.animation.ValueAnimator motion =
            (android.animation.ValueAnimator) fieldOf(slides(desktop).get(0), "mAnimator");
        motion.pause();
        motion.setCurrentFraction(0.37f);
        float edge = beside ? left.getX() + left.dragWidth() : left.getY() + left.dragHeight();
        float from = beside ? closing.getX() : closing.getY();
        float to = from + (beside ? closing.dragWidth() : closing.dragHeight());
        float gap = beside ? closing.getLeft() - left.getRight() : closing.getTop() - left.getBottom();
        assertTrue("the closing pane is still there, right beside it", from >= edge && from - edge <= gap + 1f);
        assertEquals("up to the window's edge", end, to, 1f);
        assertEquals("on whole pixels, or a line shows beside the text", Math.round(edge), edge, 0f);
        landSlides();
        assertTrue("the motion ended", slides(desktop).isEmpty());
        assertNull("and the closed pane is gone", closing.getParent());
    }

    /** Emulator, 12-24: the last of a closing pane, its lit edges run together, was a bright bar over the Dock. */
    @Test public void aPaneFadesWhereItIsAlmostNothing() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.split();
        TilingDesktopView.PaneFrame pane = frame(desktop, desktop.frontFocusedPaneId());
        holdAt(desktop, 0.05f);
        float opening = pane.getAlpha();
        assertTrue("opening: " + opening, opening > 0f && opening < 1f);
        desktop.split();
        assertEquals("another split takes over: as it was", opening, pane.getAlpha(), 0.02f);
        holdAt(desktop, 0.9f);
        assertEquals("whole once it has a size", 1f, pane.getAlpha(), 0f);
        landSlides();
        assertEquals(1f, pane.getAlpha(), 0f);

        desktop.focusPane(pane.mPaneId);
        idle();
        desktop.run(TilingInput.Command.CLOSE);
        holdAt(desktop, 0.1f);
        assertEquals(1f, pane.getAlpha(), 0f);
        holdAt(desktop, 0.95f);
        assertTrue("closing: " + pane.getAlpha(), pane.getAlpha() < 1f);
        holdAt(desktop, 1f);
        assertEquals("nothing left to see", 0f, pane.getAlpha(), 0f);
    }

    /** A pane that is low at rest is whole all the way: only what opens from nothing, or closes to it, fades. */
    @Test public void aPaneLowAtRestStaysWholeAsItMoves() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 110));
        idle();
        TilingDesktopView.PaneFrame first = frame(desktop, 1);
        desktop.split();
        TilingDesktopView.PaneFrame opened = frame(desktop, desktop.frontFocusedPaneId());
        for (float share : new float[] {0f, 0.5f, 1f}) {
            holdAt(desktop, share);
            assertEquals("beside it, " + share, 1f, first.getAlpha(), 0f);
        }
        assertTrue("low: " + opened.dragHeight(), Math.min(opened.dragHeight(), opened.dragWidth()) < 96f);
        assertEquals("nor does it turn whole at the end", 1f, opened.getAlpha(), 0f);
        landSlides();
        idle();
        desktop.run(TilingInput.Command.CLOSE);
        holdAt(desktop, 0f);
        assertEquals("nor dim as it begins to close", 1f, opened.getAlpha(), 0f);
    }

    /** Split again as it opens, a pane that ends low is whole there, and goes on from what it showed at. */
    @Test public void aPaneSplitAsItOpensIsWholeAtItsEnd() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        // Letters small enough for a pane this low.
        paneHost.textSizePx = 8;
        paneHost.configurePaneView(host.panes.getActivePaneView());
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 220));
        idle();
        assertTrue(desktop.splitFocused(true));
        TilingDesktopView.PaneFrame opened = frame(desktop, desktop.frontFocusedPaneId());
        holdAt(desktop, 0.08f);
        float shown = opened.getAlpha();
        assertTrue("see-through: " + shown, shown > 0f && shown < 1f);
        assertTrue(desktop.splitFocused(false));
        holdAt(desktop, 0f);
        assertEquals(shown, opened.getAlpha(), 0.02f);
        holdAt(desktop, 1f);
        assertTrue("low: " + opened.dragHeight(), opened.dragHeight() < 96f);
        assertEquals(1f, opened.getAlpha(), 0f);
    }

    /** So is the room of one that closes over two side by side: none of them covers its middle. */
    @Test public void aPaneClosedOverTwoStaysTillTheyHaveItsRoom() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.split();
        assertTrue(desktop.splitFocused(true));
        landSlides();
        TilingDesktopView.PaneFrame closing = frame(desktop, 1);
        assertTrue("two under it", bounds(frame(desktop, 3))[1] > bounds(closing)[1]
            && bounds(frame(desktop, 3))[0] > bounds(frame(desktop, 2))[0]);

        desktop.focusPane(1);
        idle();
        desktop.run(TilingInput.Command.CLOSE);
        assertEquals("one motion", 1, slides(desktop).size());
        assertNotNull("still there as they come", closing.getParent());
        landSlides();
        assertNull("gone once they have", closing.getParent());
    }

    /** Emulator, 12-24: a pane was maximised, and back, in one frame, where a split and a close slide. */
    @Test public void aMaximisedPanePushesTheOthersOutAndLetsThemBackIn() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        desktop.run(TilingInput.Command.NEW_PANE);
        landSlides();
        idle();
        desktop.focusPane(1);
        idle();
        List<TilingDesktopView.PaneFrame> others = Arrays.asList(frame(desktop, 2), frame(desktop, 3));
        int[] tile = bounds(frame(desktop, 1));
        int[] second = bounds(frame(desktop, 2));

        desktop.run(TilingInput.Command.MAXIMISE);
        assertEquals("one motion", 1, slides(desktop).size());
        assertApart(desktop, frame(desktop, 1), others);
        for (long id : new long[] {2, 3})
            assertNotNull("it shows its shell on the way", host.panes.hostedFloatFor(HostedOwner.workspacePane(id)));
        landSlides();
        idle();
        for (TilingDesktopView.PaneFrame other : others) assertNull("out of sight", other.getParent());
        assertNull("and parked", host.panes.hostedFloatFor(HostedOwner.workspacePane(2)));
        assertTrue(bounds(frame(desktop, 1))[3] > tile[3]);

        desktop.run(TilingInput.Command.MAXIMISE);
        assertEquals("one motion", 1, slides(desktop).size());
        assertApart(desktop, frame(desktop, 1), Arrays.asList(frame(desktop, 2), frame(desktop, 3)));
        landSlides();
        idle();
        org.junit.Assert.assertArrayEquals(tile, bounds(frame(desktop, 1)));
        org.junit.Assert.assertArrayEquals(second, bounds(frame(desktop, 2)));
    }

    /** Asked back mid-way it turns back from where it stands, in the frames it has. */
    @Test public void aPaneMaximisedAndBackMidWayTurnsBack() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        landSlides();
        desktop.focusPane(1);
        idle();
        TilingDesktopView.PaneFrame other = frame(desktop, 2);
        desktop.run(TilingInput.Command.MAXIMISE);
        holdAt(desktop, 0.5f);
        float height = other.dragHeight();
        assertTrue("half out", height > 1f && height < other.getHeight() - 1f);

        desktop.run(TilingInput.Command.MAXIMISE);
        assertEquals("one motion", 1, slides(desktop).size());
        assertSame(other, frame(desktop, 2));
        assertEquals("as it was", height, other.dragHeight(), 1f);
        landSlides();
        idle();
        assertNotNull(other.getParent());
        assertNotNull(host.panes.hostedFloatFor(HostedOwner.workspacePane(2)));
    }

    /** All along the one slide none of {@code others} is run over by {@code pane}, and each gets out of or into its way. */
    private static void assertApart(TilingDesktop desktop, TilingDesktopView.PaneFrame pane,
                                    List<TilingDesktopView.PaneFrame> others) {
        for (float share : new float[] {0f, 0.2f, 0.5f, 0.8f}) {
            holdAt(desktop, share);
            // A frame that comes back is new: it has its place once this pass has laid it out.
            idle();
            float bottom = pane.getY() + pane.shownHeight();
            for (TilingDesktopView.PaneFrame other : others) {
                assertTrue("laid out", other.getHeight() > 0);
                assertTrue(share + ": " + bottom + " over " + other.getY(), other.getY() >= bottom - 1f
                    || other.getX() >= pane.getX() + pane.shownWidth() - 1f || other.shownHeight() < 1f || other.shownWidth() < 1f);
            }
        }
    }

    /** The focus goes to a pane a maximised one hid, away from the room's edge: it was there all along, so it is pushed in too. */
    @Test public void aHiddenPaneThatTakesTheFocusIsNotOpenedOverTheMaximisedOne() {
        host.motion = true;
        TilingDesktop desktop = threeRows();
        desktop.run(TilingInput.Command.MAXIMISE);
        landSlides();
        idle();
        desktop.focusPane(2);
        assertNoneOver(desktop, 3);
    }

    /** The focus moves before the slide has landed: the pane on its way out turns back from where it stands. */
    @Test public void aPaneOnItsWayOutThatTakesTheFocusTurnsBack() {
        host.motion = true;
        TilingDesktop desktop = threeRows();
        TilingDesktopView.PaneFrame second = frame(desktop, 2);
        desktop.run(TilingInput.Command.MAXIMISE);
        holdAt(desktop, 0.5f);
        float height = second.shownHeight();
        assertTrue("half out", height > 1f && height < second.getHeight() - 1f);
        desktop.focusPane(2);
        assertSame(second, frame(desktop, 2));
        assertEquals("as it was", height, second.shownHeight(), 1f);
    }

    /** The panes a maximised one hid come in as it closes, and as another of them takes its place. */
    @Test public void aMaximisedPaneThatClosesLetsTheOthersIn() {
        host.motion = true;
        TilingDesktop desktop = threeRows();
        desktop.run(TilingInput.Command.MAXIMISE);
        landSlides();
        idle();
        desktop.run(TilingInput.Command.CLOSE);
        assertNoneOver(desktop, 3);
        landSlides();
        idle();
        assertEquals("the closed one has gone", 2, shownFrames(desktop).size());
    }

    /** The two edges go together, with the keyboard up or down, framed or bare: no band of empty room opens between them. */
    @Test public void noGapOpensBesideAMaximisedPaneThatCloses() {
        for (boolean keyboard : new boolean[] {false, true}) for (boolean bare : new boolean[] {false, true}) {
            host.motion = true;
            TilingDesktop desktop = twoRows();
            desktop.setPaneLook(bare ? bareLook(shorteningLook()) : shorteningLook());
            if (keyboard) {
                desktop.setKeyboardUp(() -> true);
                keepTall(desktop.view(), desktop.view().getHeight() * 6 / 10);
                desktop.onRoomChanged();
            }
            landSlides();
            idle();
            desktop.run(TilingInput.Command.MAXIMISE);
            landSlides();
            idle();
            TilingDesktopView.PaneFrame closing = frame(desktop, desktop.frontFocusedPaneId());
            desktop.run(TilingInput.Command.CLOSE);
            assertNoneOver(desktop, 2);
            TilingDesktopView.PaneFrame other = frame(desktop, desktop.frontFocusedPaneId());
            for (float share : new float[] {0f, 0.2f, 0.5f, 0.8f, 1f}) {
                holdAt(desktop, share);
                float gap = closing.getY() - other.getY() - other.shownHeight();
                assertTrue("keyboard " + keyboard + ", bare " + bare + ", " + share + ": " + gap, gap <= 40f);
            }
            landSlides();
            idle();
        }
    }

    /** The window beside a closed one comes into its place from the side it stood on. */
    @Test public void theWindowBesideAClosedOneComesInFromItsSide() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        landSlides();
        idle();
        long first = desktop.frontFocusedPaneId();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        landSlides();
        idle();
        desktop.focusPane(first);
        landSlides();
        idle();
        TilingDesktopView.PaneFrame closing = frame(desktop, first);
        desktop.run(TilingInput.Command.CLOSE);
        assertNoneOver(desktop, 2);
        TilingDesktopView.PaneFrame other = frame(desktop, desktop.frontFocusedPaneId());
        holdAt(desktop, 0.5f);
        assertTrue("on its way, from the right", other.getX() > closing.getX() + 1f);
        float gap = other.getX() - closing.getX() - closing.shownWidth();
        assertTrue("edge to edge: " + gap, gap <= 40f);
    }

    @Test public void aMaximisedPanePushesAnotherOneOut() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        landSlides();
        idle();
        desktop.focusPane(2);
        desktop.run(TilingInput.Command.MAXIMISE);
        landSlides();
        desktop.focusPane(1);
        landSlides();
        desktop.run(TilingInput.Command.MAXIMISE);
        landSlides();
        idle();
        assertEquals("1 alone", 1, shownFrames(desktop).size());
        desktop.focusPane(2);
        assertNoneOver(desktop, 2);
        landSlides();
        idle();
        assertEquals("2 alone", Arrays.asList(frame(desktop, 2)), shownFrames(desktop));
    }

    /** Three panes in one column, the last with the focus. */
    @NonNull private TilingDesktop threeRows() {
        TilingDesktop desktop = twoRows();
        desktop.run(TilingInput.Command.NEW_PANE);
        landSlides();
        idle();
        assertTrue("2 stands between", bounds(frame(desktop, 2))[1] > 0
            && bounds(frame(desktop, 3))[1] > bounds(frame(desktop, 2))[1]);
        return desktop;
    }

    /** The frames on the page in front, those on their way out too. */
    @NonNull private static List<TilingDesktopView.PaneFrame> shownFrames(TilingDesktop desktop) {
        return shownFrames(pageOf(frame(desktop, desktop.frontFocusedPaneId())));
    }

    @NonNull private static List<TilingDesktopView.PaneFrame> shownFrames(TilingDesktopView.Page page) {
        List<TilingDesktopView.PaneFrame> frames = new ArrayList<>();
        for (Object at : new Object[] {page.mStrip, fieldOf(page, "mOverStrip")}) {
            android.view.ViewGroup strip = (android.view.ViewGroup) at;
            for (int i = 0; strip != null && i < strip.getChildCount(); i++) {
                if (strip.getChildAt(i) instanceof TilingDesktopView.PaneFrame) {
                    frames.add((TilingDesktopView.PaneFrame) strip.getChildAt(i));
                }
            }
        }
        return frames;
    }

    /** One slide moves {@code count} frames, and all along it none is over another. */
    private static void assertNoneOver(TilingDesktop desktop, int count) {
        assertEquals("one motion", 1, slides(desktop).size());
        for (float share : new float[] {0f, 0.2f, 0.5f, 0.8f, 1f}) {
            holdAt(desktop, share);
            idle();
            List<TilingDesktopView.PaneFrame> frames = shownFrames(desktop);
            assertEquals(count, frames.size());
            for (TilingDesktopView.PaneFrame a : frames) for (TilingDesktopView.PaneFrame b : frames) {
                if (a == b) continue;
                float wide = Math.min(a.getX() + a.shownWidth(), b.getX() + b.shownWidth()) - Math.max(a.getX(), b.getX());
                float high = Math.min(a.getY() + a.shownHeight(), b.getY() + b.shownHeight()) - Math.max(a.getY(), b.getY());
                assertTrue(share + ": " + a.mPaneId + " over " + b.mPaneId + " by " + wide + " x " + high,
                    wide <= 1f || high <= 1f);
            }
        }
    }

    /** Two closed one after the other: what is left of the first goes on closing beside the second. */
    @Test public void aClosingPaneGoesOnAsAnotherCloses() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.split();
        desktop.split();
        landSlides();
        TilingDesktopView.PaneFrame first = frame(desktop, 3);
        desktop.run(TilingInput.Command.CLOSE);
        holdAt(desktop, 0.5f);
        float height = first.dragHeight();
        assertTrue("half closed", height > 1f && height < bounds(first)[3] - 1f);

        TilingDesktopView.PaneFrame second = frame(desktop, desktop.frontFocusedPaneId());
        desktop.run(TilingInput.Command.CLOSE);
        assertEquals("one motion", 1, slides(desktop).size());
        assertNotNull("the first still there", first.getParent());
        assertEquals("as it was", height, first.dragHeight(), 1f);
        assertNotNull("beside the second", second.getParent());
        landSlides();
        assertNull(first.getParent());
        assertNull(second.getParent());
    }

    /** Holds {@code desktop}'s one slide {@code share} of its way along (here animators end at once). */
    private static void holdAt(TilingDesktop desktop, float share) {
        android.animation.ValueAnimator motion =
            (android.animation.ValueAnimator) fieldOf(slides(desktop).get(0), "mAnimator");
        motion.pause();
        motion.setCurrentFraction(share);
    }

    /** What moves a window's panes: each slides, and each can come while another is still on its way. */
    private enum Move {
        SPLIT { @Override void run(TilingDesktop desktop) { desktop.split(); } },
        SPLIT_OTHER { @Override void run(TilingDesktop desktop) { desktop.run(TilingInput.Command.SPLIT_OTHER); } },
        CLOSE { @Override void run(TilingDesktop desktop) { desktop.run(TilingInput.Command.CLOSE); } },
        SWAP { @Override void run(TilingDesktop desktop) {
            long pane = desktop.frontFocusedPaneId();
            for (PaneMove move : desktop.paneMoves(pane)) {
                if (PaneMoves.swapDirection(move.kind) < 0) continue;
                desktop.runPaneMove(pane, move);
                return;
            }
        } },
        MAXIMISE { @Override void run(TilingDesktop desktop) { desktop.run(TilingInput.Command.MAXIMISE); } },
        /** Slides only where one pane is maximised: the other takes its room. */
        FOCUS { @Override void run(TilingDesktop desktop) { desktop.focusPane(desktop.frontFocusedPaneId() - 1); } },
        FULL_SCREEN { @Override void run(TilingDesktop desktop) { desktop.setFrontFullScreen(!desktop.frontFullScreen()); } };

        abstract void run(TilingDesktop desktop);
    }

    /** What changes how the panes stand, and with it what a slide has to carry along. */
    private enum State {
        BAR_AT_BOTTOM, LONE_WINDOW_BARE, KEYBOARD_UP,
        /** A bare window's title stands under the top bar, or on the Dock with bars at the bottom. */
        TITLE_ON_A_LINE,
        /** Fit panes off and the first gap dragged down: the panes under it are pushed past their window. */
        PUSHED
    }

    @Test public void noSlideJumps() {
        everySlideIsSmooth();
    }

    @Test public void noSlideJumpsWithBarsAtTheBottom() {
        everySlideIsSmooth(State.BAR_AT_BOTTOM);
    }

    @Test public void noSlideJumpsToOrFromABareWindow() {
        everySlideIsSmooth(State.LONE_WINDOW_BARE);
    }

    @Test public void noSlideJumpsToOrFromABareWindowWithBarsAtTheBottom() {
        everySlideIsSmooth(State.LONE_WINDOW_BARE, State.BAR_AT_BOTTOM);
    }

    @Test public void noSlideJumpsToOrFromATitleOnALine() {
        everySlideIsSmooth(State.LONE_WINDOW_BARE, State.TITLE_ON_A_LINE);
    }

    @Test public void noSlideJumpsToOrFromATitleOnTheDock() {
        everySlideIsSmooth(State.LONE_WINDOW_BARE, State.TITLE_ON_A_LINE, State.BAR_AT_BOTTOM);
    }

    /** Pong, 12-28: a pushed pane lost its cut and its fade for as long as it slid, and showed above the top bar. */
    @Test public void noSlideJumpsWithPushedPanes() {
        everySlideIsSmooth(State.PUSHED);
    }

    @Test public void noSlideJumpsOverTheKeyboard() {
        everySlideIsSmooth(State.KEYBOARD_UP);
    }

    @Test public void noSlideJumpsToOrFromABareWindowOverTheKeyboard() {
        everySlideIsSmooth(State.KEYBOARD_UP, State.LONE_WINDOW_BARE, State.BAR_AT_BOTTOM);
    }

    /**
     * Each {@link Move}, alone and with each other one begun part of the way: what a pane shows (its box, its text,
     * its title bar, how solid it is) goes on from where it stood, moves evenly, and lands where it stays, which is
     * where the same moves lead without motion. Not among them: a drag and a Float.
     */
    private void everySlideIsSmooth(State... states) {
        java.util.Set<State> in = new java.util.HashSet<>(Arrays.asList(states));
        List<String> jumps = new ArrayList<>();
        for (Move move : Move.values()) {
            host.motion = true;
            TilingDesktop desktop = rows(3, in);
            move.run(desktop);
            if (move == Move.FOCUS && in.contains(State.PUSHED)) continue;
            assertEquals(move + " slides", move == Move.FOCUS ? 0 : 1, slides(desktop).size());
        }
        for (int panes = 1; panes <= 3; panes++) {
            for (Move first : Move.values()) {
                smooth(in, panes, jumps, first);
                for (Move second : Move.values()) smooth(in, panes, jumps, first, second);
            }
        }
        assertTrue(jumps.size() + " jumps:\n" + String.join("\n", jumps), jumps.isEmpty());
    }

    private void smooth(java.util.Set<State> in, int panes, List<String> jumps, Move... moves) {
        // A window that closes whole leaves no panes to slide.
        if (Collections.frequency(Arrays.asList(moves), Move.CLOSE) >= panes) return;
        String name = panes + " panes, " + Arrays.toString(moves);
        host.motion = false;
        TilingDesktop still = rows(panes, in);
        for (Move move : moves) movePanes(still, move);
        Map<Long, float[]> end = shownNow(still);

        host.motion = true;
        TilingDesktop desktop = rows(panes, in);
        Map<Long, float[]> stood = shownNow(desktop);
        for (int i = 0; i < moves.length; i++) {
            movePanes(desktop, moves[i]);
            String at = name + " " + moves[i];
            sameLook(at + " begins", stood, shownNow(desktop), jumps);
            stood = walk(desktop, i < moves.length - 1 ? BEGUN : 1f, at, jumps);
        }
        landSlides();
        idle();
        sameLook(name + " lands", stood, shownNow(desktop), jumps);
        sameLook(name + " ends elsewhere than without motion", shownNow(desktop), end, jumps);
    }

    @Test public void noDropJumps() {
        everyDropIsSmooth();
    }

    @Test public void noDropJumpsBesideABareWindow() {
        everyDropIsSmooth(State.LONE_WINDOW_BARE);
    }

    @Test public void noDropJumpsBesideABareWindowWithBarsAtTheBottom() {
        everyDropIsSmooth(State.LONE_WINDOW_BARE, State.BAR_AT_BOTTOM);
    }

    @Test public void noDropJumpsBesideABareWindowOverTheKeyboard() {
        everyDropIsSmooth(State.KEYBOARD_UP, State.LONE_WINDOW_BARE);
    }

    @Test public void noDropJumpsBesideATitleOnALine() {
        everyDropIsSmooth(State.LONE_WINDOW_BARE, State.TITLE_ON_A_LINE);
    }

    @Test public void noDropJumpsBesideATitleOnTheDock() {
        everyDropIsSmooth(State.LONE_WINDOW_BARE, State.TITLE_ON_A_LINE, State.BAR_AT_BOTTOM);
    }

    /** Panes that slid while title bars were off had none to see once the bars were put back on. */
    @Test public void panesThatSlidWithoutTitleBarsShowTheirsOnceTheyAreOn() {
        host.motion = true;
        for (boolean drop : new boolean[] {false, true}) {
            TilingDesktop desktop = rows(1, Collections.emptySet());
            boolean[] off = {true};
            desktop.setPaneLook(new PaneLook.Source() {
                @Override public int gapDp() { return 4; }
                @Override public int cornerDp() { return 12; }
                @Override public int glassOpacity() { return 100; }
                @Override public int glassBlurDp() { return 0; }
                @Override public boolean rimOn() { return true; }
                @NonNull @Override public String rimColour() { return "accent"; }
                @Override public int unfocusedDimPercent() { return 0; }
                @Override public int linuxOpacity(@NonNull String appId) { return 100; }
                @NonNull @Override public String appIdOf(long linuxId) { return ""; }
                @Override public boolean titleBarOff() { return off[0]; }
            });
            idle();
            assertFalse(frame(desktop, 1).hasTabBar());
            if (drop) dropFromBelow(desktop, 1, SIDES[0]);
            else desktop.split();
            assertEquals(1, slides(desktop).size());
            landSlides();
            idle();
            off[0] = false;
            desktop.onRoomChanged();
            idle();
            TilingDesktopView.PaneFrame stayed = frame(desktop, 1);
            assertTrue(stayed.hasTabBar());
            assertEquals(drop ? "after a drop" : "after a split", 1f, stayed.barShown(), 0f);
        }
    }

    /** Where on a pane another is let go, as shares of its width and height. */
    private static final float[][] SIDES = {{0.5f, 0.92f}, {0.5f, 0.08f}, {0.15f, 0.5f}, {0.85f, 0.5f}};

    /**
     * A pane of the Workspace below is carried up and let go on each side of each pane there: those it finds go on
     * from where they stood, with the look they had, and all land where the same drop leads without motion.
     */
    private void everyDropIsSmooth(State... states) {
        java.util.Set<State> in = new java.util.HashSet<>(Arrays.asList(states));
        List<String> jumps = new ArrayList<>();
        for (int panes = 1; panes <= 2; panes++) {
            for (long target = 1; target <= panes; target++) {
                for (float[] side : SIDES) {
                    String name = panes + " panes, dropped on " + target + " at " + Arrays.toString(side);
                    host.motion = false;
                    TilingDesktop still = rows(panes, in);
                    dropFromBelow(still, target, side);
                    idle();
                    Map<Long, float[]> end = shownNow(still);

                    host.motion = true;
                    TilingDesktop desktop = rows(panes, in);
                    Map<Long, float[]> stood = dropFromBelow(desktop, target, side);
                    long carried = desktop.stack().focusedPaneId();
                    assertEquals(name + " slides", 1, slides(desktop).size());
                    holdAt(desktop, 0f);
                    keepTall(desktop.view(), desktop.view().getHeight());
                    Map<Long, float[]> begins = shownNow(desktop);
                    // The one that was carried comes from the finger.
                    begins.remove(carried);
                    sameLook(name + " begins", stood, begins, jumps);
                    stood = walk(desktop, 1f, name, jumps);
                    landSlides();
                    idle();
                    sameLook(name + " lands", stood, shownNow(desktop), jumps);
                    sameLook(name + " ends elsewhere than without motion", shownNow(desktop), end, jumps);
                }
            }
        }
        assertTrue(jumps.size() + " jumps:\n" + String.join("\n", jumps), jumps.isEmpty());
    }

    @Test public void noDropInItsOwnWorkspaceJumps() {
        everyDropAtHomeIsSmooth();
    }

    @Test public void noDropInItsOwnWorkspaceJumpsToOrFromATitleOnALine() {
        everyDropAtHomeIsSmooth(State.LONE_WINDOW_BARE, State.TITLE_ON_A_LINE);
    }

    @Test public void noDropInItsOwnWorkspaceJumpsToOrFromATitleOnTheDock() {
        everyDropAtHomeIsSmooth(State.LONE_WINDOW_BARE, State.TITLE_ON_A_LINE, State.BAR_AT_BOTTOM);
    }

    /** The last of two or three panes is carried over its own Workspace and let go all over it, at its sides too. */
    private void everyDropAtHomeIsSmooth(State... states) {
        java.util.Set<State> in = new java.util.HashSet<>(Arrays.asList(states));
        List<String> jumps = new ArrayList<>();
        int slid = 0;
        for (int panes = 2; panes <= 3; panes++) {
            for (float x : new float[] {0.004f, 0.15f, 0.5f, 0.85f, 0.996f}) {
                for (float y = 0.05f; y < 1f; y += 0.15f) {
                    String name = panes + " panes, dropped at " + x + ", " + y;
                    host.motion = false;
                    TilingDesktop still = rows(panes, in);
                    dropAtHome(still, panes, x, y);
                    idle();
                    Map<Long, float[]> end = shownNow(still);

                    host.motion = true;
                    TilingDesktop desktop = rows(panes, in);
                    TilingDesktopView.Page page = pageOf(frame(desktop, 1));
                    float row = page.mStrip.getTranslationX();
                    Map<Long, float[]> stood = dropAtHome(desktop, panes, x, y);
                    if (slides(desktop).isEmpty()) continue;
                    slid++;
                    holdAt(desktop, 0f);
                    keepTall(desktop.view(), desktop.view().getHeight());
                    Map<Long, float[]> begins = shownNow(desktop);
                    stood.remove((long) panes);
                    begins.remove((long) panes);
                    // One it lies on as a tab goes behind it.
                    stood.keySet().retainAll(end.keySet());
                    // The row's own glide to a window of its own is over at once here.
                    row = page.mStrip.getTranslationX() - row;
                    for (float[] pane : stood.values()) for (int part : new int[] {0, 2, CUT, CUT + 2}) pane[part] += row;
                    sameLook(name + " begins", stood, begins, jumps);
                    stood = walk(desktop, 1f, name, jumps);
                    landSlides();
                    idle();
                    sameLook(name + " lands", stood, shownNow(desktop), jumps);
                    sameLook(name + " ends elsewhere than without motion", shownNow(desktop), end, jumps);
                }
            }
        }
        assertTrue("drops that slid: " + slid, slid > 20);
        assertTrue(jumps.size() + " jumps:\n" + String.join("\n", jumps), jumps.isEmpty());
    }

    /** Carries {@code pane} to the share {@code toX}, {@code toY} of the view; how the page looked before the finger lifted. */
    private Map<Long, float[]> dropAtHome(TilingDesktop desktop, long pane, float toX, float toY) {
        TilingDesktopView.PaneFrame carried = frame(desktop, pane);
        TilingDesktopView.Page page = pageOf(carried);
        float[] from = centreOf(carried);
        desktop.toggleNavigation();
        idle();
        long start = android.os.SystemClock.uptimeMillis();
        touch(android.view.MotionEvent.ACTION_DOWN, start, start, from[0], from[1]);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 50L));
        int[] at = inRoot(view(desktop));
        float x = at[0] + view(desktop).getWidth() * toX;
        float y = at[1] + view(desktop).getHeight() * toY;
        touch(android.view.MotionEvent.ACTION_MOVE, start, android.os.SystemClock.uptimeMillis(), x, y);
        Map<Long, float[]> stood = shownNow(shownFrames(page));
        touch(android.view.MotionEvent.ACTION_UP, start, android.os.SystemClock.uptimeMillis(), x, y);
        return stood;
    }

    /** Lets a pane of a Workspace below go on {@code target}; how the panes there looked before the finger lifted. */
    private Map<Long, float[]> dropFromBelow(TilingDesktop desktop, long target, float[] side) {
        startWorkspace(desktop);
        idle();
        long carried = desktop.stack().focusedPaneId();
        float[] from = centreOf(frame(desktop, carried));
        desktop.toggleNavigation();
        idle();
        long start = android.os.SystemClock.uptimeMillis();
        touch(android.view.MotionEvent.ACTION_DOWN, start, start, from[0], from[1]);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 50L));
        int top = inRoot(view(desktop))[1];
        for (int i = 0; i < 100 && view(desktop).position() == 2f; i++) {
            touch(android.view.MotionEvent.ACTION_MOVE, start, android.os.SystemClock.uptimeMillis(), 500f, top + 2f + i % 2);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32L));
        }
        assertEquals("over the Workspace above", 1f, view(desktop).position(), 0f);
        TilingDesktopView.PaneFrame over = frame(desktop, target);
        int[] at = inRoot(over);
        float x = at[0] + over.getWidth() * side[0];
        float y = at[1] + over.getHeight() * side[1];
        touch(android.view.MotionEvent.ACTION_MOVE, start, android.os.SystemClock.uptimeMillis(), x, y);
        idle();
        Map<Long, float[]> stood = shownNow(shownFrames(pageOf(over)));
        touch(android.view.MotionEvent.ACTION_UP, start, android.os.SystemClock.uptimeMillis(), x, y);
        return stood;
    }

    /**
     * The keyboard sets off while panes slide: they go on from where they stand, closing ones too, to their places
     * over it. They stood at the slide's end in one frame, #552.
     */
    @Test public void theKeyboardTakesASlideOnFromWhereItStands() {
        everySlideRidesOn(Collections.emptySet());
    }

    @Test public void theKeyboardTakesASlideToOrFromATitleOnALineOnFromWhereItStands() {
        everySlideRidesOn(new java.util.HashSet<>(Arrays.asList(State.LONE_WINDOW_BARE, State.TITLE_ON_A_LINE)));
    }

    private void everySlideRidesOn(java.util.Set<State> in) {
        List<String> jumps = new ArrayList<>();
        for (int panes = 1; panes <= 3; panes++) {
            for (Move move : Move.values()) {
                if (move == Move.FULL_SCREEN || move == Move.CLOSE && panes == 1) continue;
                String name = panes + " panes, " + move + ", keyboard";
                host.motion = false;
                boolean[] up = {false};
                TilingDesktop still = overKeyboard(panes, up, in);
                movePanes(still, move);
                keyboardUp(still, up);
                Map<Long, float[]> end = shownNow(still);

                host.motion = true;
                up[0] = false;
                TilingDesktop desktop = overKeyboard(panes, up, in);
                movePanes(desktop, move);
                if (slides(desktop).isEmpty()) continue;
                Map<Long, float[]> stood = walk(desktop, BEGUN, name, jumps);
                rideUp(desktop, up, name, stood, jumps);
                sameLook(name + " ends elsewhere than without motion", shownNow(desktop), end, jumps);
            }
        }
        withoutTitles(in, jumps);
        assertTrue(jumps.size() + " jumps:\n" + String.join("\n", jumps), jumps.isEmpty());
    }

    /** The same as a pane dragged by its title lands: the one it leaves alone turns bare, in the look it has until then. */
    @Test public void theKeyboardTakesADropOnFromWhereItStands() {
        List<String> all = new ArrayList<>();
        int slid = 0;
        for (State[] states : new State[][] {{}, {State.LONE_WINDOW_BARE, State.TITLE_ON_A_LINE}}) {
            java.util.Set<State> in = new java.util.HashSet<>(Arrays.asList(states));
            List<String> jumps = new ArrayList<>();
            for (float[] to : new float[][] {{0.004f, 0.5f}, {0.15f, 0.25f}, {0.85f, 0.25f}, {0.5f, 0.05f}}) {
                String name = in + " dropped at " + Arrays.toString(to) + ", keyboard";
                host.motion = false;
                boolean[] up = {false};
                TilingDesktop still = overKeyboard(2, up, in);
                dropByItsTitle(still, 2, to);
                keyboardUp(still, up);
                Map<Long, float[]> end = shownNow(still);

                host.motion = true;
                up[0] = false;
                TilingDesktop desktop = overKeyboard(2, up, in);
                dropByItsTitle(desktop, 2, to);
                assertFalse(desktop.isNavigating());
                if (slides(desktop).isEmpty()) continue;
                slid++;
                holdAt(desktop, 0f);
                keepTall(desktop.view(), desktop.view().getHeight());
                rideUp(desktop, up, name, walk(desktop, BEGUN, name, jumps), jumps);
                sameLook(name + " ends elsewhere than without motion", shownNow(desktop), end, jumps);
            }
            withoutTitles(in, jumps);
            all.addAll(jumps);
        }
        assertTrue("drops that slid: " + slid, slid >= 6);
        assertTrue(all.size() + " jumps:\n" + String.join("\n", all), all.isEmpty());
    }

    /** Pulls {@code pane} out by its title and lets it go at the share {@code to} of the view. */
    private void dropByItsTitle(TilingDesktop desktop, long pane, float[] to) {
        TilingDesktopView.PaneFrame frame = frame(desktop, pane);
        android.graphics.Rect tab = new android.graphics.Rect();
        frame.mTabBar.tabBounds(0, tab);
        int[] at = inRoot(frame);
        float x = at[0] + tab.exactCenterX(), y = at[1] + tab.exactCenterY();
        float tear = TitleBar.tearPx(activity.getResources().getDisplayMetrics().density);
        int[] page = inRoot(view(desktop));
        com.termux.app.touch.Fingers finger = new com.termux.app.touch.Fingers(root);
        finger.down(0, x, y).move(0, x + 40f, y).move(0, x + 40f, y + tear + 40f);
        assertTrue("carried", desktop.isNavigating());
        finger.move(0, page[0] + view(desktop).getWidth() * to[0], page[1] + view(desktop).getHeight() * to[1]).up(0);
    }

    /** A title on its way to or from a line does not ride: it is where it goes as the keyboard sets off. */
    private static void withoutTitles(java.util.Set<State> in, List<String> jumps) {
        if (in.contains(State.TITLE_ON_A_LINE)) jumps.removeIf(jump -> jump.contains("'s title bar "));
    }

    /** The keyboard comes up under a slide on its way, where the panes show as {@code stood}: no pane jumps. */
    private void rideUp(TilingDesktop desktop, boolean[] up, String name, Map<Long, float[]> stood, List<String> jumps) {
        up[0] = true;
        desktop.beginKeyboardMove(true, 800, -800);
        desktop.keyboardMoveFrame(800f);
        layTall(desktop.view(), 2000);
        sameLook(name + " begins", stood, shownNow(desktop), jumps);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        idle();
        sameLook(name + " is laid out", stood, shownNow(desktop), jumps);
        for (float left = 760f; left >= 0f; left -= 40f) {
            desktop.keyboardMoveFrame(left);
            Map<Long, float[]> now = shownNow(desktop);
            for (long pane : now.keySet()) {
                float[] was = stood.get(pane);
                if (was == null) jumps.add(name + ": pane " + pane + " comes on the way");
                for (int edge = 0; was != null && edge < SOLID; edge++) {
                    if (Math.abs(now.get(pane)[edge] - was[edge]) > 105f) jumps.add(name + " " + left + " from its rest: pane "
                        + pane + "'s " + PARTS[edge] + " " + was[edge] + " -> " + now.get(pane)[edge]);
                }
            }
            stood = now;
        }
        desktop.endKeyboardMove(true);
        idle();
        sameLook(name + " lands", stood, shownNow(desktop), jumps);
    }

    /** The handle between two panes stayed behind, or ran ahead, as the keyboard took their slide over. */
    @Test public void theKeyboardTakesASlidesHandlesOnWithItsPanes() {
        host.motion = true;
        boolean[] up = {false};
        for (boolean there : new boolean[] {true, false}) {
            up[0] = false;
            TilingDesktop desktop = overKeyboard(2, up);
            assertTrue(desktop.setFitPanes(1, false));
            pushTheBottomPaneDown(desktop);
            desktop.focusPane(1);
            landSlides();
            idle();
            TilingDesktopView.Page page = pageOf(frame(desktop, 2));
            desktop.focusPane(2);
            holdAt(desktop, 0.5f);
            float midway = page.handlesNow()[1];
            assertEquals("between them", betweenRows(desktop), midway, 2f);

            up[0] = true;
            desktop.beginKeyboardMove(true, 800, -800);
            desktop.keyboardMoveFrame(800f);
            layTall(desktop.view(), 2000);
            assertEquals("the ride begins there", midway, page.handlesNow()[1], 2f);
            desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
            idle();
            for (float left : new float[] {700f, 400f, 100f}) {
                desktop.keyboardMoveFrame(left);
                assertEquals("between them, " + left, betweenRows(desktop), page.handlesNow()[1], 2f);
            }
            up[0] = there;
            desktop.endKeyboardMove(there);
            if (!there) desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 2000));
            idle();
            assertEquals("landed, " + there, betweenRows(desktop), page.handlesNow()[1], 2f);
        }
    }

    /** New gaps show no handles while their panes slide, the keyboard taking them over or not. */
    @Test public void theKeyboardTakingASlideOverShowsNoHandlesOfNewGapsYet() {
        host.motion = true;
        boolean[] up = {false};
        TilingDesktop desktop = overKeyboard(2, up);
        desktop.split();
        holdAt(desktop, 0.5f);
        TilingDesktopView.Page page = pageOf(frame(desktop, 2));
        assertNull(page.handlesNow());
        up[0] = true;
        desktop.beginKeyboardMove(true, 800, -800);
        desktop.keyboardMoveFrame(400f);
        assertNull("on their way still", page.handlesNow());
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        desktop.endKeyboardMove(true);
        idle();
        assertNotNull("landed", page.handlesNow());
    }

    /** The middle of the gap between panes 1 and 2, one over the other, as they show now. */
    private float betweenRows(@NonNull TilingDesktop desktop) {
        return (shownRows(frame(desktop, 1))[1] + shownRows(frame(desktop, 2))[0]) / 2f;
    }

    /** The keyboard goes back down before it has landed: the panes stand where the slide was going. */
    @Test public void aKeyboardThatTurnsBackLeavesTheSlidesEnd() {
        host.motion = true;
        boolean[] up = {false};
        TilingDesktop desktop = overKeyboard(2, up);
        desktop.split();
        holdAt(desktop, BEGUN);
        up[0] = true;
        desktop.beginKeyboardMove(true, 800, -800);
        desktop.keyboardMoveFrame(500f);
        up[0] = false;
        desktop.keyboardMoveFrame(800f);
        desktop.endKeyboardMove(false);
        idle();
        Map<Long, float[]> after = shownNow(desktop);

        host.motion = false;
        TilingDesktop still = overKeyboard(2, up);
        still.split();
        idle();
        List<String> jumps = new ArrayList<>();
        sameLook("turned back", after, shownNow(still), jumps);
        assertTrue(String.join("\n", jumps), jumps.isEmpty());
    }

    /** {@link #rows}, over a keyboard that takes the panes' room as it is {@code up}. */
    private TilingDesktop overKeyboard(int panes, boolean[] up) {
        return overKeyboard(panes, up, Collections.emptySet());
    }

    private TilingDesktop overKeyboard(int panes, boolean[] up, java.util.Set<State> in) {
        TilingDesktop desktop = rows(panes, in);
        desktop.setPaneLook(in.contains(State.LONE_WINDOW_BARE) ? bareLook(shorteningLook()) : shorteningLook());
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        return desktop;
    }

    /** {@code panes} rows with the last in focus, at rest, on a desktop with nothing kept from the one before. */
    private TilingDesktop rows(int panes, java.util.Set<State> in) {
        for (TilingDesktop before : started) before.onDestroy();
        started.clear();
        root.removeAllViews();
        TilingDesktop.forgetProcessCopy();
        store = new TilingDesktopStore(new File(folder.getRoot(), "tiling-" + java.util.UUID.randomUUID() + ".json"));
        TilingDesktop desktop = start();
        PaneLook.Source look = titleBarLook(in.contains(State.BAR_AT_BOTTOM));
        desktop.setPaneLook(in.contains(State.LONE_WINDOW_BARE) ? bareLook(look) : look);
        boolean onDock = in.contains(State.BAR_AT_BOTTOM);
        if (in.contains(State.TITLE_ON_A_LINE)) desktop.setTitleLineBand(onDock
            ? new android.graphics.Rect(0, 1900, 1000, 1940) : new android.graphics.Rect(0, 60, 1000, 100), 0f, onDock);
        desktop.setFullScreenGrowth(out -> out.bottom = 300);
        desktop.run(TilingInput.Command.DOWN);
        for (int i = 1; i < panes; i++) desktop.run(TilingInput.Command.NEW_PANE);
        if (in.contains(State.PUSHED) && panes > 1) {
            idle();
            assertTrue(desktop.setFitPanes(1, false));
            TilingInput.Zone edge = TilingInput.edge(0, false);
            desktop.onGapDragBegin(edge);
            desktop.onGapDrag(edge, 0f, 900f);
            desktop.onGapDragEnd();
        }
        if (in.contains(State.KEYBOARD_UP)) {
            desktop.setKeyboardUp(() -> true);
            keepTall(desktop.view(), 1200);
            desktop.onRoomChanged();
        }
        landSlides();
        idle();
        assertEquals(panes, shownFrames(desktop).size());
        return desktop;
    }

    /** Runs {@code move}, held at its start where it slides; full screen takes the Dock's room and gives it back. */
    private static void movePanes(TilingDesktop desktop, Move move) {
        List<LandingSlide> before = new ArrayList<>(slides(desktop));
        boolean full = desktop.frontFullScreen();
        move.run(desktop);
        // One that moves nothing leaves the slide on its way where it is.
        if (!slides(desktop).isEmpty() && !slides(desktop).equals(before)) holdAt(desktop, 0f);
        int dock = desktop.frontFullScreen() == full ? 0 : full ? -300 : 300;
        keepTall(desktop.view(), desktop.view().getHeight() + dock);
    }

    /** Takes the slide {@code to} its share of the way: no pane moves faster at one step than the whole way asks. */
    private static Map<Long, float[]> walk(TilingDesktop desktop, float to, String name, List<String> jumps) {
        if (slides(desktop).isEmpty()) return shownNow(desktop);
        android.animation.ValueAnimator motion =
            (android.animation.ValueAnimator) fieldOf(slides(desktop).get(0), "mAnimator");
        float from = motion.getAnimatedFraction() == 0f ? 0f : BEGUN;
        int steps = 10;
        List<Map<Long, float[]>> seen = new ArrayList<>();
        float[] gone = new float[steps + 1];
        for (int i = 0; i <= steps; i++) {
            holdAt(desktop, from + (to - from) * i / steps);
            gone[i] = (float) fieldOf(slides(desktop).get(0), "mT");
            seen.add(shownNow(desktop));
        }
        Map<Long, float[]> last = seen.get(steps);
        for (int i = 1; i <= steps; i++) {
            float share = (gone[i] - gone[i - 1]) / (gone[steps] - gone[0]);
            for (Map.Entry<Long, float[]> now : seen.get(i).entrySet()) {
                float[] before = seen.get(i - 1).get(now.getKey());
                float[] start = seen.get(0).get(now.getKey());
                float[] end = last.get(now.getKey());
                if (before == null || start == null || end == null) {
                    jumps.add(name + " step " + i + ": pane " + now.getKey() + " comes or goes on the way");
                    continue;
                }
                for (int part = 0; part < PARTS.length; part++) {
                    if (part == SOLID) continue;
                    // What shows ends at the pane's side or at the cut, whichever comes first: the cut crosses at most the page.
                    float way = part < CUT ? Math.abs(end[part] - start[part])
                        : Math.max(desktop.view().getHeight(), Math.abs(end[part - CUT] - start[part - CUT]));
                    float most = way * share + 3f;
                    float moved = now.getValue()[part] - before[part];
                    if (part == TEXT && Float.isNaN(now.getValue()[part]) != Float.isNaN(before[part])) {
                        jumps.add(name + " step " + i + ": pane " + now.getKey() + "'s text comes or goes on the way");
                    }
                    if (Math.abs(moved) > most) jumps.add(name + " step " + i + ": pane " + now.getKey() + "'s "
                        + PARTS[part] + " by " + moved + ", at most " + most);
                }
            }
        }
        return last;
    }

    /** How far along a slide is as another move begins. */
    private static final float BEGUN = 0.3f;

    /** What {@link #shownNow} says of a pane, in px on the screen but for how solid the pane and its bar are, 0 to 100. */
    private static final String[] PARTS = {"left", "top", "right", "bottom", "solidity", "text", "title bar", "bar's solidity",
        "cut at the left", "cut at the top", "cut at the right", "cut at the bottom"};
    private static final int SOLID = 4;
    private static final int TEXT = 5;
    private static final int CUT = 8;

    /** Every pane on the page in front, those on their way out too, as it shows now ({@link #PARTS}); NaN: not there. */
    private static Map<Long, float[]> shownNow(TilingDesktop desktop) {
        return shownNow(shownFrames(desktop));
    }

    private static Map<Long, float[]> shownNow(List<TilingDesktopView.PaneFrame> frames) {
        Map<Long, float[]> shown = new java.util.TreeMap<>();
        for (TilingDesktopView.PaneFrame frame : frames) {
            if (frame.getVisibility() != View.VISIBLE) continue;
            float[] box = shownBox(frame);
            float[] cut = cutBox(frame, box);
            float[] shift = new float[2];
            frame.contentShift(shift);
            boolean bar = frame.hasTabBar() && frame.barShown() > 0.02f;
            float barTop = !bar ? Float.NaN : box[1] + frame.barDownPx() + frame.titleBarShiftPx()
                + (frame.mTabBar.atBottom() ? frame.getHeight() - frame.mTabBar.heightPx() : frame.mTabBar.topOffset());
            shown.put(frame.mPaneId, new float[] {box[0], box[1], box[2], box[3], 100f * frame.getAlpha(),
                // A closed pane gave its shell back: only its ground goes.
                frame.terminal() == null ? Float.NaN : box[1] + textTop(frame) + shift[1], barTop, bar ? 100f * frame.barShown() : 0f,
                cut[0], cut[1], cut[2], cut[3]});
        }
        return shown;
    }

    /** What its window leaves to see of {@code frame}, which shows at {@code box}; NaN for a pane wholly out of it. */
    private static float[] cutBox(TilingDesktopView.PaneFrame frame, float[] box) {
        android.graphics.Rect clip = frame.getClipBounds();
        if (clip == null) return box;
        if (clip.isEmpty()) return new float[] {Float.NaN, Float.NaN, Float.NaN, Float.NaN};
        return new float[] {Math.max(box[0], box[0] + clip.left), Math.max(box[1], box[1] + clip.top),
            Math.min(box[2], box[0] + clip.right), Math.min(box[3], box[1] + clip.bottom)};
    }

    /** Adds to {@code jumps} what shows in one and not, or not there, in the other; a pane with no size shows nothing. */
    private static void sameLook(String name, Map<Long, float[]> before, Map<Long, float[]> after, List<String> jumps) {
        java.util.Set<Long> panes = new java.util.TreeSet<>(before.keySet());
        panes.addAll(after.keySet());
        for (long pane : panes) {
            float[] was = before.get(pane);
            float[] is = after.get(pane);
            boolean wasSeen = was != null && seen(was);
            boolean isSeen = is != null && seen(is);
            if (wasSeen != isSeen) jumps.add(name + ": pane " + pane + (isSeen ? " is there at once, " + Arrays.toString(is)
                : " is gone at once, " + Arrays.toString(was)));
            if (!wasSeen || !isSeen) continue;
            for (int part = 0; part < PARTS.length; part++) {
                // A pane that closes gives its text back at once; none gets it late.
                boolean late = part == TEXT && Float.isNaN(was[part]) && !Float.isNaN(is[part]);
                if (late || Math.abs(is[part] - was[part]) > 2f) {
                    jumps.add(name + ": pane " + pane + "'s " + PARTS[part] + " " + was[part] + " -> " + is[part]);
                }
            }
        }
    }

    private static boolean seen(float[] pane) {
        return pane[2] - pane[0] > 1f && pane[3] - pane[1] > 1f && pane[SOLID] > 2f && !Float.isNaN(pane[CUT]);
    }

    /** A gap the finger let go of stands where it was dragged to: no pane goes back to slide there. */
    @Test public void aGapLetGoStaysWhereTheFingerPutIt() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        landSlides();
        int before = bounds(frame(desktop, 1))[3];
        TilingInput.Zone edge = TilingInput.edge(0, false);
        desktop.onGapDragBegin(edge);
        desktop.onGapDrag(edge, 0f, 100f);
        desktop.onGapDragEnd();
        assertTrue("nothing slides", slides(desktop).isEmpty());
        assertEquals(before + 100, bounds(frame(desktop, 1))[3], 1);
    }

    /** A bare window comes in from the screen's edges as it splits: the page's room is cut to the panes' at the end. */
    @Test public void aSplittingWindowIsNotCutAtItsSides() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        View room = (View) window.getParent().getParent();
        int wide = room.getLayoutParams().width;
        assertEquals("edge to edge", desktop.view().getWidth(), wide);

        desktop.split();
        assertFalse(slides(desktop).isEmpty());
        assertEquals("still, as it comes in", wide, room.getLayoutParams().width);
        landSlides();
        assertTrue("the panes' room", room.getLayoutParams().width < wide);
    }

    /** A title on the Dock goes with its pane as the window splits: the pane opening under it has its own there. */
    @Test public void aTitleOnTheDockLeavesWithItsPane() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook(titleBarLook(true)));
        desktop.setTitleLineBand(new android.graphics.Rect(0, 1900, 1000, 1940), 0f, true);
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        assertTrue("on the Dock", window.inLine());

        desktop.split();
        assertFalse(slides(desktop).isEmpty());
        assertTrue("its look held", window.bare());
        assertFalse("its title its own", window.inLine());
        desktop.run(TilingInput.Command.CLOSE);
        landSlides();
        assertTrue("back on the Dock once the pane is", window.bare() && window.inLine());
    }

    /** In Full screen the pane that takes the top gets the camera's room on its way there, not at once. */
    @Test public void aPaneGoingUpToTheCameraClearsItAsItLands() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        desktop.setFullScreenTop(true, CAMERA, 0f);
        landSlides();
        TilingDesktopView.PaneFrame lower = frame(desktop, 2);
        int before = textTop(lower);
        desktop.focusPane(1);
        desktop.run(TilingInput.Command.CLOSE);
        assertEquals("as it leaves", before, textTop(lower));
        assertTextLands(desktop, lower);
        assertEquals("text clear of the camera", 136, screenTop(lower) + textTop(lower));

        // A pane that opens there is laid out clear of it from the start.
        assertTrue(desktop.splitFocused(true));
        TilingDesktopView.PaneFrame opened = frame(desktop, desktop.frontFocusedPaneId());
        assertFalse(slides(desktop).isEmpty());
        int opens = textTop(opened);
        landSlides();
        assertEquals("no drop as it lands", textTop(opened), opens);
        assertEquals("clear too", 136, screenTop(opened) + textTop(opened));
    }

    /** A shell's rows and columns stand clear of a tile's round corners and centred in it: they get there on the way. */
    @Test public void aSlidingShellsGridLandsWhereItWillStand() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        desktop.setBareGroundSink((ground, isBare) -> { });
        paneHost.textSizePx = 23;
        paneHost.configurePaneView(window.terminal());
        idle();
        float[] bare = gridAt(window);

        desktop.split();
        holdAt(desktop, 0f);
        org.junit.Assert.assertArrayEquals("from where it stood", bare, gridAt(window), 1f);
        holdAt(desktop, 1f);
        float[] framed = gridAt(window);
        landSlides();
        idle();
        assertTrue("clear of the corners", framed[0] > bare[0] + 4f);
        org.junit.Assert.assertArrayEquals("a tile", gridAt(window), framed, 1f);

        desktop.run(TilingInput.Command.CLOSE);
        holdAt(desktop, 1f);
        float[] back = gridAt(window);
        landSlides();
        idle();
        org.junit.Assert.assertArrayEquals("bare again", gridAt(window), back, 1f);
        org.junit.Assert.assertArrayEquals(bare, back, 1f);
    }

    /** Where {@code frame}'s shell draws its first cell on the screen, as it is shown now. */
    private static float[] gridAt(TilingDesktopView.PaneFrame frame) {
        com.termux.view.TerminalView terminal = frame.terminal();
        float x = terminal.getHorizontalContentOffset();
        float y = terminal.getVerticalContentOffset();
        for (View v = terminal; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            x += v.getX();
            y += v.getY();
        }
        return new float[] {x, y};
    }

    /**
     * What stands round the window fades as it splits, from the ground it wore: a pane that just
     * opened has none before its shell is dressed, and telling that cut the fade off at its end.
     */
    @Test public void aSplitTellsNoGroundOfAPaneNotDressedYet() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        List<Integer> grounds = new ArrayList<>();
        desktop.setBareGroundSink((ground, isBare) -> grounds.add(ground == null ? 0 : ground.ground));
        idle();
        int worn = grounds.get(grounds.size() - 1);
        assertTrue("a shell's ground", worn != 0);
        grounds.clear();
        desktop.split();
        idle();
        assertEquals("told once, framed now", Collections.singletonList(worn), grounds);
    }

    /**
     * HP office, 01-01: what stands round a bare window was told only once its Workspace was the one in front, and
     * taken back as that was left: the wallpaper lay bare round it all the way in or out.
     */
    @Test public void theGroundWearsTheWindowOfAWorkspaceInSightBesideHome() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        List<String> told = new ArrayList<>();
        desktop.setBareGroundSink((ground, isBare) ->
            told.add(ground == null ? "none" : (isBare ? "bare" : "framed") + " at " + view(desktop).position()));
        idle();
        desktop.run(TilingInput.Command.UP);
        idle();
        assertEquals(0f, view(desktop).position(), 0f);
        assertEquals("Home is all there is", "none", told.get(told.size() - 1));
        told.clear();

        TilingDesktopView view = view(desktop);
        view.placeDragBegin(0);
        for (float px : new float[] {-100f, -400f, -900f}) {
            view.placeDragTo(px, beyond(desktop, Windows.UP), beyond(desktop, Windows.DOWN));
            assertTrue("" + view.position(), view.position() > 0f && view.position() < 1f);
        }
        assertEquals("told once, as its first part shows", 1, told.size());
        assertTrue(told.get(0), told.get(0).startsWith("bare"));
        view.placeDragTo(0f, beyond(desktop, Windows.UP), beyond(desktop, Windows.DOWN));
        assertEquals("gone again", "none", told.get(told.size() - 1));
    }

    /** Nothing stands behind the seam of two Workspaces: seen through there, the wallpaper lay bare in a band. */
    @Test public void aWorkspaceFadesBesideHomeAndNeverBesideAnother() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        startWorkspace(desktop);
        idle();
        TilingDesktopView view = view(desktop);
        assertEquals(2f, view.position(), 0f);
        float reach = view.getHeight();
        view.placeDragBegin(0);
        float lowest = 1f;
        boolean home = false;
        for (float share = 0.05f; share < 2f; share += 0.05f) {
            view.placeDragTo(share * reach, beyond(desktop, Windows.UP), beyond(desktop, Windows.DOWN));
            for (int i = 0; i < view.getChildCount(); i++) {
                View child = view.getChildAt(i);
                if (!(child instanceof TilingDesktopView.Page) || child.getVisibility() != View.VISIBLE) continue;
                if (view.position() >= 1f) assertEquals("at " + view.position(), 1f, child.getAlpha(), 0f);
                else lowest = Math.min(lowest, child.getAlpha());
            }
            home |= view.position() < 0.1f;
        }
        assertTrue("went on to Home", home);
        assertTrue("beside Home: " + lowest, lowest < 0.6f);
    }

    private static com.termux.app.tiling.Beyond beyond(TilingDesktop desktop, int direction) {
        return org.robolectric.util.ReflectionHelpers.callInstanceMethod(desktop, "beyond",
            org.robolectric.util.ReflectionHelpers.ClassParameter.from(int.class, direction));
    }

    /**
     * Under a screen effect the glass round a bare window bends as one with the window's picture. It
     * comes in as the last other pane closes, so it is told the box the window lands in, not the
     * smaller one it still has: bent over that, the screen went dark round it on the way.
     */
    @Test public void theGlassRoundAWindowTurningBareBendsOverTheBoxItLandsIn() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        landSlides();
        idle();
        TilingDesktopView.PaneFrame stays = frame(desktop, 1);
        stays.curved(0.05f, new float[] {0f, 0f, stays.getWidth(), stays.getHeight()});
        List<float[]> told = new ArrayList<>();
        desktop.setBareGroundSink(new TilingDesktop.BareGroundSink() {
            @Override public void wear(@Nullable BareGround ground, boolean bare) {}

            @Override public void curve(float bend, @NonNull float[] rect) {
                told.add(new float[] {bend, rect[2] - rect[0], rect[3] - rect[1]});
            }
        });
        assertTrue("nothing told of a framed window", told.isEmpty());
        int small = stays.getWidth() * stays.getHeight();

        desktop.focusPane(2);
        desktop.run(TilingInput.Command.CLOSE);
        assertFalse(slides(desktop).isEmpty());
        assertFalse("told as the glass starts to come in", told.isEmpty());
        float[] first = told.get(0);
        landSlides();
        idle();
        assertTrue("it grew", stays.getWidth() * stays.getHeight() > small);
        int terminal = stays.getHeight() - stays.getPaddingTop() - stays.getPaddingBottom();
        org.junit.Assert.assertArrayEquals(new float[] {0.05f, stays.getWidth(), terminal}, first, 1f);

        // Framed again, the glass still thins away: it keeps its bend meanwhile.
        told.clear();
        desktop.split();
        assertTrue("told nothing", told.isEmpty());
    }

    /** A short pane's corner is smaller, as its room below the title bar says: its grid still lands in place. */
    @Test public void aShortPanesGridLandsWhereItWillStand() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(solidLook(28, false));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        paneHost.textSizePx = 16;
        paneHost.configurePaneView(window.terminal());
        idle();
        for (int height : new int[] {120, 170, 400}) {
            ViewGroup.LayoutParams laid = window.getLayoutParams();
            laid.height = height;
            window.setLayoutParams(laid);
            idle();
            float[] said = new float[3];
            window.textAt(window.getWidth(), height, said);
            com.termux.view.TerminalView shell = window.terminal();
            // No program runs here, so the shell has no columns to centre yet: the room beside them is added.
            float cell = shell.mRenderer.getFontWidth();
            float beside = (shell.getWidth() - (int) (shell.getWidth() / cell) * cell) / 2f;
            assertEquals(height + " tall", shell.getLeft() + beside, said[0], 1f);
        }
    }

    /** A shell full of lines keeps its last one in sight as its pane gets shorter or taller, as its resize will. */
    @Test public void aFullShellsLastLineStaysInItsPaneOnTheWay() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        paneHost.textSizePx = 16;
        paneHost.configurePaneView(window.terminal());
        idle();
        fill(window.terminal());
        desktop.split();
        for (float share : new float[] {0f, 0.5f, 1f}) {
            holdAt(desktop, share);
            assertLastLineInSight("shorter, " + share, window);
        }
        landSlides();
        idle();

        fill(window.terminal());
        desktop.run(TilingInput.Command.CLOSE);
        for (float share : new float[] {0f, 0.5f, 1f}) {
            holdAt(desktop, share);
            assertLastLineInSight("taller, " + share, window);
        }
        assertTrue("the lines above come with it", window.terminal().linesAbovePx() > 0);
        landSlides();
        assertEquals("and end with it", 0, window.terminal().linesAbovePx());
        org.junit.Assert.assertNull(window.terminal().getClipBounds());
    }

    /** Emulator, 12-24: under a gap's drag the text hung from its pane's top and fell to its place as the finger lifted. */
    @Test public void aFullShellsLastLineStaysInItsPaneAsAGapIsDragged() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
        paneHost.textSizePx = 16;
        for (TilingDesktopView.PaneFrame pane : new TilingDesktopView.PaneFrame[] {top, bottom}) {
            paneHost.configurePaneView(pane.terminal());
            idle();
            fill(pane.terminal());
        }
        float below = lastLineBottom(bottom);
        TilingInput.Zone edge = TilingInput.edge(0, false);
        desktop.onGapDragBegin(edge);
        for (float down : new float[] {1f, 37f, 100f, 60f, -80f}) {
            desktop.onGapDrag(edge, 0f, down);
            assertLastLineInSight("above the gap, " + down, top);
            assertEquals("below it the text stands still, " + down, below, lastLineBottom(bottom), 2f);
        }
        desktop.onGapDrag(edge, 0f, 100f);
        assertTrue("the lines above come into the room", top.terminal().linesAbovePx() > 0);
        desktop.onGapDragEnd();
        assertEquals(0f, top.getChildAt(0).getTranslationY(), 0f);
    }

    /** What a gap let go between two lines leaves goes in a moment, and not under a split that begins within it. */
    @Test public void theRestOfALineLandsAsTheGapIsLetGo() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        landSlides();
        idle();
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        paneHost.textSizePx = 16;
        paneHost.configurePaneView(top.terminal());
        idle();
        float slop = android.view.ViewConfiguration.get(activity).getScaledTouchSlop();
        for (boolean split : new boolean[] {false, true}) {
            fill(top.terminal());
            float line = top.terminal().mRenderer.getFontLineSpacing();
            int[] below = inRoot(frame(desktop, 2));
            float x = below[0] + 40f;
            float y = below[1] - 2f;
            long now = android.os.SystemClock.uptimeMillis();
            touch(android.view.MotionEvent.ACTION_DOWN, now, now, x, y);
            touch(android.view.MotionEvent.ACTION_MOVE, now, now + 16, x, y + slop + 1f);
            touch(android.view.MotionEvent.ACTION_MOVE, now, now + 32, x, y + slop + line * 2.5f);
            assertTrue("the lines above come into the room", top.terminal().linesAbovePx() > 0);
            touch(android.view.MotionEvent.ACTION_UP, now, now + 48, x, y + slop + line * 2.5f);
            assertEquals("and end with the drag", 0, top.terminal().linesAbovePx());
            float left = Math.abs(top.getChildAt(0).getTranslationY());
            assertTrue("part of a line: " + left, left >= 1f && left < line);
            if (split) {
                desktop.focusPane(1);
                desktop.split();
                holdAt(desktop, 0.5f);
                float stands = top.getChildAt(0).getTranslationY();
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(StackMotion.FADE_MS + 50L));
                assertEquals("the split alone moves the text", stands, top.getChildAt(0).getTranslationY(), 0f);
            }
            landSlides();
            idle();
            assertEquals(0f, top.getChildAt(0).getTranslationY(), 0f);
        }
    }

    /** The lines above a shell that ends bare show over its grid only where a bare window shows them there. */
    @Test public void theLinesAboveEndWhereABareWindowShowsThem() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        paneHost.textSizePx = 16;
        paneHost.configurePaneView(window.terminal());
        for (boolean shown : new boolean[] {false, true}) {
            desktop.setTopRowShowsHistory(shown);
            desktop.split();
            landSlides();
            idle();
            fill(window.terminal());
            desktop.run(TilingInput.Command.CLOSE);
            holdAt(desktop, 1f);
            com.termux.view.TerminalView terminal = window.terminal();
            float from = gridAt(window)[1] - terminal.getVerticalContentOffset() + terminal.getClipBounds().top;
            // The bare look lands with them still there: gone by then, they would fade in from nothing.
            int[] landed = {-1};
            ((TilingDesktopView) desktop.view()).setLookLanded((frame, pane) -> landed[0] = terminal.linesAbovePx());
            landSlides();
            idle();
            if (shown) assertTrue("there as it lands: " + landed[0], landed[0] > 0);
            float top = 0f;
            for (View v = window; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) top += v.getY();
            float[] text = new float[3];
            window.textAt(window.getWidth(), window.getHeight(), text);
            if (shown) assertTrue("up to the window's top: " + from + " " + top, from <= top + 1f);
            else assertEquals("none over the grid", top + text[1], from, 1f);
        }
    }

    /** The lines a lone window shows over its grid, under its title: gone in the first frame to full screen, faded in after the way back. */
    @Test public void theLinesUnderTheTitleStayOnTheWayToFullScreenAndBack() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.setTitleLineBand(new android.graphics.Rect(0, 60, 1000, 100), 0f, false);
        desktop.setTopRowShowsHistory(true);
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        com.termux.view.TerminalView terminal = window.terminal();
        paneHost.textSizePx = 16;
        paneHost.configurePaneView(terminal);
        idle();
        fill(terminal);
        assertTrue("shown at rest", window.historyBand());
        int over = window.textTopInsetPx();

        assertTrue(desktop.setFrontFullScreen(true));
        holdAt(desktop, 0f);
        assertTrue("drawn", terminal.linesAbovePx() >= over);
        assertTrue("and whole in the first frame", terminal.gridTopPx() - terminal.getClipBounds().top >= over);
        landSlides();
        idle();
        assertEquals(0, terminal.linesAbovePx());

        int[] landed = {-1};
        ((TilingDesktopView) desktop.view()).setLookLanded((frame, pane) -> landed[0] = terminal.linesAbovePx());
        assertTrue(desktop.setFrontFullScreen(false));
        landSlides();
        idle();
        assertTrue("there as it lands: " + landed[0], landed[0] > 0);
        assertEquals("and end with it", 0, terminal.linesAbovePx());
    }

    /** With the title bars at the bottom the last line stood cut in half there until the pane landed. */
    @Test public void theLastLineShowsWholeAsItsTitleGoesFromUnderIt() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook(titleBarLook(true)));
        desktop.setTitleLineBand(new android.graphics.Rect(0, 1900, 1000, 1940), 0f, true);
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        com.termux.view.TerminalView terminal = window.terminal();
        paneHost.textSizePx = 16;
        paneHost.configurePaneView(terminal);
        idle();
        fill(terminal);
        int bar = window.getPaddingBottom();
        assertTrue("room for the title: " + bar, bar > 0);

        assertTrue(desktop.setFrontFullScreen(true));
        int tint = 0x40FFFFFF;
        ((android.graphics.Paint) fieldOf(window, "mDragGround")).setColor(tint);
        ((ViewGroup) window).getChildAt(0).setBackground(new android.graphics.drawable.ColorDrawable(tint));
        holdAt(desktop, 1f);
        int shown = Math.round(window.shownHeight());
        android.graphics.Bitmap drawn = android.graphics.Bitmap.createBitmap(
            window.getWidth(), shown, android.graphics.Bitmap.Config.ARGB_8888);
        window.draw(new android.graphics.Canvas(drawn));
        for (int y = shown - 3 * bar; y < shown - 2; y++) {
            assertEquals("the shell's ground once, row " + (shown - y) + " from the bottom", 0x40,
                android.graphics.Color.alpha(drawn.getPixel(window.getWidth() / 2, y)), 1);
        }
    }

    /** A Linux window growing to full screen: its app's own colour stands where the app has not drawn yet. */
    @Test public void aGrowingLinuxWindowStandsOnItsAppsColour() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        host.linux.views.put(70L, new DrawnApp());
        desktop.linuxWindowOpened(70, "firefox", "Firefox", false);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, desktop.paneOfLinux(70));
        int before = window.getHeight();

        assertTrue(desktop.setFrontFullScreen(true));
        holdAt(desktop, 1f);
        int shown = Math.round(window.shownHeight());
        assertTrue("it grew: " + before + " to " + shown, shown > before + 20);
        android.graphics.Bitmap drawn = android.graphics.Bitmap.createBitmap(
            Math.round(window.shownWidth()), shown, android.graphics.Bitmap.Config.ARGB_8888);
        window.draw(new android.graphics.Canvas(drawn));
        View app = ((ViewGroup) window).getChildAt(0);
        int drew = Math.round(app.getBottom() + app.getTranslationY());
        assertEquals("under what it drew", 0xFF445566, drawn.getPixel(drawn.getWidth() / 2, (drew + shown) / 2));
    }

    /** An app beside the window in use neither takes the screen nor hands it to that window. */
    @Test public void aLinuxAppGetsTheWholeScreenOnlyWhileItsWindowIsInUse() {
        TilingDesktop desktop = start();
        desktop.linuxWindowOpened(70, "firefox", "Firefox", false);
        idle();
        long app = desktop.paneOfLinux(70);
        desktop.focusPane(1L);
        idle();
        assertNotEquals("the terminal is in use", app, desktop.frontFocusedPaneId());
        assertFalse(desktop.setLinuxFullScreen(70, true));
        assertFalse(desktop.frontFullScreen());

        desktop.showLinuxWindow(70);
        idle();
        assertTrue(desktop.setLinuxFullScreen(70, true));
        assertTrue(desktop.isLinuxFullScreen(70));
        assertTrue(desktop.setLinuxFullScreen(70, false));
        assertFalse(desktop.isLinuxFullScreen(70));
    }

    /** A Float an app fills the screen from is the same Float after it. */
    @Test public void aFloatedLinuxAppGetsTheWholeScreenAndGoesBackToItsFloat() {
        TilingDesktop desktop = start();
        desktop.linuxWindowOpened(70, "firefox", "Firefox", false);
        idle();
        desktop.run(TilingInput.Command.FLOAT);
        idle();
        long app = desktop.paneOfLinux(70);
        assertTrue(desktop.stack().pane(app).isFloat());

        assertTrue(desktop.setLinuxFullScreen(70, true));
        assertTrue(desktop.isLinuxFullScreen(70));
        assertTrue(desktop.setLinuxFullScreen(70, false));
        assertTrue(desktop.stack().pane(app).isFloat());
    }

    /** A closing app's view may stay in its pane: the pane slides shut in its glass, not as a slab of the app's colour. */
    @Test public void aClosingLinuxWindowGoesInItsGlass() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        DrawnApp app = new DrawnApp();
        host.linux.views.put(70L, app);
        host.linux.keepsParked = true;
        desktop.linuxWindowOpened(70, "firefox", "Firefox", false);
        idle();
        landSlides();
        TilingDesktopView.PaneFrame window = frame(desktop, desktop.paneOfLinux(70));
        app.setBackground(null);

        desktop.linuxWindowGone(70);
        assertEquals("on its way out", 1, slides(desktop).get(0).leaving().size());
        holdAt(desktop, 0.3f);
        for (int colour : columnOf(window)) assertNotEquals(0xFF445566, colour);
    }

    /** A shell that ended beside a Linux window went over bare wallpaper: that window had no shell's ground to lend it. */
    @Test public void aShellClosingBesideALinuxWindowGoesInItsOwnGlass() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        host.linux.views.put(70L, new DrawnApp());
        desktop.linuxWindowOpened(70, "firefox", "Firefox", false);
        idle();
        landSlides();
        TilingDesktopView.PaneFrame shell = frame(desktop, 1);
        ((ViewGroup) shell).getChildAt(0).setBackground(new android.graphics.drawable.ColorDrawable(0x40FFFFFF));

        // The view of a shell that ended is taken before the desktop hears of it (TerminalPaneController).
        ((ViewGroup) shell).removeViewAt(0);
        desktop.onHostedShellEnded(1L);
        assertSame("on its way out", shell, slides(desktop).get(0).leaving().get(0));
        holdAt(desktop, 0.3f);
        int[] column = columnOf(shell);
        assertEquals(0x40, android.graphics.Color.alpha(column[column.length / 2]), 1);

        desktop.beginKeyboardMove(true, 800, -800);
        desktop.keyboardMoveFrame(700f);
        assertNotNull("still on its way out", shell.getParent());
        column = columnOf(shell);
        assertEquals("with the keyboard coming up", 0x40, android.graphics.Color.alpha(column[column.length / 2]), 1);
    }

    /** An app that draws its whole view, and the room it grows into in the colour of its last row. */
    private final class DrawnApp extends View implements AppGround {
        DrawnApp() {
            super(activity);
            setBackgroundColor(0xFF445566);
        }

        @Override public int appGround() {
            return 0xFF445566;
        }
    }

    /** The room of a title that has faded away stood empty, a strip of wallpaper, until the window landed. */
    @Test public void noGapStandsWhereALoneWindowsTitleFaded() {
        noGapWhereTheTitleFaded(false);
    }

    /** The same with the title bars at the bottom, the line on the Dock. */
    @Test public void noGapStandsWhereALoneWindowsTitleFadedOnTheDock() {
        noGapWhereTheTitleFaded(true);
    }

    private void noGapWhereTheTitleFaded(boolean onDock) {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(onDock ? bareLook(titleBarLook(true)) : bareLook());
        desktop.setTitleLineBand(onDock ? new android.graphics.Rect(0, 1900, 1000, 1940)
            : new android.graphics.Rect(0, 60, 1000, 100), 0f, onDock);
        desktop.run(TilingInput.Command.DOWN);
        host.linux.views.put(70L, new DrawnApp());
        desktop.linuxWindowOpened(70, "firefox", "Firefox", false);
        idle();
        landSlides();
        desktop.onHostedShellEnded(1L);
        idle();
        landSlides();
        TilingDesktopView.PaneFrame window = frame(desktop, desktop.paneOfLinux(70));
        assertTrue("its title is the line", window.inLine());

        assertTrue(desktop.setFrontFullScreen(true));
        holdAt(desktop, 1f);
        int[] in = columnOf(window);
        int inTop = Math.round(window.getTop() + window.getTranslationY());
        landSlides();
        idle();
        int room = window.getTop() + window.getPaddingTop();
        for (int row = 2; row < 60; row++) {
            assertEquals("row " + row + " as it goes", 0xFF445566,
                in[onDock ? in.length - 1 - row : room - inTop + row]);
        }

        assertTrue(desktop.setFrontFullScreen(false));
        holdAt(desktop, 0f);
        int[] back = columnOf(window);
        int backTop = Math.round(window.getTop() + window.getTranslationY());
        for (int row = 2; row < 60; row++) {
            assertEquals("row " + row + " as it comes back", 0xFF445566,
                back[onDock ? back.length - 1 - row : room - backTop + row]);
        }
    }

    /** The pixels down the middle of {@code frame} as it is drawn now. */
    private static int[] columnOf(TilingDesktopView.PaneFrame frame) {
        int width = Math.round(frame.shownWidth()), height = Math.round(frame.shownHeight());
        android.graphics.Bitmap drawn = android.graphics.Bitmap.createBitmap(width, height,
            android.graphics.Bitmap.Config.ARGB_8888);
        frame.draw(new android.graphics.Canvas(drawn));
        int[] column = new int[height];
        drawn.getPixels(column, 0, 1, width / 2, 0, 1, height);
        return column;
    }

    /** Fills the shell's screen as it is laid out, with a hundred lines above it. */
    private static void fill(com.termux.view.TerminalView terminal) {
        int columns = (int) (terminal.getWidth() / terminal.mRenderer.getFontWidth());
        int rows = (terminal.getHeight() - terminal.mRenderer.getFontLineSpacingAndAscent())
            / terminal.mRenderer.getFontLineSpacing();
        com.termux.terminal.TerminalEmulator emulator =
            new com.termux.terminal.TerminalEmulator(new com.termux.terminal.TerminalOutput() {
                @Override public void write(byte[] data, int offset, int count) { }
                @Override public void titleChanged(String oldTitle, String newTitle) { }
                @Override public void onCopyTextToClipboard(String text) { }
                @Override public void onPasteTextFromClipboard() { }
                @Override public void onBell() { }
                @Override public void onColorsChanged() { }
            }, false, columns, rows, 10, 20, 500, null);
        byte[] line = "line\r\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        for (int i = 0; i < rows + 100; i++) emulator.append(line, line.length);
        terminal.mEmulator = emulator;
    }

    /** The bottom of the screen's last line is in the pane's box, less than three lines off its bottom. */
    private static float lastLineBottom(TilingDesktopView.PaneFrame frame) {
        com.termux.view.TerminalView terminal = frame.terminal();
        return gridAt(frame)[1] + terminal.mRenderer.getFontLineSpacingAndAscent()
            + terminal.mEmulator.mRows * terminal.mRenderer.getFontLineSpacing();
    }

    private static void assertLastLineInSight(String when, TilingDesktopView.PaneFrame frame) {
        int line = frame.terminal().mRenderer.getFontLineSpacing();
        float bottom = lastLineBottom(frame);
        float box = 0f;
        for (View v = frame; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) box += v.getY();
        box += frame.shownHeight();
        assertTrue(when + ": " + bottom + " in " + box, bottom <= box + 1f && bottom > box - 3 * line);
    }

    /** The glass as a pane wears it: where it is bent, and how far outside the pane its edge stands. */
    private static final class ToldGlass extends android.graphics.drawable.ColorDrawable
            implements com.termux.app.chrome.ScreenCurve.Curved, com.termux.app.chrome.GlassEdge.Edged {
        final float[] bent = new float[4];
        float edgeOut = com.termux.app.chrome.GlassEdge.AS_DRESSED;

        @Override public void setScreenCurve(float bend, float left, float top, float right, float bottom) {
            bent[0] = left;
            bent[1] = top;
            bent[2] = right;
            bent[3] = bottom;
        }

        @Override public void setEdgeOut(float share) {
            edgeOut = share;
        }
    }

    /** Where the pane's terminal picture is, in the frame's own px: what a screen effect bends and covers. */
    private static float[] pictureOf(TilingDesktopView.PaneFrame frame) {
        com.termux.app.terminal.PaneContentFrame shell = shellPaneIn(frame);
        float[] picture = new float[4];
        shell.retroBend(picture);
        for (View v = shell; v != frame; v = (View) v.getParent()) {
            picture[0] += v.getX();
            picture[1] += v.getY();
            picture[2] += v.getX();
            picture[3] += v.getY();
        }
        return picture;
    }

    /**
     * Under a screen effect a pane's picture, and the glass bent with it, are as large as the pane
     * from the first frame of a split or a close to the last: neither jumps as it starts or lands.
     */
    @Test public void aScreensPictureGrowsAndShrinksWithItsPane() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        for (boolean opens : new boolean[] {true, false}) {
            String way = opens ? "a split" : "a close";
            float[] before = pictureOf(window);
            if (opens) desktop.split();
            else desktop.run(TilingInput.Command.CLOSE);
            ToldGlass glass = new ToldGlass();
            window.setBackground(glass);
            window.curved(0.1f, before);
            holdAt(desktop, 0f);
            org.junit.Assert.assertArrayEquals(way + " starts from it", before, pictureOf(window), 1f);
            holdAt(desktop, 0.5f);
            float[] half = pictureOf(window);
            org.junit.Assert.assertArrayEquals(way + ", its glass", half, glass.bent, 1f);
            holdAt(desktop, 1f);
            float[] last = pictureOf(window);
            landSlides();
            idle();
            float[] after = pictureOf(window);
            org.junit.Assert.assertArrayEquals(way + " ends on it", after, last, 1f);
            assertTrue(way + " is under way: " + before[3] + ", " + half[3] + ", " + after[3],
                (half[3] - before[3]) * (after[3] - half[3]) > 0f);
        }
    }

    /** A bare window has no glass edge: as it splits its edge comes in with its box, and goes out again as it closes. */
    @Test public void aBareWindowsGlassEdgeComesInAsItSplits() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        for (boolean opens : new boolean[] {true, false}) {
            if (opens) desktop.split();
            else desktop.run(TilingInput.Command.CLOSE);
            ToldGlass glass = new ToldGlass();
            window.setBackground(glass);
            holdAt(desktop, 0f);
            float from = opens ? 1f : 0f;
            assertEquals("as it was", from, window.edgeOut(), 0f);
            holdAt(desktop, 0.5f);
            assertTrue("on its way: " + glass.edgeOut, glass.edgeOut > 0f && glass.edgeOut < 1f);
            holdAt(desktop, 1f);
            assertEquals("where it lands", 1f - from, glass.edgeOut, 0f);
            landSlides();
            idle();
            assertEquals(1f - from, window.edgeOut(), 0f);
        }
    }

    /** A shell's tab says its folder from before it starts, and keeps it as its pane goes: an ended one has none to ask. */
    @Test public void anEndedShellKeepsItsTabsName() throws Exception {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long pane = desktop.frontFocusedPaneId();
        TerminalSession shell = host.live.get(host.created.get(host.created.size() - 1).mHandle);
        assertEquals("the folder it will start in", "/", desktop.foldTabName(pane));
        java.lang.reflect.Field pid = TerminalSession.class.getDeclaredField("mShellPid");
        pid.setAccessible(true);
        // This test's own process stands in for the shell's: it has a folder to ask for.
        pid.setInt(shell, Integer.parseInt(new java.io.File("/proc/self").getCanonicalFile().getName()));
        String said = desktop.foldTabName(pane);
        assertTrue("its folder: " + said, said.length() > 1 && said.startsWith("/"));
        pid.setInt(shell, -1);
        assertEquals(said, desktop.foldTabName(pane));
    }

    /** A window that splits takes its title off the row's line to its own top edge, one way with its text. */
    @Test public void aTitleUnderTheRowLeavesWithItsPane() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.setTitleLineBand(new android.graphics.Rect(0, 60, 1000, 100), 0f, false);
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        assertTrue("on the line", window.inLine());
        int inset = window.textTopInsetPx();

        desktop.split();
        assertFalse("its own from the start", window.inLine());
        assertTrue("its look held", window.bare());
        assertEquals("its shell is not laid out again on the way", inset, window.textTopInsetPx());
        for (float share : new float[] {0f, 0.5f, 1f}) {
            holdAt(desktop, share);
            assertEquals("its title stays right over its text", textAt(window),
                window.getTop() + window.getTranslationY() + window.mTabBar.barBox().bottom + window.barDownPx(), 1f);
        }
        float landed = window.getTop() + window.getTranslationY() + window.mTabBar.barBox().top + window.barDownPx();
        landSlides();
        assertEquals("no jump as it lands", landed, window.getTop() + window.mTabBar.barBox().top, 1f);
        assertEquals(0f, window.barDownPx(), 0f);
    }

    /** Another tab of a bare window comes to the front, or its front one closes: the title line stays all the while. */
    @Test public void theTitleLineStaysAsABareWindowChangesTabs() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.setTitleLineBand(new android.graphics.Rect(0, 60, 1000, 100), 0f, false);
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.split();
        idle();
        long second = desktop.frontFocusedPaneId();
        assertTrue(desktop.joinTab(second, 1));
        idle();
        List<Float> shares = new ArrayList<>();
        desktop.setTitleLineSink((windows, atBottom, atOnce) -> {
            if (windows.isEmpty()) shares.add(-1f);
        });
        desktop.setTitleLineShare((s, atOnce) -> shares.add(s));
        idle();
        assertEquals("whole at rest", 1f, shares.get(shares.size() - 1), 0f);
        shares.clear();

        desktop.onTabPressed(1);
        idle();
        assertTrue("the other tab in front", frame(desktop, 1).inLine());
        desktop.run(TilingInput.Command.CLOSE);
        idle();
        assertTrue("alone now", frame(desktop, second).inLine());
        for (float share : shares) assertEquals("whole all the while: " + shares, 1f, share, 0f);
    }

    /**
     * A lone window's title line draws in with its title as the window splits, and comes out with it
     * as the window is alone again: no jump at either end of either way, and never a fade.
     */
    @Test public void aTitleLineDrawsInAndOutWithItsWindowsTitle() {
        titleLineDrawsInAndOut(false);
    }

    /** The same with the title bars at the bottom, the line on the Dock. */
    @Test public void aTitleLineOnTheDockDrawsInAndOutWithItsWindowsTitle() {
        titleLineDrawsInAndOut(true);
    }

    private void titleLineDrawsInAndOut(boolean onDock) {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(onDock ? bareLook(titleBarLook(true)) : bareLook());
        desktop.setTitleLineBand(onDock ? new android.graphics.Rect(0, 1900, 1000, 1940)
            : new android.graphics.Rect(0, 60, 1000, 100), 0f, onDock);
        desktop.run(TilingInput.Command.DOWN);
        idle();
        float[] share = {-1f};
        boolean[] faded = {false};
        desktop.setBareGroundSink((ground, isBare) -> { });
        desktop.setTitleLineSink((windows, atBottom, atOnce) -> { });
        desktop.setTitleLineShare((s, atOnce) -> {
            faded[0] |= (s > 0f) != (share[0] > 0f) && !atOnce;
            share[0] = s;
        });
        assertEquals("whole while alone", 1f, share[0], 0f);
        faded[0] = false;

        desktop.split();
        assertLineGoes(desktop, share, 1f, 0f);
        landSlides();
        idle();
        assertEquals("none over two panes", 0f, share[0], 0f);

        desktop.run(TilingInput.Command.CLOSE);
        assertLineGoes(desktop, share, 0f, 1f);
        landSlides();
        idle();
        assertEquals("whole again", 1f, share[0], 0f);
        assertFalse("it never fades", faded[0]);
    }

    /** Full screen takes a lone window's title line with it, and back: it came back whole in the last frame. */
    @Test public void aTitleLineGoesWithItsWindowToFullScreenAndBack() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.setTitleLineBand(new android.graphics.Rect(0, 60, 1000, 100), 0f, false);
        desktop.run(TilingInput.Command.DOWN);
        // The second in its row: full screen stands it where the first is, and it slides from its own place.
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        landSlides();
        float[] share = {-1f};
        float[] least = {1f};
        desktop.setBareGroundSink((ground, isBare) -> { });
        desktop.setTitleLineSink((windows, atBottom, atOnce) -> { });
        desktop.setTitleLineShare((s, atOnce) -> {
            share[0] = s;
            least[0] = Math.min(least[0], s);
        });
        TilingDesktopView.PaneFrame window = frame(desktop, 2);
        assertEquals("whole at rest", 1f, share[0], 0f);

        assertTrue(desktop.setFrontFullScreen(true));
        assertLineGoes(desktop, share, 1f, 0f);
        landSlides();
        idle();
        assertFalse("no title in full screen", window.hasTabBar());

        assertTrue(desktop.setFrontFullScreen(false));
        // Turned meanwhile: the row says where its line stands now as it comes back.
        desktop.setTitleLineBand(new android.graphics.Rect(0, 90, 1000, 130), 0f, false);
        assertLineGoes(desktop, share, 0f, 1f);
        assertEquals("its title whole as it gets there", 1f, window.barShown(), 0.001f);
        float there = window.getTop() + window.getTranslationY() + window.mTabBar.barBox().top + window.barDownPx();
        least[0] = 1f;
        landSlides();
        idle();
        assertEquals("no blink as it lands", 1f, least[0], 0f);
        assertEquals("no jump as it lands", there, window.getTop() + window.mTabBar.barBox().top, 1f);
        assertTrue("on the line", window.inLine());
        assertEquals("whole again", 1f, share[0], 0f);
    }

    /** A split window comes back from full screen beside a lone one: that one's title line stays away. */
    @Test public void aTitleLineStaysAwayAsASplitWindowComesBackFromFullScreen() {
        float[] share = {-1f};
        TilingDesktop desktop = splitBesideALoneWindow(share);
        assertTrue(desktop.setFrontFullScreen(true));
        landSlides();
        idle();

        assertTrue(desktop.setFrontFullScreen(false));
        for (int i = 0; i <= 10; i++) {
            assertEquals("none of it, step " + i, 0f, share[0], 0.001f);
            holdAt(desktop, i / 10f);
        }
        landSlides();
        idle();
        assertEquals("nor as it lands", 0f, share[0], 0.001f);
    }

    /** The maximised one of two panes closes: the other opens alone and has its title from the start. */
    @Test public void aPaneThatOpensAloneHasItsTitleLineAtOnce() {
        float[] share = {-1f};
        TilingDesktop desktop = splitBesideALoneWindow(share);
        desktop.run(TilingInput.Command.MAXIMISE);
        landSlides();
        idle();

        desktop.run(TilingInput.Command.CLOSE);
        assertEquals("whole as it opens", 1f, share[0], 0.001f);
        landSlides();
        idle();
        assertEquals("and there", 1f, share[0], 0.001f);
    }

    /** One pane alone in the first window, two in the second, which is in front; the line's share goes into {@code share}. */
    private TilingDesktop splitBesideALoneWindow(float[] share) {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.setTitleLineBand(new android.graphics.Rect(0, 60, 1000, 100), 0f, false);
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.split();
        landSlides();
        idle();
        desktop.setBareGroundSink((ground, isBare) -> { });
        desktop.setTitleLineSink((windows, atBottom, atOnce) -> { });
        desktop.setTitleLineShare((s, atOnce) -> share[0] = s);
        return desktop;
    }

    /** Through {@code desktop}'s slide the line's {@code share} goes from {@code from} to {@code to}, no step large. */
    private static void assertLineGoes(TilingDesktop desktop, float[] share, float from, float to) {
        assertEquals("before the first frame", from, share[0], 0.001f);
        float last = from;
        for (int i = 0; i <= 50; i++) {
            holdAt(desktop, i / 50f);
            assertTrue("one way: " + last + " to " + share[0], to > from ? share[0] >= last : share[0] <= last);
            assertEquals("no jump at " + i, last, share[0], 0.2f);
            last = share[0];
        }
        assertEquals("at the end", to, last, 0.001f);
    }

    /** Split again while the last pane still goes back to its line: its title goes on from where it stands. */
    @Test public void aTitleTurnedBackGoesOnFromWhereItStands() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.setTitleLineBand(new android.graphics.Rect(0, 60, 1000, 100), 0f, false);
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.split();
        landSlides();
        TilingDesktopView.PaneFrame left = frame(desktop, desktop.frontFocusedPaneId());
        desktop.focusPane(1);
        idle();
        desktop.run(TilingInput.Command.CLOSE);
        holdAt(desktop, 0.5f);
        float down = left.barDownPx();
        assertTrue("on its way", down > 1f);

        desktop.split();
        assertEquals("from there", down, left.barDownPx(), 1f);
        landSlides();
        assertEquals("its own place", 0f, left.barDownPx(), 0f);
    }

    /** On the way to its line the pane keeps one even tint below its title: the ground beside the text never lies on it. */
    @Test public void aPaneGoingToItsLineIsTintedOnce() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.setTitleLineBand(new android.graphics.Rect(0, 60, 1000, 100), 0f, false);
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.split();
        landSlides();
        TilingDesktopView.PaneFrame stays = frame(desktop, desktop.frontFocusedPaneId());
        desktop.focusPane(1);
        idle();
        desktop.run(TilingInput.Command.CLOSE);
        holdAt(desktop, 0.5f);
        assertTrue("on its way", stays.barDownPx() > 1f);

        int tint = 0x40FFFFFF;
        ((android.graphics.Paint) fieldOf(stays, "mDragGround")).setColor(tint);
        ((ViewGroup) stays).getChildAt(0).setBackground(new android.graphics.drawable.ColorDrawable(tint));
        android.graphics.Bitmap drawn = android.graphics.Bitmap.createBitmap(
            stays.getWidth(), stays.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
        stays.draw(new android.graphics.Canvas(drawn));
        int below = Math.round(stays.getPaddingTop() + stays.barDownPx());
        for (int y = below + 1; y < below + 200; y++) {
            assertEquals("row " + (y - below) + " under the title", 0x40,
                android.graphics.Color.alpha(drawn.getPixel(stays.getWidth() / 2, y)), 1);
        }
    }

    /** Under a terminal effect the pane's own tint stays off the terminal's ground, over a title that leaves too. */
    @Test public void aTerminalsGroundIsNotTintedAgainOverALeavingTitle() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.setTitleLineBand(new android.graphics.Rect(0, 60, 1000, 100), 0f, false);
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        desktop.split();
        holdAt(desktop, 0.3f);
        ((ViewGroup) window).getChildAt(0).setBackground(new android.graphics.drawable.ColorDrawable(0xFFFFFFFF));
        window.tinted(0xFF808080);
        android.graphics.Bitmap drawn = android.graphics.Bitmap.createBitmap(
            window.getWidth(), window.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
        window.draw(new android.graphics.Canvas(drawn));
        int title = Math.round(window.mTabBar.barBox().top + window.barDownPx());
        assertTrue("the title is on its way: " + title, title > 10);
        for (int y = 2; y < title - 2; y++) {
            assertEquals("row " + y + " over the title", 0xFFFFFFFF, drawn.getPixel(window.getWidth() / 2, y));
        }
    }

    /** Full screen in the middle of a split: the split's end leaves the screen's room alone. */
    @Test public void fullScreenInTheMiddleOfASplitKeepsTheWholeRoom() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        View room = (View) frame(desktop, 1).getParent().getParent();
        desktop.split();
        holdAt(desktop, 0.5f);
        assertTrue(desktop.setFrontFullScreen(true));
        idle();
        assertTrue("the motion ended", slides(desktop).isEmpty());
        assertEquals("the whole width", desktop.view().getWidth(), room.getLayoutParams().width);
        assertTrue(desktop.frontFullScreen());
        assertTrue("the page knows", pageOf(frame(desktop, desktop.frontFocusedPaneId())).picture().fullScreen());
    }

    /**
     * A pane's text goes with its pane and lands where the layout has it, no jump at the end: as a
     * bare window under a title line splits, and as its upper pane closes and the lower goes bare.
     */
    @Test public void aSlidingPanesTextLandsWhereItWillStand() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.setTitleLineBand(new android.graphics.Rect(0, 60, 1000, 100), 0f, false);
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame first = frame(desktop, 1);
        assertTrue(first.inLine());

        desktop.split();
        long lower = desktop.frontFocusedPaneId();
        assertTextLands(desktop, first);

        desktop.focusPane(1);
        idle();
        List<Boolean> told = new ArrayList<>();
        desktop.setBareGroundSink((ground, isBare) -> { });
        desktop.setTitleLineSink((windows, atBottom, atOnce) -> told.add(atOnce));
        told.clear();
        desktop.run(TilingInput.Command.CLOSE);
        TilingDesktopView.PaneFrame left = frame(desktop, lower);
        for (float share : new float[] {0f, 0.5f, 1f}) {
            holdAt(desktop, share);
            assertEquals("its title stays right over its text", textAt(left),
                left.getTop() + left.getTranslationY() + left.mTabBar.barBox().bottom + left.barDownPx(), 1f);
        }
        assertFalse("the row's line waits for it", left.inLine());
        assertTextLands(desktop, left);
        assertTrue("bare now", left.bare() && left.inLine());
        assertEquals("the line takes over with no fade", Collections.singletonList(true), told);
    }

    /** Runs {@code desktop}'s one slide: {@code frame}'s text moves one way to where the layout then has it. */
    private static void assertTextLands(TilingDesktop desktop, TilingDesktopView.PaneFrame frame) {
        android.animation.ValueAnimator motion =
            (android.animation.ValueAnimator) fieldOf(slides(desktop).get(0), "mAnimator");
        motion.pause();
        float[] at = new float[5];
        for (int i = 0; i < at.length; i++) {
            motion.setCurrentFraction(i * 0.25f);
            at[i] = textAt(frame);
        }
        landSlides();
        assertTrue("the motion ended", slides(desktop).isEmpty());
        assertEquals("no jump as it lands", textAt(frame), at[4], 1f);
        float way = Math.signum(at[4] - at[0]);
        for (int i = 1; i < at.length; i++) {
            assertTrue("one way: " + java.util.Arrays.toString(at), (at[i] - at[i - 1]) * way >= -1f);
        }
    }

    /** How far down its page {@code frame}'s text starts as shown, px. */
    private static float textAt(TilingDesktopView.PaneFrame frame) {
        float[] shift = new float[2];
        frame.contentShift(shift);
        return ((ViewGroup.MarginLayoutParams) frame.getLayoutParams()).topMargin + frame.getTranslationY()
            + textTop(frame) + shift[1];
    }

    /** Animation speed is the panes' too: Off, each stands in its place at once. */
    @Test public void withAnimationsOffPanesStandInPlaceAtOnce() {
        host.motion = true;
        com.termux.app.AnimationSpeed.set(activity, com.termux.app.AnimationSpeed.OFF);
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.split();
        desktop.split();
        assertTrue("no slide", slides(desktop).isEmpty());

        com.termux.app.AnimationSpeed.set(activity, com.termux.app.AnimationSpeed.SLOWER);
        desktop.run(TilingInput.Command.CLOSE);
        android.animation.ValueAnimator motion =
            (android.animation.ValueAnimator) fieldOf(slides(desktop).get(0), "mAnimator");
        assertEquals("half as long again", Math.round(StackMotion.MOVE_MS * 1.5f), motion.getDuration());
    }

    /** Going from pane to pane, or to another Workspace and back, moves no pane in its window. */
    @Test public void aFocusOrAnotherWorkspaceSlidesNoPane() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.split();
        desktop.split();
        landSlides();

        desktop.focusPane(1);
        assertTrue("a focus", slides(desktop).isEmpty());
        desktop.run(TilingInput.Command.DOWN);
        landSlides();
        desktop.run(TilingInput.Command.UP);
        assertTrue("another Workspace and back", slides(desktop).isEmpty());
    }

    /** The bare pane is still what the screen shows round a Float: its glass keeps running to the edges. */
    @Test public void aFloatTakingTheFocusLeavesTheBarePaneUnderItItsGround() {
        TilingDesktop desktop = start();
        PaneLook.Source edgeToEdge = new PaneLook.Source() {
            @Override public int gapDp() { return 4; }
            @Override public int cornerDp() { return 12; }
            @Override public int glassOpacity() { return 100; }
            @Override public int glassBlurDp() { return 0; }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @Override public boolean frameSinglePane() { return false; }
        };
        desktop.setPaneLook(edgeToEdge);
        boolean[] bare = {false};
        desktop.setBareGroundSink((ground, isBare) -> bare[0] = isBare);
        // A split window first in the row, then a pane alone in the one on screen.
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        assertTrue("alone", bare[0]);

        desktop.run(TilingInput.Command.NEW_WINDOW);
        desktop.run(TilingInput.Command.FLOAT);
        idle();
        assertTrue("the new pane floats", desktop.floatsInFront());
        assertTrue("the pane under it is as bare as it was", bare[0]);

        // Started again on Home with the Float still focused: no tile has had the focus yet.
        desktop.run(TilingInput.Command.UP);
        idle();
        desktop.onPause();
        restartActivity(desktop);
        TilingDesktop again = start();
        again.setPaneLook(edgeToEdge);
        bare[0] = false;
        again.setBareGroundSink((ground, isBare) -> bare[0] = isBare);
        idle();
        again.run(TilingInput.Command.DOWN);
        idle();
        assertTrue("the Float is back in front", again.floatsInFront());
        assertTrue("and the pane under it is bare again", bare[0]);
    }

    @Test public void aSwipeFromABareWindowToASplitOneCutsTheTitleLineWithTheFinger() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(new PaneLook.Source() {
            @Override public int gapDp() { return 4; }
            @Override public int cornerDp() { return 12; }
            @Override public int glassOpacity() { return 100; }
            @Override public int glassBlurDp() { return 0; }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @Override public boolean frameSinglePane() { return false; }
        });
        List<Object> shown = new ArrayList<>();
        float[] share = {-1f};
        desktop.setTitleLineSink((windows, atBottom, atOnce) -> {
            shown.clear();
            shown.addAll(windows);
        });
        desktop.setTitleLineShare((s, atOnce) -> share[0] = s);
        desktop.setTitleLineBand(new android.graphics.Rect(0, 0, 400, 40), 0f, false);
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.split();
        idle();
        desktop.focusPane(1);
        idle();
        TilingDesktopView.PaneFrame bare = frame(desktop, 1);
        assertTrue("window 1 wears the line", bare.inLine());
        assertEquals("at rest on it, the whole line", 1f, share[0], 0.001f);

        TilingDesktopView.Page page = pageOf(bare);
        assertNotNull(page);
        page.swipeBegin();
        page.swipeTo(-bare.getWidth() / 2f);
        assertTrue("half way to the split window, about half the line: " + share[0],
            share[0] > 0.3f && share[0] < 0.7f);
        assertEquals("its parts still drawn by window 1", bare, shown.get(0));

        page.swipeEnd();
        page.swipeSettleBack();
        idle();
        assertEquals("let go, the line is whole again", 1f, share[0], 0.001f);

        desktop.focusPane(2);
        idle();
        assertEquals("at rest on the split window, none of it", 0f, share[0], 0.001f);
    }

    /**
     * Home's top row is its own shape and tells its title line higher up; a Workspace's bare shell
     * keeps the grid its Workspace's row gives it (the row never resizes the shell, 2026-12-16), so
     * a crossing to Home and back resizes no shell.
     */
    @Test public void homesTopRowLeavesAWorkspaceShellsGridAsItWas() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(new PaneLook.Source() {
            @Override public int gapDp() { return 4; }
            @Override public int cornerDp() { return 12; }
            @Override public int glassOpacity() { return 100; }
            @Override public int glassBlurDp() { return 0; }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @Override public boolean frameSinglePane() { return false; }
        });
        android.graphics.Rect workspaceLine = new android.graphics.Rect(0, 60, 1000, 100);
        desktop.setTitleLineBand(workspaceLine, 0f, false);
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame bare = frame(desktop, 1);
        assertTrue("the bare window wears the line", bare.inLine());
        int grid = bare.textTopInsetPx();
        assertTrue("its grid starts below the line", grid > 60);

        desktop.run(TilingInput.Command.UP);
        idle();
        // Home's shorter row: its line would stand higher up.
        desktop.setTitleLineBand(new android.graphics.Rect(0, 20, 1000, 60), 0f, false);
        idle();
        assertEquals("over Home the Workspace's shell keeps its grid", grid, frame(desktop, 1).textTopInsetPx());

        desktop.run(TilingInput.Command.DOWN);
        desktop.setTitleLineBand(workspaceLine, 0f, false);
        idle();
        assertEquals("and finds it as it left it", grid, frame(desktop, 1).textTopInsetPx());
    }

    /**
     * The line at the end title bars don't stand at is nobody's: the Dock changing shape through
     * a slide from Home laid the whole desktop out again three times (emulator, 12-23).
     */
    @Test public void onlyTheLineAtTheTitleBarsEndLaysTheDesktopOut() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        int[] passes = {0};
        desktop.setFrontListener(() -> passes[0]++);
        desktop.setTitleLineBand(new android.graphics.Rect(0, 1700, 1000, 1740), 0f, true);
        idle();
        assertEquals("nothing on screen stands by it", 0, passes[0]);
        desktop.setTitleLineBand(new android.graphics.Rect(0, 60, 1000, 100), 0f, false);
        idle();
        assertTrue("the panes stand under the top one", passes[0] > 0);

        desktop.setPaneLook(solidLook(12, true));
        idle();
        passes[0] = 0;
        desktop.setTitleLineBand(new android.graphics.Rect(0, 80, 1000, 120), 0f, false);
        idle();
        assertEquals("with the bars at the bottom the top line is nobody's", 0, passes[0]);
        desktop.setTitleLineBand(new android.graphics.Rect(0, 1600, 1000, 1640), 0f, true);
        idle();
        assertTrue("and the panes stand on the Dock's", passes[0] > 0);
    }

    /** A window of one tile stands bare, edge to edge, as on a new install. */
    @NonNull private static PaneLook.Source bareLook() {
        return new PaneLook.Source() {
            @Override public int gapDp() { return 4; }
            @Override public int cornerDp() { return 12; }
            @Override public int glassOpacity() { return 100; }
            @Override public int glassBlurDp() { return 0; }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @Override public boolean frameSinglePane() { return false; }
        };
    }

    @Test public void aSwipeBackFromABareWindowFollowsTheFinger() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.focusPane(2);
        idle();
        TilingDesktopView.Page page = pageOf(frame(desktop, 2));
        assertNotNull(page);
        float rest = page.mStrip.getTranslationX();
        page.swipeBegin();
        page.swipeTo(200f);
        assertEquals("the row follows the finger back toward window 1", rest + 200f,
            page.mStrip.getTranslationX(), 1f);
    }

    /**
     * Review 12-17, with Fold panes into tabs off (the default) and the keyboard up, the panes
     * shorten: a bare window's pane kept its reach under the top row only folded, so its grid and
     * title line came down from the top; and the shortened windows lost where a swipe stops at
     * each, so a swipe back from the bare window was held at its own widened edge.
     */
    @Test public void aBareWindowShortenedOverTheKeyboardKeepsItsTopAndItsSwipeBack() {
        TilingDesktop desktop = start();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        PaneLook.Source shortening = shorteningLook();
        desktop.setPaneLook(new PaneLook.Source() {
            @Override public int gapDp() { return shortening.gapDp(); }
            @Override public int cornerDp() { return shortening.cornerDp(); }
            @Override public int glassOpacity() { return shortening.glassOpacity(); }
            @Override public int glassBlurDp() { return shortening.glassBlurDp(); }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @NonNull @Override public com.termux.app.tiling.KeyboardFold.Mode keyboardMode() {
                return shortening.keyboardMode();
            }
            @Override public boolean frameSinglePane() { return false; }
        });
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.focusPane(2);
        idle();
        int[] downBounds = bounds(frame(desktop, 2));
        assertTrue("bare, it reaches above the room", downBounds[1] < 0);

        up[0] = true;
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        idle();
        desktop.onRoomChanged();
        idle();
        int[] upBounds = bounds(frame(desktop, 2));
        assertTrue("the pane shortened above the keyboard", upBounds[3] < downBounds[3]);
        assertEquals("its top still under the top row", downBounds[1], upBounds[1]);

        TilingDesktopView.Page page = pageOf(frame(desktop, 2));
        assertNotNull(page);
        float rest = page.mStrip.getTranslationX();
        page.swipeBegin();
        page.swipeTo(200f);
        assertEquals("the row follows the finger back toward window 1", rest + 200f,
            page.mStrip.getTranslationX(), 1f);
    }

    /** Frame a single Display on, a single terminal off: each kind alone in its window goes by its own switch. */
    @Test public void aLinuxAppAloneKeepsItsFrameWhereATerminalAloneGoesBare() {
        TilingDesktop desktop = start();
        boolean[] frames = {false, true};
        desktop.setPaneLook(framingLook(frames));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.linuxWindowOpened(70, "firefox", null, false);
        idle();
        long app = desktop.paneOfLinux(70);
        assertTrue("the terminal is bare", fieldOf(frame(desktop, 1), "mBare") == Boolean.TRUE);
        assertTrue("the app is framed", fieldOf(frame(desktop, app), "mBare") == Boolean.FALSE);

        frames[0] = true;
        frames[1] = false;
        desktop.setPaneLook(framingLook(frames));
        idle();
        assertTrue("the terminal is framed", fieldOf(frame(desktop, 1), "mBare") == Boolean.FALSE);
        assertTrue("the app is bare", fieldOf(frame(desktop, app), "mBare") == Boolean.TRUE);
    }

    /** A bare terminal's window in the same row leaves the app's own switch its motion. */
    @Test public void aLinuxAppGrowsItsFrameBesideATerminalThatStaysBare() {
        host.motion = true;
        TilingDesktop desktop = start();
        boolean[] frames = {false, false};
        desktop.setPaneLook(framingLook(frames));
        desktop.linuxWindowOpened(70, "firefox", null, false);
        idle();
        long app = desktop.paneOfLinux(70);
        assertEquals("the app is in front", app, desktop.frontFocusedPaneId());
        assertTrue("the app is bare", fieldOf(frame(desktop, app), "mBare") == Boolean.TRUE);
        assertTrue("nothing slides at rest", slides(desktop).isEmpty());

        frames[1] = true;
        desktop.setPaneLook(framingLook(frames));
        assertEquals("the frame grows in", 1, slides(desktop).size());
        assertTrue(slides(desktop).get(0).split());
    }

    /** A Float with the focus stands over the app's window, which is still the one that moves. */
    @Test public void aLinuxAppUnderAFocusedFloatGrowsItsFrameToo() {
        TilingDesktop desktop = start();
        host.motion = true;
        boolean[] frames = {false, false};
        desktop.setPaneLook(framingLook(frames));
        desktop.linuxWindowOpened(70, "firefox", null, false);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        desktop.run(TilingInput.Command.FLOAT);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(LandingSlide.BACKSTOP_MS + 50L));
        assertTrue("a Float has the focus", desktop.floatsInFront());
        assertTrue("nothing slides at rest", slides(desktop).isEmpty());

        frames[1] = true;
        desktop.setPaneLook(framingLook(frames));
        assertEquals("the frame grows in", 1, slides(desktop).size());
    }

    /** The row runs to the window a pane moves into: nothing slides against it. */
    @Test public void aPaneMovedOutOfASplitBesideABareWindowLeavesTheRowItsRun() {
        paneMovedOutOfASplitLeavesTheRowItsRun(false);
    }

    /** Terminals bare, Displays framed: the page's first bare window is the moved pane's own. */
    @Test public void aPaneMovedOutOfASplitBesideAFramedAppLeavesTheRowItsRun() {
        paneMovedOutOfASplitLeavesTheRowItsRun(true);
    }

    private void paneMovedOutOfASplitLeavesTheRowItsRun(boolean appFramed) {
        TilingDesktop desktop = start();
        host.motion = true;
        desktop.setPaneLook(framingLook(new boolean[] {false, appFramed}));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.split();
        long second = desktop.frontFocusedPaneId();
        desktop.linuxWindowOpened(70, "firefox", null, false);
        desktop.focusPane(second);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(LandingSlide.BACKSTOP_MS + 50L));
        assertEquals("the app by its own switch", !appFramed, fieldOf(frame(desktop, desktop.paneOfLinux(70)), "mBare"));
        assertTrue("the split is framed", fieldOf(frame(desktop, second), "mBare") == Boolean.FALSE);
        assertTrue("nothing slides at rest", slides(desktop).isEmpty());

        desktop.run(TilingInput.Command.MOVE_RIGHT);
        assertTrue("no split slide", slides(desktop).isEmpty());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(LandingSlide.BACKSTOP_MS + 50L));
        assertTrue("the moved pane is bare", fieldOf(frame(desktop, second), "mBare") == Boolean.TRUE);
    }

    /** [1 | 2] [3] with 2 in focus: whichever way 2 goes, 1 takes its room and the row stays on it. */
    @Test public void aPaneClosedMinimisedOrSentAwayLeavesItsWindowInFront() {
        Map<String, java.util.function.BiConsumer<TilingDesktop, Long>> ways = new java.util.LinkedHashMap<>();
        ways.put("closed", TilingDesktop::closeShellPaneNow);
        ways.put("minimised", (desktop, pane) -> assertTrue(desktop.setPaneMinimised(pane, true)));
        ways.put("sent away", (desktop, pane) -> assertTrue(desktop.movePane(pane, Place.workspace(2))));
        for (Map.Entry<String, java.util.function.BiConsumer<TilingDesktop, Long>> way : ways.entrySet()) {
            TilingDesktop desktop = start();
            desktop.run(TilingInput.Command.DOWN);
            idle();
            long first = desktop.frontFocusedPaneId();
            desktop.split();
            long second = desktop.frontFocusedPaneId();
            desktop.run(TilingInput.Command.NEW_WINDOW);
            desktop.focusPane(second);
            idle();

            way.getValue().accept(desktop, second);
            idle();

            assertEquals(way.getKey(), first, desktop.frontFocusedPaneId());
        }
    }

    /** [1 | 2] [3], 2 floated from its split and gone with no tile touched: 1, still in front, takes the focus. */
    @Test public void aTileFloatedThenClosedOrMinimisedLeavesTheWindowUnderItInFront() {
        for (boolean minimise : new boolean[] {false, true}) {
            TilingDesktop desktop = start();
            desktop.run(TilingInput.Command.DOWN);
            idle();
            long first = desktop.frontFocusedPaneId();
            desktop.split();
            long second = desktop.frontFocusedPaneId();
            desktop.run(TilingInput.Command.NEW_WINDOW);
            idle();
            desktop.focusPane(second);
            idle();
            desktop.run(TilingInput.Command.FLOAT);
            idle();
            assertTrue("a Float has the focus", desktop.floatsInFront());

            if (minimise) assertTrue(desktop.setPaneMinimised(second, true));
            else desktop.closeShellPaneNow(second);
            idle();

            assertEquals(minimise ? "minimised" : "closed", first, desktop.frontFocusedPaneId());
        }
    }

    /** [1] [2 3], 3 floated: the pane used last is no tile any more, and the screen still drags on to 1. */
    @Test public void aSidewaysDragGoesOnFromTheWindowUnderAFloat() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.frontFocusedPaneId();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        desktop.split();
        idle();
        desktop.run(TilingInput.Command.FLOAT);
        idle();
        assertTrue("a Float has the focus", desktop.floatsInFront());
        assertEquals("the map shows the window under it", 1f, desktop.columnAt(1), 0f);

        com.termux.app.touch.ScreenDrag screen = desktop.screenDrag();
        assertTrue(screen.begin(true, -1));
        assertTrue("there is a window that way", screen.canStep(-1));
        float commit = screen.commitPx();
        screen.follow(2f * commit, commit);
        screen.end(2f * commit, 0f, commit);
        idle();

        assertEquals(first, desktop.frontFocusedPaneId());
    }

    /** [1] [2] [3], visited 1 then 3: 3 minimised lands where 3 closed does, on the window visited last. */
    @Test public void aWindowMinimisedLandsOnTheWindowVisitedLastAsAClosedOneDoes() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.frontFocusedPaneId();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        long third = desktop.frontFocusedPaneId();
        desktop.focusPane(first);
        desktop.focusPane(third);
        idle();

        assertTrue(desktop.setPaneMinimised(third, true));
        idle();

        assertEquals(first, desktop.frontFocusedPaneId());
    }

    /** Terminal bare, app framed, one tab group: showing the other tab is no split, so nothing opens. */
    @Test public void aTabSwitchFromABareTerminalToAFramedAppOpensNothing() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(framingLook(new boolean[] {false, true}));
        desktop.linuxWindowOpened(70, "firefox", null, false);
        idle();
        long app = desktop.paneOfLinux(70);
        assertTrue(desktop.joinTab(app, 1));
        idle();
        desktop.focusPane(1);
        idle();
        assertTrue("the terminal's tab is bare", fieldOf(frame(desktop, 1), "mBare") == Boolean.TRUE);

        desktop.focusPane(app);
        for (LandingSlide slide : slides(desktop)) {
            assertEquals("no pane opens out of an edge", TilingStack.NO_PANE, fieldOf(slide, "mCarried"));
        }
        idle();
        assertTrue("the app's tab is framed", fieldOf(frame(desktop, app), "mBare") == Boolean.FALSE);
    }

    /** A look that frames a lone terminal by {@code frames[0]} and a lone Display by {@code frames[1]}. */
    @NonNull private PaneLook.Source framingLook(@NonNull boolean[] frames) {
        PaneLook.Source bare = bareLook(shorteningLook());
        return new PaneLook.Source() {
            @Override public int gapDp() { return bare.gapDp(); }
            @Override public int cornerDp() { return bare.cornerDp(); }
            @Override public int glassOpacity() { return bare.glassOpacity(); }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return bare.rimColour(); }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @Override public boolean frameSinglePane() { return frames[0]; }
            @Override public boolean frameSingleDisplay() { return frames[1]; }
            @Override public boolean linuxAppsAlone() { return true; }
        };
    }

    /** {@code look} with Frame a single pane off: a window of one tile goes bare. */
    @NonNull private static PaneLook.Source bareLook(@NonNull PaneLook.Source look) {
        return new PaneLook.Source() {
            @Override public int gapDp() { return look.gapDp(); }
            @Override public int cornerDp() { return look.cornerDp(); }
            @Override public int glassOpacity() { return look.glassOpacity(); }
            @Override public int glassBlurDp() { return look.glassBlurDp(); }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @NonNull @Override public com.termux.app.tiling.KeyboardFold.Mode keyboardMode() {
                return look.keyboardMode();
            }
            @Override public boolean frameSinglePane() { return false; }
            @Override public boolean titleBarAtBottom() { return look.titleBarAtBottom(); }
        };
    }

    /** The keyboard comes up over a 1000 x 1200 view (the room it leaves). */
    private void keyboardUp(@NonNull TilingDesktop desktop, @NonNull boolean[] up) {
        up[0] = true;
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        idle();
        desktop.onRoomChanged();
        idle();
    }

    /** Where {@code frame} shows now: its top and bottom on the page, its drag box's while it has one. */
    @NonNull private static float[] shownRows(@NonNull TilingDesktopView.PaneFrame frame) {
        float top = frame.getTop() + frame.getTranslationY();
        return new float[] {top, top + (frame.hasDragBox() ? frame.dragHeight() : frame.getHeight())};
    }

    /** {@code frame}'s laid-out heights from now on, in order. */
    @NonNull private static List<Integer> heightsOf(@NonNull TilingDesktopView.PaneFrame frame) {
        List<Integer> heights = new ArrayList<>();
        frame.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot) heights.add(b - t);
        });
        return heights;
    }

    /**
     * Pong, 2026-12-24: the panes jumped to their short size before the keyboard had risen, leaving
     * an empty band under them, and stood tall again for a frame as it landed. They end on the
     * keyboard's top all the way and are laid out once, as it lands.
     */
    @Test public void thePanesRideTheKeyboardUpAndAreLaidOutOnceAsItLands() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
        float[] topDown = shownRows(top);
        float[] bottomDown = shownRows(bottom);
        List<Integer> heights = heightsOf(bottom);

        // The keyboard is taller than the room it takes: the bar waits out what it has over that.
        up[0] = true;
        desktop.beginKeyboardMove(true, 840, 0);
        desktop.keyboardMoveFrame(840f);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        idle();
        assertEquals("nothing moves before the keyboard does", bottomDown[1], shownRows(bottom)[1], 1f);
        assertEquals(topDown[1], shownRows(top)[1], 1f);
        desktop.keyboardMoveFrame(420f);
        idle();
        assertEquals("up with the bar, 420 from the end", bottomDown[1] - 380f, shownRows(bottom)[1], 1f);
        assertTrue("the pane above gives way too", shownRows(top)[1] < topDown[1] - 50f);
        assertTrue("and nothing was laid out on the way", heights.isEmpty());
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        int[] paneAt = new int[2];
        int[] viewAt = new int[2];
        bottom.getLocationInWindow(paneAt);
        view.getLocationInWindow(viewAt);
        assertTrue("nor cut on the way", view.cutBelowPx(1) >= paneAt[1] - viewAt[1] + bottom.dragHeight());

        desktop.endKeyboardMove(true);
        idle();
        assertEquals("landed on the keyboard", bottomDown[1] - 800f, shownRows(bottom)[1], 1f);
        assertFalse(bottom.hasDragBox());
        assertEquals("laid out once", 1, heights.size());
        assertTrue("cut at the shorter view again", view.cutBelowPx(1) <= view.getHeight());
    }

    /** The second time the room is known: the first frame drawn already has the panes on their way. */
    @Test public void aKnownKeyboardHasThePanesOnTheirWayInItsFirstFrame() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
        float down = shownRows(bottom)[1];
        keyboardUp(desktop, up);
        up[0] = false;
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 2000));
        idle();

        up[0] = true;
        desktop.beginKeyboardMove(true, 800, 0);
        desktop.keyboardMoveFrame(600f);
        assertEquals("before any pass", down - 200f, shownRows(bottom)[1], 1f);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        idle();
        assertEquals("nor after it", down - 200f, shownRows(bottom)[1], 1f);
        desktop.keyboardMoveFrame(0f);
        desktop.endKeyboardMove(true);
        idle();
        assertEquals(down - 800f, shownRows(bottom)[1], 1f);
        assertFalse(bottom.hasDragBox());
    }

    /**
     * Emulator, 2026-12-24: the first keyboard after a start with it up. Its room was not known, so the
     * panes joined the move only once a later message ran, near its end, and bare wallpaper showed under them.
     */
    @Test public void aFirstKeyboardHasThePanesOnTheirWayInItsFirstFrame() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
        float down = shownRows(bottom)[1];

        up[0] = true;
        desktop.beginKeyboardMove(true, 800, -780);
        desktop.keyboardMoveFrame(600f);
        assertEquals("before any pass", down - 180f, shownRows(bottom)[1], 1f);
        // The Dock over the keyboard stands taller than was counted on: they land on it all the same.
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        idle();
        desktop.keyboardMoveFrame(0f);
        desktop.endKeyboardMove(true);
        idle();
        assertEquals(down - 800f, shownRows(bottom)[1], 1f);
        assertFalse(bottom.hasDragBox());
    }

    /**
     * Started with the keyboard up, its first way down left a strip of bare wallpaper over the Dock
     * for a frame, and the room it left was not learnt, so no later move knew it either.
     */
    @Test public void afterAStartWithTheKeyboardUpEveryMoveKnowsTheRoomUnderIt() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {true};
        desktop.setKeyboardUp(() -> up[0]);
        // At this width the keyboard has never been down.
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(900, 1200));
        idle();
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);

        TilingDesktopView view = (TilingDesktopView) desktop.view();

        desktop.beginKeyboardMove(false, 840, 800);
        desktop.keyboardMoveFrame(40f);
        assertEquals("cut on the Dock's top before the view is laid out", 1240f, view.cutBelowPx(1), 1f);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(900, 2000));
        idle();
        desktop.keyboardMoveFrame(840f);
        up[0] = false;
        desktop.endKeyboardMove(false);
        idle();
        float down = shownRows(bottom)[1];

        up[0] = true;
        desktop.beginKeyboardMove(true, 840, -800);
        desktop.keyboardMoveFrame(400f);
        assertEquals("on their way", down - 400f, shownRows(bottom)[1], 1f);
        assertEquals("cut on the Dock's top as well", 1600f, view.cutBelowPx(1), 1f);
    }

    /**
     * Emulator, 2026-12-25: Home puts the keyboard away and the Workspaces keep the room they had over
     * it. Taken for the room without one, the way back cut every pane a keyboard's height above the Dock.
     */
    @Test public void aWorkspaceComesBackFromHomeWithItsKeyboardCutOnTheDocksTop() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        keyboardUp(desktop, up);
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        float[] raised = shownRows(frame(desktop, 2));
        List<Integer> heights = heightsOf(frame(desktop, 2));

        desktop.goTo(Place.home(0));
        up[0] = false;
        desktop.onRoomChanged();
        idle();
        up[0] = true;
        desktop.goTo(Place.workspace(1));
        desktop.beginKeyboardMove(true, 840, 0);
        desktop.keyboardMoveFrame(400f);
        assertEquals("on the Dock's top, 400 from its rest", 1200f, view.cutBelowPx(1), 1f);
        desktop.keyboardMoveFrame(0f);
        assertEquals("and at its rest", 1200f, view.cutBelowPx(1), 1f);
        desktop.endKeyboardMove(true);
        idle();
        assertArrayEquals("the panes lie as they were left", raised, shownRows(frame(desktop, 2)), 1f);
        assertTrue("and were not resized on the trip: " + heights, heights.isEmpty());
    }

    /** The same trip, the keyboard staying away: the panes go from the one room to the other, once. */
    @Test public void aWorkspaceComesBackFromHomeWithoutItsKeyboardAndIsLaidOutOnce() {
        TilingDesktop desktop = twoRows();
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        float[] down = shownRows(frame(desktop, 2));
        keyboardUp(desktop, up);
        List<Integer> heights = heightsOf(frame(desktop, 2));

        desktop.goTo(Place.home(0));
        up[0] = false;
        desktop.onRoomChanged();
        idle();
        desktop.goTo(Place.workspace(1));
        idle();
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 2000));
        idle();
        assertArrayEquals(down, shownRows(frame(desktop, 2)), 1f);
        assertEquals("laid out once: " + heights, 1, heights.size());
    }

    /** The same with the keyboard up since the start: the room without it has not been seen at all. */
    @Test public void aWorkspaceComesBackWithAKeyboardThatWasUpFromTheStart() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {true};
        desktop.setKeyboardUp(() -> up[0]);
        // At this width the keyboard has never been down.
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(900, 1200));
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();

        desktop.goTo(Place.home(0));
        up[0] = false;
        desktop.onRoomChanged();
        idle();
        up[0] = true;
        desktop.goTo(Place.workspace(1));
        desktop.beginKeyboardMove(true, 840, 0);
        desktop.keyboardMoveFrame(400f);
        assertEquals("not above the Dock", 1200f, view.cutBelowPx(1), 1f);
    }

    /** A search left for Home over the keyboard: its strip's height went, and the short room was kept for the one with the keyboard down. */
    @Test public void aSearchLeftForHomeLeavesThePanesTheirHeight() {
        TilingDesktop desktop = twoRows();
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        keyboardUp(desktop, up);
        float[] upper = shownRows(frame(desktop, 1));
        float[] lower = shownRows(frame(desktop, 2));
        int height = desktop.view().getHeight();
        desktop.setSearchGrowthPx(200, true);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, height + 200));
        idle();

        up[0] = false;
        desktop.goTo(Place.home(0));
        desktop.setSearchGrowthPx(0, true);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, height));
        idle();
        up[0] = true;
        desktop.goTo(Place.workspace(1));
        desktop.onRoomChanged();
        idle();
        assertArrayEquals("the upper pane", upper, shownRows(frame(desktop, 1)), 1f);
        assertArrayEquals("the lower pane", lower, shownRows(frame(desktop, 2)), 1f);
    }

    /** The keyboard moves with a search open: the panes end on the Dock's top, which stands as much lower as the strip leaves. */
    @Test public void theKeyboardMovesUnderASearchWithoutCuttingThePanes() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        int down = view.getHeight();
        keyboardUp(desktop, up);
        int height = view.getHeight();
        desktop.setSearchGrowthPx(200, true);
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, height + 200));
        idle();
        landSlides();

        up[0] = false;
        desktop.beginKeyboardMove(false, down - height, down - height);
        desktop.keyboardMoveFrame(0f);
        assertEquals("closing, from where it stood", height + 200f, view.cutBelowPx(1), 1f);
        desktop.keyboardMoveFrame(down - height);
        assertEquals("closed, before the view has that room", down + 200f, view.cutBelowPx(1), 1f);
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, down + 200));
        idle();
        desktop.keyboardMoveFrame(down - height);
        assertEquals("closed", down + 200f, view.cutBelowPx(1), 1f);
        desktop.endKeyboardMove(false);
        idle();
        landSlides();

        desktop.beginKeyboardMove(true, down - height, height - down);
        up[0] = true;
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, height + 200));
        idle();
        desktop.keyboardMoveFrame(0f);
        assertEquals("open again", height + 200f, view.cutBelowPx(1), 1f);
    }

    /** The Dock's rows or look changed since the keyboard was last down: the panes went for the old room, away from its top. */
    @Test public void aDockChangedOverTheKeyboardGivesThePanesItsNewRoom() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        int down = view.getHeight();
        keyboardUp(desktop, up);
        int height = view.getHeight();
        int travel = down - height;
        int now = down - 100;

        up[0] = false;
        desktop.beginKeyboardMove(false, travel, now - height);
        desktop.keyboardMoveFrame(travel);
        assertEquals("closed, before the view has that room", now, view.cutBelowPx(1), 1f);
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, now));
        idle();
        desktop.keyboardMoveFrame(travel);
        assertEquals("closed", now, view.cutBelowPx(1), 1f);
        desktop.endKeyboardMove(false);
        idle();
        landSlides();

        desktop.beginKeyboardMove(true, travel, height - now);
        up[0] = true;
        desktop.keyboardMoveFrame(travel);
        assertEquals("setting out again", now, view.cutBelowPx(1), 1f);
    }

    /** A Dock with rows it shows only with the keyboard down: a search gives more there, and each room stands as it was seen. */
    @Test public void aSearchGivesAnotherHeightWithTheKeyboardDown() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        int down = view.getHeight();
        keyboardUp(desktop, up);
        int height = view.getHeight();
        desktop.setSearchGrowthPx(120, true);
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, height + 120));
        idle();
        up[0] = false;
        desktop.setSearchGrowthPx(200, false);
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, down + 200));
        idle();
        desktop.onRoomChanged();
        landSlides();

        up[0] = true;
        int travel = down - height + 100;
        desktop.beginKeyboardMove(true, travel, height + 120 - (down + 200));
        desktop.setSearchGrowthPx(120, false);
        desktop.keyboardMoveFrame(travel);
        assertEquals("from where it stood", down + 200f, view.cutBelowPx(1), 1f);
        desktop.keyboardMoveFrame(0f);
        assertEquals("to where it was", height + 120f, view.cutBelowPx(1), 1f);
    }

    /** A Dock with a row it shows only while typing: as the keyboard goes with a search open, the taller room is not taken for the one over it. */
    @Test public void aKeyboardOnItsWayDownLeavesTheRoomOverItRemembered() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        int down = view.getHeight();
        keyboardUp(desktop, up);
        int height = view.getHeight();
        desktop.setSearchGrowthPx(200, true);
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, height + 200));
        idle();
        landSlides();

        int travel = down - height + 100;
        desktop.beginKeyboardMove(false, travel, down - height);
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, down + 120));
        idle();
        desktop.keyboardMoveFrame(0f);
        assertEquals("still over the keyboard", height + 200f, view.cutBelowPx(1), 1f);
    }

    /** Folded into tabs, a pane out of sight keeps its size while a search opens and closes over the keyboard. */
    @Test public void aSearchOverTheKeyboardResizesNoFoldedPane() {
        TilingDesktop desktop = twoRows();
        desktop.setPaneLook(foldingLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        keyboardUp(desktop, up);
        assertFalse("folded", desktop.frontFoldTabs().isEmpty());
        TilingDesktopView.PaneFrame hidden = frame(desktop, desktop.stack().focusedPaneId() == 1 ? 2 : 1);
        int tall = hidden.getHeight();
        int height = desktop.view().getHeight();
        desktop.setSearchGrowthPx(200, true);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, height + 200));
        idle();
        assertEquals("as the search opens", tall, hidden.getHeight());
        desktop.setSearchGrowthPx(0, true);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, height));
        idle();
        assertEquals("and closes", tall, hidden.getHeight());
    }

    /**
     * Emulator, 2026-12-25: a Dock at the side drops its column of apps as the keyboard opens, so the room
     * turns wider on the way. The panes still end on the keyboard's top, not at once where they will land.
     */
    @Test public void aRoomThatTurnsWiderOnTheWayKeepsThePanesOnTheKeyboard() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();

        up[0] = true;
        desktop.beginKeyboardMove(true, 800, -800);
        desktop.keyboardMoveFrame(800f);
        assertEquals("from where it stood", 2000f, ((TilingDesktopView) desktop.view()).cutBelowPx(1), 1f);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1100, 1200));
        idle();
        desktop.keyboardMoveFrame(400f);
        assertEquals("half way", 1600f, ((TilingDesktopView) desktop.view()).cutBelowPx(1), 1f);
        desktop.keyboardMoveFrame(0f);
        assertEquals("landed", 1200f, ((TilingDesktopView) desktop.view()).cutBelowPx(1), 1f);
    }

    /** The same the other way: they grow as the keyboard falls, laid out once, as it starts. */
    @Test public void thePanesRideTheKeyboardDown() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
        float down = shownRows(bottom)[1];
        keyboardUp(desktop, up);
        float raised = shownRows(bottom)[1];
        List<Integer> heights = heightsOf(bottom);

        desktop.beginKeyboardMove(false, 800, 0);
        desktop.keyboardMoveFrame(0f);
        idle();
        assertEquals("nothing moves before the keyboard does", raised, shownRows(bottom)[1], 1f);
        desktop.keyboardMoveFrame(200f);
        assertEquals("nor waits for the room", raised + (down - raised) / 4f, shownRows(bottom)[1], 1f);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 2000));
        idle();
        desktop.keyboardMoveFrame(400f);
        assertEquals("half way down with it", (raised + down) / 2f, shownRows(bottom)[1], 1f);

        up[0] = false;
        desktop.endKeyboardMove(false);
        idle();
        assertEquals(down, shownRows(bottom)[1], 1f);
        assertFalse(bottom.hasDragBox());
        assertEquals("laid out once", 1, heights.size());
    }

    /**
     * Motion pass of 01-02: a handle let go back where it came from left the pane, for one frame, at the height
     * of the room the keyboard had been on its way to, above bare wallpaper. It is laid out with the view.
     */
    @Test public void aKeyboardTurnedBackGivesThePaneItsHeightWithTheView() {
        for (PaneLook.Source look : new PaneLook.Source[] {foldingLook(), shorteningLook()}) {
            String mode = String.valueOf(look.keyboardMode());
            TilingDesktop desktop = twoRows();
            host.motion = true;
            desktop.setPaneLook(look);
            boolean[] up = {false};
            desktop.setKeyboardUp(() -> up[0]);
            idle();
            TilingDesktopView.PaneFrame pane = frame(desktop, 2);
            int down = pane.getHeight();
            keyboardUp(desktop, up);
            int raised = pane.getHeight();
            up[0] = false;
            desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 2000));
            idle();
            assertEquals(mode, down, pane.getHeight());

            up[0] = true;
            desktop.beginKeyboardMove(true, 800, 0);
            desktop.keyboardMoveFrame(800f);
            desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
            idle();
            desktop.keyboardMoveFrame(400f);
            desktop.keyboardMoveFrame(800f);
            up[0] = false;
            desktop.endKeyboardMove(false);
            // The Dock gives the view its room a pass after the landing's.
            idle();
            layTall(desktop.view(), 2000);
            assertEquals(mode + ", down in the view's own pass", down, pane.getHeight());
            desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 2000));
            idle();
            assertEquals(mode + ", down at rest", down, pane.getHeight());

            keyboardUp(desktop, up);
            desktop.beginKeyboardMove(false, 800, 0);
            desktop.keyboardMoveFrame(0f);
            desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 2000));
            idle();
            desktop.keyboardMoveFrame(400f);
            desktop.keyboardMoveFrame(0f);
            desktop.endKeyboardMove(true);
            idle();
            layTall(desktop.view(), 1200);
            assertEquals(mode + ", up in the view's own pass", raised, pane.getHeight());
            desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
            idle();
            assertEquals(mode + ", up at rest", raised, pane.getHeight());

            // A view that never has that room: the panes go back to what it has.
            desktop.beginKeyboardMove(false, 800, 0);
            desktop.keyboardMoveFrame(0f);
            desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 2000));
            idle();
            int there = pane.getHeight();
            assertTrue(mode, there > raised);
            desktop.endKeyboardMove(true);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1100));
            assertEquals(mode + ", the room never comes", there, pane.getHeight());
        }
    }

    /** Caught and let go at once, before the view had the other room: no size of its tells the shells of theirs. */
    @Test public void aKeyboardCaughtAtOnceLetsTheGridGo() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        keyboardUp(desktop, up);
        up[0] = false;
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 2000));
        idle();
        holdTheGridThroughAScheduler();
        int height = frame(desktop, 2).getHeight();
        desktop.beginKeyboardMove(true, 800, 0);
        desktop.keyboardMoveFrame(780f);
        assertNotNull("held for the room to come",
            org.robolectric.util.ReflectionHelpers.getField(host.panes, "mRoomHold"));
        desktop.endKeyboardMove(false);
        idle();
        assertNull("let go without its backstop",
            org.robolectric.util.ReflectionHelpers.getField(host.panes, "mRoomHold"));
        assertEquals(height, frame(desktop, 2).getHeight());
    }

    /** A handle let go back where it came from puts every pane back, either way. */
    @Test public void aKeyboardTurnedBackPutsThePanesBack() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
        float[] down = shownRows(bottom);
        up[0] = true;
        desktop.beginKeyboardMove(true, 800, 0);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        idle();
        desktop.keyboardMoveFrame(200f);
        desktop.keyboardMoveFrame(800f);
        up[0] = false;
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 2000));
        desktop.endKeyboardMove(false);
        idle();
        assertArrayEquals("down again", down, shownRows(bottom), 1f);
        assertFalse(bottom.hasDragBox());

        keyboardUp(desktop, up);
        float[] raised = shownRows(bottom);
        desktop.beginKeyboardMove(false, 800, 0);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 2000));
        idle();
        desktop.keyboardMoveFrame(400f);
        desktop.keyboardMoveFrame(0f);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        desktop.endKeyboardMove(true);
        idle();
        assertArrayEquals("up again", raised, shownRows(bottom), 1f);
        assertFalse(bottom.hasDragBox());
    }

    /**
     * Review 12-17, round 2: folding needs two panes, so a lone bare pane with Fold panes into tabs
     * on is only lifted clear of the keyboard, unshortened; it ends where the keyboard's room ends,
     * as a shortened one does, and is not taken for a shortened one.
     */
    @Test public void aLoneBarePaneFoldModeEndsAtTheKeyboardAsShortened() {
        TilingDesktop desktop = start();
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        desktop.setPaneLook(bareLook(shorteningLook()));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        keyboardUp(desktop, up);
        int[] shortened = bounds(frame(desktop, 1));
        desktop.setPaneLook(bareLook(foldingLook()));
        idle();
        int[] lifted = bounds(frame(desktop, 1));
        assertEquals("its top under the top row", shortened[1], lifted[1]);
        assertEquals("its bottom where the keyboard's room ends", shortened[1] + shortened[3],
            lifted[1] + lifted[3]);
    }

    /**
     * Review 12-17, round 2: a maximised pane wears its frame, bare window or not (the Display
     * place's pane is one), so the keyboard shortens it as any framed pane, from the room's top.
     */
    @Test public void aMaximisedPaneInABareWindowShortensFromTheRoomsTop() {
        TilingDesktop desktop = start();
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        desktop.setPaneLook(bareLook(shorteningLook()));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.run(TilingInput.Command.MAXIMISE);
        idle();
        int[] down = bounds(frame(desktop, 1));
        keyboardUp(desktop, up);
        int[] shortened = bounds(frame(desktop, 1));
        assertTrue("shortened above the keyboard", shortened[3] < down[3]);
        assertEquals("from the room's top, as at rest", down[1], shortened[1]);
    }

    @Test public void thePaneMenusSplitStackedSplitsThatPane() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        idle();
        desktop.focusPane(1);
        idle();
        com.termux.app.controlbar.ControlBar.PaneActions actions =
            com.termux.app.controlbar.ControlBar.paneActionsOf(desktop);

        assertTrue(actions.split(2, false));
        idle();

        int[] two = bounds(frame(desktop, 2));
        int[] opened = bounds(frame(desktop, desktop.frontFocusedPaneId()));
        assertEquals("the new terminal stands under window 2, as wide", two[2], opened[2]);
        assertEquals(two[0], opened[0]);
        assertTrue(two[1] + two[3] <= opened[1]);
    }

    @Test public void splitInLandscapeHalvesTheColumnIntoTwoSideBySide() {
        org.robolectric.RuntimeEnvironment.setQualifiers("+land");
        TilingDesktop desktop = start();
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1800, 900));
        idle();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        assertTrue(desktop.landscapeNow());
        int[] whole = bounds(frame(desktop, 1));

        desktop.split();
        idle();

        assertEquals("two columns", 2, desktop.stack().workspace(1).groups().size());
        int[] left = bounds(frame(desktop, 1));
        int[] right = bounds(frame(desktop, 2));
        assertEquals(left[2], right[2], 1);
        assertEquals("together they fill what the one did", whole[0] + whole[2], right[0] + right[2], 1);
        assertEquals(whole[3], right[3]);
    }

    // ---- a pane's moves without a gesture (grill 12-02) --------------------------------------------

    @Test public void aScreenReaderOffersATilesMovesOnlyWhereTheyAct() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        idle();

        List<PaneMove> right = desktop.paneMoves(2);
        assertTrue(right.contains(PaneMove.of(PaneMove.Kind.MOVE_LEFT)));
        assertFalse("nothing further right", right.contains(PaneMove.of(PaneMove.Kind.MOVE_RIGHT)));
        // On this phone the split stacks the two in one window: the neighbour is above.
        assertTrue(right.toString(), right.contains(PaneMove.of(PaneMove.Kind.SWAP_UP)));
        assertFalse(right.contains(PaneMove.of(PaneMove.Kind.SWAP_DOWN)));
        assertFalse("no bay beside", right.contains(PaneMove.of(PaneMove.Kind.SWAP_LEFT)));
        assertFalse(right.contains(PaneMove.of(PaneMove.Kind.SWAP_RIGHT)));
        assertTrue(right.contains(PaneMove.of(PaneMove.Kind.FLOAT)));
        assertFalse(right.contains(PaneMove.of(PaneMove.Kind.TILE)));
        assertTrue("the waiting Workspace", right.contains(PaneMove.toWorkspace(2)));
        assertFalse("not its own Workspace", right.contains(PaneMove.toWorkspace(1)));
        assertFalse("a move not offered does nothing", desktop.runPaneMove(2, PaneMove.of(PaneMove.Kind.MOVE_RIGHT)));
        assertTrue("nothing off the Workspace in front", desktop.paneMoves(99).isEmpty());
    }

    @Test public void aScreenReadersMoveLeftIsTheMarksDragAndItsSwapKeepsTheSizes() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        idle();

        assertTrue(desktop.runPaneMove(2, PaneMove.of(PaneMove.Kind.MOVE_LEFT)));
        idle();
        TilingWorkspace one = desktop.stack().workspace(1);
        assertEquals("as a mark dragged onto its neighbour", 2, one.groups().get(0).active().id());

        int[] one1 = bounds(frame(desktop, 1));
        int[] one2 = bounds(frame(desktop, 2));
        PaneMove swap = null;
        for (PaneMove move : desktop.paneMoves(1)) if (PaneMoves.swapDirection(move.kind) >= 0) swap = move;
        assertNotNull("two windows in a bay have a neighbour to swap with", swap);
        assertTrue(desktop.runPaneMove(1, swap));
        idle();
        assertArrayEquals("1 stands where 2 stood", one2, bounds(frame(desktop, 1)));
        assertArrayEquals(one1, bounds(frame(desktop, 2)));
    }

    @Test public void aScreenReadersSizeStepMovesTheEdgeAGapHandleDrags() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        idle();
        int[] before = bounds(frame(desktop, 1));

        PaneMove step = null;
        for (PaneMove move : desktop.paneMoves(1)) {
            if (move.kind == PaneMove.Kind.WIDER || move.kind == PaneMove.Kind.NARROWER
                || move.kind == PaneMove.Kind.TALLER || move.kind == PaneMove.Kind.SHORTER) step = move;
        }
        assertNotNull("the edge between the two can move", step);
        assertTrue(desktop.runPaneMove(1, step));
        idle();
        int[] after = bounds(frame(desktop, 1));
        boolean across = step.kind == PaneMove.Kind.WIDER || step.kind == PaneMove.Kind.NARROWER;
        boolean grows = step.kind == PaneMove.Kind.WIDER || step.kind == PaneMove.Kind.TALLER;
        int was = across ? before[2] : before[3];
        int now = across ? after[2] : after[3];
        assertTrue(step + ": " + was + " -> " + now, grows ? now > was : now < was);
    }

    @Test public void aScreenReadersTallerStepIsTheKeysAndShorterUndoesIt() {
        TilingDesktop desktop = twoRows();
        int before = bounds(frame(desktop, 1))[3];
        assertTrue(desktop.runPaneMove(1, PaneMove.of(PaneMove.Kind.TALLER)));
        idle();
        int taller = bounds(frame(desktop, 1))[3];
        assertTrue(desktop.runPaneMove(1, PaneMove.of(PaneMove.Kind.SHORTER)));
        idle();
        assertEquals(before, bounds(frame(desktop, 1))[3], 1);
        desktop.focusPane(1);
        desktop.run(TilingInput.Command.HEIGHT_INCREASE);
        idle();
        assertEquals("the keys' step", bounds(frame(desktop, 1))[3], taller, 1);
    }

    @Test public void aScreenReaderFloatsAWindowStepsItsBoxAndSendsItAway() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        idle();

        assertTrue(desktop.runPaneMove(2, PaneMove.of(PaneMove.Kind.FLOAT)));
        idle();
        assertTrue(desktop.stack().pane(2).isFloat());
        List<PaneMove> floating = desktop.paneMoves(2);
        assertTrue(floating.contains(PaneMove.of(PaneMove.Kind.TILE)));
        assertFalse("a Float has no tile swaps", floating.contains(PaneMove.of(PaneMove.Kind.SWAP_LEFT)));
        PaneMove step = null;
        for (PaneMove move : floating) {
            if (move.kind == PaneMove.Kind.MOVE_LEFT || move.kind == PaneMove.Kind.MOVE_RIGHT
                || move.kind == PaneMove.Kind.MOVE_UP || move.kind == PaneMove.Kind.MOVE_DOWN) step = move;
        }
        assertNotNull("a Float can step somewhere", step);
        com.termux.app.tiling.FloatGeometry.Box box = desktop.stack().pane(2).floatBox();
        assertTrue(desktop.runPaneMove(2, step));
        idle();
        assertFalse(PaneMoves.sameBox(box, desktop.stack().pane(2).floatBox()));

        assertTrue(desktop.runPaneMove(2, PaneMove.toWorkspace(2)));
        idle();
        assertEquals(Place.workspace(2), desktop.stack().placeOf(2));
    }

    @Test public void thePlaceBadgeStepsThroughThePlaces() {
        TilingDesktop desktop = start();
        assertFalse("nothing above Home", desktop.canStepPlace(-1));
        assertTrue(desktop.stepPlaceAsked(1));
        idle();
        assertEquals(Place.workspace(1), desktop.stack().current());
        assertTrue(desktop.canStepPlace(-1));
    }

    @Test public void moveRightTakesAStackedPaneOutAsAColumnOfItsOwnAtTheStacksWidth() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        idle();
        int width = bounds(frame(desktop, 1))[2];

        desktop.run(TilingInput.Command.MOVE_RIGHT);
        idle();

        TilingWorkspace one = desktop.stack().workspace(1);
        assertEquals(2, one.groups().size());
        assertEquals(1, one.groups().get(0).active().id());
        assertEquals(2, one.groups().get(1).active().id());
        assertEquals(2, desktop.stack().focusedPaneId());
        assertEquals(width, bounds(frame(desktop, 1))[2]);
        assertEquals(width, bounds(frame(desktop, 2))[2]);
    }

    /** Panes 1 and 2 by the loop: two rows, the edge between them the page's first. */
    @NonNull private TilingDesktop twoRows() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        return desktop;
    }

    /** A frame drawn between the two showed the panes at their old size, cut square at the new room's edge. */
    @Test public void aSearchsRoomIsFilledInThePassThatGivesIt() {
        TilingDesktop desktop = twoRows();
        View view = desktop.view();
        int height = view.getHeight();
        int bottom = inRoot(frame(desktop, 2))[1] + frame(desktop, 2).getHeight();
        for (int growth : new int[] {90, 0}) {
            desktop.setSearchGrowthPx(growth, true);
            layTall(view, height + growth);
            assertEquals(bottom + growth, inRoot(frame(desktop, 2))[1] + frame(desktop, 2).getHeight());
        }
    }

    /** A long answer in the Dock left the panes a room wider than tall, and the lower one went beside the upper one. */
    @Test public void theAssistantsChatInTheDockTurnsNoPanes() {
        TilingDesktop desktop = twoRows();
        int[] takes = {0};
        desktop.setDockTakes(ahead -> takes[0]);
        View view = desktop.view();
        int height = view.getHeight(), width = frame(desktop, 1).getWidth();
        assertTrue("one over the other", inRoot(frame(desktop, 2))[1] > inRoot(frame(desktop, 1))[1]);
        takes[0] = height - view.getWidth() / 2;
        layTall(view, height - takes[0]);
        idle();
        assertTrue("still", inRoot(frame(desktop, 2))[1] > inRoot(frame(desktop, 1))[1]);
        assertEquals("as wide", width, frame(desktop, 1).getWidth());
        takes[0] = 0;
        layTall(view, height);
        idle();
        assertTrue("and after", inRoot(frame(desktop, 2))[1] > inRoot(frame(desktop, 1))[1]);
    }

    /** Android's keyboard shortened the room, and for a frame the lower window lay over the upper one. */
    @Test public void theRoomAndroidsKeyboardTakesIsLeftInThePassThatTakesIt() {
        TilingDesktop desktop = twoRows();
        View view = desktop.view();
        int height = view.getHeight();
        int bottom = inRoot(frame(desktop, 2))[1] + frame(desktop, 2).getHeight();
        for (int growth : new int[] {-300, 300}) {
            desktop.roomGrowsInNextPass(growth);
            layTall(view, view.getHeight() + growth);
            int[] upper = inRoot(frame(desktop, 1));
            int[] lower = inRoot(frame(desktop, 2));
            assertEquals(bottom + view.getHeight() - height, lower[1] + frame(desktop, 2).getHeight());
            assertTrue("the lower window starts under the upper one",
                upper[1] + frame(desktop, 1).getHeight() <= lower[1]);
        }
    }

    /** Until the Dock was back the panes stood as tall as the whole screen, cut off behind it. */
    @Test public void leavingFullScreenThePanesFitAboveTheDockInTheSamePass() {
        TilingDesktop desktop = twoRows();
        View view = desktop.view();
        int height = view.getHeight();
        int bottom = inRoot(frame(desktop, 2))[1] + frame(desktop, 2).getHeight();
        assertTrue(desktop.setFrontFullScreen(true));
        idle();
        layTall(view, height + 300);
        assertTrue(desktop.setFrontFullScreen(false));
        layTall(view, height);
        assertEquals(bottom, inRoot(frame(desktop, 2))[1] + frame(desktop, 2).getHeight());
    }

    /** For a frame or more the pane stood on the Dock's room, bare wallpaper under it. */
    @Test public void goingFullScreenThePaneTakesTheDocksRoomInTheSamePass() {
        TilingDesktop desktop = twoRows();
        View view = desktop.view();
        int height = view.getHeight();
        desktop.setFullScreenGrowth(out -> out.bottom = 300);
        assertTrue(desktop.setFrontFullScreen(true));
        layTall(view, height + 300);
        assertEquals(height + 300, bounds(frame(desktop, desktop.stack().focusedPaneId()))[3]);
        assertTrue(desktop.setFrontFullScreen(false));
        layTall(view, height);
        idle();

        // A Dock that gives nothing after all: the pane fills the room there is.
        assertTrue(desktop.setFrontFullScreen(true));
        idle();
        assertEquals(height, bounds(frame(desktop, desktop.stack().focusedPaneId()))[3]);
    }

    private static void layTall(@NonNull View view, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(view.getWidth(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(view.getLeft(), view.getTop(), view.getRight(), view.getTop() + height);
    }

    /** Where each pane's terminal stands in the window and how wide it is: what a camera at the side never moves. */
    private List<String> texts(@NonNull TilingDesktop desktop) {
        List<String> out = new ArrayList<>();
        for (TilingPane pane : desktop.stack().workspace(1).panes()) {
            View terminal = host.panes().getViewForSession(desktop.paneShell(pane.id()));
            int[] at = inRoot(terminal);
            out.add(pane.id() + ": " + at[0] + "," + at[1] + " " + terminal.getWidth() + "x" + terminal.getHeight());
        }
        return out;
    }

    /** The desktop's view goes on {@code left} and {@code right} px over its parent's padding, under a camera. */
    private void goUnder(@NonNull TilingDesktop desktop, int left, int right) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) desktop.view().getLayoutParams();
        params.leftMargin = -left;
        params.rightMargin = -right;
        params.width = 1000 + left + right;
        desktop.view().setLayoutParams(params);
        idle();
        idle();
    }

    /**
     * Turned on its side the panes stopped at the camera's strip, bare wallpaper beside them: the frames beside it go
     * on under it to the screen's edge, and no text, title or terminal size moves.
     */
    @Test public void besideACameraTheFramesGoOnUnderItAndTheirTextStays() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        root.setPadding(100, 0, 100, 0);
        desktop.run(TilingInput.Command.DOWN);
        idle();
        List<String> alone = texts(desktop);
        assertEquals(100, inRoot(frame(desktop, 1))[0]);
        goUnder(desktop, 100, 0);
        assertEquals("a pane alone", alone, texts(desktop));
        assertEquals("to the very edge", 0, inRoot(frame(desktop, 1))[0]);
        assertEquals(1100, frame(desktop, 1).getWidth());

        goUnder(desktop, 0, 0);
        desktop.split();
        idle();
        List<String> split = texts(desktop);
        int air = inRoot(frame(desktop, 1))[0] - 100;
        int end = inRoot(frame(desktop, 2))[0] + frame(desktop, 2).getWidth();
        int pill = Math.round(frame(desktop, 2).mTabBar.pillBox().right) + inRoot(frame(desktop, 2))[0];

        goUnder(desktop, 100, 0);
        assertEquals("no text moves", split, texts(desktop));
        assertEquals("as near the screen's edge as the others", air, inRoot(frame(desktop, 1))[0]);
        assertEquals(end, inRoot(frame(desktop, 2))[0] + frame(desktop, 2).getWidth());

        // Turned right over: the view keeps its size, the camera is at the other side.
        goUnder(desktop, 0, 100);
        assertEquals("nor the other way up", split, texts(desktop));
        assertEquals(100 + air, inRoot(frame(desktop, 1))[0]);
        assertEquals(end + 100, inRoot(frame(desktop, 2))[0] + frame(desktop, 2).getWidth());
        assertEquals("its pill clear of the camera", pill,
            Math.round(frame(desktop, 2).mTabBar.pillBox().right) + inRoot(frame(desktop, 2))[0]);

        assertTrue(desktop.setFrontFullScreen(true));
        idle();
        long full = desktop.stack().focusedPaneId();
        assertEquals("full screen", 100, inRoot(frame(desktop, full))[0]);
        assertEquals("to the very edge", 1100, frame(desktop, full).getWidth());
        View text = host.panes().getViewForSession(desktop.paneShell(full));
        assertTrue("its text clear of the camera", inRoot(text)[0] + text.getWidth() <= 1100);
    }

    /** Beside the camera a split Linux window's dark title bar stood over a strip of light glass. */
    @Test public void besideACameraASplitLinuxWindowsColourGoesOnToItsFramesEdge() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        root.setPadding(100, 0, 100, 0);
        desktop.run(TilingInput.Command.DOWN);
        host.linux.views.put(70L, new DrawnApp());
        desktop.linuxWindowOpened(70, "firefox", "Firefox", false);
        idle();
        goUnder(desktop, 0, 100);
        TilingDesktopView.PaneFrame window = frame(desktop, desktop.paneOfLinux(70));
        int end = inRoot(window)[0] + window.getWidth();
        assertTrue("under the camera: " + end, end > 1100 && end < 1200);

        View app = ((ViewGroup) window).getChildAt(0);
        assertTrue("the app clear of it", inRoot(app)[0] + app.getWidth() <= 1100);
        android.graphics.Bitmap drawn = drawnFrame(window);
        assertEquals("the app's colour beside it", 0xFF445566,
            drawn.getPixel(window.getWidth() - 40, window.getHeight() / 2));

        assertTrue(desktop.setFrontFullScreen(true));
        idle();
        drawn = drawnFrame(window);
        assertNotEquals("the screen's glass beside a full-screen one", 0xFF445566,
            drawn.getPixel(window.getWidth() - 40, window.getHeight() / 2));
    }

    @NonNull
    private static android.graphics.Bitmap drawnFrame(@NonNull View frame) {
        android.graphics.Bitmap drawn = android.graphics.Bitmap.createBitmap(
            frame.getWidth(), frame.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
        frame.draw(new android.graphics.Canvas(drawn));
        return drawn;
    }

    /** The row slid in from its first window, over bare wallpaper, each time full screen was left. */
    @Test public void leavingFullScreenThePanesStandWhereTheyWere() {
        leaveFullScreen(false);
    }

    @Test public void leavingFullScreenABareWindowStandsWhereItWas() {
        leaveFullScreen(true);
    }

    private void leaveFullScreen(boolean bare) {
        TilingDesktop desktop = start();
        if (bare) desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        View strip = ((TilingDesktopView) desktop.view()).pageAt(1).mStrip;
        float rest = strip.getTranslationX();
        assertTrue("on the second window", rest < 0f);
        host.motion = true;
        assertTrue(desktop.setFrontFullScreen(true));
        landSlides();
        idle();
        assertTrue(desktop.setFrontFullScreen(false));
        assertEquals(rest, strip.getTranslationX(), 0f);
        landSlides();
        idle();
        assertEquals(rest, strip.getTranslationX(), 0f);
    }

    @Test public void aPaneGoesFullScreenFromItsPlaceAndBackIntoIt() {
        toFullScreenAndBack(false);
    }

    @Test public void aBareWindowGoesFullScreenFromItsPlaceAndBackIntoIt() {
        toFullScreenAndBack(true);
    }

    /** One motion each way, the Dock's room taken or given back in the same pass, and nothing jumps at either end. */
    private void toFullScreenAndBack(boolean bare) {
        host.motion = true;
        TilingDesktop desktop = bare ? start() : twoRows();
        if (bare) {
            desktop.setPaneLook(bareLook());
            desktop.run(TilingInput.Command.DOWN);
            desktop.run(TilingInput.Command.NEW_WINDOW);
        }
        landSlides();
        idle();
        View view = desktop.view();
        int height = view.getHeight();
        desktop.setFullScreenGrowth(out -> out.bottom = 300);
        TilingDesktopView.PaneFrame pane = frame(desktop, desktop.stack().focusedPaneId());
        float[] place = shownBox(pane);

        assertTrue(desktop.setFrontFullScreen(true));
        assertEquals("one motion", 1, slides(desktop).size());
        holdAt(desktop, 0f);
        keepTall(view, height + 300);
        assertEquals("still the one", 1, slides(desktop).size());
        assertArrayEquals("from its place", place, shownBox(pane), 1f);
        assertNoneOver(desktop, bare ? 1 : 2);
        holdAt(desktop, 1f);
        float[] full = {0f, place[1], view.getWidth(), height + 300};
        assertEquals("to the sides", full[0], shownBox(pane)[0], 1f);
        assertEquals(full[2], shownBox(pane)[2], 1f);
        assertEquals("and over the Dock's room", full[3], shownBox(pane)[3], 1f);
        landSlides();
        idle();
        full = shownBox(pane);
        assertEquals("laid out there", full[3], pane.getHeight() + full[1], 1f);
        assertFalse("no title bar", pane.hasTabBar());

        assertTrue(desktop.setFrontFullScreen(false));
        assertEquals("one motion", 1, slides(desktop).size());
        holdAt(desktop, 0f);
        keepTall(view, height);
        assertEquals("still the one", 1, slides(desktop).size());
        assertArrayEquals("from the whole screen", full, shownBox(pane), 1f);
        assertFalse("drawn past this view's own bottom", ((TilingDesktopView) view).getClipChildren());
        holdAt(desktop, 1f);
        assertArrayEquals("into its place", place, shownBox(pane), 1f);
        landSlides();
        idle();
        assertArrayEquals("laid out there", place, shownBox(pane), 1f);
        assertTrue(((TilingDesktopView) view).getClipChildren());
    }

    /** The keyboard has a share in the room, so it comes out another than counted on: the slide goes on, to there. */
    @Test public void aRoomThatComesOutAnotherIsWhereFullScreenLands() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        landSlides();
        idle();
        View view = desktop.view();
        int height = view.getHeight();
        TilingDesktopView.PaneFrame pane = frame(desktop, 2);
        float[] place = shownBox(pane);

        assertTrue(desktop.setFrontFullScreen(true));
        holdAt(desktop, 0f);
        keepTall(view, height + 200);
        assertEquals("still the one", 1, slides(desktop).size());
        assertArrayEquals("from its place", place, shownBox(pane), 1f);
        assertNoneOver(desktop, 2);
        assertEquals("over the room it has now", height + 200, shownBox(pane)[3], 1f);
        landSlides();
        idle();

        assertTrue(desktop.setFrontFullScreen(false));
        holdAt(desktop, 0f);
        keepTall(view, height);
        assertEquals("still the one", 1, slides(desktop).size());
        assertNoneOver(desktop, 2);
        assertArrayEquals("into its place", place, shownBox(pane), 1f);
    }

    /** With the keyboard up a lone window leaves for the place it has, until the Dock takes its room: its last lines were gone meanwhile. */
    @Test public void aLoneWindowComesBackFromFullScreenOverTheKeyboard() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        landSlides();
        desktop.setKeyboardUp(() -> true);
        desktop.onRoomChanged();
        idle();
        View view = desktop.view();
        int height = view.getHeight();
        TilingDesktopView.PaneFrame pane = frame(desktop, desktop.stack().focusedPaneId());
        float[] place = shownBox(pane);
        assertTrue(desktop.setFrontFullScreen(true));
        keepTall(view, height + 200);
        landSlides();
        idle();
        float[] full = shownBox(pane);
        assertEquals(height + 200, full[3], 1f);

        assertTrue(desktop.setFrontFullScreen(false));
        holdAt(desktop, 0f);
        keepTall(view, height);
        assertEquals("still the one", 1, slides(desktop).size());
        assertArrayEquals("from the whole screen", full, shownBox(pane), 1f);
        assertEquals("shown down to the Dock on its way up", height + 200, ((TilingDesktopView) view).cutBelowPx(1), 1f);
        holdAt(desktop, 1f);
        assertArrayEquals("into its place", place, shownBox(pane), 1f);
        landSlides();
        idle();
        assertArrayEquals("laid out there", place, shownBox(pane), 1f);
        assertEquals("cut at the Dock again", height, ((TilingDesktopView) view).cutBelowPx(1), 1f);
    }

    /** Picked in the palette, whose keyboard goes as it runs: the others were gone, and the pane hopped, in one frame. */
    @Test public void fullScreenAsTheKeyboardStartsDownSlidesFromWhereThePaneStands() {
        TilingDesktop desktop = twoRows();
        host.motion = true;
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        keyboardUp(desktop, up);
        TilingDesktopView.PaneFrame pane = frame(desktop, 2);
        float[] place = shownBox(pane);

        desktop.beginKeyboardMove(false, 800, 0);
        // The keyboard's clock says its first step at once, before anything is drawn.
        desktop.keyboardMoveFrame(50f);
        assertTrue(desktop.setFrontFullScreen(true));
        assertEquals(1, slides(desktop).size());
        assertTrue(slides(desktop).get(0).full());
        assertEquals("the other goes with it", 1, slides(desktop).get(0).leaving().size());
        holdAt(desktop, 0f);
        desktop.keyboardMoveFrame(0f);
        keepTall(desktop.view(), 2000);
        assertEquals("still the one", 1, slides(desktop).size());
        assertArrayEquals("from its place", place, shownBox(pane), 1f);
        desktop.keyboardMoveFrame(400f);
        assertEquals("not cut on the Dock's way down", 2000f, ((TilingDesktopView) desktop.view()).cutBelowPx(1), 1f);

        up[0] = false;
        desktop.endKeyboardMove(false);
        landSlides();
        idle();
        assertFalse(pane.hasDragBox());
        assertEquals(2000f, shownBox(pane)[3], 1f);
    }

    /** A Dock at the side gives its width: the pane jumped there and back, and beside one at the left by its width besides. */
    @Test public void besideADockAtTheRightAPaneGoesFullScreenAndBack() {
        besideADock(0, 120, false);
    }

    @Test public void besideADockAtTheLeftAPaneGoesFullScreenAndBack() {
        besideADock(120, 0, false);
    }

    /** The Dock took the other side: moved at the size it had, the view set off the next slide the Dock's width aside. */
    @Test public void besideADockThatChangedSidesAPaneGoesFullScreenAndBack() {
        besideADock(120, 0, true);
    }

    /** For a frame the ground left out the panes where the desktop had moved to, not where they showed: beside the Dock. */
    @Test public void onTheFrameTheDesktopTakesTheDocksRoomItsHolesAreWhereThePanesShow() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        landSlides();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        int screen = view.getWidth();
        desktop.setFullScreenGrowth(out -> out.set(120, 0, 0, 0));
        keepBeside(view, 120, screen);
        landSlides();
        idle();
        float[] place = shownBox(frame(desktop, desktop.stack().focusedPaneId()));
        assertTrue(desktop.setFrontFullScreen(true));
        holdAt(desktop, 0f);
        float[] outlines = new float[8 * TilingDesktopView.OUTLINE_STRIDE];
        int[] count = {0};
        // The ground asks first: its listener was there before the desktop's.
        android.view.ViewTreeObserver.OnPreDrawListener ground = () -> {
            count[0] = desktop.windowOutlinesOnScreen(outlines);
            return true;
        };
        view.getViewTreeObserver().addOnPreDrawListener(ground);
        layBeside(view, 0, screen);
        view.getViewTreeObserver().removeOnPreDrawListener(ground);
        assertTrue("holes", count[0] > 0);
        for (int i = 0; i < count[0]; i++) {
            assertEquals("hole " + i, place[0], outlines[i * TilingDesktopView.OUTLINE_STRIDE], 1f);
        }
    }

    private void besideADock(int left, int right, boolean fromTheOtherSide) {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        landSlides();
        View view = desktop.view();
        int screen = view.getWidth();
        if (fromTheOtherSide) keepBeside(view, right, screen - left);
        desktop.setFullScreenGrowth(out -> out.set(left, 0, right, 0));
        keepBeside(view, left, screen - right);
        landSlides();
        idle();
        TilingDesktopView.PaneFrame pane = frame(desktop, desktop.stack().focusedPaneId());
        float[] place = shownBox(pane);
        assertTrue("clear of the Dock", place[0] >= left && place[2] <= screen - right);
        float cut = ((TilingDesktopView) view).cutLeftPx(1);

        assertTrue(desktop.setFrontFullScreen(true));
        holdAt(desktop, 0f);
        layBeside(view, 0, screen);
        assertEquals("one motion", 1, slides(desktop).size());
        assertArrayEquals("from its place", place, shownBox(pane), 1f);
        idle();
        assertEquals("still the one", 1, slides(desktop).size());
        assertArrayEquals("from its place", place, shownBox(pane), 1f);
        assertNoneOver(desktop, 2);
        holdAt(desktop, 1f);
        assertEquals("over the Dock's room", 0f, shownBox(pane)[0], 1f);
        assertEquals(screen, shownBox(pane)[2], 1f);
        landSlides();
        idle();
        float[] full = shownBox(pane);
        assertEquals("laid out there", screen, pane.getWidth());

        assertTrue(desktop.setFrontFullScreen(false));
        holdAt(desktop, 0f);
        layBeside(view, left, screen - right);
        assertEquals("one motion", 1, slides(desktop).size());
        assertArrayEquals("from the whole screen", full, shownBox(pane), 1f);
        assertEquals("shown from the screen's edge", -left, ((TilingDesktopView) view).cutLeftPx(1), 1f);
        idle();
        assertArrayEquals("from the whole screen", full, shownBox(pane), 1f);
        holdAt(desktop, 1f);
        assertArrayEquals("into its place", place, shownBox(pane), 1f);
        landSlides();
        idle();
        assertArrayEquals("laid out there", place, shownBox(pane), 1f);
        assertEquals("cut at the Dock again", cut, ((TilingDesktopView) view).cutLeftPx(1), 1f);
    }

    /** The desktop from {@code left} to {@code right} on the screen, as beside a Dock, up to the frame's drawing. */
    private static void layBeside(@NonNull View view, int left, int right) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        params.width = right - left;
        params.leftMargin = left;
        view.measure(View.MeasureSpec.makeMeasureSpec(right - left, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(view.getHeight(), View.MeasureSpec.EXACTLY));
        view.layout(left, view.getTop(), right, view.getBottom());
        view.getViewTreeObserver().dispatchOnPreDraw();
    }

    private static void keepBeside(@NonNull View view, int left, int right) {
        layBeside(view, left, right);
        idle();
    }

    /**
     * A bare pane going out of sight behind a Float on its way to full screen left bare wallpaper where it stood,
     * and frosted ground under the bars: a hard edge across the screen. It wears the ground's own glass, so the
     * ground stands there while it fades. In a see-through Look, which lays its tint once, it comes in as the pane goes.
     */
    @Test public void aBarePaneFadingBehindAFloatShowsTheGroundItWears() {
        host.motion = true;
        TilingDesktop desktop = start();
        int[] blur = {24};
        PaneLook.Source look = new PaneLook.Source() {
            @Override public int gapDp() { return 4; }
            @Override public int cornerDp() { return 12; }
            @Override public int glassOpacity() { return 50; }
            @Override public int glassBlurDp() { return blur[0]; }
            @Override public android.graphics.drawable.Drawable glass(float radiusPx, @NonNull View anchor,
                                                                      int tintPercent, long paneId, boolean floating) {
                return blur[0] == 0 ? null : new android.graphics.drawable.ColorDrawable(0xFF405060);
            }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @Override public boolean frameSinglePane() { return false; }
        };
        float[] outlines = new float[8 * TilingDesktopView.OUTLINE_STRIDE];
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        List<Boolean> told = new ArrayList<>();
        for (int dp : new int[] {24, 0}) {
            blur[0] = dp;
            desktop.setPaneLook(look);
            landSlides();
            idle();
            desktop.setBareGroundSink((ground, bare) -> told.add(bare));
            assertTrue("bare at rest", told.get(told.size() - 1));
            told.clear();
            assertEquals("both at rest, Blur " + dp, 2, desktop.windowOutlinesOnScreen(outlines));
            assertTrue(desktop.setFrontFullScreen(true));
            holdAt(desktop, 0.5f);
            idle();
            float alpha = slides(desktop).get(0).leaving().get(0).getAlpha();
            assertTrue("the pane behind fades, " + alpha, alpha > 0.02f && alpha < 0.98f);
            assertEquals("holes, Blur " + dp, dp == 0 ? 2 : 1, desktop.windowOutlinesOnScreen(outlines));
            if (dp == 0) assertGroundBehind(alpha, outlines[5]);
            landSlides();
            idle();
            assertTrue(desktop.setFrontFullScreen(false));
            holdAt(desktop, 0.5f);
            idle();
            assertEquals("holes on the way back, Blur " + dp, dp == 0 ? 2 : 1,
                desktop.windowOutlinesOnScreen(outlines));
            if (dp == 0) assertGroundBehind(frame(desktop, 1).getAlpha(), outlines[5]);
            landSlides();
            idle();
            assertFalse("the window behind is bare all the way: " + told, told.contains(false));
            desktop.windowOutlinesOnScreen(outlines);
            assertEquals("at rest it wears its own", 0f, outlines[5], 0f);
        }
    }

    private static void assertGroundBehind(float alpha, float ground) {
        assertTrue("ground behind a pane at " + alpha + ": " + ground, ground >= 1f - alpha - 0.01f && ground < 1f);
    }

    /** The bar thinned out before anything lay under it: a dark strip along the pane's top as it went to full screen. */
    @Test public void aBarThatFadesLeavesThePanesTintUnderIt() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        TilingDesktopView.PaneFrame pane = frame(desktop, desktop.stack().focusedPaneId());
        assertTrue(desktop.setFrontFullScreen(true));
        int tint = 0x99FFFFFF;
        ((android.graphics.Paint) fieldOf(pane, "mDragGround")).setColor(tint);
        ((ViewGroup) pane).getChildAt(0).setBackground(new android.graphics.drawable.ColorDrawable(tint));
        for (float t : new float[] {0.2f, 0.4f, 0.6f}) {
            holdAt(desktop, t);
            float shown = pane.barShown();
            assertTrue("the bar fades: " + shown, shown > 0.05f && shown < 0.95f);
            android.graphics.Bitmap drawn = android.graphics.Bitmap.createBitmap(
                Math.round(pane.shownWidth()), Math.round(pane.shownHeight()), android.graphics.Bitmap.Config.ARGB_8888);
            pane.draw(new android.graphics.Canvas(drawn));
            int least = Math.min(0x99, Math.round(255f * pane.mTabBar.opacity()));
            for (int y = 4; y < pane.getPaddingTop() + 20; y++) {
                assertTrue("row " + y + " at " + t + ", bar " + shown, android.graphics.Color.alpha(
                    drawn.getPixel(drawn.getWidth() / 2, y)) >= least - 2);
            }
        }
    }

    /** The same for a pane alone in its window: the top row draws its title, and nothing lay under that line as the row faded. */
    @Test public void underATitleLineThePaneKeepsItsTintOnTheWay() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.setTitleLineBand(new android.graphics.Rect(0, 60, 1000, 100), 0f, false);
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame pane = frame(desktop, desktop.stack().focusedPaneId());
        View line = new View(desktop.view().getContext());
        ((ViewGroup) desktop.view().getParent()).addView(line);
        assertTrue(desktop.setFrontFullScreen(true));
        pane.watchLine(line);
        int tint = 0x99FFFFFF;
        ((android.graphics.Paint) fieldOf(pane, "mDragGround")).setColor(tint);
        ((ViewGroup) pane).getChildAt(0).setBackground(new android.graphics.drawable.ColorDrawable(tint));
        for (float t : new float[] {0f, 0.2f, 0.4f, 0.6f}) {
            holdAt(desktop, t);
            int[] at = new int[2];
            pane.getLocationInWindow(at);
            int height = Math.round(pane.shownHeight());
            // The line covers the bar's upper half.
            line.layout(0, 0, 1000, 40);
            int[] room = new int[2];
            line.getLocationInWindow(room);
            float barTop = pane.mTabBar.barBox().top + pane.barDownPx();
            float half = barTop + pane.mTabBar.barBox().height() / 2f;
            line.setTranslationY(at[1] + half - 40 - room[1]);
            android.graphics.Bitmap drawn = android.graphics.Bitmap.createBitmap(
                Math.round(pane.shownWidth()), height, android.graphics.Bitmap.Config.ARGB_8888);
            pane.draw(new android.graphics.Canvas(drawn));
            line.setTranslationY(0f);
            for (int y = 2; y < Math.round(half) - 1; y++) {
                assertEquals("row " + y + " at " + t + ", bar from " + barTop, 0x99,
                    android.graphics.Color.alpha(drawn.getPixel(drawn.getWidth() / 2, y)), 2);
            }
        }
    }

    /** A Float jumped there and back, and the tile under it went and came in one frame. */
    @Test public void aFloatGoesFullScreenFromItsBoxAndBackIntoIt() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        long id = desktop.stack().focusedPaneId();
        desktop.toggleFrontFloat();
        landSlides();
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        int height = view.getHeight();
        desktop.setFullScreenGrowth(out -> out.bottom = 300);
        float[] box = shownBox(view.floatFrameOf(id));
        long tile = 1;
        float[] under = shownBox(frame(desktop, tile));

        assertTrue(desktop.setFrontFullScreen(true));
        assertEquals("one motion", 1, slides(desktop).size());
        assertNull("one frame of it", view.floatFrameOf(id));
        TilingDesktopView.PaneFrame pane = frame(desktop, id);
        holdAt(desktop, 0f);
        keepTall(view, height + 300);
        assertArrayEquals("from its box", box, shownBox(pane), 1f);
        TilingDesktopView.PaneFrame behind = slides(desktop).get(0).leaving().get(0);
        assertEquals(tile, behind.mPaneId);
        assertEquals("the tile whole behind it", 1f, behind.getAlpha(), 0f);
        holdAt(desktop, 0.5f);
        assertArrayEquals("where it stood", under, shownBox(behind), 1f);
        assertTrue("going out of sight", behind.getAlpha() > 0.02f && behind.getAlpha() < 0.98f);
        holdAt(desktop, 1f);
        float[] full = shownBox(pane);
        assertEquals(view.getWidth(), full[2] - full[0], 1f);
        assertEquals("over the Dock's room", height + 300, full[3], 1f);
        landSlides();
        idle();
        assertEquals("the Float alone", 1, shownFrames(desktop).size());

        assertTrue(desktop.setFrontFullScreen(false));
        assertEquals("one motion", 1, slides(desktop).size());
        holdAt(desktop, 0f);
        keepTall(view, height);
        assertEquals("still the one", 1, slides(desktop).size());
        assertArrayEquals("from the whole screen", full, shownBox(pane), 1f);
        behind = frame(desktop, tile);
        assertEquals("the tile not there yet", 0f, behind.getAlpha(), 0f);
        assertTrue("behind it", drawnOver(pane, behind));
        holdAt(desktop, 0.5f);
        assertArrayEquals(under, shownBox(behind), 1f);
        assertTrue("coming into sight", behind.getAlpha() > 0.02f && behind.getAlpha() < 0.98f);
        holdAt(desktop, 1f);
        assertArrayEquals("into its box", box, shownBox(pane), 1f);
        landSlides();
        idle();
        assertArrayEquals("a Float there again", box, shownBox(view.floatFrameOf(id)), 1f);
        assertEquals(1f, frame(desktop, tile).getAlpha(), 0f);
        assertNull("and no pane of the page", view.pageAt(1).frameOf(id));
    }

    /** Whether {@code top} is drawn over {@code below}, two views of one page. */
    private static boolean drawnOver(View top, View below) {
        List<View> path = new ArrayList<>();
        for (View v = below; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) path.add(v);
        for (View v = top; v.getParent() instanceof ViewGroup; v = (View) v.getParent()) {
            ViewGroup parent = (ViewGroup) v.getParent();
            int at = path.indexOf(parent);
            if (at > 0) return parent.indexOfChild(v) > parent.indexOfChild(path.get(at - 1));
        }
        throw new AssertionError("no common parent");
    }

    /** {@link #twoRows} with both panes floating, the second focused and over the first. */
    @NonNull private TilingDesktop twoFloats() {
        TilingDesktop desktop = twoRows();
        long second = desktop.stack().focusedPaneId();
        assertTrue(desktop.focusPane(1));
        desktop.toggleFrontFloat();
        assertTrue(desktop.focusPane(second));
        desktop.toggleFrontFloat();
        landSlides();
        idle();
        assertTrue(desktop.stack().pane(1).isFloat() && desktop.stack().pane(second).isFloat());
        return desktop;
    }

    /** It fell behind the other in the first frame, which stayed over it in full screen, and was in front again in the last. */
    @Test public void aFloatInFullScreenStaysOverTheOthersWhichGoOutOfSight() {
        host.motion = true;
        TilingDesktop desktop = twoFloats();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        long id = desktop.stack().focusedPaneId();
        TilingDesktopView.FloatFrame other = view.floatFrameOf(1);
        assertTrue(drawnOver(view.floatFrameOf(id), other));

        assertTrue(desktop.setFrontFullScreen(true));
        for (float t : new float[] {0f, 0.5f, 1f}) {
            holdAt(desktop, t);
            idle();
            assertTrue("in front at " + t, drawnOver(frame(desktop, id), other));
            assertEquals("the other at " + t, t == 0f, other.getAlpha() == 1f);
            assertEquals("the other at " + t, t < 1f, other.isShown());
        }
        landSlides();
        idle();
        assertSame("kept", other, view.floatFrameOf(1));
        assertFalse("out of sight", other.isShown());

        assertTrue(desktop.setFrontFullScreen(false));
        for (float t : new float[] {0f, 0.5f, 1f}) {
            holdAt(desktop, t);
            idle();
            assertTrue("in front on its way back at " + t, drawnOver(frame(desktop, id), other));
            assertEquals("the other at " + t, t == 1f, other.getAlpha() == 1f);
            assertEquals("the other at " + t, t > 0f, other.isShown());
        }
        landSlides();
        idle();
        assertTrue("and there", drawnOver(view.floatFrameOf(id), other));
        assertEquals(1f, other.getAlpha(), 0f);
        assertTrue(other.isShown());
    }

    /** The one behind another comes over it as it takes the focus, and stays there to full screen and back. */
    @Test public void aFloatBehindAnotherComesOverItWithTheFocusAndStaysThroughFullScreen() {
        host.motion = true;
        TilingDesktop desktop = twoFloats();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        TilingDesktopView.FloatFrame other = view.floatFrameOf(desktop.stack().focusedPaneId());
        TilingDesktopView.FloatFrame behind = view.floatFrameOf(1);
        assertTrue(drawnOver(other, behind));
        desktop.onPanePressed(1, TilingDesktop.NO_TOUCH);
        idle();
        assertTrue(drawnOver(behind, other));
        for (boolean full : new boolean[] {true, false}) {
            assertTrue(desktop.setFrontFullScreen(full));
            holdAt(desktop, full ? 0f : 1f);
            idle();
            assertTrue("over it on its way", drawnOver(frame(desktop, 1), other));
            landSlides();
            idle();
        }
        assertTrue("over it again", drawnOver(view.floatFrameOf(1), other));
        assertEquals(1f, other.getAlpha(), 0f);
    }

    /** Back after long enough away for its page to be made again, a Float in full screen still knows where it stands. */
    @Test public void aFloatInFullScreenKeepsItsPlaceWhenItsPageIsMadeAgain() {
        host.motion = true;
        TilingDesktop desktop = twoFloats();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        long second = desktop.stack().focusedPaneId();
        for (int i = 0; i < 3; i++) startWorkspace(desktop);
        for (int i = 0; i < 3; i++) desktop.run(TilingInput.Command.UP);
        landSlides();
        idle();
        for (long id : new long[] {second, 1L}) {
            long other = id == second ? 1L : second;
            assertTrue(desktop.focusPane(id));
            assertTrue(desktop.setFrontFullScreen(true));
            landSlides();
            idle();
            TilingDesktopView.PaneFrame before = frame(desktop, id);
            for (int i = 0; i < 3; i++) desktop.run(TilingInput.Command.DOWN);
            idle();
            pastTheDwell();
            assertNull("its page went", frameOrNull(desktop, id));
            for (int i = 0; i < 3; i++) desktop.run(TilingInput.Command.UP);
            landSlides();
            idle();
            assertEquals(id, desktop.stack().focusedPaneId());
            assertNotSame(before, frame(desktop, id));

            assertTrue(desktop.setFrontFullScreen(false));
            holdAt(desktop, 1f);
            idle();
            assertTrue("on its way back", drawnOver(frame(desktop, id), view.floatFrameOf(other)));
            landSlides();
            idle();
            assertTrue("and there", drawnOver(view.floatFrameOf(id), view.floatFrameOf(other)));
        }
    }

    /** A terminal opened while it was on its way back left it a pane of the page, which no drag moved. */
    @Test public void aFloatOnItsWayBackFloatsThoughATileOpensMeanwhile() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        long id = desktop.stack().focusedPaneId();
        desktop.toggleFrontFloat();
        landSlides();
        idle();
        assertTrue(desktop.setFrontFullScreen(true));
        landSlides();
        idle();
        assertTrue(desktop.setFrontFullScreen(false));
        holdAt(desktop, 0.5f);
        desktop.newTerminalHere();
        landSlides();
        idle();
        assertNotNull(((TilingDesktopView) desktop.view()).floatFrameOf(id));
    }

    /** Its picture is on a surface beneath the window: it stood whole over the one in front until the last frame. */
    @Test @Config(sdk = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    public void aFloatingDisplaysPictureFadesWithItsFloat() {
        float[][] shown = displayBesideFullScreen();
        assertTrue("half way " + shown[0][0], shown[0][0] > 0.02f && shown[0][0] < 0.98f);
        assertEquals("as much as its Float", shown[0][0], shown[0][1], 0f);
        assertArrayEquals("beside full screen", new float[] {0f, 0f}, shown[1], 0f);
        assertArrayEquals("back", new float[] {1f, 1f}, shown[2], 0f);
    }

    /** Before Android 14 no surface fades with its view: it is gone from the first frame, not from the last. */
    @Test public void aFloatingDisplayWhosePictureCannotFadeGoesAtOnce() {
        float[][] shown = displayBesideFullScreen();
        assertEquals("half way", 0f, shown[0][0], 0f);
        assertArrayEquals("back", new float[] {1f, 1f}, shown[2], 0f);
    }

    /** How much of a floating Display, and of its surface, shows as another Float is half way to full screen, there and back. */
    private float[][] displayBesideFullScreen() {
        host.motion = true;
        android.view.SurfaceView surface = new android.view.SurfaceView(activity);
        host.display.views.put(0L, surface);
        TilingDesktop desktop = twoRows();
        long id = desktop.stack().focusedPaneId();
        desktop.toggleFrontFloat();
        landSlides();
        idle();
        desktop.openDisplay();
        landSlides();
        idle();
        long display = desktop.stack().focusedPaneId();
        desktop.toggleFrontFloat();
        landSlides();
        idle();
        TilingDesktopView.FloatFrame floating = ((TilingDesktopView) desktop.view()).floatFrameOf(display);
        assertSame("its surface", surface, floating.mContent.getChildAt(0));
        assertTrue(desktop.focusPane(id));
        float[][] shown = new float[3][];
        assertTrue(desktop.setFrontFullScreen(true));
        holdAt(desktop, 0.5f);
        shown[0] = new float[] {floating.isShown() ? floating.getAlpha() : 0f, surface.getAlpha()};
        landSlides();
        idle();
        shown[1] = new float[] {floating.isShown() ? floating.getAlpha() : 0f, surface.getAlpha()};
        assertTrue(desktop.setFrontFullScreen(false));
        landSlides();
        idle();
        shown[2] = new float[] {floating.isShown() ? floating.getAlpha() : 0f, surface.getAlpha()};
        return shown;
    }

    /** With reduced motion there is no way there: the others are gone, and back, at once. */
    @Test public void withoutMotionTheOtherFloatsAreGoneAtOnce() {
        host.motion = false;
        TilingDesktop desktop = twoFloats();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        TilingDesktopView.FloatFrame other = view.floatFrameOf(1);
        assertTrue(desktop.setFrontFullScreen(true));
        idle();
        assertFalse(other.isShown());
        assertTrue(desktop.setFrontFullScreen(false));
        idle();
        assertTrue(other.isShown());
        assertEquals(1f, other.getAlpha(), 0f);
    }

    /** A pinned Float stands over every Workspace, but not over a Float in full screen; a swipe away from it brings it back. */
    @Test public void aPinnedFloatIsOutOfSightBesideAFloatInFullScreen() {
        host.motion = true;
        TilingDesktop desktop = twoFloats();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        long id = desktop.stack().focusedPaneId();
        assertTrue(desktop.focusPane(1));
        assertTrue(desktop.toggleFrontPin());
        assertTrue(desktop.focusPane(id));
        idle();
        startWorkspace(desktop);
        desktop.run(TilingInput.Command.UP);
        landSlides();
        idle();
        assertTrue(desktop.focusPane(id));
        idle();
        TilingDesktopView.FloatFrame pinned = view.floatFrameOf(1);
        assertSame(view.pinnedLayer(), pinned.getParent());
        assertTrue(desktop.setFrontFullScreen(true));
        holdAt(desktop, 0.5f);
        assertTrue("going", pinned.getAlpha() > 0.02f && pinned.getAlpha() < 0.98f);
        landSlides();
        idle();
        assertFalse(pinned.isShown());
        desktop.run(TilingInput.Command.DOWN);
        landSlides();
        idle();
        assertTrue("on the next Workspace", pinned.isShown());
        desktop.run(TilingInput.Command.UP);
        landSlides();
        idle();
        assertFalse("and back", pinned.isShown());
        assertTrue(desktop.setFrontFullScreen(false));
        landSlides();
        idle();
        assertTrue(pinned.isShown());
        assertEquals(1f, pinned.getAlpha(), 0f);
    }

    /** A Float that opens over a Float in full screen ends that: it was not to come in out of sight. */
    @Test public void aFloatOpenedOverOneInFullScreenShows() {
        host.motion = true;
        TilingDesktop desktop = twoFloats();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        long id = desktop.stack().focusedPaneId();
        assertTrue(desktop.setFrontFullScreen(true));
        landSlides();
        idle();
        assertTrue("the other has the focus", desktop.focusPane(1));
        landSlides();
        idle();
        assertNotNull("a Float again", view.floatFrameOf(id));
        for (long pane : new long[] {1, id}) {
            assertTrue("pane " + pane, view.floatFrameOf(pane).isShown());
            assertEquals("pane " + pane, 1f, view.floatFrameOf(pane).getAlpha(), 0f);
        }
    }

    /**
     * Its glass went from a Float's to a tile's in the first frame of the way there, and back in the last; so did
     * its title's ink, which is a Float's as long as the title shows.
     */
    @Test public void aFloatsGlassGoesOverToATilesOnItsWayToFullScreen() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        PaneLook.Source plain = shorteningLook();
        desktop.setPaneLook(new PaneLook.Source() {
            @Override public int gapDp() { return plain.gapDp(); }
            @Override public int cornerDp() { return plain.cornerDp(); }
            @Override public int glassOpacity() { return 40; }
            @Override public int glassBlurDp() { return 0; }
            @Override public int floatGlassBlurDp() { return 8; }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return plain.rimColour(); }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @NonNull @Override public com.termux.app.tiling.KeyboardFold.Mode keyboardMode() { return plain.keyboardMode(); }
            @NonNull @Override public android.graphics.drawable.Drawable glass(float radiusPx, @NonNull View anchor,
                    int tintPercent, long paneId, boolean floating) {
                return new android.graphics.drawable.ColorDrawable(floating ? 0xFF0000FF : 0xFFFF0000);
            }
            @Override public int floatTitleInk(@NonNull android.graphics.Rect at, int themeInk) { return 0xFF123456; }
            @NonNull @Override public android.graphics.drawable.Drawable fullScreenGlass(float radiusPx,
                    @NonNull View anchor, int tintPercent, long paneId, boolean landed,
                    @Nullable android.graphics.drawable.Drawable flat) {
                if (landed) return glass(radiusPx, anchor, tintPercent, paneId, false);
                return new com.termux.app.chrome.GlassBetween(glass(radiusPx, anchor, tintPercent, paneId, false),
                    glass(radiusPx, anchor, tintPercent, paneId, true), () -> true);
            }
        });
        long id = desktop.stack().focusedPaneId();
        desktop.toggleFrontFloat();
        landSlides();
        idle();
        for (boolean full : new boolean[] {true, false}) {
            assertTrue(desktop.setFrontFullScreen(full));
            for (float t : new float[] {0f, 0.5f, 1f}) {
                holdAt(desktop, t);
                idle();
                int glass = glassAt(frame(desktop, id));
                if (t == (full ? 0f : 1f)) {
                    assertEquals("the title's ink", 0xFF123456, frame(desktop, id).mTabBar.defaultInk());
                }
                float eased = full ? 1f - t : t;
                assertEquals("as a Float at " + t, eased == 0f ? 0 : eased == 1f ? 255 : 128,
                    android.graphics.Color.blue(glass), eased == 0f || eased == 1f ? 0 : 100);
                assertEquals("as a tile at " + t, 255 - android.graphics.Color.blue(glass),
                    android.graphics.Color.red(glass), 2);
            }
            landSlides();
            idle();
            assertEquals("landed", full ? 0xFFFF0000 : 0xFF0000FF, glassAt(((TilingDesktopView) desktop.view()).frameOf(id)));
            assertFalse(((TilingDesktopView) desktop.view()).frameOf(id).getBackground()
                instanceof com.termux.app.chrome.GlassBetween);
        }
    }

    private static int glassAt(TilingDesktopView.PaneFrame frame) {
        android.graphics.Bitmap drawn = android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(drawn);
        frame.getBackground().setBounds(0, 0, 4, 4);
        frame.getBackground().draw(canvas);
        return drawn.getPixel(1, 1);
    }

    /** The page's frame is taken before it holds the shell: the wallpaper stood bare in the room it grew into. */
    @Test public void aFloatGrowsOnItsShellsGround() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        desktop.toggleFrontFloat();
        landSlides();
        idle();
        assertTrue(desktop.setFrontFullScreen(true));
        TilingDesktopView.PaneFrame pane = frame(desktop, desktop.stack().focusedPaneId());
        holdAt(desktop, 1f);
        View shell = pane.getChildAt(0);
        int ground = ((android.graphics.drawable.ColorDrawable) shell.getBackground()).getColor();
        assertTrue("a shell's ground", android.graphics.Color.alpha(ground) != 0);
        int width = Math.round(pane.shownWidth());
        int height = Math.round(pane.shownHeight());
        assertTrue("grown past its shell", height > shell.getBottom() + 20);
        android.graphics.Bitmap drawn = android.graphics.Bitmap.createBitmap(width, height,
            android.graphics.Bitmap.Config.ARGB_8888);
        pane.draw(new android.graphics.Canvas(drawn));
        assertEquals("under it too", Integer.toHexString(ground),
            Integer.toHexString(drawn.getPixel(width / 2, height - 10)));
    }

    /** Nothing shows through its picture: at its old size it left the room it grew into empty until it landed. */
    @Test public void aFloatingDisplayFillsTheRoomItGrowsInto() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        desktop.openDisplay();
        landSlides();
        idle();
        desktop.toggleFrontFloat();
        landSlides();
        idle();
        assertEquals(PaneKind.DISPLAY, desktop.frontKind());
        long id = desktop.stack().focusedPaneId();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        int height = view.getHeight();
        desktop.setFullScreenGrowth(out -> out.bottom = 300);
        float[] box = shownBox(view.floatFrameOf(id));

        assertTrue(desktop.setFrontFullScreen(true));
        holdAt(desktop, 0f);
        keepTall(view, height + 300);
        TilingDesktopView.PaneFrame pane = frame(desktop, id);
        assertArrayEquals("from its box", box, shownBox(pane), 1f);
        assertEquals("its picture fills the room it grows into", height + 300, pane.getChildAt(0).getHeight(), 1f);
    }

    /** The Display on its own place was full screen, and back, in one frame. */
    @Test public void theDisplayGoesFullScreenOnItsOwnPlaceAndBack() {
        TilingDesktop desktop = startWithTheDisplayPlaceInFront();
        desktop.openDisplay();
        idle();
        assertTrue(desktop.stack().isDisplayPlace(desktop.stack().current().workspaceNumber()));
        assertEquals(PaneKind.DISPLAY, desktop.frontKind());
        host.motion = true;
        desktop.setFullScreenGrowth(out -> out.bottom = 300);
        View view = desktop.view();
        int height = view.getHeight();
        TilingDesktopView.PaneFrame pane = frame(desktop, desktop.stack().focusedPaneId());
        float[] place = shownBox(pane);
        for (boolean full : new boolean[] {true, false}) {
            float[] from = shownBox(pane);
            assertTrue(desktop.setFrontFullScreen(full));
            assertEquals("one motion", 1, slides(desktop).size());
            holdAt(desktop, 0f);
            keepTall(view, full ? height + 300 : height);
            assertArrayEquals("from where it stood", from, shownBox(pane), 1f);
            if (full) assertEquals("its picture fills the room it grows into", height + 300, pane.getHeight(), 1f);
            landSlides();
            idle();
            if (full) assertEquals("over the Dock's room", height + 300, shownBox(pane)[3], 1f);
            else assertArrayEquals("into its place", place, shownBox(pane), 1f);
        }
    }

    /** Its title goes and its picture moves up into that room: a strip as tall stood empty under it until it landed. */
    @Test public void aTitledDisplaysPictureReachesTheEndOfItsBoxAllTheWay() {
        for (int way = 0; way < 4; way++) {
            boolean below = (way & 1) != 0;
            boolean floats = (way & 2) != 0;
            host.motion = true;
            TilingDesktop desktop = twoRows();
            desktop.setPaneLook(titleBarLook(below));
            desktop.openDisplay();
            landSlides();
            idle();
            if (floats) desktop.toggleFrontFloat();
            landSlides();
            idle();
            assertEquals(PaneKind.DISPLAY, desktop.frontKind());
            assertTrue(desktop.setFrontFullScreen(true));
            holdAt(desktop, 0f);
            idle();
            TilingDesktopView.PaneFrame pane = frame(desktop, desktop.stack().focusedPaneId());
            assertTrue("it has a title", pane.getPaddingTop() + pane.getPaddingBottom() > 0);
            View picture = pane.getChildAt(0);
            int height = picture.getHeight();
            holdAt(desktop, 1f);
            assertTrue("a title " + (below ? "below" : "above") + (floats ? ", floating" : "") + ": to the end of its box",
                picture.getBottom() + picture.getTranslationY() >= pane.shownHeight() - 1f);
            landSlides();
            idle();
            assertEquals("the size it lands with", picture.getHeight(), height);
            assertEquals("no title there", 0, pane.getPaddingTop() + pane.getPaddingBottom());
        }
    }

    /** Laid out at the size it goes to, the card of a Display that is not running jumped there at once, half cut off. */
    @Test public void aStoppedDisplaysCardStaysInTheMiddleOfItsBox() {
        for (boolean floats : new boolean[] {true, false}) {
            host.motion = true;
            Card card = new Card();
            host.display.views.put(0L, card);
            TilingDesktop desktop = twoRows();
            desktop.setPaneLook(titleBarLook(false));
            desktop.openDisplay();
            landSlides();
            idle();
            if (floats) desktop.toggleFrontFloat();
            landSlides();
            idle();
            long id = desktop.stack().focusedPaneId();
            TilingDesktopView view = (TilingDesktopView) desktop.view();
            for (boolean full : new boolean[] {true, false}) {
                float[] stood = card.middle();
                assertTrue(desktop.setFrontFullScreen(full));
                holdAt(desktop, 0f);
                idle();
                assertArrayEquals("from where it stood", stood, card.middle(), 2f);
                holdAt(desktop, 0.5f);
                float[] box = shownBox(frame(desktop, id));
                assertEquals("in the middle on the way", (box[0] + box[2]) / 2f, card.middle()[0], 1f);
                assertEquals((box[1] + box[3]) / 2f, card.middle()[1], 30f);
                assertArrayEquals("its glass shows what it stands on", card.middle(), card.glassMiddle(), 1f);
                holdAt(desktop, 1f);
                float[] ended = card.middle();
                landSlides();
                idle();
                assertArrayEquals("to where it stands", card.middle(), ended, 2f);
                assertEquals("at rest", 0f, Math.abs(card.dx) + Math.abs(card.dy), 0f);
                assertArrayEquals(card.middle(), card.glassMiddle(), 1f);
            }
        }
    }

    /** Its glass was cut at the round corners it was made with: the bare wallpaper stood in the square ones. */
    @Test public void aPanesGlassSquaresOffWithIt() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        TilingDesktopView.PaneFrame pane = frame(desktop, desktop.stack().focusedPaneId());
        android.graphics.drawable.GradientDrawable tint = new android.graphics.drawable.GradientDrawable();
        tint.setCornerRadius(pane.haloCornerPx());
        com.termux.app.chrome.OutlinedGlass glass = new com.termux.app.chrome.OutlinedGlass(
            new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {tint}),
            pane.haloCornerPx());
        pane.setBackground(glass);
        glass.setBounds(0, 0, pane.getWidth(), pane.getHeight());
        assertTrue("round in its place", cutPx(glass) > 0f);
        assertTrue(desktop.setFrontFullScreen(true));
        for (float share : new float[] {0.5f, 1f}) {
            holdAt(desktop, share);
            assertEquals("its cut", pane.haloCornerPx(), cutPx(glass), 0.01f);
            assertEquals("its tint", pane.haloCornerPx(), tint.getCornerRadius(), 0.01f);
        }
        assertEquals("square there", 0f, cutPx(glass), 0.01f);
    }

    private static float cutPx(android.graphics.drawable.Drawable glass) {
        android.graphics.Outline cut = new android.graphics.Outline();
        glass.getOutline(cut);
        return cut.getRadius();
    }

    /** What a Display that is not running shows: a card in the middle. */
    private final class Card extends View implements CentredCard {
        float dx;
        float dy;

        Card() {
            super(activity);
        }

        @Override public void setCardOffset(float x, float y, float movedX, float movedY) {
            dx = x;
            dy = y;
            com.termux.app.chrome.GlassAnchor.carry(this, movedX, movedY);
        }

        /** The middle of the wallpaper its glass shows. */
        float[] glassMiddle() {
            com.termux.app.chrome.GlassAnchor.Placement at = new com.termux.app.chrome.GlassAnchor.Placement();
            com.termux.app.chrome.GlassAnchor.place(this, at);
            float[] middle = {getWidth() / 2f, getHeight() / 2f};
            at.toScreen.mapPoints(middle);
            return middle;
        }

        /** The middle of the card in the root. */
        float[] middle() {
            float x = dx + getWidth() / 2f;
            float y = dy + getHeight() / 2f;
            for (View v = this; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
                x += v.getX();
                y += v.getY();
            }
            return new float[] {x, y};
        }
    }

    /** The mask that rounds a picture of its own was round for a frame as it left full screen, then square again. */
    @Test public void aPaneLeavesFullScreenWithTheSquareCornersItHasThere() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        TilingDesktopView.PaneFrame pane = frame(desktop, desktop.stack().focusedPaneId());
        View corners = new View(pane.getContext());
        pane.setLayerCornerMask(corners);
        assertEquals("round in its place", View.VISIBLE, corners.getVisibility());
        assertTrue(desktop.setFrontFullScreen(true));
        landSlides();
        idle();
        assertEquals("square there", View.INVISIBLE, corners.getVisibility());
        assertTrue(desktop.setFrontFullScreen(false));
        assertTrue("on its way", pane.hasDragBox());
        assertEquals("as it leaves", View.INVISIBLE, corners.getVisibility());
        landSlides();
        idle();
        assertEquals("round again", View.VISIBLE, corners.getVisibility());
    }

    /** Asked again half way it turns back from there, both ways. */
    @Test public void aFloatTurnsBackOnItsWayToFullScreen() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        long id = desktop.stack().focusedPaneId();
        desktop.toggleFrontFloat();
        landSlides();
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        float[] box = shownBox(view.floatFrameOf(id));
        long tile = 1;
        assertTrue(desktop.setFrontFullScreen(true));
        holdAt(desktop, 0f);
        idle();
        for (boolean full : new boolean[] {false, true, false}) {
            holdAt(desktop, 0.5f);
            float[] half = shownBox(frame(desktop, id));
            assertTrue(desktop.setFrontFullScreen(full));
            holdAt(desktop, 0f);
            idle();
            assertEquals("one motion", 1, slides(desktop).size());
            assertArrayEquals("from where it was", half, shownBox(frame(desktop, id)), 1f);
        }
        landSlides();
        idle();
        assertArrayEquals(box, shownBox(view.floatFrameOf(id)), 1f);
        assertEquals("the tile whole again", 1f, frame(desktop, tile).getAlpha(), 0f);
    }

    /** Minimised on its way back, it went on to its box and vanished there. */
    @Test public void aFloatMinimisedOnItsWayBackFromFullScreenIsGoneAtOnce() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        long id = desktop.stack().focusedPaneId();
        desktop.toggleFrontFloat();
        landSlides();
        idle();
        assertTrue(desktop.setFrontFullScreen(true));
        landSlides();
        idle();
        assertTrue(desktop.setFrontFullScreen(false));
        holdAt(desktop, 0.5f);
        idle();
        TilingDesktopView.Page page = pageOf(frame(desktop, id));
        assertTrue(desktop.setPaneMinimised(id, true));
        idle();
        assertNull("out of sight", page.frameOf(id));
    }

    /** Where {@code floating} stands: left, top, right, bottom in the root. */
    private float[] shownBox(TilingDesktopView.FloatFrame floating) {
        int[] at = inRoot(floating);
        return new float[] {at[0], at[1], at[0] + floating.getWidth(), at[1] + floating.getHeight()};
    }

    @Test public void aFullScreenPaneThatClosesLetsTheOthersIn() {
        host.motion = true;
        TilingDesktop desktop = threeRows();
        assertTrue(desktop.setFrontFullScreen(true));
        landSlides();
        idle();
        desktop.run(TilingInput.Command.CLOSE);
        assertNoneOver(desktop, 3);
        landSlides();
        idle();
        assertEquals("the closed one has gone", 2, shownFrames(desktop).size());
    }

    /** {@link #layTall}, kept by the passes after it, and the render it asks for. */
    private static void keepTall(@NonNull View view, int height) {
        view.getLayoutParams().height = height;
        layTall(view, height);
        idle();
    }

    /** Where {@code frame} shows now, its slide's box included: left, top, right, bottom in the root. */
    private static float[] shownBox(TilingDesktopView.PaneFrame frame) {
        float x = 0f;
        float y = 0f;
        for (View v = frame; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            x += v.getX();
            y += v.getY();
        }
        return new float[] {x, y, x + frame.shownWidth(), y + frame.shownHeight()};
    }

    /** {@link #twoRows} with Fit panes off: the gap between them pushes. */
    @NonNull private TilingDesktop pushingRows() {
        TilingDesktop desktop = twoRows();
        assertTrue(desktop.setFitPanes(desktop.front().workspaceNumber(), false));
        idle();
        return desktop;
    }

    @Test public void theFitPanesKeyIsTheWorkspacesSwitchAndOnBringsAPushedPaneBack() {
        TilingDesktop desktop = twoRows();
        String tool = com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FIT;
        assertTrue("on by default", desktop.isFitPanes(1));
        int room = inRoot(frame(desktop, 2))[1] + frame(desktop, 2).getHeight();
        assertTrue(desktop.onTool(tool));
        assertFalse(desktop.isFitPanes(1));
        assertTrue("the others keep theirs", desktop.isFitPanes(2));
        assertTrue(desktop.stack().toJson().toString().contains("\"fitPanes\":false"));
        TilingInput.Zone edge = TilingInput.edge(0, false);
        for (boolean fits : new boolean[] {false, true}) {
            desktop.onGapDragBegin(edge);
            desktop.onGapDrag(edge, 0f, 100f);
            desktop.onGapDragEnd();
            idle();
            TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
            int end = inRoot(bottom)[1] + bottom.getHeight();
            if (fits) assertEquals("a resize trades", room, end, 1);
            else assertEquals("a resize pushes", room + 100, end, 2);
            if (fits) continue;
            assertTrue(desktop.onTool(tool));
            idle();
            assertTrue(desktop.isFitPanes(1));
            assertEquals("back inside at once", room, inRoot(frame(desktop, 2))[1] + frame(desktop, 2).getHeight(), 1);
        }
    }

    @Test public void aPushMovesTheFramesWithoutALayoutAndLaysOutOnlyTheAnchoredPaneOnRelease() {
        // Resizing: the top pane grows, the bottom one slides at its own size.
        TilingDesktop desktop = pushingRows();
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
        int[] topBefore = bounds(top);
        int[] bottomBefore = bounds(bottom);
        TilingInput.Zone edge = TilingInput.edge(0, false);

        desktop.onGapDragBegin(edge);
        desktop.onGapDrag(edge, 0f, 100f);
        idle();

        assertArrayEquals("no layout while it drags", topBefore, bounds(top));
        assertTrue(top.hasDragBox());
        assertEquals(topBefore[3] + 100f, top.dragHeight(), 1f);
        assertEquals("the bottom window slides", 100f, bottom.getTranslationY(), 1f);

        desktop.onGapDragEnd();
        idle();

        assertEquals("the top window laid out taller", topBefore[3] + 100, bounds(top)[3], 1);
        assertEquals("the bottom one keeps its size", bottomBefore[3], bounds(bottom)[3], 1);
        assertEquals(bottomBefore[1] + 100, bounds(bottom)[1], 1);
        assertFalse(top.hasDragBox());
    }

    /** The bottom pane of {@link #twoRows} pushed down as far as the top one's edge goes, under its window's bottom. */
    private static void pushTheBottomPaneDown(@NonNull TilingDesktop desktop) {
        TilingInput.Zone edge = TilingInput.edge(0, false);
        desktop.onGapDragBegin(edge);
        desktop.onGapDrag(edge, 0f, 3000f);
        desktop.onGapDragEnd();
        idle();
    }

    /**
     * Pong, 12-16: a pushed pane dissolved at its window's bottom, a band of bare wallpaper short of
     * the Dock. It goes on under the room's air and dissolves where the view ends, at the Dock.
     */
    @Test public void aPushedPaneGoesOnUnderTheAirDownToTheDock() {
        TilingDesktop desktop = pushingRows();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        pushTheBottomPaneDown(desktop);
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
        android.graphics.Rect clip = bottom.getClipBounds();
        assertNotNull("pushed, it is clipped", clip);
        assertEquals("it shows down to the view's bottom, past the room's",
            inRoot(view)[1] + view.getHeight(), inRoot(bottom)[1] + clip.bottom, 1);
        assertEquals(com.termux.app.tiling.PushedEdge.BOTTOM, bottom.dissolvingSides());
    }

    /**
     * Pong, 12-17: a pane pushed up dissolved a gap short of the top bar. It goes on under the air
     * over the room and dissolves at the top bar's bottom edge, where the bar's band less its gap ends.
     */
    @Test public void aPushedPaneGoesOnUnderTheAirUpToTheTopBar() {
        TilingDesktop desktop = pushingRows();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        float density = view.getResources().getDisplayMetrics().density;
        int band = inRoot(view)[1] + Math.round(120 * density);
        desktop.setTopBarBandPx(band);
        idle();
        TilingInput.Zone edge = TilingInput.edge(0, false);
        desktop.onGapDragBegin(edge);
        desktop.onGapDrag(edge, 0f, -3000f);
        desktop.onGapDragEnd();
        idle();
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        android.graphics.Rect clip = top.getClipBounds();
        assertNotNull("pushed up, it is clipped", clip);
        assertEquals(com.termux.app.tiling.PushedEdge.TOP, top.dissolvingSides());
        float barBottom = band - com.termux.app.controlbar.StatusPlacement.TOP_GAP_DP * density;
        assertEquals("it shows up to the top bar's bottom edge, past the room's",
            barBottom, inRoot(top)[1] + clip.top, 1.5f);
    }

    /**
     * Pong, 12-16: with the keyboard up the pushed pane showed cut straight at the keyboard, not
     * dissolving. The panes shortened above the keyboard while their windows kept the height they
     * have with it down, so the pane no longer reached past its window's edge.
     */
    @Test public void aPushedPaneStillDissolvesWithTheKeyboardUp() {
        TilingDesktop desktop = pushingRows();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        pushTheBottomPaneDown(desktop);
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
        assertEquals("pushed, it dissolves at its bottom", com.termux.app.tiling.PushedEdge.BOTTOM,
            bottom.dissolvingSides());

        up[0] = true;
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        idle();
        desktop.onRoomChanged();
        idle();

        assertTrue("the pane shortened above the keyboard", bounds(bottom)[1] < 1200);
        assertEquals("and still dissolves where the keyboard cuts it", com.termux.app.tiling.PushedEdge.BOTTOM,
            bottom.dissolvingSides());
    }

    /**
     * Pong, 12-22: on the way to Home with the keyboard up, the panes were cut where the Dock had
     * stood, over bare wallpaper, while the Dock sank with the keyboard. The page leaves by as much
     * as the Dock sank, so it ends behind it and leaves no strip of itself over Home.
     */
    @Test public void withTheKeyboardUpAWorkspaceLeavesBehindTheDockThatSank() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        desktop.setKeyboardUp(() -> true);
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        idle();
        desktop.onRoomChanged();
        idle();
        TilingDesktopView.Page page = pageOf(frame(desktop, 1));
        desktop.setDockCover(1200f);
        assertEquals("at rest on its Workspace", 0f, page.getTranslationY(), 0f);

        desktop.homePress(false);
        desktop.setDockCover(1700f);
        idle();

        assertEquals("gone as far as the Dock", 1700f, page.getTranslationY(), 0f);
        desktop.setDockCover(1650f);
        assertEquals("and stands on it as it moves", 1650f, page.getTranslationY(), 0f);
    }

    /**
     * Office, 12-17: the focused pushed pane, lifted over the keyboard so its cursor row shows,
     * stood cut to the sliver its window left it, a header over the pane above. Lifted it shows
     * whole; put back it dissolves again.
     */
    @Test public void aPushedPaneLiftedOverTheKeyboardShowsWhole() {
        TilingDesktop desktop = pushingRows();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        desktop.setPaneLook(shorteningLook());
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        idle();
        pushTheBottomPaneDown(desktop);
        up[0] = true;
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        idle();
        desktop.onRoomChanged();
        idle();
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);

        bottom.liftTarget().setTranslationY(-300f);
        assertEquals("lifted, it shows whole", com.termux.app.tiling.PushedEdge.NONE, bottom.dissolvingSides());

        bottom.liftTarget().setTranslationY(0f);
        assertEquals("put back, it dissolves again", com.termux.app.tiling.PushedEdge.BOTTOM,
            bottom.dissolvingSides());
    }

    /** A slide turned back mid-way: the handles go on from where they are, and new gaps show none until it lands. */
    @Test public void theHandlesGoOnFromWhereTheyAreAsASlideIsTakenOver() {
        host.motion = true;
        TilingDesktop desktop = pushingRows();
        landSlides();
        pushTheBottomPaneDown(desktop);
        desktop.focusPane(1);
        landSlides();
        idle();
        TilingDesktopView.Page page = pageOf(frame(desktop, 2));
        float rest = page.handlesNow()[1];
        desktop.focusPane(2);
        holdAt(desktop, 0.5f);
        float midway = page.handlesNow()[1];
        assertTrue("on its way", rest - midway > 20f);

        desktop.focusPane(1);
        holdAt(desktop, 0f);
        assertEquals("turned back from there", midway, page.handlesNow()[1], 1f);
        landSlides();
        idle();
        assertEquals(rest, page.handlesNow()[1], 1f);

        desktop.run(TilingInput.Command.NEW_PANE);
        holdAt(desktop, 0.5f);
        assertNull("other gaps: none on the way", page.handlesNow());
        desktop.run(TilingInput.Command.CLOSE);
        holdAt(desktop, 0.5f);
        assertNull("nor as the new pane closes at once", page.handlesNow());
        landSlides();
        desktop.focusPane(1);
        landSlides();
        idle();
        assertEquals(rest, page.handlesNow()[1], 1f);
    }

    /** Pong, 12-28: tapping from pane to pane, the pushed ones turned sharp at the edges for as long as they slid. */
    @Test public void aPushedPaneDissolvesAllTheWayThroughASlide() {
        host.motion = true;
        TilingDesktop desktop = pushingRows();
        landSlides();
        pushTheBottomPaneDown(desktop);
        desktop.focusPane(1);
        landSlides();
        idle();
        assertEquals(com.termux.app.tiling.PushedEdge.BOTTOM, frame(desktop, 2).dissolvingSides());

        TilingDesktopView.Page page = pageOf(frame(desktop, 2));
        float stood = page.handlesNow()[1];
        desktop.focusPane(2);
        assertEquals("one motion", 1, slides(desktop).size());
        float lands = page.mShownEdges.get(0).middleY();
        assertTrue("the gap moves", stood - lands > 100f);
        for (float share : new float[] {0f, 0.2f, 0.5f, 0.8f}) {
            holdAt(desktop, share);
            assertEquals("the pane that comes in, " + share, com.termux.app.tiling.PushedEdge.BOTTOM,
                frame(desktop, 2).dissolvingSides());
            float gone = (float) fieldOf(slides(desktop).get(0), "mT");
            assertEquals("the handle goes with them", stood + (lands - stood) * gone, page.handlesNow()[1], 1f);
            if (share > 0f) assertEquals("the pane that goes out, " + share, com.termux.app.tiling.PushedEdge.TOP,
                frame(desktop, 1).dissolvingSides());
        }
        landSlides();
        idle();
        assertEquals(com.termux.app.tiling.PushedEdge.TOP, frame(desktop, 1).dissolvingSides());
        assertEquals(com.termux.app.tiling.PushedEdge.NONE, frame(desktop, 2).dissolvingSides());
    }

    /** Pong, 12-28: a pane pushed sideways dissolved short of the screen's side, a bare band beside it. */
    @Test public void aPanePushedSidewaysGoesOnUnderTheAirToTheScreensSide() {
        TilingDesktop desktop = pushingRows();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.SPLIT_OTHER);
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        TilingInput.Zone edge = TilingInput.edge(0, true);
        desktop.onGapDragBegin(edge);
        desktop.onGapDrag(edge, 200f, 0f);
        desktop.onGapDragEnd();
        idle();
        TilingDesktopView.PaneFrame right = frame(desktop, 3);
        assertEquals(com.termux.app.tiling.PushedEdge.RIGHT, right.dissolvingSides());
        assertEquals("it shows out to the view's side, past the room's",
            inRoot(view)[0] + view.getWidth(), inRoot(right)[0] + right.getClipBounds().right, 1);

        float[] outlines = new float[8 * TilingDesktopView.OUTLINE_STRIDE];
        float[] fades = new float[8 * TilingDesktopView.FADE_STRIDE];
        int count = desktop.windowOutlinesOnScreen(outlines);
        desktop.windowFadesOnScreen(fades, count);
        int dissolving = 0;
        for (int i = 0; i < count; i++) {
            int at = i * TilingDesktopView.FADE_STRIDE;
            if (fades[at + 6] <= 0f) continue;
            dissolving++;
            assertEquals("the tint comes in from where the pane ends", outlines[i * TilingDesktopView.OUTLINE_STRIDE + 2],
                fades[at + 2], 1f);
        }
        assertEquals("the pushed pane alone", 1, dissolving);
    }

    /** A view this wide, px, shows two windows. */
    private static final int TWO_WINDOWS_WIDE = 2100;

    /** Where {@code frame} shows from and to across the screen, its cut and all. */
    private float[] shownAcross(@NonNull TilingDesktopView.PaneFrame frame) {
        android.graphics.Rect clip = frame.getClipBounds();
        int left = inRoot(frame)[0];
        return new float[] {left + (clip == null ? 0 : clip.left), left + (clip == null ? frame.getWidth() : clip.right)};
    }

    /** Drags the upright border number {@code index} by {@code px}. */
    private void pushAcross(@NonNull TilingDesktop desktop, int index, float px) {
        TilingInput.Zone edge = TilingInput.edge(index, true);
        desktop.onGapDragBegin(edge);
        desktop.onGapDrag(edge, px, 0f);
        desktop.onGapDragEnd();
        idle();
    }

    /** With every pane framed, a pane pushed off the next window showed in this one's margin. */
    @Test public void aPanePushedOffTheNextWindowStaysOutOfSight() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        desktop.run(TilingInput.Command.SPLIT_OTHER);
        idle();
        assertTrue(desktop.setFitPanes(1, false));
        desktop.focusPane(2);
        pushAcross(desktop, 0, 200f);
        desktop.focusPane(3);
        idle();
        assertEquals("the left one gives way", com.termux.app.tiling.PushedEdge.LEFT, frame(desktop, 2).dissolvingSides());
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        assertEquals("and goes to the screen's side", inRoot(view)[0], shownAcross(frame(desktop, 2))[0], 1f);

        desktop.focusPane(1);
        idle();
        assertTrue("none of it beside the window in front",
            shownAcross(frame(desktop, 2))[0] >= inRoot(view)[0] + view.getWidth());
    }

    /** Two windows side by side: at the screen's own sides a pushed pane still goes all the way out. */
    @Test public void aPanePushedOffTheOuterSideOfTwoWindowsReachesTheScreensSide() {
        org.robolectric.RuntimeEnvironment.setQualifiers("+land");
        TilingDesktop desktop = start();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        view.setLayoutParams(new FrameLayout.LayoutParams(TWO_WINDOWS_WIDE, 900));
        idle();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        desktop.split();
        idle();
        assertTrue(desktop.setFitPanes(1, false));
        pushAcross(desktop, 0, 100f);
        assertEquals(com.termux.app.tiling.PushedEdge.RIGHT, frame(desktop, 3).dissolvingSides());
        assertEquals(inRoot(view)[0] + view.getWidth(), shownAcross(frame(desktop, 3))[1], 1f);
        assertEquals("nor does the page cut it short", 0f, view.cutLeftPx(1), 1f);

        desktop.run(TilingInput.Command.NEW_WINDOW);
        desktop.focusPane(1);
        idle();
        assertTrue("but not under a third window's own half", shownAcross(frame(desktop, 3))[1]
            < inRoot(view)[0] + view.getWidth());
        assertTrue("where the page keeps that window out", view.cutLeftPx(1) > 1f);
    }

    /** Two panes pushed towards each other from windows side by side took the tint away between them. */
    @Test public void panesPushedTowardsEachOtherMeetBetweenTheirWindows() {
        org.robolectric.RuntimeEnvironment.setQualifiers("+land");
        TilingDesktop desktop = start();
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(TWO_WINDOWS_WIDE, 900));
        idle();
        assertEquals("two windows side by side", 2, com.termux.app.tiling.Windows.windowsShown(desktop.view().getWidth(),
            activity.getResources().getDisplayMetrics().density, 0f));
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        desktop.split();
        idle();
        assertTrue(desktop.setFitPanes(1, false));
        desktop.focusPane(3);
        pushAcross(desktop, 1, 100f);
        desktop.focusPane(4);
        idle();
        desktop.focusPane(1);
        pushAcross(desktop, 0, 100f);
        assertEquals(com.termux.app.tiling.PushedEdge.RIGHT, frame(desktop, 2).dissolvingSides());
        assertEquals(com.termux.app.tiling.PushedEdge.LEFT, frame(desktop, 3).dissolvingSides());
        assertTrue("neither goes over the other",
            shownAcross(frame(desktop, 2))[1] <= shownAcross(frame(desktop, 3))[0]);
    }

    /** The same lift on a pane also pushed sideways: it drew over the window beside it. */
    @Test public void aLiftedPaneKeepsItsSidewaysCut() {
        org.robolectric.RuntimeEnvironment.setQualifiers("+land");
        TilingDesktop desktop = start();
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(TWO_WINDOWS_WIDE, 900));
        idle();
        assertEquals("two windows side by side", 2, com.termux.app.tiling.Windows.windowsShown(desktop.view().getWidth(),
            activity.getResources().getDisplayMetrics().density, 0f));
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        assertTrue(desktop.setFitPanes(1, false));
        TilingInput.Zone edge = TilingInput.edge(0, true);
        desktop.onGapDragBegin(edge);
        desktop.onGapDrag(edge, 100f, 0f);
        desktop.onGapDragEnd();
        idle();
        TilingDesktopView.PaneFrame pushed = frame(desktop, 2);
        assertEquals("pushed, it dissolves at the window beside it", com.termux.app.tiling.PushedEdge.RIGHT,
            pushed.dissolvingSides());

        pushed.liftTarget().setTranslationY(-300f);
        assertEquals("lifted, it is still cut there", com.termux.app.tiling.PushedEdge.RIGHT,
            pushed.dissolvingSides());
    }

    @Test public void pastHomeTheNeighbourGrowsAndADoubleTapUndoesOnlyPushes() {
        TilingDesktop desktop = pushingRows();
        int topBefore = bounds(frame(desktop, 1))[3];
        TilingInput.Zone edge = TilingInput.edge(0, false);
        // Down first: the top pane is behind the finger and stays the one that changes.
        desktop.onGapDragBegin(edge);
        desktop.onGapDrag(edge, 0f, 10f);
        desktop.onGapDrag(edge, 0f, -120f);
        desktop.onGapDragEnd();
        idle();
        assertEquals("the top window is smaller than its share", topBefore - 120, bounds(frame(desktop, 1))[3], 2);

        desktop.onGapDragBegin(edge);
        desktop.onGapDrag(edge, 0f, 60f);
        desktop.onGapDragEnd();
        idle();
        desktop.onGapSnap(edge);
        idle();

        assertEquals("back to the new home, not the even split", topBefore - 120, bounds(frame(desktop, 1))[3], 2);
    }

    /**
     * Panes that wear the stored-frame glass the activity builds ({@code SharedFrameDrawable} over
     * a wallpaper frame, aimed where the pane stands on screen), the frame one even colour.
     */
    @NonNull private static PaneLook.Source glassLook() {
        return glassLook(false);
    }

    /** A glass whose program runs (it answers that it draws the light) and keeps the light it was handed. */
    private static final class LitGlass extends android.graphics.drawable.ColorDrawable
            implements com.termux.app.chrome.UnderLight.Lit {
        float strength;
        LitGlass() { super(0x40000000); }
        @Override public boolean setUnderLight(int colour, float s) {
            strength = s;
            return true;
        }
    }

    /** Panes that wear a swapping glass, which the test then swaps itself; {@code worn} collects them. */
    @NonNull private static PaneLook.Source swappingLook(@NonNull List<com.termux.app.chrome.TrmxGlassWear.SwappingGlass> worn) {
        final PaneLook.Source base = glassLook(true);
        return new PaneLook.Source() {
            @Override public int gapDp() { return base.gapDp(); }
            @Override public int cornerDp() { return base.cornerDp(); }
            @Override public int glassOpacity() { return base.glassOpacity(); }
            @Override public int glassBlurDp() { return base.glassBlurDp(); }
            @Override public android.graphics.drawable.Drawable glass(float radiusPx,
                    @NonNull View anchor, int tintPercent, long paneId, boolean floating) {
                com.termux.app.chrome.TrmxGlassWear.SwappingGlass glass = new com.termux.app.chrome.TrmxGlassWear.SwappingGlass();
                worn.add(glass);
                return glass;
            }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
        };
    }

    /** {@code lit}: each pane wears a {@link LitGlass}; else the stored-frame glass, which runs no program here. */
    @NonNull private static PaneLook.Source glassLook(boolean lit) {
        android.graphics.Bitmap frame = android.graphics.Bitmap.createBitmap(1000, 2000,
            android.graphics.Bitmap.Config.ARGB_8888);
        frame.eraseColor(0xFF3060A0);
        return new PaneLook.Source() {
            @Override public int gapDp() { return 8; }
            @Override public int cornerDp() { return 14; }
            @Override public int glassOpacity() { return 30; }
            @Override public int glassBlurDp() { return 6; }
            @Override public android.graphics.drawable.Drawable glass(float radiusPx,
                    @NonNull View anchor, int tintPercent, long paneId, boolean floating) {
                if (lit) return new LitGlass();
                return new com.termux.app.chrome.SharedFrameDrawable(frame, new android.graphics.Rect(0, 0, 1000, 2000),
                    null, com.termux.app.chrome.GlassAnchor.screen(anchor));
            }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
        };
    }

    /**
     * The focus cue is light beneath the focused tile's glass: one tile is lit, focus moves it, no
     * frame draws a rim or a glow of its own over the pane, and Opacity 100 puts the light out.
     */
    @Test public void focusCueIsLightBeneathTheFocusedGlassAndGoesOutOnASolidPane() {
        TilingDesktop desktop = start();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        view.setLook(glassLook(true));
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        List<TilingDesktopView.PaneFrame> frames = new ArrayList<>();
        for (TilingPane pane : desktop.stack().workspace(1).panes()) frames.add(view.frameOf(pane.id()));
        assertEquals(2, frames.size());
        int lit = 0;
        for (TilingDesktopView.PaneFrame f : frames) if (f.underLightNow() > 0f) lit++;
        assertEquals("one window wears the cue", 1, lit);
        for (TilingDesktopView.PaneFrame f : frames) {
            assertEquals("no rim is drawn where the glass is lit", 0f, f.rimCueNow(), 0f);
        }

        desktop.run(TilingInput.Command.LEFT);
        desktop.run(TilingInput.Command.RIGHT);
        idle();
        lit = 0;
        for (TilingDesktopView.PaneFrame f : frames) if (f.underLightNow() > 0f) lit++;
        assertEquals("focus moving never leaves two cues", 1, lit);

        TilingDesktopView.PaneFrame focused = frames.get(0).underLightNow() > 0f ? frames.get(0) : frames.get(1);
        TilingDesktopView.PaneFrame other = focused == frames.get(0) ? frames.get(1) : frames.get(0);
        assertEquals(1f, focused.underLightNow(), 0f);
        assertEquals("the focused glass itself is lit", 1f, ((LitGlass) focused.getBackground()).strength, 0f);
        assertEquals("the other glass is not", 0f, ((LitGlass) other.getBackground()).strength, 0f);

        // A glass that runs no program (Blur 0, no wallpaper, below Android 13) cannot show the light:
        // the drawn rim stands in, on the focused pane only.
        view.setLook(glassLook(false));
        idle();
        assertEquals("an unlit glass wears the rim", 1f, focused.rimCueNow(), 0f);
        assertEquals("only the focused one", 0f, other.rimCueNow(), 0f);
        view.setLook(glassLook(true));
        idle();
        assertEquals("a lit glass wears none", 0f, focused.rimCueNow(), 0f);

        view.setLook(new PaneLook.Source() {
            @Override public int gapDp() { return 8; }
            @Override public int cornerDp() { return 14; }
            @Override public int glassOpacity() { return 100; }
            @Override public int glassBlurDp() { return 0; }
            @Override public android.graphics.drawable.Drawable glass(float radiusPx, @NonNull View anchor,
                    int tintPercent, long paneId, boolean floating) { return null; }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
        });
        idle();
        assertEquals("a solid window has no glass to light", 0f, focused.underLightNow(), 0f);
        assertEquals("and the drawn rim stands in", 1f, focused.rimCueNow(), 0f);
        assertEquals("only the focused one", 0f, other.rimCueNow(), 0f);
    }

    /**
     * The halo outside the outline goes with the cue: the focused tile's only, kept at Opacity 100
     * where the drawn rim stands in, and it follows a gap drag's box.
     */
    @Test public void theFocusedTileAloneWearsTheHaloOutsideItsOutline() {
        TilingDesktop desktop = start();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        view.setLook(glassLook(true));
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        List<TilingDesktopView.PaneFrame> frames = new ArrayList<>();
        for (TilingPane pane : desktop.stack().workspace(1).panes()) frames.add(view.frameOf(pane.id()));
        TilingDesktopView.PaneFrame focused = frames.get(0).underLightNow() > 0f ? frames.get(0) : frames.get(1);
        TilingDesktopView.PaneFrame other = focused == frames.get(0) ? frames.get(1) : frames.get(0);
        assertEquals(1f, focused.haloNow(), 0f);
        assertTrue(focused.drawsHalo());
        assertEquals("only the focused one", 0f, other.haloNow(), 0f);
        assertFalse(other.drawsHalo());

        android.graphics.RectF room = new android.graphics.RectF();
        focused.haloRoom(10f, room);
        assertEquals("room past every side of a whole frame", -10f, room.left, 0f);
        assertEquals(focused.getWidth() + 10f, room.right, 0f);

        focused.prepareDragBox(0, true);
        focused.setDragBox(0f, 0f, focused.getWidth() + 40f, focused.getHeight());
        assertEquals("it follows the drag box", focused.getWidth() + 40f, focused.haloWidth(), 0f);
        focused.clearDragBox();
        assertEquals(focused.getWidth(), focused.haloWidth(), 0f);

        desktop.run(TilingInput.Command.LEFT);
        desktop.run(TilingInput.Command.RIGHT);
        idle();
        int haloes = 0;
        for (TilingDesktopView.PaneFrame f : frames) {
            assertEquals("focus carries it with the light", f.underLightNow(), f.haloNow(), 0f);
            if (f.haloNow() > 0f) haloes++;
        }
        assertEquals("one halo at a time", 1, haloes);
    }

    /** A solid look: Opacity 100, Blur 0, no glass; {@code cornerDp} and the bar's side as given. */
    @NonNull private static PaneLook.Source solidLook(int cornerDp, boolean barAtBottom) {
        return new PaneLook.Source() {
            @Override public int gapDp() { return 8; }
            @Override public int cornerDp() { return cornerDp; }
            @Override public boolean titleBarAtBottom() { return barAtBottom; }
            @Override public int glassOpacity() { return 100; }
            @Override public int glassBlurDp() { return 0; }
            @Override public android.graphics.drawable.Drawable glass(float radiusPx, @NonNull View anchor,
                    int tintPercent, long paneId, boolean floating) { return null; }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
        };
    }

    private static final int WALLPAPER_GREEN = 0xFF00FF00;

    /** {@code view} drawn over a contrasting wallpaper. */
    @NonNull private static android.graphics.Bitmap overWallpaper(@NonNull View view) {
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(view.getWidth(), view.getHeight(),
            android.graphics.Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(WALLPAPER_GREEN);
        view.draw(new android.graphics.Canvas(bitmap));
        return bitmap;
    }

    /** The bar's row beside the content and the body's first row read alike, with no wallpaper through. */
    private static void assertSeamless(@NonNull String what, @NonNull android.graphics.Bitmap bitmap,
                                       @NonNull TitleBar.Box bar, boolean atBottom) {
        int x = Math.round(bar.left + bar.width() * 0.75f);
        int seamRow = atBottom ? Math.round(bar.top) : Math.round(bar.bottom) - 1;
        int bodyRow = atBottom ? Math.round(bar.top) - 2 : Math.round(bar.bottom) + 1;
        int seam = bitmap.getPixel(x, seamRow);
        int body = bitmap.getPixel(x, bodyRow);
        String at = what + ": seam " + Integer.toHexString(seam) + " body " + Integer.toHexString(body);
        // Nothing more of the wallpaper through the bar's edge than through the body beside it.
        assertTrue(at + ": no wallpaper through the bar", android.graphics.Color.green(seam)
            - android.graphics.Color.red(seam) <= android.graphics.Color.green(body) - android.graphics.Color.red(body) + 0x10);
        assertTrue(at + ": no step", Math.abs(android.graphics.Color.red(seam) - android.graphics.Color.red(body)) <= 0x20
            && Math.abs(android.graphics.Color.green(seam) - android.graphics.Color.green(body)) <= 0x20
            && Math.abs(android.graphics.Color.blue(seam) - android.graphics.Color.blue(body)) <= 0x20);
    }

    @Test public void titleBarFadeKeepsTheBodyGround() {
        for (boolean atBottom : new boolean[] {false, true}) {
            TilingDesktop desktop = start();
            TilingDesktopView view = (TilingDesktopView) desktop.view();
            view.setLook(solidLook(14, atBottom));
            idle();
            TilingDesktopView.PaneFrame tile = frame(desktop, 1);
            assertNotNull(tile.mTabBar);
            assertSeamless("an opaque shell tile, bar at " + (atBottom ? "bottom" : "top"),
                overWallpaper(tile), tile.mTabBar.barBox(), atBottom);

            desktop.run(TilingInput.Command.DOWN);
            desktop.run(TilingInput.Command.NEW_PANE);
            desktop.toggleFrontFloat();
            desktop.onFloatBoxChanged(2, new com.termux.app.tiling.FloatGeometry.Box(20f, 40f, 400f, 400f));
            idle();
            TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
            assertSeamless("a Float, bar at " + (atBottom ? "bottom" : "top"),
                overWallpaper(floating), floating.mBar.barBox(), atBottom);
        }
    }

    /**
     * A shell's pane, which stands inside a holder in its window frame, is square on the edge its
     * titlebar meets and keeps its own corners on the other: a tile and a Float, bar on top and
     * underneath. A full-screen program's edge colour follows these corners.
     */
    @Test public void aShellPaneMeetsItsTitlebarSquare() {
        for (boolean atBottom : new boolean[] {false, true}) {
            TilingDesktop desktop = start();
            TilingDesktopView view = (TilingDesktopView) desktop.view();
            view.setLook(solidLook(14, atBottom));
            idle();
            assertBarEdgeSquare("a shell tile", frame(desktop, 1), atBottom);

            desktop.run(TilingInput.Command.DOWN);
            desktop.run(TilingInput.Command.NEW_PANE);
            desktop.toggleFrontFloat();
            desktop.onFloatBoxChanged(2, new com.termux.app.tiling.FloatGeometry.Box(20f, 40f, 400f, 400f));
            idle();
            assertBarEdgeSquare("a Float", floatFrame(desktop, 2).mContent, atBottom);
            // Back among the tiles the pane changes frames: the new frame's bar squares it again.
            desktop.toggleFrontFloat();
            idle();
            assertBarEdgeSquare("a Float back among the tiles", frame(desktop, 2), atBottom);

            view.setLook(solidLook(14, !atBottom));
            idle();
            assertBarEdgeSquare("a tile whose bar moved", frame(desktop, 1), !atBottom);
        }
    }

    private static void assertBarEdgeSquare(@NonNull String what, @NonNull TilingDesktopView.PaneFrame frame,
                                            boolean atBottom) {
        String where = what + ", bar " + (atBottom ? "underneath" : "on top");
        com.termux.app.terminal.PaneContentFrame pane = shellPaneIn(frame);
        assertNotNull(where + ": the frame holds a shell's pane", pane);
        float[] square = {0f, 0f, 0f, 0f, 9f, 9f, 9f, 9f};
        float[] flipped = {9f, 9f, 9f, 9f, 0f, 0f, 0f, 0f};
        org.junit.Assert.assertArrayEquals(where, atBottom ? flipped : square, pane.bandRadii(9f), 0f);
    }

    @Nullable private static com.termux.app.terminal.PaneContentFrame shellPaneIn(@NonNull ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof com.termux.app.terminal.PaneContentFrame) {
                return (com.termux.app.terminal.PaneContentFrame) child;
            }
            if (child instanceof ViewGroup) {
                com.termux.app.terminal.PaneContentFrame found = shellPaneIn((ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Test public void fullyClippedTileDrawsNoHalo() throws Exception {
        TilingDesktop desktop = start();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        view.setLook(solidLook(0, false));
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        TilingDesktopView.PaneFrame focused = null;
        for (TilingPane pane : desktop.stack().workspace(1).panes()) {
            TilingDesktopView.PaneFrame f = view.frameOf(pane.id());
            if (f.haloNow() > 0f) focused = f;
        }
        assertNotNull("the focused tile wears the halo at Opacity 100", focused);
        TilingDesktopView.Page page = pageOf(focused);
        assertNotNull(page);
        // The rest handles lie in the gap too: out of the count.
        page.setHandlesShown(false);
        assertTrue("a halo shows round the whole tile", haloPixels(page, focused) > 0);

        java.lang.reflect.Constructor<com.termux.app.tiling.KeyboardRoom.Shown> make =
            com.termux.app.tiling.KeyboardRoom.Shown.class.getDeclaredConstructor(long.class, float.class,
                float.class, float.class, float.class, float.class, float.class, float.class, float.class,
                float.class, float.class);
        make.setAccessible(true);
        focused.setCover(make.newInstance(focused.mPaneId, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f));
        assertEquals("a cover that shows nothing of it leaves no halo", 0, haloPixels(page, focused));

        focused.setCover(null);
        assertTrue("and it comes back with the tile", haloPixels(page, focused) > 0);
    }

    /** The row slides by its render node, with no new drawing: a glow cut to where it stood would go with it. */
    @Test public void theHaloIsNotCutToWhereItsRowStood() {
        TilingDesktop desktop = start();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        view.setLook(solidLook(0, false));
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        TilingDesktopView.PaneFrame focused = null;
        for (TilingPane pane : desktop.stack().workspace(1).panes()) {
            TilingDesktopView.PaneFrame f = view.frameOf(pane.id());
            if (f.haloNow() > 0f) focused = f;
        }
        assertNotNull(focused);
        TilingDesktopView.Page page = pageOf(focused);
        assertNotNull(page);
        page.setHandlesShown(false);
        int whole = haloPixels(page, focused);
        assertTrue(whole > 0);

        page.mStrip.setTranslationX(-page.mStrip.getWidth());
        assertEquals("drawn off to the side, it is whole for when the row slides back", whole, haloPixels(page, focused));
        assertEquals("and it went along", page.mStrip.getTranslationX(), page.mHaloLayer.getTranslationX(), 0f);
    }

    /** A framed terminal alone on its Workspace is ringed on every side, not only in the round corners the room's cut left. */
    @Test public void theHaloRunsAllRoundALonePane() {
        TilingDesktop desktop = start();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        view.setLook(solidLook(20, false));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame lone = view.frameOf(desktop.stack().workspace(1).panes().get(0).id());
        TilingDesktopView.Page page = pageOf(lone);
        assertNotNull(page);
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(page.getWidth(), page.getHeight(),
            android.graphics.Bitmap.Config.ARGB_8888);
        page.draw(new android.graphics.Canvas(bitmap));
        int[] room = page.viewportBounds();
        int l = room[0] + lone.getLeft(), t = room[1] + lone.getTop();
        int r = l + lone.getWidth(), b = t + lone.getHeight();
        assertTrue("left", android.graphics.Color.alpha(bitmap.getPixel(l - 1, (t + b) / 2)) > 0);
        assertTrue("top", android.graphics.Color.alpha(bitmap.getPixel((l + r) / 2, t - 1)) > 0);
        assertTrue("right", android.graphics.Color.alpha(bitmap.getPixel(r, (t + b) / 2)) > 0);
        assertTrue("bottom", android.graphics.Color.alpha(bitmap.getPixel((l + r) / 2, b)) > 0);
    }

    /** Lit pixels in the band just outside {@code frame}'s laid-out box, as the halo's layer draws them. */
    private static int haloPixels(@NonNull TilingDesktopView.Page page, @NonNull TilingDesktopView.PaneFrame frame) {
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(
            page.mStrip.getWidth(), page.mStrip.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
        page.mHaloLayer.draw(new android.graphics.Canvas(bitmap));
        int reach = (int) Math.ceil(FocusHalo.reachPx(frame.getResources().getDisplayMetrics().density));
        int l = frame.getLeft();
        int t = frame.getTop();
        int r = frame.getRight();
        int b = frame.getBottom();
        int lit = 0;
        for (int y = Math.max(0, t - reach); y < Math.min(bitmap.getHeight(), b + reach); y++) {
            for (int x = Math.max(0, l - reach); x < Math.min(bitmap.getWidth(), r + reach); x++) {
                boolean inside = x >= l && x < r && y >= t && y < b;
                if (!inside && android.graphics.Color.alpha(bitmap.getPixel(x, y)) != 0) lit++;
            }
        }
        return lit;
    }

    /** A glass that lands lit, or is swapped to a plain one, changes the frame's cue with no re-dress. */
    @Test public void theRimFollowsTheGlassWhenItsPictureIsSwapped() {
        TilingDesktop desktop = start();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        List<com.termux.app.chrome.TrmxGlassWear.SwappingGlass> worn = new ArrayList<>();
        view.setLook(swappingLook(worn));
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        List<TilingDesktopView.PaneFrame> frames = new ArrayList<>();
        for (TilingPane pane : desktop.stack().workspace(1).panes()) frames.add(view.frameOf(pane.id()));
        assertEquals(2, frames.size());
        TilingDesktopView.PaneFrame focused = null;
        for (TilingDesktopView.PaneFrame f : frames) {
            if (f.getBackground() instanceof com.termux.app.chrome.TrmxGlassWear.SwappingGlass
                && f.underLightNow() > 0f) focused = f;
        }
        assertNotNull(focused);
        com.termux.app.chrome.TrmxGlassWear.SwappingGlass glass =
            (com.termux.app.chrome.TrmxGlassWear.SwappingGlass) focused.getBackground();
        assertEquals("nothing landed yet: the rim stands in", 1f, focused.rimCueNow(), 0f);
        glass.show(new LitGlass());
        assertEquals("a glass that lands lit takes the rim away", 0f, focused.rimCueNow(), 0f);
        assertEquals(1f, ((LitGlass) glass.getDrawable()).strength, 0f);
        glass.show(new android.graphics.drawable.ColorDrawable(0x40000000));
        assertEquals("a swap to a plain frame brings the rim back", 1f, focused.rimCueNow(), 0f);
    }

    /** An opaque Linux app covers its glass: the rim stays; lowering its opacity gives way to the lamp. */
    @Test public void opaqueLinuxTileKeepsFocusRim() {
        TilingDesktop desktop = start();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        view.setLook(glassLook(true));
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        TilingDesktopView.PaneFrame focused = null;
        for (TilingPane pane : desktop.stack().workspace(1).panes()) {
            TilingDesktopView.PaneFrame f = view.frameOf(pane.id());
            if (f.underLightNow() > 0f) focused = f;
        }
        assertNotNull(focused);
        focused.setLinuxOpacity(100);
        assertEquals("an opaque Linux app covers the glass: the rim stays", 1f, focused.rimCueNow(), 0f);
        assertEquals("and no lamp is lit under it", 0f, focused.underLightNow(), 0f);
        focused.setLinuxOpacity(60);
        assertEquals("a see-through one lets the lamp show: no rim", 0f, focused.rimCueNow(), 0f);
        assertEquals(1f, focused.underLightNow(), 0f);
        focused.setLinuxOpacity(100);
        assertEquals("and back", 1f, focused.rimCueNow(), 0f);
    }

    /** A glass whose ability to show the lamp is flipped by the test (a look change), telling its owner. */
    private static final class DepthGlass extends android.graphics.drawable.ColorDrawable
            implements com.termux.app.chrome.UnderLight.Lit {
        boolean lens = true;
        Runnable listener;
        DepthGlass() { super(0x40000000); }
        @Override public boolean setUnderLight(int colour, float s) { return lens; }
        @Override public void setOnLightsChanged(Runnable l) { listener = l; }
        void setLens(boolean on) {
            lens = on;
            if (listener != null) listener.run();
        }
    }

    /** Depth to or from 0 switches the cue with no re-dress, no new bounds and no new frame. */
    @Test public void depthToggleSwitchesTheCue() {
        TilingDesktop desktop = start();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        List<com.termux.app.chrome.TrmxGlassWear.SwappingGlass> worn = new ArrayList<>();
        view.setLook(swappingLook(worn));
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        TilingDesktopView.PaneFrame focused = null;
        for (TilingPane pane : desktop.stack().workspace(1).panes()) {
            TilingDesktopView.PaneFrame f = view.frameOf(pane.id());
            if (f.underLightNow() > 0f) focused = f;
        }
        assertNotNull(focused);
        com.termux.app.chrome.TrmxGlassWear.SwappingGlass glass =
            (com.termux.app.chrome.TrmxGlassWear.SwappingGlass) focused.getBackground();
        DepthGlass depth = new DepthGlass();
        glass.show(depth);
        assertEquals("lens zone present: the lamp, no rim", 0f, focused.rimCueNow(), 0f);
        depth.setLens(false);
        assertEquals("Depth 0: the rim stands in", 1f, focused.rimCueNow(), 0f);
        depth.setLens(true);
        assertEquals("Depth back: the lamp again", 0f, focused.rimCueNow(), 0f);
    }

    /** The glass's program keeps the outline's corner through a gap drag, before, during and after a clamp change. */
    @Test public void theShaderCornerFollowsTheOutlineThroughADrag() {
        TilingDesktop desktop = start();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        List<com.termux.app.chrome.SharedFrameDrawable> shared = new ArrayList<>();
        final PaneLook.Source base = glassLook(true);
        view.setLook(new PaneLook.Source() {
            @Override public int gapDp() { return base.gapDp(); }
            @Override public int cornerDp() { return base.cornerDp(); }
            @Override public int glassOpacity() { return base.glassOpacity(); }
            @Override public int glassBlurDp() { return base.glassBlurDp(); }
            @Override public android.graphics.drawable.Drawable glass(float radiusPx,
                    @NonNull View anchor, int tintPercent, long paneId, boolean floating) {
                android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(10, 10,
                    android.graphics.Bitmap.Config.ARGB_8888);
                com.termux.app.chrome.SharedFrameDrawable d = new com.termux.app.chrome.SharedFrameDrawable(bmp,
                    new android.graphics.Rect(0, 0, 10, 10), null, out -> { out[0] = 0; out[1] = 0; });
                d.setRefraction(new com.termux.app.chrome.GlassRefraction.Look(9, 3, 40), 1f, radiusPx, 0);
                shared.add(d);
                return d;
            }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
        });
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        TilingDesktopView.PaneFrame tile = view.frameOf(desktop.stack().workspace(1).panes().get(0).id());
        com.termux.app.chrome.SharedFrameDrawable glass = (com.termux.app.chrome.SharedFrameDrawable) tile.getBackground();
        float laidOut = PaneLook.cornerPx(base.cornerDp(), tile.getResources().getDisplayMetrics().density, tile.getWidth(), tile.getHeight());
        assertEquals("before the drag", laidOut, glass.refractionRadiusPx(), 0.01f);
        tile.prepareDragBox(0, true);
        tile.setDragBox(0f, 0f, 12f, 12f);
        float clamped = PaneLook.cornerPx(base.cornerDp(), tile.getResources().getDisplayMetrics().density, 12, 12);
        assertTrue("the box is small enough to clamp the corner", clamped < laidOut);
        assertEquals("during, in a clamp", clamped, glass.refractionRadiusPx(), 0.01f);
        tile.setDragBox(0f, 0f, tile.getWidth(), tile.getHeight());
        assertEquals("during, clamp released", laidOut, glass.refractionRadiusPx(), 0.01f);
        tile.setDragBox(0f, 0f, 12f, 12f);
        tile.clearDragBox();
        assertEquals("after the drag", laidOut, glass.refractionRadiusPx(), 0.01f);
    }

    /** A drag's preview rim follows a glass swap while the drag is on, both ways. */
    @Test public void dragRimFollowsGlassSwaps() {
        TilingDesktop desktop = start();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        List<com.termux.app.chrome.TrmxGlassWear.SwappingGlass> worn = new ArrayList<>();
        view.setLook(swappingLook(worn));
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        TilingDesktopView.PaneFrame focused = null;
        for (TilingPane pane : desktop.stack().workspace(1).panes()) {
            TilingDesktopView.PaneFrame f = view.frameOf(pane.id());
            if (f.underLightNow() > 0f) focused = f;
        }
        assertNotNull(focused);
        com.termux.app.chrome.TrmxGlassWear.SwappingGlass glass =
            (com.termux.app.chrome.TrmxGlassWear.SwappingGlass) focused.getBackground();
        focused.prepareDragBox(0, true);
        focused.setDragBox(0f, 0f, focused.getWidth(), focused.getHeight() - 20f);
        assertEquals("unlit at the start of the drag: the preview wears the rim", 1f, focused.dragRimCueNow(), 0f);
        glass.show(new LitGlass());
        assertEquals("lit mid-drag: the preview's rim goes", 0f, focused.dragRimCueNow(), 0f);
        glass.show(new android.graphics.drawable.ColorDrawable(0x40000000));
        assertEquals("plain again mid-drag: it returns", 1f, focused.dragRimCueNow(), 0f);
        focused.clearDragBox();
    }

    // ---- review fix-up: the drag through the real touch path ------------------------------------------

    /** Where {@code view} stands in the root, {left, top}. */
    private int[] inRoot(@NonNull View view) {
        int[] at = new int[2];
        int[] origin = new int[2];
        view.getLocationInWindow(at);
        root.getLocationInWindow(origin);
        return new int[] {at[0] - origin[0], at[1] - origin[1]};
    }

    /** How often {@code view} changes size from now on: each size change is one resize of what it shows. */
    private static int[] resizesOf(@NonNull View view) {
        int[] count = {0};
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) count[0]++;
        });
        return count;
    }

    /** A finger down at ({@code x}, {@code y}) moved {@code dx}, {@code dy} in {@code steps}; {@code during} runs before the lift. */
    private void drag(float x, float y, float dx, float dy, int steps, @NonNull Runnable during) {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        root.dispatchTouchEvent(down);
        down.recycle();
        for (int i = 1; i <= steps; i++) {
            android.view.MotionEvent move = android.view.MotionEvent.obtain(now, now + 16L * i,
                android.view.MotionEvent.ACTION_MOVE, x + dx * i / steps, y + dy * i / steps, 0);
            root.dispatchTouchEvent(move);
            move.recycle();
            idle();
        }
        during.run();
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 16L * (steps + 1),
            android.view.MotionEvent.ACTION_UP, x + dx, y + dy, 0);
        root.dispatchTouchEvent(up);
        up.recycle();
        idle();
    }

    @Test public void aFingerOnAnEdgesStripPushesWithAHandleAndOnlyTheAnchoredPaneResizesOnRelease() {
        TilingDesktop desktop = withFirefox();
        long firefox = desktop.paneOfLinux(70);
        assertTrue(desktop.setFitPanes(desktop.front().workspaceNumber(), false));
        desktop.focusPane(1);
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        TilingDesktopView.PaneFrame below = frame(desktop, firefox);
        int[] topBefore = bounds(top);
        int[] belowBefore = bounds(below);
        TerminalView terminal = host.panes.getViewForSession(host.live.get(desktop.handleOf(1)));
        View app = host.linux.views.get(70L);
        assertNotNull(terminal);
        int[] terminalResizes = resizesOf(terminal);
        int[] appResizes = resizesOf(app);
        // On the strip over the terminal's own bottom edge, a few px inside it, not on the gap itself.
        int[] at = inRoot(top);
        float x = at[0] + top.getWidth() / 2f;
        float y = at[1] + top.getHeight() - 4f;
        float[] handle = new float[2];

        // Up first: the app below is behind the finger and grows upward; the terminal slides.
        drag(x, y, 0f, -120f, 6, () -> {
            assertArrayEquals("nothing laid out while the finger moves", topBefore, bounds(top));
            assertEquals("no resize while the finger moves", 0, terminalResizes[0]);
            assertEquals(0, appResizes[0]);
            float[] centre = view.gapHandleCentre();
            assertNotNull("the handle shows", centre);
            handle[0] = centre[1];
            assertTrue(below.hasDragBox());
        });

        assertNull("the handle is gone", view.gapHandleCentre());
        assertEquals("the app laid out taller on release", belowBefore[3] + 120 - slop(), bounds(below)[3], 2);
        assertEquals("the terminal kept its size", topBefore[3], bounds(top)[3], 2);
        assertEquals("the terminal did not resize", 0, terminalResizes[0]);
        assertEquals("the Linux app resized once", 1, appResizes[0]);
    }

    @Test public void theHandleAndTheSlidingPaneFollowTheFingerAlongAnEdge() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
        int[] at = inRoot(bottom);
        float x = at[0] + bottom.getWidth() / 2f;
        float y = at[1] - 2f;
        float[] seen = new float[2];

        drag(x, y, 0f, 100f, 5, () -> {
            seen[0] = view.gapHandleCentre()[1];
            // Its place on screen, translation included (no layout moved it).
            seen[1] = inRoot(bottom)[1];
        });

        assertEquals("the handle went with the finger", y + 100f - slop(), seen[0], 6f);
        assertEquals("the bottom window slid with it", at[1] + 100f - slop(), seen[1], 3f);
    }

    /** What a drag's finger crosses before the gap moves (less the px that says which way it went). */
    private float slop() {
        return android.view.ViewConfiguration.get(activity).getScaledTouchSlop();
    }

    /** The page's strip as it draws now. */
    private static android.graphics.Bitmap drawn(@NonNull TilingDesktopView.Page page) {
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(
            page.mStrip.getWidth(), page.mStrip.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
        page.mStrip.draw(new android.graphics.Canvas(bitmap));
        return bitmap;
    }

    @Test public void theHandleStaysOnItsGapsMiddleAndLightsWhereverAlongItTheFingerIs() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
        TilingDesktopView.Page page = pageOf(bottom);
        com.termux.app.tiling.Windows.Edge edge = page.picture().edges().get(0);
        int middle = Math.round((edge.left + edge.right) / 2f);
        int gapY = Math.round((edge.top + edge.bottom) / 2f);
        int resting = drawn(page).getPixel(middle, gapY);
        int[] at = inRoot(bottom);
        // Far from the middle, along the same gap.
        float x = at[0] + bottom.getWidth() * 0.85f;
        float y = at[1] - 2f;
        long now = android.os.SystemClock.uptimeMillis();
        touch(android.view.MotionEvent.ACTION_DOWN, now, now, x, y);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200L));
        assertTrue("lit where it stands, before the finger moves", drawn(page).getPixel(middle, gapY) != resting);
        touch(android.view.MotionEvent.ACTION_UP, now, now + 200, x, y);
        idle();

        drag(x, y, 0f, 100f, 5, () -> {
            float[] centre = view.gapHandleCentre();
            assertEquals("the middle of the gap, not the finger", at[0] + bottom.getWidth() / 2f, centre[0], 2f);
        });
    }

    @Test public void aDragMovesTheGapFromWhereItStoodNotByTheSlopTheFingerCrossed() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        int[] at = inRoot(frame(desktop, 2));
        float slop = android.view.ViewConfiguration.get(activity).getScaledTouchSlop();
        float gap = pageOf(frame(desktop, 2)).picture().edges().get(0).middleY();
        float[] from = new float[] {at[0] + 40f, at[1] - 2f};
        long now = android.os.SystemClock.uptimeMillis();
        touch(android.view.MotionEvent.ACTION_DOWN, now, now, from[0], from[1]);
        touch(android.view.MotionEvent.ACTION_MOVE, now, now + 16, from[0], from[1] + slop + 1f);
        float[] centre = view.gapHandleCentre();
        assertNotNull("the drag runs", centre);
        TilingDesktopView.Page page = pageOf(frame(desktop, 2));
        assertEquals("the gap has barely moved", gap + inRoot(page.mStrip)[1], centre[1], 3f);
        touch(android.view.MotionEvent.ACTION_UP, now, now + 32, from[0], from[1] + slop + 1f);
        idle();
    }

    @Test public void aPaneMadeLongerInAGridNeverShowsItsNeighbourOverThePaneBelow() {
        TilingDesktop desktop = gridOverOne();
        TilingDesktopView.PaneFrame grown = frame(desktop, 3);
        TilingDesktopView.PaneFrame pushed = frame(desktop, 5);
        int[] big = inRoot(frame(desktop, 2));
        int[] at = inRoot(pushed);
        assertTrue("5 stands under 3", at[1] > inRoot(grown)[1] && at[0] == inRoot(grown)[0]);

        drag(at[0] + pushed.getWidth() / 2f, at[1] - 2f, 0f, 80f + slop(), 6, () -> {
            assertTrue("it was pushed on", inRoot(pushed)[1] > at[1] + 70);
            assertTrue("and is cut above the pane below while the finger moves", shownBottom(pushed) <= big[1]);
            assertEquals("a pane made smaller is whole: nothing of it fades", com.termux.app.tiling.PushedEdge.NONE,
                pushed.dissolvingSides());
        });

        assertTrue("and once it is let go", shownBottom(pushed) <= big[1]);
        assertEquals("the pane below has not moved", big[1], inRoot(frame(desktop, 2))[1]);
    }

    /** Panes 1 and 3 over 4 and 5, all above pane 2. */
    private TilingDesktop gridOverOne() {
        TilingDesktop desktop = twoRows();
        long[][] splits = {{1, 1}, {1, 0}, {3, 0}};
        for (long[] split : splits) {
            desktop.focusPane(split[0]);
            idle();
            assertTrue(desktop.splitFocused(split[1] == 1));
            idle();
        }
        return desktop;
    }

    @Test public void aPushedPanesHiddenEndLeavesTheCursorToTheWindowBeside() {
        org.robolectric.RuntimeEnvironment.setQualifiers("+land");
        TilingDesktop desktop = start();
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(TWO_WINDOWS_WIDE, 900));
        idle();
        assertEquals("two windows side by side", 2, com.termux.app.tiling.Windows.windowsShown(desktop.view().getWidth(),
            activity.getResources().getDisplayMetrics().density, 0f));
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        assertTrue(desktop.setFitPanes(1, false));
        TilingInput.Zone edge = TilingInput.edge(0, true);
        desktop.onGapDragBegin(edge);
        desktop.onGapDrag(edge, 100f, 0f);
        desktop.onGapDragEnd();
        desktop.focusPane(1);
        idle();
        TilingDesktopView.PaneFrame pushed = frame(desktop, 2);
        int[] beside = inRoot(frame(desktop, 3));
        assertTrue("2 is laid out on under there", inRoot(pushed)[0] + pushed.getWidth() > beside[0] + 45);

        WorkspaceTrackpad trackpad = trackpadOn(desktop);
        trackpad.warpForTest(beside[0] + 40f, beside[1] + 400f);
        trackpad.button(TrackpadGesture.LEFT, true, android.os.SystemClock.uptimeMillis());
        trackpad.button(TrackpadGesture.LEFT, false, android.os.SystemClock.uptimeMillis());
        idle();
        assertEquals(3, desktop.frontFocusedPaneId());
    }

    /** Where what shows of {@code frame} ends, in the root. */
    private int shownBottom(TilingDesktopView.PaneFrame frame) {
        android.graphics.Rect clip = frame.getClipBounds();
        float whole = frame.dragHeight() >= 0f ? frame.dragHeight() : frame.getHeight();
        return inRoot(frame)[1] + (clip == null ? Math.round(whole) : clip.bottom);
    }

    @Test public void theRestHandlesAreDrawnByTheStripSoTheyFollowItsSlide() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView.Page page = pageOf(frame(desktop, 2));
        assertNotNull(page);
        assertFalse("an edge lies between the rows", page.picture().edges().isEmpty());
        com.termux.app.tiling.Windows.Edge edge = page.picture().edges().get(0);
        int x = Math.round((edge.left + edge.right) / 2f);
        int y = Math.round((edge.top + edge.bottom) / 2f);
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(
            page.mStrip.getWidth(), page.mStrip.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);

        // The strip's own draw carries the handle, in its own coordinates, whatever it is translated by.
        page.mStrip.setTranslationX(-300f);
        page.mStrip.draw(new android.graphics.Canvas(bitmap));
        assertTrue("the strip draws the handle", android.graphics.Color.alpha(bitmap.getPixel(x, y)) != 0);

        int shown = android.graphics.Color.alpha(bitmap.getPixel(x, y));
        bitmap.eraseColor(android.graphics.Color.TRANSPARENT);
        page.setHandlesShown(false);
        page.mStrip.draw(new android.graphics.Canvas(bitmap));
        // What is left is at most the focused pane's faint halo (FocusHalo), never the handle.
        int hidden = android.graphics.Color.alpha(bitmap.getPixel(x, y));
        assertTrue("hidden while an edge is dragged: " + hidden + " of " + shown,
            hidden < shown && hidden <= FocusHalo.PEAK_ALPHA);
    }

    @Test public void aHeldRowSwipeMovesTheStripAtOnceAndASettleGoesToTheLatestRest() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView.Page page = pageOf(frame(desktop, 2));
        assertNotNull(page);
        float rest = page.mStrip.getTranslationX();

        page.swipeBegin();
        page.swipeTo(-90f);
        assertTrue("the claiming move moved the strip", page.mStrip.getTranslationX() != rest);

        // A relayout under the finger (the keyboard moving) leaves the strip to the finger.
        float held = page.mStrip.getTranslationX();
        layAgainAt(page, 50f);
        assertEquals("the relayout did not move the held strip", held, page.mStrip.getTranslationX(), 0.001f);

        // A cancel settles to the rest that relayout set.
        page.swipeEnd();
        page.swipeSettleBack();
        idle();
        assertEquals("the settle went to the latest rest", -50f, page.mStrip.getTranslationX(), 0.5f);
    }

    /** A render lays {@code page} out as it is, the row at rest at {@code scroll}. */
    private static void layAgainAt(@NonNull TilingDesktopView.Page page, float scroll) {
        PagePicture now = page.picture();
        page.show(new PagePicture(now.shown, now.layout, scroll, 2L, now.floatPane, now.floatPinned, now.beneath,
            now.newTerminal, now.emptyDisplay), new java.util.HashSet<>(page.mFrames.keySet()), true);
    }

    @Test public void aRelayoutUnderAHeldSwipeReportsTheVisibilityOfTheStripsOffset() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView.Page page = pageOf(frame(desktop, 2));
        assertNotNull(page);
        page.swipeBegin();
        page.swipeTo(-90f);
        float held = -page.mStrip.getTranslationX();
        assertEquals("the page reports the offset under the finger", held, page.heldSwipeScroll(), 0.001f);
        layAgainAt(page, 50f);
        assertEquals("a relayout still reports the held offset", held, page.heldSwipeScroll(), 0.001f);
        page.swipeEnd();
        assertTrue("no offset is held after the swipe", Float.isNaN(page.heldSwipeScroll()));
    }

    @Test public void aSidewaysSwipeOnATerminalMovesTheRowAtOnceAndStepsOnReleaseThoughTheFrameMoved() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.focusPane(1);
        idle();
        TilingDesktopView.PaneFrame body = frame(desktop, 1);
        TilingDesktopView.Page page = pageOf(body);
        assertNotNull(page);
        float rest = page.mStrip.getTranslationX();
        int[] at = inRoot(body);
        float[] moved = new float[1];

        drag(at[0] + body.getWidth() / 2f, at[1] + body.getHeight() / 2f, -300f, 0f, 6,
            () -> moved[0] = page.mStrip.getTranslationX());

        assertTrue("the row followed the finger before the lift", moved[0] < rest);
        assertEquals("the release stepped to the next bay", 2L, desktop.frontFocusedPaneId());
    }

    /** Pane {@code id}'s terminal runs a program that sent {@code modes}. */
    private void runsProgram(TilingDesktop desktop, long id, String modes) {
        com.termux.view.TerminalView terminal = host.panes.getViewForSession(host.live.get(desktop.handleOf(id)));
        if (terminal.mRenderer == null) {
            paneHost.textSizePx = 16;
            paneHost.configurePaneView(terminal);
            idle();
        }
        if (terminal.mEmulator == null) fill(terminal);
        byte[] sent = modes.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        terminal.mEmulator.append(sent, sent.length);
    }

    @Test public void withNoWindowToGoToAProgramReadingTheMouseKeepsTheSwipe() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        runsProgram(desktop, 1, "\033[?1002h\033[?1006h");
        assertFalse(desktop.terminalGivesSwipe(1));
        org.junit.Assert.assertNull("nothing to choose", desktop.swipesToProgram(1));
    }

    @Test public void aSwipeOverAProgramReadingTheMouseChangesWindowUnlessItsPaneSendsItTheSwipes() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.focusPane(1);
        idle();
        org.junit.Assert.assertNull("a plain shell has nothing to choose", desktop.swipesToProgram(1));
        runsProgram(desktop, 1, "\033[?1002h\033[?1006h");
        assertEquals(false, desktop.swipesToProgram(1));
        TilingDesktopView.PaneFrame body = frame(desktop, 1);
        int[] at = inRoot(body);
        float x = at[0] + body.getWidth() / 2f;
        float y = at[1] + body.getHeight() / 2f;

        desktop.onPaneButton(1, TilingTabStrip.Button.SWIPES, new android.graphics.Rect());
        drag(x, y, -300f, 0f, 6, () -> {});
        idle();
        assertEquals("the pane's program keeps the swipe", 1L, desktop.frontFocusedPaneId());
        assertEquals(true, desktop.swipesToProgram(1));
        // Back at the prompt there is no program to send them to.
        runsProgram(desktop, 1, "\033[?1002l");
        assertTrue(desktop.terminalGivesSwipe(1));

        desktop.setSwipesToProgram(1, false);
        runsProgram(desktop, 1, "\033[?1002h\033[?5523h");
        assertFalse("a program that reads fingers always keeps them", desktop.terminalGivesSwipe(1));
        org.junit.Assert.assertNull(desktop.swipesToProgram(1));
        runsProgram(desktop, 1, "\033[?5523l");
        desktop.setTerminalSwipes(false);
        assertFalse("Settings has the swipe off", desktop.terminalGivesSwipe(1));
        org.junit.Assert.assertNull(desktop.swipesToProgram(1));
        desktop.setTerminalSwipes(true);

        // The test's shell has no emulator of its own, which the step's relayout would ask for.
        drag(x, y, -300f, 0f, 6, () -> frame(desktop, 1).terminal().mEmulator = null);
        idle();
        assertEquals("the swipe went to the next window", 2L, desktop.frontFocusedPaneId());
    }

    @Test public void aFingerThatHeldFirstIsTheTerminalsAlsoWhenABusyThreadHasNotNoticedTheHold() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.focusPane(1);
        idle();
        TilingDesktopView.PaneFrame body = frame(desktop, 1);
        int[] at = inRoot(body);
        float x = at[0] + body.getWidth() / 2f;
        float y = at[1] + body.getHeight() / 2f;

        // Its first move comes past the hold time, before the terminal's own timer has run.
        oneMove(x, y, 500L, 500L);
        assertEquals("the hold's drag is the terminal's", 1L, desktop.frontFocusedPaneId());
        // The same late move, with the batched one that shows the finger set off at once.
        oneMove(x, y, 50L, 500L);
        assertEquals("a swipe handled late still changes window", 2L, desktop.frontFocusedPaneId());
    }

    /** A finger that goes 300 px left in one event: 100 px by {@code firstMs}, the rest by {@code lastMs}. */
    private void oneMove(float x, float y, long firstMs, long lastMs) {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        android.view.MotionEvent move = android.view.MotionEvent.obtain(now, now + firstMs,
            android.view.MotionEvent.ACTION_MOVE, x - 100f, y, 0);
        move.addBatch(now + lastMs, x - 300f, y, 1f, 1f, 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + lastMs + 16L,
            android.view.MotionEvent.ACTION_UP, x - 300f, y, 0);
        for (android.view.MotionEvent event : new android.view.MotionEvent[] {down, move, up}) {
            root.dispatchTouchEvent(event);
            event.recycle();
        }
        idle();
    }

    @Test public void aSecondFingerAnywhereCancelsAHeldRowSwipeAndTheLiftStepsNothing() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.focusPane(1);
        idle();
        TilingDesktopView.PaneFrame body = frame(desktop, 1);
        TilingDesktopView.Page page = pageOf(body);
        float rest = page.mStrip.getTranslationX();
        int[] at = inRoot(body);
        float x = at[0] + body.getWidth() / 2f;
        float y = at[1] + body.getHeight() / 2f;
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent.PointerProperties[] props = new android.view.MotionEvent.PointerProperties[2];
        android.view.MotionEvent.PointerCoords[] coords = new android.view.MotionEvent.PointerCoords[2];
        for (int i = 0; i < 2; i++) {
            props[i] = new android.view.MotionEvent.PointerProperties();
            props[i].id = i;
            coords[i] = new android.view.MotionEvent.PointerCoords();
        }

        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        root.dispatchTouchEvent(down);
        down.recycle();
        for (int i = 1; i <= 4; i++) {
            android.view.MotionEvent move = android.view.MotionEvent.obtain(now, now + 16L * i,
                android.view.MotionEvent.ACTION_MOVE, x - 60f * i, y, 0);
            root.dispatchTouchEvent(move);
            move.recycle();
        }
        assertTrue("the row is held by the finger", page.mStrip.getTranslationX() < rest);

        coords[0].x = x - 240f;
        coords[0].y = y;
        // The second finger lands on the neighbour the drag exposed.
        TilingDesktopView.PaneFrame neighbour = frame(desktop, 2);
        int[] neighbourAt = inRoot(neighbour);
        coords[1].x = Math.max(1f, Math.min(999f, neighbourAt[0] + neighbour.getWidth() / 2f));
        coords[1].y = neighbourAt[1] + neighbour.getHeight() / 2f;
        android.view.MotionEvent second = android.view.MotionEvent.obtain(now, now + 80L,
            android.view.MotionEvent.ACTION_POINTER_DOWN | (1 << android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0);
        root.dispatchTouchEvent(second);
        second.recycle();
        idle();
        assertEquals("the row went back at once", rest, page.mStrip.getTranslationX(), 1f);

        assertEquals("the second finger focused nothing", 1L, desktop.frontFocusedPaneId());
        android.view.MotionEvent secondUp = android.view.MotionEvent.obtain(now, now + 90L,
            android.view.MotionEvent.ACTION_POINTER_UP | (1 << android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0);
        root.dispatchTouchEvent(secondUp);
        secondUp.recycle();
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 96L,
            android.view.MotionEvent.ACTION_UP, x - 240f, y, 0);
        root.dispatchTouchEvent(up);
        up.recycle();
        idle();
        assertEquals("the lifts stepped nothing", 1L, desktop.frontFocusedPaneId());
        assertEquals("the row stands where it began", rest, page.mStrip.getTranslationX(), 1f);
        assertEquals("one settle, the abort's", 1, page.mSettles);
    }

    /** With Android's animations reduced a row fades in where it goes; a layout meanwhile neither ends that nor cuts it off. */
    @Test public void aLayoutWhileARowFadesInLetsItGoOn() {
        host.motion = false;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        animatorScale(1f);
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        try {
            desktop.focusPane(1);
            TilingDesktopView.Page page = pageOf(frame(desktop, 1));
            assertEquals("the row fades in where it goes", StackMotion.FADE_FROM, page.mStrip.getAlpha(), 0f);
            for (int frame = 0; frame < 4; frame++)
                org.robolectric.shadows.ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS);
            float part = page.mStrip.getAlpha();
            assertTrue("part of the way: " + part, part > 0f && part < 1f);

            desktop.onRoomChanged();
            assertEquals("the layout leaves it as it is", part, page.mStrip.getAlpha(), 0f);
            for (int frame = 0; frame < 30; frame++)
                org.robolectric.shadows.ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS);
            assertEquals("the row shows whole", 1f, page.mStrip.getAlpha(), 0f);
            assertEquals("and its panes' halos", 1f, page.mHaloLayer.getAlpha(), 0f);
        } finally {
            org.robolectric.shadows.ShadowChoreographer.setPaused(false);
            animatorScale(0f);
        }
    }

    @Test public void onePaneTakingTheRoomUnderAHeldFingerCancelsTheSwipeWithoutAStep() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.focusPane(1);
        idle();
        TilingDesktopView.PaneFrame body = frame(desktop, 1);
        TilingDesktopView.Page page = pageOf(body);
        float rest = page.mStrip.getTranslationX();
        int[] at = inRoot(body);
        float x = at[0] + body.getWidth() / 2f;
        float y = at[1] + body.getHeight() / 2f;
        long now = android.os.SystemClock.uptimeMillis();

        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        root.dispatchTouchEvent(down);
        down.recycle();
        for (int i = 1; i <= 4; i++) {
            android.view.MotionEvent move = android.view.MotionEvent.obtain(now, now + 16L * i,
                android.view.MotionEvent.ACTION_MOVE, x - 60f * i, y, 0);
            root.dispatchTouchEvent(move);
            move.recycle();
        }
        assertTrue("the row is held by the finger", page.mStrip.getTranslationX() < rest);

        desktop.run(TilingInput.Command.MAXIMISE);
        idle();
        assertEquals("the row went back to its rest", rest, page.mStrip.getTranslationX(), 1f);
        android.view.MotionEvent more = android.view.MotionEvent.obtain(now, now + 90L,
            android.view.MotionEvent.ACTION_MOVE, x - 400f, y, 0);
        root.dispatchTouchEvent(more);
        more.recycle();
        assertEquals("the finger moves nothing more", rest, page.mStrip.getTranslationX(), 1f);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 100L,
            android.view.MotionEvent.ACTION_UP, x - 400f, y, 0);
        root.dispatchTouchEvent(up);
        up.recycle();
        idle();
        assertEquals("the lift stepped nothing", 1L, desktop.frontFocusedPaneId());

        // A new swipe, then a switch from maximised to full screen: any mode change ends it.
        down = android.view.MotionEvent.obtain(now + 200L, now + 200L, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        root.dispatchTouchEvent(down);
        down.recycle();
        for (int i = 1; i <= 4; i++) {
            android.view.MotionEvent move = android.view.MotionEvent.obtain(now + 200L, now + 200L + 16L * i,
                android.view.MotionEvent.ACTION_MOVE, x - 60f * i, y, 0);
            root.dispatchTouchEvent(move);
            move.recycle();
        }
        int settles = page.mSettles;
        desktop.run(TilingInput.Command.TOGGLE_FULLSCREEN);
        assertEquals("the switch of mode cancelled it", settles + 1, page.mSettles);
        android.view.MotionEvent end = android.view.MotionEvent.obtain(now + 200L, now + 300L,
            android.view.MotionEvent.ACTION_UP, x - 240f, y, 0);
        root.dispatchTouchEvent(end);
        end.recycle();
        idle();
    }

    // ---- round 3's chord table (K1-K10) -------------------------------------------------------------

    private static boolean tool(TilingDesktop desktop, String name) {
        return desktop.onTool(name);
    }

    @Test public void theSizeKeysStepThePanesShareAndTheNudgesPushItsOwnEdge() {
        TilingDesktop desktop = twoRows();
        desktop.focusPane(1);
        idle();
        int half = bounds(frame(desktop, 1))[3];

        assertTrue(tool(desktop, com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_SIZE_NEXT));
        idle();
        assertTrue("two thirds", bounds(frame(desktop, 1))[3] > half);
        assertTrue(tool(desktop, com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_SIZE_PREVIOUS));
        idle();
        assertEquals("back to a half", half, bounds(frame(desktop, 1))[3], 2);

        int width = bounds(frame(desktop, 1))[2];
        assertTrue(tool(desktop, com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_WIDTH_DECREASE));
        idle();
        assertEquals("no edge beside it: nothing moves", width, bounds(frame(desktop, 1))[2]);
        assertTrue(tool(desktop, com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_HEIGHT_INCREASE));
        idle();
        assertTrue("its own edge pushed down", bounds(frame(desktop, 1))[3] > half);
    }

    @Test public void pageDownFromHomeGoesToWorkspaceOneAndPageUpBack() {
        TilingDesktop desktop = start();
        assertTrue(tool(desktop, com.termux.launcherctl.LauncherToolRegistry.TOOL_WORKSPACE_NEXT));
        idle();
        assertEquals(Place.workspace(1), desktop.stack().current());
        assertTrue(tool(desktop, com.termux.launcherctl.LauncherToolRegistry.TOOL_WORKSPACE_PREVIOUS));
        idle();
        assertTrue(desktop.stack().current().isHome());
    }

    @Test public void leaderOPopsThePaneOutFloatingAndPinned() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();

        assertTrue(tool(desktop, com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_POP_OUT));
        idle();

        assertTrue(desktop.stack().pane(2).isFloat());
        assertTrue(desktop.stack().pane(2).isPinned());
    }

    @Test public void leaderHomeAndEndFocusTheFirstAndLastColumn() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(tool(desktop, com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FOCUS_FIRST));
        assertEquals(1, desktop.stack().focusedPaneId());
        assertTrue(tool(desktop, com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FOCUS_LAST));
        assertEquals(3, desktop.stack().focusedPaneId());
    }

    @Test public void leaderShiftFMaximisesThePaneAndBack() {
        TilingDesktop desktop = twoRows();
        int[] before = bounds(frame(desktop, 2));

        assertTrue(tool(desktop, com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_MAXIMISE));
        idle();
        assertTrue("it takes the whole view", bounds(frame(desktop, 2))[3] > before[3]);
        assertFalse("not full screen", desktop.frontFullScreen());

        assertTrue(tool(desktop, com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_MAXIMISE));
        idle();
        assertArrayEquals("back where it was", before, bounds(frame(desktop, 2)));
    }

    @Test public void splitGoesBesideNamesTheWaySplitGoes() {
        TilingDesktop desktop = start();
        assertNull("Home in front: nothing splits", desktop.splitGoesBeside(false));
        assertEquals(SplitOutcome.NEW_WINDOW, desktop.splitOutcome(false));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        // Portrait: Split stacks, the other way is side by side; asking changes nothing.
        assertEquals(Boolean.FALSE, desktop.splitGoesBeside(false));
        assertEquals(Boolean.TRUE, desktop.splitGoesBeside(true));
        assertEquals(SplitOutcome.BELOW, desktop.splitOutcome(false));
        assertEquals(SplitOutcome.BESIDE, desktop.splitOutcome(true));
        assertEquals(1, desktop.stack().workspace(1).groups().size());

        desktop.split();
        idle();
        assertTrue("it went the way it said: top over bottom",
            bounds(frame(desktop, 1))[1] + bounds(frame(desktop, 1))[3] <= bounds(frame(desktop, 2))[1]);
    }

    @Test public void splitOutcomeSaysNoRoomJustWhenSplitOpensNothing() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        for (int panes = 1; panes < 64; panes++) {
            boolean refuses = desktop.splitOutcome(false) == SplitOutcome.NO_ROOM;
            desktop.split();
            idle();
            assertEquals(refuses ? panes : panes + 1, desktop.stack().workspace(1).groups().size());
            if (refuses) return;
        }
        fail("it never ran out of room");
    }

    /** The Dock's hint says what each would do: from every state, the command then does just that. */
    @Test public void paneOutcomeSaysWhatTheCommandThenDoes() {
        TilingDesktop desktop = start();
        for (TilingInput.Command command : PANE_COMMANDS) {
            assertEquals("Home: " + command, PaneOutcome.NO_PANE, desktop.paneOutcome(command));
        }
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        idle();
        // A tile maximised and back, full screen and back, floated, popped out, and tiled again.
        TilingInput.Command[] walk = {TilingInput.Command.MAXIMISE, TilingInput.Command.MAXIMISE,
            TilingInput.Command.TOGGLE_FULLSCREEN, TilingInput.Command.TOGGLE_FULLSCREEN, TilingInput.Command.FLOAT,
            TilingInput.Command.MAXIMISE, TilingInput.Command.POP_OUT, TilingInput.Command.POP_OUT,
            TilingInput.Command.FLOAT, TilingInput.Command.POP_OUT};
        for (int i = 0; i < walk.length; i++) {
            TilingInput.Command command = walk[i];
            PaneOutcome said = desktop.paneOutcome(command);
            boolean was = is(desktop, command);
            String before = paneState(desktop);
            desktop.run(command);
            idle();
            String step = i + " " + command + " said " + said;
            assertEquals(step, said == PaneOutcome.NO_CHANGE || said == PaneOutcome.REFUSED,
                before.equals(paneState(desktop)));
            if (said == PaneOutcome.DOES) assertTrue(step, !was && is(desktop, command));
            if (said == PaneOutcome.PUTS_BACK) assertTrue(step, was && !is(desktop, command));
        }
    }

    private static final TilingInput.Command[] PANE_COMMANDS = {TilingInput.Command.FLOAT,
        TilingInput.Command.POP_OUT, TilingInput.Command.MAXIMISE, TilingInput.Command.TOGGLE_FULLSCREEN};

    /** Whether the pane in front is what {@code command} makes it. */
    private static boolean is(TilingDesktop desktop, TilingInput.Command command) {
        com.termux.app.tiling.TilingPane pane = desktop.stack().pane(desktop.stack().focusedPaneId());
        switch (command) {
            case FLOAT: return pane.isFloat();
            case POP_OUT: return pane.isPinned();
            case MAXIMISE: return pane.isMaximised();
            default: return desktop.frontFullScreen();
        }
    }

    private static String paneState(TilingDesktop desktop) {
        StringBuilder out = new StringBuilder();
        for (TilingInput.Command command : PANE_COMMANDS) out.append(is(desktop, command) ? '1' : '0');
        return out.toString();
    }

    @Test public void leaderShiftJSplitsTheOtherWay() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();

        assertTrue(tool(desktop, com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_SPLIT_OTHER));
        idle();

        assertEquals("portrait's other way is side by side", 2, desktop.stack().workspace(1).groups().size());
        assertEquals(bounds(frame(desktop, 1))[2], bounds(frame(desktop, 2))[2], 1);
    }

    // ---- every door to a terminal opens a pane in the stack (terl-integration-1) -----------------

    @Test public void aCommandTerminalFromHomeOpensInTheWaitingWorkspaceAndGoesThere() {
        TilingDesktop desktop = start();

        PaneRequest asked = PaneRequest.window(Arrays.asList("sh", "-c", "top"));
        asked.cwd = "/tmp/here";
        asked.title = "top";
        TerminalSession shell = openFor(desktop, asked, true);
        idle();

        assertTrue(desktop.isWorkspaceInFront());
        assertEquals(Place.workspace(2), desktop.stack().current());
        assertEquals(1, desktop.stack().workspace(2).panes().size());
        assertNotNull("the window's shell answers", shell);
        assertSame(host.created.get(host.created.size() - 1), shell);
        assertEquals("/tmp/here", host.cwds.get(host.cwds.size() - 1));
        assertEquals("the window closes with its command", java.util.Collections.singletonList(false),
            host.commandStays);
        assertEquals("its shell is the window's", shell.mHandle,
            desktop.paneShell(desktop.stack().focusedPaneId()).mHandle);
        assertEquals("its title is what the pane is called", "top", desktop.paneName(desktop.stack().focusedPaneId()));
    }

    @Test public void aCommandTerminalOnAWorkspaceOpensAfterTheFocusedPane() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();

        TerminalSession shell = openFor(desktop, PaneRequest.window(Arrays.asList("htop")), true);
        idle();

        assertEquals(Place.workspace(1), desktop.stack().current());
        TilingWorkspace one = desktop.stack().workspace(1);
        assertEquals(2, one.groups().size());
        assertEquals(desktop.stack().focusedPaneId(), one.groups().get(1).active().id());
        assertNotNull(shell);
    }

    @Test public void aCommandTerminalWithoutFocusOpensBehindAndTheFocusStays() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long before = desktop.stack().focusedPaneId();

        TerminalSession shell = openFor(desktop, PaneRequest.window(Arrays.asList("true")), false);
        idle();

        assertNotNull("its command runs at once", shell);
        assertEquals(Place.workspace(1), desktop.stack().current());
        assertEquals("the focus stays", before, desktop.stack().focusedPaneId());
        assertEquals(2, desktop.stack().workspace(1).panes().size());
    }

    @Test public void aCommandTerminalWithoutFocusFromHomeStaysOnHome() {
        TilingDesktop desktop = start();

        assertNotNull(openFor(desktop, PaneRequest.window(Arrays.asList("true")), false));
        idle();

        assertFalse(desktop.isWorkspaceInFront());
        assertEquals("it waits in the waiting Workspace", 1, desktop.stack().workspace(2).panes().size());
    }

    // ---- shells from plug-ins and scripts, and pane.open ------------------------------------------

    @Test public void anAdoptedShellWithFocusOpensAfterTheFocusedPaneAndIsGoneTo() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TerminalSession shell = newShell();
        host.live.put(shell.mHandle, shell);

        assertTrue(desktop.adoptShell(shell, true));
        idle();

        assertEquals(2, desktop.stack().workspace(1).panes().size());
        assertEquals(shell.mHandle, desktop.paneShell(desktop.stack().focusedPaneId()).mHandle);
        assertTrue(desktop.claimsShell(shell));
        assertFalse("the same shell is not taken twice", desktop.adoptShell(shell, true));
    }

    @Test public void anAdoptedShellWithoutFocusOpensQuietlyAndTheFocusStays() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long before = desktop.stack().focusedPaneId();
        TerminalSession shell = newShell();
        host.live.put(shell.mHandle, shell);

        assertTrue(desktop.adoptShell(shell, false));
        idle();

        assertEquals("the focus stays", before, desktop.stack().focusedPaneId());
        assertEquals(2, desktop.stack().workspace(1).panes().size());
        assertTrue(desktop.claimsShell(shell));
    }

    @Test public void aShellAdoptedOutOfViewWithNoTerminalToBorrowASizeFromStillGetsOne() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TerminalSession shell = newShell();
        host.live.put(shell.mHandle, shell);
        List<String> sizes = new ArrayList<>();
        shell.setSizeUpdateObserverForTests((columns, rows, cellWidth, cellHeight) -> {
            sizes.add(columns + "x" + rows);
            return true;
        });

        assertTrue(desktop.adoptShell(shell, false));

        assertEquals("its command runs only once it has a size", java.util.Collections.singletonList("80x24"), sizes);
    }

    // The Display place holds its one pane (ADR 0055): a terminal nobody asked for never joins it.

    private TilingDesktop startWithTheDisplayPlaceInFront() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        int place = desktop.addDisplayPlace(2);
        assertTrue(place > 0);
        assertTrue(desktop.goToDisplay());
        idle();
        assertTrue(desktop.stack().isDisplayPlace(desktop.stack().current().workspaceNumber()));
        return desktop;
    }

    private void assertTheDisplayPlaceStaysEmpty(TilingDesktop desktop, int panesBefore) {
        assertTrue("the Display place holds no terminal",
            desktop.stack().workspace(desktop.stack().displayPlaceNumber()).panes().isEmpty());
        assertEquals("the terminal is somewhere else", panesBefore + 1, desktop.panes().size());
    }

    @Test public void aQuietCommandTerminalNeverJoinsTheDisplayPlace() {
        TilingDesktop desktop = startWithTheDisplayPlaceInFront();
        int panes = desktop.panes().size();

        assertNotNull(openFor(desktop, PaneRequest.window(Arrays.asList("true")), false));
        idle();

        assertTheDisplayPlaceStaysEmpty(desktop, panes);
    }

    @Test public void anAdoptedShellKeptCurrentNeverJoinsTheDisplayPlace() {
        TilingDesktop desktop = startWithTheDisplayPlaceInFront();
        int panes = desktop.panes().size();
        TerminalSession shell = newShell();
        host.live.put(shell.mHandle, shell);

        assertTrue(desktop.adoptShell(shell, false));
        idle();

        assertTheDisplayPlaceStaysEmpty(desktop, panes);
    }

    @Test public void aQuietPaneNeverJoinsTheDisplayPlace() {
        TilingDesktop desktop = startWithTheDisplayPlaceInFront();
        int panes = desktop.panes().size();

        assertNotNull(openFor(desktop, PaneRequest.pane(Arrays.asList("true")), false));
        idle();

        assertTheDisplayPlaceStaysEmpty(desktop, panes);
    }

    @Test public void aPaneWithNoRoomLeftOpensInAWindowOfItsOwn() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();

        int opened = 1;
        while (opened < 40 && windowsIn(desktop, 1).size() == 1) {
            assertNotNull(openFor(desktop, PaneRequest.pane(Arrays.asList("true")), true));
            opened++;
        }

        assertTrue("the room ran out before forty splits", opened < 40);
        assertEquals("the last one has the second window to itself", 1, windowsIn(desktop, 1).get(1).size());
        assertEquals(opened, desktop.stack().workspace(1).panes().size());
        assertEquals(opened, host.created.size());
    }

    // ---- where launcherctl opens a pane (ADR 0083) ------------------------------------------------

    private TerminalSession openFor(TilingDesktop desktop, PaneRequest request, boolean focus) {
        request.focus = focus;
        TerminalSession shell = desktop.open(request);
        idle();
        return shell;
    }

    /** The panes of each window of Workspace {@code number}, left to right. */
    private static List<List<Long>> windowsIn(TilingDesktop desktop, int number) {
        List<List<Long>> out = new ArrayList<>();
        for (com.termux.app.tiling.Windows.Shape shape : desktop.windowsIn(number)) {
            List<Long> ids = new ArrayList<>();
            for (long id : shape.ids) ids.add(id);
            out.add(ids);
        }
        return out;
    }

    private static long paneOf(TilingDesktop desktop, TerminalSession shell) {
        return desktop.paneOfHandle(shell.mHandle);
    }

    @Test public void aWindowIsAWindowEvenWhereNewPanesTile() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.stack().focusedPaneId();

        long window = paneOf(desktop, openFor(desktop, PaneRequest.window(Arrays.asList("htop")), false));
        long pane = paneOf(desktop, openFor(desktop, PaneRequest.pane(Arrays.asList("make")), false));

        assertEquals(Arrays.asList(Arrays.asList(first, pane), Arrays.asList(window)), windowsIn(desktop, 1));
        assertEquals(first, desktop.stack().focusedPaneId());
    }

    @Test public void aPaneTakesTheSideAndTheShareItIsGiven() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.stack().focusedPaneId();
        PaneRequest asked = PaneRequest.pane(Arrays.asList("make"));
        asked.from = first;
        asked.side = PaneRequest.Side.UP;
        asked.share = 0.3f;

        long pane = paneOf(desktop, openFor(desktop, asked, false));

        assertEquals("it stands above", Arrays.asList(Arrays.asList(pane, first)), windowsIn(desktop, 1));
        com.termux.app.tiling.Windows.Shape shape = desktop.windowsIn(1).get(0);
        assertEquals(0.3f, shape.panes[3] - shape.panes[1], 0.02f);
        assertEquals("the whole width", 1f, shape.panes[2] - shape.panes[0], 0.02f);
    }

    @Test public void aPaneOpensBesideTheOneItStartsFromWhereverTheUserIs() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.stack().focusedPaneId();
        desktop.run(TilingInput.Command.UP);
        idle();
        assertFalse(desktop.isWorkspaceInFront());
        PaneRequest asked = PaneRequest.pane(Arrays.asList("make"));
        asked.from = first;

        long pane = paneOf(desktop, openFor(desktop, asked, false));

        assertEquals(Arrays.asList(Arrays.asList(first, pane)), windowsIn(desktop, 1));
        assertFalse("the user stays on Home", desktop.isWorkspaceInFront());
    }

    @Test public void aNewWorkspaceTakesItsNameAndIsJoinedByItsUid() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        PaneRequest asked = PaneRequest.pane(Arrays.asList("make"));
        asked.newWorkspace = true;
        asked.workspaceName = "work";
        long pane = paneOf(desktop, openFor(desktop, asked, false));
        assertEquals(Place.workspace(2), desktop.placeOfPane(pane));
        assertEquals("work", desktop.workspaceName(2));
        assertEquals("the user stays", Place.workspace(1), desktop.stack().current());

        PaneRequest joins = PaneRequest.pane(Arrays.asList("top"));
        joins.workspace = desktop.uidOf(2);
        long second = paneOf(desktop, openFor(desktop, joins, true));
        assertEquals(Arrays.asList(Arrays.asList(pane, second)), windowsIn(desktop, 2));
        assertEquals("gone to", second, desktop.stack().focusedPaneId());

        joins = PaneRequest.pane(Arrays.asList("top"));
        joins.workspace = 987654321L;
        int shells = host.created.size();
        assertNull("a Workspace that has gone", openFor(desktop, joins, false));
        assertEquals("starts nothing", shells, host.created.size());
    }

    @Test public void aPaneOpenedUnaskedLeavesFullScreenAsItIs() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.stack().focusedPaneId();
        desktop.stack().setFullScreen(first, true);
        idle();

        openFor(desktop, PaneRequest.pane(Arrays.asList("make")), false);

        assertNotNull(desktop.stack().fullScreenPane(1));
        assertEquals(first, desktop.stack().fullScreenPane(1).id());
    }

    @Test public void aPaneIsSizedByItsShareAndSaysWhereItCannotBe() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.stack().focusedPaneId();
        assertEquals("alone in its window", TilingDesktop.Sized.ALONE, desktop.sizePane(first, 0.5f, 0, 0));
        PaneRequest below = PaneRequest.pane(Arrays.asList("make"));
        below.side = PaneRequest.Side.DOWN;
        long second = paneOf(desktop, openFor(desktop, below, false));

        assertEquals(TilingDesktop.Sized.DONE, desktop.sizePane(second, 0.7f, 0, 0));
        idle();
        com.termux.app.tiling.Windows.Shape shape = desktop.windowsIn(1).get(0);
        assertEquals(0.7f, shape.panes[7] - shape.panes[5], 0.02f);
        assertEquals("nothing stands beside it", TilingDesktop.Sized.ALONE, desktop.sizePane(second, 0f, 40, 0));
        assertEquals(TilingDesktop.Sized.DONE, desktop.sizePane(second, 0f, 0, 12));
        assertEquals(TilingDesktop.Sized.NOT_TILED, desktop.sizePane(4242L, 0.5f, 0, 0));
        desktop.toggleFrontFloat();
        idle();
        assertEquals("a Float", TilingDesktop.Sized.NOT_TILED, desktop.sizePane(first, 0.5f, 0, 0));
    }

    /** What the API reads of the desktop: {@link DesktopPanes}. */
    @Test public void theApiSeesEachWindowWithItsPanesAndAFloatAlone() {
        TilingDesktop desktop = start();
        assertEquals("Assistant", new DesktopPanes(desktop, () -> true, () -> { }).front());
        DesktopPanes panes = new DesktopPanes(desktop, () -> false, () -> { });
        assertEquals("Home page 1", panes.front());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.stack().focusedPaneId();
        long second = paneOf(desktop, openFor(desktop, PaneRequest.pane(Arrays.asList("make")), false));
        PaneRequest named = PaneRequest.window(Arrays.asList("htop"));
        named.title = "monitor";
        long third = paneOf(desktop, openFor(desktop, named, false));

        List<com.termux.app.terminal.TrmxPanes.Window> windows = panes.windows();
        assertEquals(2, windows.size());
        assertEquals(first, windows.get(0).id);
        assertEquals(Arrays.asList(first, second), Arrays.asList(windows.get(0).panes.get(0).id, windows.get(0).panes.get(1).id));
        assertTrue(windows.get(0).current());
        assertEquals("Workspace 1", windows.get(0).place);
        assertEquals("monitor", windows.get(1).panes.get(0).name);
        assertTrue(windows.get(0).panes.get(0).onScreen && windows.get(0).panes.get(1).onScreen);
        assertFalse("the window beside the one in front", windows.get(1).panes.get(0).onScreen);
        assertEquals("one Workspace, the waiting one untold", 1, panes.workspaces().size());
        assertTrue(panes.workspaces().get(0).current);
        assertEquals("Workspace 1", panes.front());

        assertTrue(panes.focus(third));
        idle();
        desktop.toggleFrontFloat();
        idle();
        windows = panes.windows();
        assertEquals("the Float is a window of its own", 2, windows.size());
        assertTrue(windows.get(1).floating());
        assertEquals(third, windows.get(1).id);
        assertTrue("the tiles under a Float in focus", windows.get(0).panes.get(0).onScreen && windows.get(1).panes.get(0).onScreen);
        assertTrue(panes.close(second));
        idle();
        assertEquals(1, panes.windows().get(0).panes.size());
    }

    @Test public void theApiSeesEveryWindowAWideViewShows() {
        TilingDesktop desktop = start();
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(2000, 1200));
        idle();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        for (String each : new String[] {"htop", "make"}) openFor(desktop, PaneRequest.window(Arrays.asList(each)), true);
        idle();
        int seen = 0;
        List<com.termux.app.terminal.TrmxPanes.Window> windows =
            new DesktopPanes(desktop, () -> false, () -> { }).windows();
        for (com.termux.app.terminal.TrmxPanes.Window window : windows) if (window.panes.get(0).onScreen) seen++;
        assertEquals(3, windows.size());
        assertEquals(2, seen);
    }

    @Test public void aPaneWithAFloatFocusedOpensInTheTiles() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.run(TilingInput.Command.FLOAT);
        idle();
        long floating = desktop.stack().focusedPaneId();
        assertTrue(desktop.stack().pane(floating).isFloat());
        int panes = desktop.panes().size();

        assertNotNull(openFor(desktop, PaneRequest.pane(Arrays.asList("true")), true));
        idle();

        assertEquals(panes + 1, desktop.panes().size());
        assertFalse("the new pane tiles", desktop.stack().pane(desktop.stack().focusedPaneId()).isFloat());
    }

    @Test public void aPaneSplitsTheFocusedOneAndAnswersItsShell() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();

        TerminalSession shell = openFor(desktop, PaneRequest.pane(Arrays.asList("htop")), true);
        idle();

        assertNotNull(shell);
        assertEquals(2, desktop.stack().workspace(1).panes().size());
        assertEquals(shell.mHandle, desktop.paneShell(desktop.stack().focusedPaneId()).mHandle);
        assertEquals("it stays behind when the command ends", java.util.Collections.singletonList(true),
            host.commandStays);
    }

    @Test public void aPaneWithoutFocusKeepsTheFocus() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long before = desktop.stack().focusedPaneId();

        assertNotNull(openFor(desktop, PaneRequest.pane(Arrays.asList("true")), false));
        idle();

        assertEquals(before, desktop.stack().focusedPaneId());
        assertEquals(2, desktop.stack().workspace(1).panes().size());
    }

    @Test public void aPaneFromHomeOpensInTheWaitingWorkspace() {
        TilingDesktop desktop = start();

        assertNotNull(openFor(desktop, PaneRequest.pane(Arrays.asList("true")), false));
        idle();

        assertFalse(desktop.isWorkspaceInFront());
        assertEquals(1, desktop.stack().workspace(2).panes().size());
    }

    @Test public void aTerminalThatCannotStartInsertsNothing() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        host.refuseCommands = true;
        int panes = desktop.panes().size();

        assertNull(openFor(desktop, PaneRequest.window(Arrays.asList("top")), true));
        idle();

        assertEquals("no tile is left behind", panes, desktop.panes().size());
        assertEquals(Place.workspace(1), desktop.stack().current());
    }

    @Test public void newFloatHereOnHomeIsAFloatOfTheHomePageInFront() {
        TilingDesktop desktop = start();

        desktop.newFloatHere();
        idle();

        assertFalse("Home stays in front", desktop.isWorkspaceInFront());
        long id = desktop.stack().focusedPaneId();
        assertEquals(Place.home(0), desktop.placeOfPane(id));
        assertTrue(desktop.stack().pane(id).isFloat());
    }

    @Test public void newFloatHereOnAWorkspaceFloatsOverItsTiles() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();

        desktop.newFloatHere();
        idle();

        long id = desktop.stack().focusedPaneId();
        assertEquals(Place.workspace(1), desktop.placeOfPane(id));
        assertTrue(desktop.stack().pane(id).isFloat());
    }

    @Test public void aNewTerminalHereFromHomeLandsOnTheWaitingWorkspace() {
        TilingDesktop desktop = start();

        desktop.newTerminalHere();
        idle();

        assertEquals(Place.workspace(2), desktop.stack().current());
        assertEquals(View.VISIBLE, desktop.view().getVisibility());
    }

    // ---- Overview's actions (#430) ---------------------------------------------------------------

    @Test public void theSnapshotIsACopyWithTheDesktopsIds() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();

        com.termux.app.tiling.TilingStack copy = desktop.snapshot();
        copy.close(2);

        assertEquals("the desktop keeps both", 2, desktop.stack().workspace(1).panes().size());
        assertEquals(Place.workspace(1), copy.current());
        assertEquals(1, copy.workspace(1).panes().get(0).id());
    }

    @Test public void aPaneMovedToTheWaitingWorkspaceStartsANewOneAndTheFrontStays() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        int[] told = {0};
        desktop.setFrontListener(() -> told[0]++);

        assertTrue(desktop.movePane(2, Place.workspace(2)));
        idle();

        assertEquals(Place.workspace(2), desktop.stack().placeOf(2));
        assertEquals(Place.workspace(1), desktop.front());
        assertEquals(3, desktop.stack().workspaceCount());
        assertTrue("the bar hears of it", told[0] > 0);
        assertFalse("it is there already", desktop.movePane(2, Place.workspace(2)));
    }

    @Test public void movingTheLastPaneOutOfTheWorkspaceInFrontKeepsAPlaceInFront() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.movePane(1, Place.workspace(2));
        idle();

        assertEquals(Place.workspace(1), desktop.stack().placeOf(1));
        assertEquals(2, desktop.stack().workspaceCount());
    }

    @Test public void aPaneJoinsAnotherAsATabAndGoToChangesThePlace() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();

        assertTrue(desktop.joinTab(2, 1));
        idle();
        assertEquals(1, desktop.stack().workspace(1).groups().size());
        assertEquals(com.termux.app.tiling.TileGroup.Mode.TABS,
            desktop.stack().workspace(1).groups().get(0).mode());

        assertTrue(desktop.goTo(Place.home(0)));
        idle();
        assertFalse(desktop.isWorkspaceInFront());
        assertFalse("no Workspace 9", desktop.goTo(Place.workspace(9)));
    }

    @Test public void theFrontReadsHomeThenTheWorkspacesPanesAndTellsItsListener() {
        TilingDesktop desktop = start();
        int[] told = {0};
        desktop.setFrontListener(() -> told[0]++);
        assertEquals(Place.home(0), desktop.front());
        assertTrue(desktop.frontPanes().isEmpty());
        assertNull(desktop.frontMainPane());
        assertEquals(TilingStack.NO_PANE, desktop.frontFocusedPaneId());

        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();

        assertTrue(told[0] >= 2);
        assertEquals(Place.workspace(1), desktop.front());
        assertEquals(2, desktop.frontPanes().size());
        assertEquals(1, desktop.frontPanes().get(0).id());
        assertEquals(2, desktop.frontFocusedPaneId());
        assertNotNull(desktop.frontMainPane());
    }

    @Test public void focusingAWindowByItsMarkGoesToItsPlace() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);

        assertTrue(desktop.focusPane(1));
        assertEquals(1, desktop.frontFocusedPaneId());
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(1)), host.panes.focusedHomeFloat());

        desktop.home();
        assertTrue("from Home it goes down to the window", desktop.focusPane(2));
        assertEquals(Place.workspace(1), desktop.front());
        assertEquals(2, desktop.frontFocusedPaneId());
        assertFalse(desktop.focusPane(77));
    }

    /**
     * Round 5 review P2-3: edit mode's outlines are measured again when the panes come to rest
     * after moving with no layout after them: a move between places, a column strip's slide.
     */
    @Test public void theRestListenerHearsAMoveAndAStripSlideComeToRest() {
        TilingDesktop desktop = start();
        int[] rests = {0};
        desktop.setRestListener(() -> rests[0]++);
        desktop.run(TilingInput.Command.DOWN);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1000));
        assertTrue("the move down came to rest", rests[0] > 0);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1000));
        int before = rests[0];
        // From the second window into the first: the row slides a window.
        desktop.run(TilingInput.Command.LEFT);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1000));
        assertTrue("the strip's slide came to rest", rests[0] > before);
        desktop.setRestListener(null);
        int stopped = rests[0];
        desktop.run(TilingInput.Command.RIGHT);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1000));
        assertEquals("null stops", stopped, rests[0]);
    }

    @Test public void upAndDownMoveBetweenTheRowsOfABay() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);

        desktop.run(TilingInput.Command.UP);
        assertEquals(1, desktop.stack().focusedPaneId());
        desktop.run(TilingInput.Command.DOWN);
        assertEquals(2, desktop.stack().focusedPaneId());
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(2)), host.panes.focusedHomeFloat());
        // Sideways there is nothing in a window of two rows.
        desktop.run(TilingInput.Command.LEFT);
        assertEquals(2, desktop.stack().focusedPaneId());
    }

    @Test public void fromHomeANewTerminalOpensTheWaitingWorkspace() {
        TilingDesktop desktop = start();

        desktop.run(TilingInput.Command.NEW_PANE);
        idle();

        assertEquals(Place.workspace(2), desktop.stack().current());
        assertEquals(3, desktop.stack().workspaceCount());
    }

    /**
     * An emptied Workspace above the one in front goes and renumbers it: the view follows to the
     * new level, so the keyboard never goes to a pane on a page off screen.
     */
    @Test public void aShellEndingAboveRenumbersTheFrontAndTheViewFollows() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, null);
        stack.openIn(Place.workspace(2), PaneSpec.shell(null), false);
        stack.goTo(Place.workspace(2));
        store.save(TilingDesktopStore.encode(stack, new HashMap<>()));
        TilingDesktop desktop = start();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        assertEquals(2f, view.position(), 0f);

        desktop.onHostedShellEnded(1);
        idle();

        assertEquals(Place.workspace(1), desktop.stack().current());
        assertEquals(1f, view.position(), 0f);
        TerminalPaneController.Window front = host.panes.hostedFloatFor(HostedOwner.workspacePane(2));
        assertSame(front, host.panes.focusedHomeFloat());
        assertTrue(shown(view, front.shell()));
        View page = (View) view.frameOf(2).getParent().getParent().getParent();
        assertEquals("the front window's page is on screen", View.VISIBLE, page.getVisibility());
        assertEquals(0f, page.getTranslationY(), 0f);
    }

    /** The last pane of the Workspace in front ends: the view lands on the one visited last, not on the empty one below. */
    @Test public void aShellEndingTheFrontWorkspacesLastPaneLandsOnTheOneVisitedLast() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, null);
        stack.openIn(Place.workspace(2), PaneSpec.shell(null), false);
        stack.openIn(Place.workspace(3), PaneSpec.shell(null), false);
        stack.goTo(Place.workspace(3));
        store.save(TilingDesktopStore.encode(stack, new HashMap<>()));
        TilingDesktop desktop = start();
        assertTrue(desktop.goTo(Place.workspace(2)));
        idle();

        desktop.onHostedShellEnded(2);
        idle();

        assertEquals(Place.workspace(2), desktop.stack().current());
        assertEquals(3, desktop.stack().focusedPaneId());
        assertEquals(3, desktop.stack().workspaceCount());
        assertEquals(2f, ((TilingDesktopView) desktop.view()).position(), 0f);
    }

    /** Nothing below the last Workspace with panes can be reached; with every pane gone Workspace 1 stays. */
    @Test public void theEmptyWorkspaceAtTheEndCannotBeSteppedInto() {
        TilingDesktop desktop = start();
        desktop.onTool("workspace.go.1");
        idle();
        assertFalse(desktop.canStepPlace(1));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        assertEquals(Place.workspace(1), desktop.stack().current());
    }

    /** The add-terminal button is on Workspace 1's page, visible, or not. */
    private boolean newTerminalShown(@NonNull TilingDesktop desktop) {
        String label = activity.getString(com.termux.R.string.tiling_new_terminal);
        java.util.ArrayDeque<View> queue = new java.util.ArrayDeque<>();
        queue.add(desktop.view());
        while (!queue.isEmpty()) {
            View v = queue.poll();
            if (v instanceof android.widget.TextView && label.contentEquals(((android.widget.TextView) v).getText())
                && v.getVisibility() == View.VISIBLE) return true;
            if (v instanceof android.view.ViewGroup) {
                android.view.ViewGroup g = (android.view.ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) queue.add(g.getChildAt(i));
            }
        }
        return false;
    }

    @Test public void aWorkspaceOneHoldingOnlyAFloatOrOnlyAMinimisedPaneShowsNoAddButton() throws Exception {
        TilingStack floats = TilingStack.empty(1);
        floats.openIn(Place.workspace(1), PaneSpec.shell(null), true);
        floats.openIn(Place.workspace(2), PaneSpec.shell(null), false);
        floats.goTo(Place.workspace(1));
        store.save(TilingDesktopStore.encode(floats, new HashMap<>()));
        TilingDesktop desktop = start();
        idle();
        assertEquals(Place.workspace(1), desktop.stack().current());
        assertFalse("a Float is a window", newTerminalShown(desktop));
        desktop.onPause();
        restartActivity(desktop);

        TilingStack minimised = TilingStack.empty(1);
        long hidden = minimised.openIn(Place.workspace(1), PaneSpec.shell(null), false);
        minimised.openIn(Place.workspace(2), PaneSpec.shell(null), false);
        minimised.setMinimised(hidden, true);
        minimised.goTo(Place.workspace(1));
        store.save(TilingDesktopStore.encode(minimised, new HashMap<>()));
        TilingDesktop second = start();
        idle();
        assertEquals(Place.workspace(1), second.stack().current());
        assertFalse("a minimised window is a window", newTerminalShown(second));
    }

    /** A saved Linux window that never comes back closes by the same landing as any close: the window last visited. */
    @Test public void aLinuxWindowThatNeverComesBackLandsOnTheWindowVisitedLast() {
        TilingDesktop first = start();
        first.run(TilingInput.Command.DOWN);
        assertTrue(first.setAutoTile(1, false));
        long a = first.stack().focusedPaneId();
        first.linuxWindowOpened(70, "firefox", null, false);
        long linux = first.paneOfLinux(70);
        first.run(TilingInput.Command.NEW_PANE);
        long c = first.stack().focusedPaneId();
        first.onPause();
        restartActivity(first);

        TilingDesktop second = start();
        second.focusPane(c);
        second.focusPane(a);
        second.focusPane(linux);
        idle();
        second.linuxReplayEnded();
        idle();

        assertNull(second.stack().pane(linux));
        assertEquals("the bay visited last, not the stack's neighbour", a, second.stack().focusedPaneId());
    }

    /** With Auto tile off a stack's members each hold a window: the one alone in its window lands by visit order. */
    @Test public void closingAStackedPaneAloneInItsWindowUsesVisitOrder() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        assertTrue(desktop.setAutoTile(1, false));
        long a = desktop.stack().focusedPaneId();
        desktop.run(TilingInput.Command.NEW_PANE);
        long b = desktop.stack().focusedPaneId();
        desktop.run(TilingInput.Command.NEW_PANE);
        long c = desktop.stack().focusedPaneId();
        assertTrue(desktop.stack().stack(b, a));
        idle();
        assertEquals("b stacks with a in one group", 2, desktop.stack().workspace(1).groups().get(0).panes().size());
        desktop.focusPane(a);
        desktop.focusPane(c);
        desktop.focusPane(b);
        idle();

        desktop.closeShellPaneNow(b);
        idle();

        assertEquals("the bay visited last, not the stack member", c, desktop.stack().focusedPaneId());
    }

    /** With no Linux windows in the host, a saved Linux window closes by the same landing as any close. */
    @Test public void loadingWithoutLinuxSupportLandsOnTheLeftWindow() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        assertTrue(desktop.setAutoTile(1, false));
        desktop.linuxWindowOpened(70, "firefox", null, false);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        long linux = desktop.paneOfLinux(70);
        desktop.focusPane(linux);
        idle();
        SavedWorkspace saved = desktop.frontAsSaved();
        assertNotNull(saved);
        host.noSavedApps = true;

        assertTrue(desktop.loadSaved(saved, "copy", true));
        idle();

        TilingWorkspace loaded = desktop.stack().workspace(2);
        assertEquals("the Linux window is gone", 2, loaded.panes().size());
        assertEquals("the left bay", loaded.panes().get(0).id(), desktop.stack().focusedPaneId());
    }

    /** The front Workspace goes and another takes its number: the place change is told, as for a close. */
    @Test public void aReplayCleanupThatChangesTheFrontWorkspaceAtTheSameNumberTellsThePlaceChange() {
        TilingDesktop first = start();
        first.run(TilingInput.Command.DOWN);
        first.linuxWindowOpened(70, "firefox", null, false);
        first.run(TilingInput.Command.NEW_PANE);
        assertTrue(first.onTool("window.send.2"));
        first.closeShellPaneNow(first.stack().workspace(1).panes().get(0).id());
        assertTrue(first.goTo(Place.workspace(1)));
        long linux = first.paneOfLinux(70);
        assertEquals(1, first.stack().workspace(1).panes().size());
        first.onPause();
        restartActivity(first);

        TilingDesktop second = start();
        idle();
        second.setCommitListener((front, fromHome) -> host.commits.add(front));
        int commits = host.commits.size();
        second.linuxReplayEnded();
        idle();

        assertNull(second.stack().pane(linux));
        assertEquals(Place.workspace(1), second.stack().current());
        assertEquals(1, second.stack().workspace(1).panes().size());
        assertTrue("the front changed though its number did not", host.commits.size() > commits);
    }

    /** A parked pane's shell that ends closes its pane, as a shown one's does. */
    @Test public void aParkedShellThatEndsClosesItsPane() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, null);
        for (int number = 2; number <= 4; number++) stack.openIn(Place.workspace(number), PaneSpec.shell(null), false);
        stack.goTo(Place.workspace(4));
        store.save(TilingDesktopStore.encode(stack, new HashMap<>()));
        TilingDesktop desktop = start();
        for (int i = 0; i < 3; i++) desktop.run(TilingInput.Command.UP);
        for (int i = 0; i < 3; i++) desktop.run(TilingInput.Command.DOWN);
        idle();
        // Three places away, after the dwell (live pane residency).
        pastTheDwell();
        assertNull("window 1 is parked", host.panes.hostedFloatFor(HostedOwner.workspacePane(1)));
        TerminalSession parked = host.live.get(desktop.handleOf(1));
        assertNotNull(parked);

        assertFalse("a shown window's shell is v1's finish path's",
            desktop.onShellFinished(host.live.get(desktop.handleOf(4))));
        assertTrue(desktop.onShellFinished(parked));
        idle();

        assertNull(desktop.stack().pane(1));
        assertFalse(desktop.claimsShell(parked));
        assertEquals("Workspace 4 became 3", Place.workspace(3), desktop.stack().current());
        assertEquals(3f, ((TilingDesktopView) desktop.view()).position(), 0f);
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(4)), host.panes.focusedHomeFloat());
        assertFalse("a shell no window has", desktop.onShellFinished(newShell()));
    }

    @Test public void theLocalApisCloseTakesAShellPaneOutOfTheStackAtOnce() {
        // Review of round 2: launcherctl pane close must close the pane itself, asking nothing,
        // whether or not its shell has a process yet.
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        TerminalSession shell = host.live.get(desktop.handleOf(2));
        host.busy.add(shell);

        assertTrue(desktop.closeShellPaneNow(2));

        assertNull(desktop.stack().pane(2));
        assertTrue("nothing asked", host.asked.isEmpty());
        assertEquals(java.util.Collections.singletonList(shell), host.killed);
        assertNull(host.panes.hostedFloatFor(HostedOwner.workspacePane(2)));
        assertFalse("no such window", desktop.closeShellPaneNow(2));
    }

    @Test public void aWorkspaceClosedWholeAsksNothingAndGoesOnceItsLinuxAppHas() {
        TilingDesktop desktop = withFirefox();
        TerminalSession running = host.live.get(desktop.handleOf(1));
        host.busy.add(running);
        desktop.run(TilingInput.Command.NEW_PANE);
        long tab = desktop.frontFocusedPaneId();
        assertTrue(desktop.joinTab(tab, 1));
        desktop.run(TilingInput.Command.NEW_PANE);
        long front = desktop.frontFocusedPaneId();
        assertTrue(desktop.movePane(front, Place.workspace(2)));
        desktop.goTo(Place.workspace(2));
        idle();
        int[] closed = {0};

        desktop.closeWorkspaceWhereItStands(1, () -> closed[0]++);
        idle();

        assertTrue("the caller asked already", host.asked.isEmpty());
        assertTrue(host.killed.contains(running));
        assertNull(desktop.stack().pane(1));
        assertNull("a tab goes too", desktop.stack().pane(tab));
        assertEquals("the app is asked", java.util.Collections.singletonList(70L), host.linux.asked);
        assertNotNull("and stands until it has gone", desktop.stack().pane(desktop.paneOfLinux(70)));
        assertEquals(Place.workspace(2), desktop.stack().current());
        assertEquals(2, closed[0]);

        desktop.linuxWindowGone(70);
        idle();

        assertEquals("told once the app has gone", 3, closed[0]);
        assertEquals("the Workspace in front moves up", Place.workspace(1), desktop.stack().placeOf(front));
        assertEquals(Place.workspace(1), desktop.stack().current());
    }

    /** Close asks first while the shell runs a program; idle closes at once. */
    @Test public void closeAsksWhileAProgramRunsAndClosesAnIdleShellAtOnce() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        TerminalSession running = host.live.get(desktop.handleOf(2));
        host.busy.add(running);

        desktop.run(TilingInput.Command.CLOSE);
        assertEquals(1, host.asked.size());
        assertNotNull("nothing closes before the answer", desktop.stack().pane(2));
        assertTrue(host.killed.isEmpty());
        host.asked.get(0).run();
        assertNull(desktop.stack().pane(2));
        assertEquals(java.util.Collections.singletonList(running), host.killed);
        assertNull(host.panes.hostedFloatFor(HostedOwner.workspacePane(2)));

        desktop.run(TilingInput.Command.CLOSE);
        assertEquals("idle: no question", 1, host.asked.size());
        assertNull(desktop.stack().pane(1));
    }

    /**
     * A pill's close leaves the keyboard as it was (the keyboard model):
     * closing a pane beside the focused one keeps focus where it is, closing the focused one
     * hands focus to its neighbour, and none lets focus go (the activity's cue to put the keyboard
     * down). The last pane's close is a close too, never focus let go.
     */
    @Test public void aPillsCloseKeepsTheKeyboardEvenWhenTheLastPaneGoes() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.focusPane(2));
        idle();
        TerminalPaneController.Window two = host.panes.hostedFloatFor(HostedOwner.workspacePane(2));
        assertSame(two, host.panes.focusedHomeFloat());
        int released = paneHost.focusReleased;
        int closed = paneHost.focusClosed;
        android.graphics.Rect anchor = new android.graphics.Rect();

        desktop.onPaneButton(3, TilingTabStrip.Button.CLOSE, anchor);
        idle();
        assertNull(desktop.stack().pane(3));
        assertEquals("focus stays on the window typed in", 2, desktop.stack().focusedPaneId());
        assertSame(two, host.panes.focusedHomeFloat());
        assertEquals("a window beside the focused one closes without letting focus go",
            released, paneHost.focusReleased);

        desktop.onPaneButton(2, TilingTabStrip.Button.CLOSE, anchor);
        idle();
        assertNull(desktop.stack().pane(2));
        assertEquals(1, desktop.stack().focusedPaneId());
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(1)), host.panes.focusedHomeFloat());
        assertEquals("the focused window's close hands focus on without letting it go",
            released, paneHost.focusReleased);

        desktop.onPaneButton(1, TilingTabStrip.Button.CLOSE, anchor);
        idle();
        assertNull(desktop.stack().pane(1));
        assertEquals("the last window's close never lets focus go", released, paneHost.focusReleased);
        assertEquals("it is heard as a close", closed + 1, paneHost.focusClosed);
    }

    /**
     * The developer's case (2026-12-03): the focused shell closes and the pane next is a Linux
     * (Wayland) app. The float's focus has no shell heir, yet its leaving is a close, never focus
     * let go, so the keyboard stays up and types into the app.
     */
    @Test public void closingTheFocusedShellWithALinuxWindowNextKeepsTheKeyboard() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.linuxWindowOpened(70, "firefox", null, false);
        idle();
        long firefox = desktop.paneOfLinux(70);
        assertTrue(desktop.focusPane(1));
        idle();
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(1)), host.panes.focusedHomeFloat());
        int released = paneHost.focusReleased;

        desktop.onPaneButton(1, TilingTabStrip.Button.CLOSE, new android.graphics.Rect());
        idle();

        assertNull(desktop.stack().pane(1));
        assertEquals(firefox, desktop.stack().focusedPaneId());
        assertEquals("a close with a Linux window next never lets focus go", released, paneHost.focusReleased);
    }

    /**
     * {@code exit} in the focused shell with a shell beside it: the pane goes before the
     * desktop picks the neighbour, and that is a close, never focus let go; the neighbour takes
     * the float's focus and the keyboard types there.
     */
    @Test public void exitInTheFocusedShellKeepsTheKeyboardForItsNeighbour() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.focusPane(2));
        idle();
        TerminalPaneController.Window two = host.panes.hostedFloatFor(HostedOwner.workspacePane(2));
        assertSame(two, host.panes.focusedHomeFloat());
        int released = paneHost.focusReleased;
        int closed = paneHost.focusClosed;

        host.panes.onSessionFinished(two.shell());
        desktop.onHostedShellEnded(2);
        idle();

        assertNull(desktop.stack().pane(2));
        assertEquals(1, desktop.stack().focusedPaneId());
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(1)), host.panes.focusedHomeFloat());
        assertEquals("exit never lets focus go", released, paneHost.focusReleased);
        assertEquals("it is heard as a close", closed + 1, paneHost.focusClosed);
    }

    /**
     * Focus moving from pane to pane leaves the keyboard as it was (2026-12-02): a terminal
     * handing focus to a Display or Linux window hands it over rather than letting it go (the
     * activity's cue to put the keyboard down), and the way back, and terminal to terminal, never
     * let it go either.
     */
    @Test public void focusMovingBetweenPanesKeepsTheKeyboard() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.focusPane(1));
        idle();
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(1)), host.panes.focusedHomeFloat());
        int released = paneHost.focusReleased;

        // Terminal to terminal.
        assertTrue(desktop.focusPane(2));
        idle();
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(2)), host.panes.focusedHomeFloat());
        assertEquals("terminal to terminal", released, paneHost.focusReleased);

        // Terminal to Display, and back.
        desktop.openDisplay();
        idle();
        assertTrue(host.display.focusedNow);
        assertNull(host.panes.focusedHomeFloat());
        assertEquals("terminal to Display hands focus over", 1, paneHost.handedOver);
        assertEquals("terminal to Display", released, paneHost.focusReleased);
        assertTrue(desktop.focusPane(2));
        idle();
        assertFalse(host.display.focusedNow);
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(2)), host.panes.focusedHomeFloat());
        assertEquals("Display to terminal", released, paneHost.focusReleased);

        // Terminal to a Linux window, and back.
        desktop.linuxWindowOpened(70, "firefox", null, false);
        idle();
        long firefox = desktop.paneOfLinux(70);
        assertEquals(firefox, desktop.stack().focusedPaneId());
        assertNull(host.panes.focusedHomeFloat());
        assertEquals("terminal to Linux window hands focus over", 2, paneHost.handedOver);
        assertEquals("terminal to Linux window", released, paneHost.focusReleased);
        assertTrue(desktop.focusPane(2));
        idle();
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(2)), host.panes.focusedHomeFloat());
        assertEquals("Linux window to terminal", released, paneHost.focusReleased);
    }

    @Test public void aRestartBringsBackWorkspacesColumnsAndFocusAndReattachesTheShells() {
        TilingDesktop first = start();
        first.run(TilingInput.Command.DOWN);
        first.run(TilingInput.Command.NEW_PANE);
        first.run(TilingInput.Command.UP);
        TerminalSession focusedShell = host.created.get(0);
        first.onPause();
        restartActivity(first);

        TilingDesktop second = start();

        assertEquals("no shell started again", 2, host.created.size());
        assertEquals(Place.workspace(1), second.stack().current());
        assertEquals(2, second.stack().workspace(1).groups().size());
        assertEquals(1, second.stack().focusedPaneId());
        TerminalPaneController.Window focused = host.panes.focusedHomeFloat();
        assertNotNull(focused);
        assertSame(focusedShell, focused.shell());
    }

    /** Round 4: full screen came back after a force-stop, and with it no bar; a fresh start leaves it. */
    @Test public void aFreshStartNeverComesBackFullScreenButARecreateDoes() {
        TilingDesktop first = start();
        first.run(TilingInput.Command.DOWN);
        first.run(TilingInput.Command.NEW_PANE);
        idle();
        first.setFrontFullScreen(true);
        first.onPause();
        restartActivity(first);

        TilingDesktop recreated = start();
        assertTrue("a recreate in the same process keeps it", recreated.frontFullScreen());
        recreated.onPause();
        restartActivity(recreated);
        TilingDesktop.forgetProcessCopy();

        TilingDesktop fresh = start();
        assertFalse(fresh.frontFullScreen());
    }

    @Test public void afterTheShellsDiedEachPaneOpensANewOneInItsDirectory() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, "/saved/one");
        stack.focusPane(1);
        stack.open(PaneSpec.shell("/saved/two"));
        Map<Long, String> shells = new HashMap<>();
        shells.put(1L, "gone-1");
        shells.put(2L, "gone-2");
        store.save(TilingDesktopStore.encode(stack, shells));

        TilingDesktop desktop = start();

        assertEquals(Place.workspace(1), desktop.stack().current());
        assertEquals(2, host.created.size());
        assertTrue(host.cwds.contains("/saved/one"));
        assertTrue(host.cwds.contains("/saved/two"));
        assertTrue(desktop.claimsShell(host.created.get(0)));
    }

    @Test public void afterTheShellsDiedAPaneThatRanAProgramStartsItAgain() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, "/saved/one");
        stack.focusPane(1);
        stack.open(PaneSpec.shell("/saved/two"));
        com.termux.app.tiling.PaneProgram claude = com.termux.app.tiling.PaneProgram.of(
            Arrays.asList("claude"), "claude", "id-1");
        stack.noteProgram(1, claude);
        Map<Long, String> shells = new HashMap<>();
        shells.put(1L, "gone-1");
        shells.put(2L, "gone-2");
        store.save(TilingDesktopStore.encode(stack, shells));

        TilingDesktop desktop = start();

        assertEquals(Collections.singletonList(claude), host.restored);
        assertEquals(Collections.singletonList("/saved/one"), host.restoredCwds);
        assertEquals("the pane that ran nothing opens a plain shell",
            Collections.singletonList("/saved/two"), host.cwds);
        // Its login is on the way: the shell reads idle, and the program is not forgotten.
        host.foreground.put(host.restoredShells.get(0), Collections.<String>emptyList());
        desktop.programsMayHaveChanged();
        assertEquals(claude, desktop.stack().pane(1).program());
    }

    @Test public void aRestartedProgramThatNeverRanIsForgottenOnceItsStartIsOver() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, "/gone");
        com.termux.app.tiling.PaneProgram server = com.termux.app.tiling.PaneProgram.of(
            Arrays.asList("npm", "run", "dev"), null, null);
        stack.noteProgram(1, server);
        Map<Long, String> shells = new HashMap<>();
        shells.put(1L, "gone-1");
        store.save(TilingDesktopStore.encode(stack, shells));

        TilingDesktop desktop = start();
        assertEquals(Collections.singletonList(server), host.restored);
        // Its folder was gone (or it quit at once): the shell only ever reads idle.
        host.foreground.put(host.restoredShells.get(0), Collections.<String>emptyList());
        desktop.programsMayHaveChanged();
        assertEquals("still starting", server, desktop.stack().pane(1).program());

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(TilingDesktop.PROGRAM_START_MS + TilingDesktop.SAVE_DEBOUNCE_MS + 100L));

        assertNull(desktop.stack().pane(1).program());
        TilingDesktopStore.Saved saved = store.load();
        assertNotNull(saved);
        assertNull("the next restart opens a plain shell", saved.stack.pane(1).program());
    }

    @Test public void afterTheLauncherDiedWhileProgramsStartedTheyComeBackAsPlainShells() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, "/saved/one");
        stack.noteProgram(1, com.termux.app.tiling.PaneProgram.of(Arrays.asList("crasher"), null, null));
        Map<Long, String> shells = new HashMap<>();
        shells.put(1L, "gone-1");
        store.save(TilingDesktopStore.encode(stack, shells));
        assertTrue(store.markProgramsStarting());

        TilingDesktop desktop = start();

        assertTrue("nothing started again", host.restored.isEmpty());
        assertEquals(Collections.singletonList("/saved/one"), host.cwds);
        assertNull("forgotten, so the next start does not try it", desktop.stack().pane(1).program());
        assertFalse(store.programsWereStarting());
    }

    @Test public void aHeldProgramStaysHeldAcrossARecreate() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, "/saved/one");
        stack.openIn(Place.workspace(2), PaneSpec.shell("/saved/two"), false);
        long away = stack.workspace(2).panes().get(0).id();
        stack.noteProgram(away, com.termux.app.tiling.PaneProgram.of(Arrays.asList("crasher"), null, null));
        Map<Long, String> shells = new HashMap<>();
        shells.put(away, "gone-2");
        store.save(TilingDesktopStore.encode(stack, shells));
        assertTrue(store.markProgramsStarting());

        TilingDesktop desktop = start();
        restartActivity(desktop);
        desktop = start();
        assertTrue(desktop.goTo(Place.workspace(2)));
        idle();

        assertTrue("the recreated desktop does not start it either", host.restored.isEmpty());
        assertNull(desktop.stack().pane(away).program());
    }

    @Test public void startingAProgramAgainLeavesTheMarkUntilItHasRunAWhile() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, "/saved/one");
        com.termux.app.tiling.PaneProgram server = com.termux.app.tiling.PaneProgram.of(
            Arrays.asList("npm", "run", "dev"), null, null);
        stack.noteProgram(1, server);
        Map<Long, String> shells = new HashMap<>();
        shells.put(1L, "gone-1");
        store.save(TilingDesktopStore.encode(stack, shells));

        TilingDesktop desktop = start();
        assertEquals(Collections.singletonList(server), host.restored);
        assertTrue("a death now holds the programs next time", store.programsWereStarting());
        host.foreground.put(host.restoredShells.get(0), Arrays.asList("npm", "run", "dev"));

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(TilingDesktop.RESTORE_GUARD_MS + 100L));

        assertFalse(store.programsWereStarting());
        assertEquals(server, desktop.stack().pane(1).program());
    }

    @Test public void openingASavedWorkspaceAlreadyOpenGoesToIt() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long pane = desktop.frontFocusedPaneId();
        TerminalSession shell = host.created.get(host.created.size() - 1);
        shell.mAgentName = "claude";
        shell.mAgentSessionId = "id-1";
        host.foreground.put(shell, Arrays.asList("claude"));
        SavedWorkspace saved = desktop.frontAsSaved();
        assertNotNull(saved);
        assertTrue(desktop.nameWorkspaceOf(pane, "proj", saved.id()));
        int workspaces = desktop.stack().workspaceCount();
        assertTrue(desktop.goTo(Place.home(0)));

        assertTrue(desktop.openSaved(saved, "proj"));
        idle();

        assertEquals(Place.workspace(1), desktop.stack().current());
        assertEquals("no second copy", workspaces, desktop.stack().workspaceCount());
        assertTrue("its agent is not resumed a second time", host.restored.isEmpty());
    }

    @Test public void aRestartedProgramStillRunningWhenItsStartIsOverIsKept() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, "/saved/one");
        com.termux.app.tiling.PaneProgram server = com.termux.app.tiling.PaneProgram.of(
            Arrays.asList("npm", "run", "dev"), null, null);
        stack.noteProgram(1, server);
        Map<Long, String> shells = new HashMap<>();
        shells.put(1L, "gone-1");
        store.save(TilingDesktopStore.encode(stack, shells));

        TilingDesktop desktop = start();
        host.foreground.put(host.restoredShells.get(0), Arrays.asList("npm", "run", "dev"));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(TilingDesktop.PROGRAM_START_MS + 100L));

        assertEquals(server, desktop.stack().pane(1).program());
    }

    @Test public void whatAShellRunsIsKeptWithItsPaneAndSavedForARestart() throws Exception {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long pane = desktop.frontFocusedPaneId();
        TerminalSession shell = host.created.get(host.created.size() - 1);
        host.foreground.put(shell, Arrays.asList("npm", "run", "dev"));

        desktop.programsMayHaveChanged();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(5));

        TilingDesktopStore.Saved saved = store.load();
        assertNotNull(saved);
        assertEquals(Arrays.asList("npm", "run", "dev"), saved.stack.pane(pane).program().command);
        host.foreground.put(shell, Collections.<String>emptyList());
        desktop.programsMayHaveChanged();
        assertNull("the program quit", desktop.stack().pane(pane).program());
    }

    @Test public void aSavedWorkspaceOpensWithItsAgentResumingItsConversation() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long pane = desktop.frontFocusedPaneId();
        desktop.stack().setWorkingDirectory(pane, "/proj");
        TerminalSession shell = host.created.get(host.created.size() - 1);
        shell.mAgentName = "claude";
        shell.mAgentSessionId = "id-1";
        host.foreground.put(shell, Arrays.asList("claude", "--model", "x"));

        SavedWorkspace saved = desktop.frontAsSaved();
        assertNotNull(saved);
        assertEquals(Collections.singletonList("claude"), saved.agents());
        assertTrue(desktop.loadSaved(saved, "dev copy", true));
        idle();

        assertEquals(1, host.restored.size());
        assertEquals("id-1", host.restored.get(0).agentSession);
        assertEquals(Arrays.asList("claude", "--model", "x"), host.restored.get(0).command);
        assertEquals(Collections.singletonList("/proj"), host.restoredCwds);
    }

    @Test public void onlyThePlaceInFrontAndItsNeighboursHoldViews() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, null);
        for (int number = 2; number <= 4; number++) stack.openIn(Place.workspace(number), PaneSpec.shell(null), false);
        stack.goTo(Place.workspace(4));
        store.save(TilingDesktopStore.encode(stack, new HashMap<>()));

        TilingDesktop desktop = start();

        assertNull("Workspace 1 is two places up", host.panes.hostedFloatFor(HostedOwner.workspacePane(1)));
        assertNull(host.panes.hostedFloatFor(HostedOwner.workspacePane(2)));
        assertNotNull(host.panes.hostedFloatFor(HostedOwner.workspacePane(3)));
        assertNotNull(host.panes.hostedFloatFor(HostedOwner.workspacePane(4)));

        desktop.run(TilingInput.Command.UP);
        desktop.run(TilingInput.Command.UP);
        idle();

        assertNotNull(host.panes.hostedFloatFor(HostedOwner.workspacePane(1)));
        // Live pane residency: a place left behind keeps its views through the dwell, so
        // back-and-forth never rebuilds them.
        assertNotNull("two away, it waits out its dwell", host.panes.hostedFloatFor(HostedOwner.workspacePane(4)));
        desktop.run(TilingInput.Command.UP);
        idle();
        pastTheDwell();
        assertNull("parked: its view goes", host.panes.hostedFloatFor(HostedOwner.workspacePane(4)));
        TerminalSession parked = host.live.get(desktop.handleOf(4));
        assertNotNull("its shell keeps running", parked);
        assertTrue("and stays the desktop's", desktop.claimsShell(parked));
    }

    /**
     * A step's slide shows only the two places it runs between: the place it makes a neighbour
     * gets its views once the slide has settled, so building them never lands in the step's frame.
     */
    @Test public void aStepBuildsItsNewNeighbourWhenTheSlideSettles() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, null);
        for (int number = 2; number <= 4; number++) stack.openIn(Place.workspace(number), PaneSpec.shell(null), false);
        stack.goTo(Place.workspace(1));
        store.save(TilingDesktopStore.encode(stack, new HashMap<>()));
        TilingDesktop desktop = start();
        host.motion = true;
        assertNull("Workspace 3 is two places down", host.panes.hostedFloatFor(HostedOwner.workspacePane(3)));

        desktop.run(TilingInput.Command.DOWN);
        assertNull("while the slide runs, the new neighbour has no views",
            host.panes.hostedFloatFor(HostedOwner.workspacePane(3)));
        assertNotNull("the place it lands on has", host.panes.hostedFloatFor(HostedOwner.workspacePane(2)));

        idle();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(45L));
        assertNotNull("settled, the neighbour has its views", host.panes.hostedFloatFor(HostedOwner.workspacePane(3)));
    }

    // --- a held mark's pane menu (#425) ---

    /** Workspace 1 in front with its shell, then Firefox after it, focused. */
    @NonNull private TilingDesktop withFirefox() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.linuxWindowOpened(70, "firefox", "Firefox", false);
        idle();
        return desktop;
    }

    @Test public void aMinimisedLinuxAppIsParkedKeepsItsPaneAndATapOnItsMarkShowsIt() {
        TilingDesktop desktop = withFirefox();
        long firefox = desktop.paneOfLinux(70);

        assertTrue(desktop.setPaneMinimised(firefox, true));
        idle();

        assertNull("parked: its view goes", host.linux.views.get(70L).getParent());
        assertEquals("focus goes to the shell", 1, desktop.frontFocusedPaneId());
        assertEquals(2, desktop.frontPanes().size());
        assertTrue(desktop.frontPanes().get(1).isMinimised());

        assertTrue(desktop.focusPane(firefox));
        idle();
        assertFalse(desktop.stack().pane(firefox).isMinimised());
        assertSame(frame(desktop, firefox), host.linux.views.get(70L).getParent());
    }

    @Test public void theOnlyPaneMinimisedInFocusIsShownByATapOnItsMark() {
        TilingDesktop desktop = withFirefox();
        long firefox = desktop.paneOfLinux(70);
        desktop.movePane(firefox, Place.workspace(2));
        desktop.goTo(Place.workspace(2));
        idle();
        desktop.setPaneMinimised(firefox, true);
        idle();
        assertEquals(firefox, desktop.frontFocusedPaneId());

        assertTrue(desktop.focusPane(firefox));
        idle();

        assertFalse(desktop.stack().pane(firefox).isMinimised());
    }

    @Test public void aMinimisedTabGroupComesBackWholeAndMinimisesNothingElse() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.joinTab(2, 1));
        assertTrue(desktop.joinTab(3, 2));
        desktop.focusPane(2);
        idle();

        for (int round = 0; round < 2; round++) {
            // The header's Minimize on the group.
            assertTrue(desktop.setPaneMinimised(2, true));
            idle();
            TileGroup group = desktop.stack().workspace(1).groups().get(0);
            assertEquals(3, group.panes().size());
            for (TilingPane tab : group.panes()) assertTrue(tab.isMinimised());
            assertFalse(desktop.stack().pane(4).isMinimised());

            // A tap on one of its dimmed marks.
            assertTrue(desktop.focusPane(round == 0 ? 1 : 3));
            idle();
            group = desktop.stack().workspace(1).groups().get(0);
            assertEquals(3, group.panes().size());
            assertEquals(1, group.panes().get(0).id());
            assertEquals(2, group.panes().get(1).id());
            assertEquals(3, group.panes().get(2).id());
            assertEquals(2, group.active().id());
            for (TilingPane pane : desktop.stack().workspace(1).panes()) assertFalse(pane.isMinimised());
        }
    }

    @Test public void aMaximisedPaneInFocusFillsTheRoomAndTheOthersPark() {
        TilingDesktop desktop = withFirefox();
        long firefox = desktop.paneOfLinux(70);
        int[] before = bounds(frame(desktop, firefox));

        assertTrue(desktop.togglePaneMaximised(firefox));
        idle();

        int[] after = bounds(frame(desktop, firefox));
        assertTrue("it is as wide as the room or wider than before", after[2] >= before[2]);
        assertNull("the shell is not shown", host.panes.hostedFloatFor(HostedOwner.workspacePane(1)));

        assertTrue(desktop.focusPane(1));
        idle();
        assertNotNull("in focus, the shell stands in its tile again", host.panes.hostedFloatFor(HostedOwner.workspacePane(1)));
        assertTrue("and Firefox stays maximised for when it is back in focus", desktop.stack().pane(firefox).isMaximised());
    }

    @Test public void aPaneReordersOntoAnotherMarksSlot() {
        TilingDesktop desktop = withFirefox();
        long firefox = desktop.paneOfLinux(70);

        assertTrue(desktop.reorderPane(firefox, 1));
        assertEquals(firefox, desktop.frontPanes().get(0).id());
        assertTrue(desktop.reorderPane(firefox, 1));
        assertEquals(firefox, desktop.frontPanes().get(1).id());
        assertFalse("onto itself, nothing", desktop.reorderPane(firefox, firefox));
    }

    @Test public void aStackedPaneIsTakenOutAsATileOfItsOwn() {
        TilingDesktop desktop = withFirefox();
        long firefox = desktop.paneOfLinux(70);
        assertTrue(desktop.stackPane(firefox, 1));
        assertEquals(1, desktop.stack().workspace(1).groups().size());

        assertTrue(desktop.separatePane(firefox));

        assertEquals(2, desktop.stack().workspace(1).groups().size());
        assertFalse(desktop.separatePane(firefox));
    }

    @Test public void scaleIsTheLinuxAppsOwn() {
        TilingDesktop desktop = withFirefox();
        long firefox = desktop.paneOfLinux(70);

        assertTrue(desktop.paneTakesScale(firefox));
        assertTrue(desktop.showPaneScale(firefox));
        assertEquals(Arrays.asList("scale 70"), host.linux.tools);
        assertFalse("a shell has none", desktop.paneTakesScale(1));
    }

    @Test public void closeFromTheMenuGoesToItsPaneFirst() {
        TilingDesktop desktop = withFirefox();
        long firefox = desktop.paneOfLinux(70);
        desktop.focusPane(1);

        desktop.closePaneAsked(firefox);

        assertEquals("the app is asked to close", Arrays.asList(70L), host.linux.asked);
    }

    /** Overview's trash on a Linux app: it is asked to close, and Overview hears once it has gone. */
    @Test public void aLinuxAppClosedWhereItStandsIsHeardGoneWhenItCloses() {
        TilingDesktop desktop = withFirefox();
        long firefox = desktop.paneOfLinux(70);
        int[] closed = {0};

        desktop.closeWhereItStands(firefox, false, () -> closed[0]++);
        idle();
        assertEquals("the app is asked to close", Arrays.asList(70L), host.linux.asked);
        assertEquals("nothing gone yet", 0, closed[0]);

        desktop.linuxWindowGone(70);
        idle();

        assertNull(desktop.stack().pane(firefox));
        assertEquals("heard once it went", 1, closed[0]);
    }

    @Test public void aHomeFloatsTitlebarCloseClosesIt() {
        TilingDesktop desktop = start();
        desktop.newFloatHere();
        idle();
        assertFalse(desktop.isWorkspaceInFront());
        long home = desktop.stack().focusedPaneId();
        assertTrue("a Float on Home", desktop.stack().placeOf(home).isHome());

        desktop.onPaneButton(home, TilingTabStrip.Button.CLOSE, new android.graphics.Rect());

        assertNull("the Home float is gone", desktop.stack().pane(home));
    }

    @Test public void aHomeFloatWhoseShellRunsAProgramAsksThenLeavesNoPaneOrShell() {
        TilingDesktop desktop = start();
        // Pane 1 has a live shell; sent to Home it is a Float there.
        assertTrue(desktop.movePane(1, Place.home(0)));
        idle();
        long home = 1;
        assertTrue("a Float on Home", desktop.stack().placeOf(home).isHome());
        TerminalSession shell = host.live.get(desktop.handleOf(home));
        assertNotNull(shell);
        host.busy.add(shell);

        desktop.onPaneButton(home, TilingTabStrip.Button.CLOSE, new android.graphics.Rect());
        assertEquals("asked first", 1, host.asked.size());
        assertNotNull("nothing closes before the answer", desktop.stack().pane(home));
        host.asked.get(0).run();

        assertNull(desktop.stack().pane(home));
        assertEquals(java.util.Collections.singletonList(shell), host.killed);
        assertNull("no hosted pane is left", host.panes.hostedFloatFor(HostedOwner.workspacePane(home)));
    }

    @Test public void aHomeFloatCannotGoFullScreen() {
        // The stack refuses full screen on Home, so a full-screen Home Float cannot arise; the
        // renderer's guard on it is only a backstop.
        TilingDesktop desktop = start();
        desktop.newFloatHere();
        idle();
        assertFalse(desktop.stack().setFullScreen(desktop.stack().focusedPaneId(), true));
    }

    // --- the other kinds (#419) ---

    @Test public void aLinuxAppOpensAsAWindowAfterTheFocusedOneAndTakesTheKeyboard() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.UP);

        desktop.linuxWindowOpened(70, "firefox", "Firefox", false);
        idle();

        TilingWorkspace one = desktop.stack().workspace(1);
        long id = desktop.paneOfLinux(70);
        assertEquals("after the focused window", id, one.groups().get(1).active().id());
        assertEquals(PaneKind.LINUX_APP, desktop.frontKind());
        assertSame("its content is in its frame", ((TilingDesktopView) desktop.view()).frameOf(id),
            host.linux.views.get(70L).getParent());
        assertEquals(Long.valueOf(70), host.linux.focused);
        assertNull("the shell gave the keyboard up", host.panes.focusedHomeFloat());
    }

    @Test public void aLinuxWindowsBarWearsTheSolidRowTheHostReadsAndLetsItGo() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.linuxWindowOpened(70, "firefox", "Firefox", false);
        idle();
        TilingDesktopView.PaneFrame frame = ((TilingDesktopView) desktop.view()).frameOf(desktop.paneOfLinux(70));
        assertNotNull(frame.mTabBar);
        int tint = frame.mTabBar.barColour();
        boolean atBottom = frame.mTabBar.atBottom();

        desktop.linuxEdgeRows(70, 0xFF112233, 0xFF445566);
        rowStands();
        assertEquals("the row facing the bar", atBottom ? 0xFF445566 : 0xFF112233, frame.mTabBar.barColour());
        assertFalse("no fade", frame.mTabBar.fades());

        desktop.linuxEdgeRows(70, 0, 0);
        assertFalse("a frame without it is not worth a change", tint == frame.mTabBar.barColour());
        rowStands();
        assertEquals("the tint is back", tint, frame.mTabBar.barColour());
        assertFalse("and still straight", frame.mTabBar.fades());
    }

    /** Long enough for the row facing a bar to be taken at its word ({@link SteadyRow}); it says nothing more. */
    private static void rowStands() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(SteadyRow.RESTLESS_HOLD_MS));
    }

    @Test public void aShellBoundAfterItsBarWasSetIsWatchedForItsRow() {
        TilingDesktop desktop = start();
        idle();
        TilingDesktopView.PaneFrame frame = frame(desktop, 1);
        TerminalView terminal = host.panes.getViewForSession(host.live.get(desktop.handleOf(1)));
        assertNotNull(terminal);
        assertSame("the bar watches the terminal bound after it", terminal, frame.joinedTerminal());
        assertTrue(terminal.hasEdgeRowListener());
    }

    /** A tab switched to, or a Workspace come back to, shows a new terminal view that has drawn nothing yet. */
    @Test public void aShellNewlyShownWearsTheRowItFirstDrawsAtOnce() {
        TilingDesktop desktop = start();
        idle();
        TilingDesktopView.PaneFrame frame = frame(desktop, 1);
        TerminalView terminal = host.panes.getViewForSession(host.live.get(desktop.handleOf(1)));
        int tint = frame.mTabBar.barColour();

        drewEdgeRows(terminal, 0xFF112233);
        assertEquals("no blink of glass first", 0xFF112233, frame.mTabBar.barColour());

        drewEdgeRows(terminal, 0);
        assertEquals("one frame without it changes nothing", 0xFF112233, frame.mTabBar.barColour());
        rowStands();
        assertEquals(tint, frame.mTabBar.barColour());
    }

    /** {@code terminal} drew a frame whose top and bottom rows are {@code colour}, as its sampler tells it. */
    private static void drewEdgeRows(TerminalView terminal, int colour) {
        org.robolectric.util.ReflectionHelpers.setField(terminal, "mEdgeTopColors", new int[] {colour});
        org.robolectric.util.ReflectionHelpers.setField(terminal, "mEdgeBottomColors", new int[] {colour});
        org.robolectric.util.ReflectionHelpers.setField(terminal, "mEdgeColorsColumns", 1);
        org.robolectric.util.ReflectionHelpers.setField(terminal, "mEdgeColorsRows", 1);
        TerminalView.EdgeRowListener told =
            org.robolectric.util.ReflectionHelpers.getField(terminal, "mEdgeRowListener");
        told.onEdgeRowsChanged();
    }

    @Test public void aDetachedFrameLeavesNoListenerOnItsTerminalAndJoinsAgainOnAttach() {
        TilingDesktop desktop = start();
        idle();
        TilingDesktopView.PaneFrame frame = frame(desktop, 1);
        TerminalView terminal = host.panes.getViewForSession(host.live.get(desktop.handleOf(1)));
        assertTrue(terminal.hasEdgeRowListener());

        frame.onDetachedFromWindow();
        assertFalse("the terminal outlives the frame and keeps no listener for it", terminal.hasEdgeRowListener());
        assertNull(frame.joinedTerminal());

        frame.onAttachedToWindow();
        assertTrue("attached again, it joins again", terminal.hasEdgeRowListener());
        assertSame(terminal, frame.joinedTerminal());
    }

    @Test public void aLinuxRowToldWhileNoBarWasJoinedIsWornAtOnce() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.linuxWindowOpened(73, "firefox", "Firefox", false);
        idle();
        TilingDesktopView.PaneFrame frame = frame(desktop, desktop.paneOfLinux(73));
        frame.onDetachedFromWindow();
        desktop.linuxEdgeRows(73, 0xFF102030, 0xFF102030);
        assertEquals("the update joins the bar itself", 0xFF102030, frame.mTabBar.barColour());
    }

    @Test public void aLinuxWindowsRowToldBeforeItsFrameIsWornWhenItAppears() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.linuxEdgeRows(71, 0xFF778899, 0xFF778899);
        desktop.linuxWindowOpened(71, "firefox", "Firefox", false);
        idle();
        TilingDesktopView.PaneFrame frame = ((TilingDesktopView) desktop.view()).frameOf(desktop.paneOfLinux(71));
        assertEquals(0xFF778899, frame.mTabBar.barColour());
    }

    @Test public void aLinuxWindowGoingTakesItsRowsWithIt() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.linuxWindowOpened(72, "firefox", "Firefox", false);
        desktop.linuxEdgeRows(72, 0xFF778899, 0xFF778899);
        desktop.linuxWindowGone(72);
        desktop.linuxWindowOpened(72, "firefox", "Firefox", false);
        idle();
        TilingDesktopView.PaneFrame frame = ((TilingDesktopView) desktop.view()).frameOf(desktop.paneOfLinux(72));
        assertFalse("a new window of a reused id starts with no row", frame.mTabBar.barColour() == 0xFF778899);
    }

    @Test public void focusMovingToAShellTakesTheKeyboardFromTheLinuxApp() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.linuxWindowOpened(70, "firefox", null, false);

        desktop.run(TilingInput.Command.UP);

        assertEquals(PaneKind.SHELL, desktop.frontKind());
        assertNull(host.linux.focused);
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(1)), host.panes.focusedHomeFloat());
    }

    /** From Home a Linux app joined a new Workspace; it opens as a new window of Workspace 1 (12-14). */
    @Test public void fromHomeALinuxAppOpensAsANewWindowNotANewWorkspace() {
        TilingDesktop desktop = start();
        int workspaces = desktop.stack().workspaceCount();

        desktop.linuxWindowOpened(70, "firefox", null, false);

        assertEquals(Place.workspace(1), desktop.stack().current());
        assertEquals(workspaces, desktop.stack().workspaceCount());
        assertEquals(2, desktop.stack().workspace(1).groups().size());
        assertEquals(PaneKind.LINUX_APP, desktop.frontKind());
    }

    @Test public void fromHomeTheDisplayOpensAsANewWindowNotANewWorkspace() {
        TilingDesktop desktop = start();
        int workspaces = desktop.stack().workspaceCount();

        desktop.openDisplay();

        assertEquals(Place.workspace(1), desktop.stack().current());
        assertEquals(workspaces, desktop.stack().workspaceCount());
        assertEquals(PaneKind.DISPLAY, desktop.frontKind());
    }

    @Test public void theDisplayOpensOnceAndIsGoneToAfter() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);

        desktop.openDisplay();
        assertEquals(PaneKind.DISPLAY, desktop.frontKind());
        assertTrue(host.display.attached);
        desktop.run(TilingInput.Command.NEW_PANE);
        assertFalse(host.display.focusedNow);
        desktop.run(TilingInput.Command.LEFT);
        desktop.run(TilingInput.Command.LEFT);

        desktop.openDisplay();

        assertEquals(PaneKind.DISPLAY, desktop.frontKind());
        assertEquals("no second Display", 3, desktop.stack().workspace(1).panes().size());
    }

    /** The control bar's Mouse mode and Keyboard reach the pane in front's own content (#424). */
    @Test public void theBarsKeyboardGoesToTheFocusedPanesContent() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        assertFalse("a shell's keyboard is the launcher's", desktop.toggleFrontKeyboard());

        desktop.linuxWindowOpened(70, "firefox", null, false);
        idle();
        assertTrue(desktop.toggleFrontKeyboard());
        assertEquals(Collections.singletonList("keyboard 70"), host.linux.tools);

        desktop.openDisplay();
        idle();
        assertTrue(desktop.toggleFrontKeyboard());
        assertEquals(Collections.singletonList("keyboard 0"), host.display.tools);

        desktop.home();
        assertFalse("nothing on Home", desktop.toggleFrontKeyboard());
    }

    @Test public void theBarsMouseToolTurnsWorkspaceTrackpadModeOnAndOff() {
        TilingDesktop desktop = start();
        assertFalse("off when the launcher starts", desktop.isTrackpadOn());
        desktop.run(TilingInput.Command.DOWN);
        assertTrue("a shell's Workspace takes it too", desktop.toggleFrontMouseMode());
        assertTrue(desktop.isTrackpadOn());
        desktop.linuxWindowOpened(70, "firefox", null, false);
        idle();
        assertTrue(desktop.toggleFrontMouseMode());
        assertFalse(desktop.isTrackpadOn());
        assertTrue("no window's own mouse mode is asked", host.linux.tools.isEmpty());
        desktop.toggleFrontMouseMode();
        desktop.home();
        assertFalse("nothing changes on Home", desktop.toggleFrontMouseMode());
        assertTrue("set aside on Home, still on", desktop.isTrackpadOn());
    }

    @Test public void escTwiceLeavesWorkspaceTrackpadModeAndASingleEscGoesOn() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.toggleFrontMouseMode();
        assertFalse(desktop.onTrackpadKey(esc(android.view.KeyEvent.ACTION_DOWN, 1000L)));
        assertFalse(desktop.onTrackpadKey(esc(android.view.KeyEvent.ACTION_UP, 1010L)));
        assertTrue(desktop.onTrackpadKey(esc(android.view.KeyEvent.ACTION_DOWN, 1200L)));
        assertTrue("its release is taken too", desktop.onTrackpadKey(esc(android.view.KeyEvent.ACTION_UP, 1210L)));
        assertFalse(desktop.isTrackpadOn());
        assertFalse("off, Esc is the app's", desktop.onTrackpadKey(esc(android.view.KeyEvent.ACTION_DOWN, 1300L)));
    }

    private static android.view.KeyEvent esc(int action, long time) {
        return new android.view.KeyEvent(time, time, action, android.view.KeyEvent.KEYCODE_ESCAPE, 0);
    }

    @Test public void closingTheDisplayClosesItsPaneAndParksItsView() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.openDisplay();

        desktop.run(TilingInput.Command.CLOSE);

        assertNull(desktop.stack().firstOfKind(PaneKind.DISPLAY));
        assertFalse(host.display.attached);
        assertEquals(PaneKind.SHELL, desktop.frontKind());
    }

    @Test public void closingALinuxWindowAsksTheAppAndClosesWhenItsPaneGoes() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.linuxWindowOpened(70, "firefox", null, false);
        long id = desktop.paneOfLinux(70);

        desktop.run(TilingInput.Command.CLOSE);
        assertEquals(java.util.Collections.singletonList(70L), host.linux.asked);
        assertNotNull("it waits for the app", desktop.stack().pane(id));

        desktop.linuxWindowGone(70);
        assertNull(desktop.stack().pane(id));
        assertNull(host.linux.views.get(70L).getParent());
    }

    @Test public void aParkedLinuxWindowDropsItsViewAndComesBackWhenLive() throws Exception {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.linuxWindowOpened(70, "firefox", null, false);
        desktop.run(TilingInput.Command.NEW_PANE);
        startWorkspace(desktop);
        startWorkspace(desktop);
        startWorkspace(desktop);
        idle();
        assertEquals(Place.workspace(4), desktop.stack().current());
        // Three places down, after the dwell (live pane residency: two away is the band).
        pastTheDwell();
        assertNull("three places down: parked", host.linux.views.get(70L).getParent());

        desktop.run(TilingInput.Command.UP);
        desktop.run(TilingInput.Command.UP);
        idle();

        assertNotNull(host.linux.views.get(70L).getParent());
    }

    @Test public void afterARestartRunningLinuxAppsSlotBackAndGoneOnesClose() {
        TilingDesktop first = start();
        first.run(TilingInput.Command.DOWN);
        first.linuxWindowOpened(70, "firefox", null, false);
        first.linuxWindowOpened(71, "gimp", null, false);
        first.run(TilingInput.Command.NEW_PANE);
        long firefox = first.paneOfLinux(70);
        long gimp = first.paneOfLinux(71);
        first.onPause();
        restartActivity(first);
        host.linux = new FakeContent();

        TilingDesktop second = start();
        assertNull("waiting for the replay", host.linux.views.get(70L));
        second.linuxWindowOpened(70, "firefox", null, true);
        second.linuxReplayEnded();
        idle();

        assertEquals(firefox, second.paneOfLinux(70));
        assertNull("gimp ended while the launcher was away", second.stack().pane(gimp));
        assertSame(((TilingDesktopView) second.view()).frameOf(firefox), host.linux.views.get(70L).getParent());
        assertEquals("the place in front stays", Place.workspace(1), second.stack().current());
    }

    @Test public void moveWorkspaceRebindsLiveTilesToDestinationFrames() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.linuxWindowOpened(70, "firefox", null, false);
        long one = desktop.paneOfLinux(70);
        startWorkspace(desktop);
        desktop.linuxWindowOpened(71, "gimp", null, false);
        long two = desktop.paneOfLinux(71);
        idle();
        assertEquals(Place.workspace(2), desktop.stack().current());

        assertTrue(desktop.moveWorkspace(1, 2));
        idle();

        TilingDesktopView view = (TilingDesktopView) desktop.view();
        assertSame("the window now on 1 sits on page 1", view.pageAt(1).mFrames.get(two), frame(desktop, two));
        assertSame("the window now on 2 sits on page 2", view.pageAt(2).mFrames.get(one), frame(desktop, one));
        // The frames of each pane's own page, not whichever page a global lookup meets first.
        assertSame(view.pageAt(2).mFrames.get(one), host.linux.views.get(70L).getParent());
        assertSame(view.pageAt(1).mFrames.get(two), host.linux.views.get(71L).getParent());
        assertNull("the old page let go of the window", view.pageAt(1).mFrames.get(one));
        assertNull("the old page let go of the window", view.pageAt(2).mFrames.get(two));
        assertNotNull(frame(desktop, one).getParent());
        assertNotNull(frame(desktop, two).getParent());
    }

    /** What ran on the Workspace above ends: the one in front has another number, and nothing of it moves. */
    @Test public void aWorkspaceThatClosesAboveMovesNothingOfTheOneInFront() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        long above = desktop.stack().focusedPaneId();
        startWorkspace(desktop);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        animatorScale(1f);
        TilingDesktopView view = view(desktop);
        long pane = desktop.stack().focusedPaneId();
        TilingDesktopView.PaneFrame frame = frame(desktop, pane);
        TilingDesktopView.Page page = view.pageAt(2);
        List<String> told = new ArrayList<>();
        desktop.setStackWatcher(new TilingDesktop.StackWatcher() {
            @Override public void moveStack(float position, @NonNull com.termux.app.tiling.StackStep step, int first, int last) {
                told.add("moved " + position + " shows " + desktop.columnAt(desktop.stack().current().workspaceNumber()));
            }

            @Override public void renumberStack(float position, @NonNull com.termux.app.tiling.StackStep step, int first, int last) {
                told.add("is now " + position + " shows " + desktop.columnAt(desktop.stack().current().workspaceNumber()));
            }
        });
        told.clear();

        assertTrue(desktop.closeShellPaneNow(above));

        assertEquals(Place.workspace(1), desktop.stack().current());
        assertEquals(1f, view.position(), 0f);
        assertSame(page, view.pageAt(1));
        assertSame(frame, frame(desktop, pane));
        assertEquals(0f, page.getTranslationY(), 0f);
        assertEquals(View.VISIBLE, page.getVisibility());
        assertEquals("first the number, and nothing slides", "is now 1.0 shows 1.0", told.get(0));
        idle();
        for (String each : told) assertTrue(told.toString(), each.endsWith(" 1.0 shows 1.0"));
        assertEquals(0f, page.getTranslationY(), 0f);
    }

    /** The one window of a Workspace goes to the one below: it stays on the screen and gives the other its room. */
    @Test public void aLastWindowThatMovesBelowStaysInSight() {
        theLastWindowMovesBelow(false);
    }

    @Test public void aLastFloatThatMovesBelowStaysInSight() {
        theLastWindowMovesBelow(true);
    }

    private void theLastWindowMovesBelow(boolean floats) {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        startWorkspace(desktop);
        long below = desktop.stack().focusedPaneId();
        desktop.goTo(Place.workspace(1));
        if (floats) desktop.run(TilingInput.Command.FLOAT);
        idle();
        animatorScale(1f);
        long pane = desktop.stack().focusedPaneId();
        assertEquals(floats, desktop.stack().pane(pane).isFloat());
        TilingDesktopView.PaneFrame frame = view(desktop).frameOf(pane);
        int[] left = {0};
        frame.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { }
            @Override public void onViewDetachedFromWindow(View v) { left[0]++; }
        });

        assertTrue(desktop.onTool("pane.move_down"));

        assertEquals(Place.workspace(1), desktop.stack().current());
        assertEquals(Place.workspace(1), desktop.stack().placeOf(below));
        assertSame(frame, view(desktop).frameOf(pane));
        assertEquals("it never left the screen", 0, left[0]);
        assertTrue("and is in sight", frame.getGlobalVisibleRect(new android.graphics.Rect()));
        idle();
        assertEquals("nor after", 0, left[0]);
        assertSame(frame, view(desktop).frameOf(pane));
        assertTrue(view(desktop).pageAt(1).holds(pane));
        assertTrue(view(desktop).pageAt(1).holds(below));
    }

    /** On the way to a Workspace as one above closes: the slide goes on from where it is. */
    @Test public void aSlideGoesOnAsAWorkspaceAboveCloses() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        long above = desktop.stack().focusedPaneId();
        startWorkspace(desktop);
        startWorkspace(desktop);
        idle();
        TilingDesktopView view = view(desktop);
        animatorScale(1f);
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16L));
        try {
            assertTrue(desktop.goTo(Place.workspace(2)));
            for (int i = 0; i < 100 && view.position() == 3f; i++)
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32L));
            float at = view.position();
            assertTrue("on its way at " + at, at > 2f && at < 3f);

            assertTrue(desktop.closeShellPaneNow(above));

            assertEquals(Place.workspace(1), desktop.stack().current());
            assertEquals("nothing jumps", at - 1f, view.position(), 1e-4f);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32L));
            assertTrue("it goes on from " + at + " to " + view.position(), view.position() < at - 1f && view.position() > 1f);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2L));
        } finally {
            org.robolectric.shadows.ShadowChoreographer.setPaused(false);
            animatorScale(0f);
        }
        assertEquals(1f, view.position(), 0f);
        assertEquals(View.VISIBLE, view.pageAt(1).getVisibility());
    }

    /** A pane is held over a place as a Workspace above closes: the place stays shown, and the pane lands there. */
    @Test public void aCarryKeepsItsLandingPlaceAsAWorkspaceAboveCloses() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        long above = desktop.stack().focusedPaneId();
        startWorkspace(desktop);
        long target = desktop.stack().focusedPaneId();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        long carried = desktop.stack().focusedPaneId();
        float[] from = centreOf(frame(desktop, carried));
        float[] to = centreOf(frame(desktop, target));
        desktop.toggleNavigation();
        idle();
        animatorScale(1f);
        long now = android.os.SystemClock.uptimeMillis();
        touch(android.view.MotionEvent.ACTION_DOWN, now, now, from[0], from[1]);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 50L));
        long later = android.os.SystemClock.uptimeMillis();
        touch(android.view.MotionEvent.ACTION_MOVE, now, later, to[0], to[1]);
        idle();
        assertEquals((Long) carried, (Long) fieldOf(view(desktop), "mCarried"));
        assertEquals(2, landing(desktop).level());

        assertTrue(desktop.closeShellPaneNow(above));

        assertEquals("the frame stays on its page", 1, landing(desktop).level());
        assertTrue(landing(desktop).drawing());
        idle();
        assertEquals("planned by the new number", 1,
            ((com.termux.app.tiling.LandingPlan.Landing) fieldOf(view(desktop), "mLandingPlan")).page);
        touch(android.view.MotionEvent.ACTION_UP, now, later + 32, to[0], to[1]);
        assertEquals(1, slides(desktop).size());
        assertSame(view(desktop).pageAt(1), slides(desktop).get(0).page);
        idle();
        assertEquals(Place.workspace(1), desktop.stack().placeOf(carried));
    }

    @Test public void goToHomeAndGoToTerminalMoveBetweenHomeAndTheLastWorkspace() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        startWorkspace(desktop);
        startWorkspace(desktop);
        desktop.goTo(Place.workspace(2));
        idle();

        assertTrue(desktop.goToNamed("widgets"));
        idle();
        assertTrue(desktop.stack().current().isHome());

        assertTrue(desktop.goToNamed("terminal"));
        idle();
        assertEquals("the one last in front, not the first", Place.workspace(2), desktop.stack().current());

        assertTrue("already there", desktop.goToNamed("terminal"));
        assertEquals(Place.workspace(2), desktop.stack().current());
        assertFalse("the wall answers these", desktop.goToNamed("left"));
    }

    @Test public void goToTerminalReturnsToTheWorkspaceARestartOpenedOn() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        startWorkspace(desktop);
        idle();
        assertEquals(Place.workspace(2), desktop.stack().current());
        restartActivity(desktop);
        desktop = start();
        assertEquals(Place.workspace(2), desktop.stack().current());

        assertTrue(desktop.goToNamed("widgets"));
        assertTrue(desktop.goToNamed("terminal"));
        idle();
        assertEquals(Place.workspace(2), desktop.stack().current());
    }

    @Test public void goToTerminalNeverLandsOnTheDisplayPlace() {
        TilingDesktop desktop = startWithTheDisplayPlaceInFront();
        int panes = desktop.panes().size();
        assertTrue(desktop.goToNamed("terminal"));
        idle();
        assertFalse(desktop.stack().current().isHome());
        assertFalse(desktop.stack().isDisplayPlace(desktop.stack().current().workspaceNumber()));
        assertEquals("nothing was opened", panes, desktop.panes().size());
    }

    @Test public void goToTerminalFromTheDisplayPlaceReturnsToTheWorkspaceBeforeIt() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        startWorkspace(desktop);
        idle();
        assertEquals(Place.workspace(2), desktop.stack().current());
        assertTrue(desktop.addDisplayPlace(3) > 0);
        assertTrue(desktop.goToDisplay());
        idle();

        assertTrue(desktop.goToNamed("terminal"));
        idle();
        assertEquals(Place.workspace(2), desktop.stack().current());
    }

    /** A search ends once its shell is not in front ({@code TermuxActivity#endFindOutOfSight}). */
    @Test public void aShellIsInFrontInItsOwnWindowOnly() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TerminalSession first = desktop.paneShell(desktop.frontFocusedPaneId());
        assertTrue(desktop.shellInFront(first));
        desktop.split();
        idle();
        assertTrue("beside the pane with the keys", desktop.shellInFront(first));

        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        TerminalSession other = desktop.paneShell(desktop.frontFocusedPaneId());
        assertFalse("another window", desktop.shellInFront(first));
        assertTrue(desktop.shellInFront(other));

        desktop.run(TilingInput.Command.FLOAT);
        idle();
        assertTrue("a Float over the window", desktop.shellInFront(other));
        desktop.goTo(Place.home(0));
        idle();
        assertFalse("Home", desktop.shellInFront(first));
        assertFalse("Home", desktop.shellInFront(other));
    }

    @Test public void aShellUnderAnotherPanesFoldIsNotInFront() {
        TilingDesktop desktop = twoRows();
        TerminalSession second = desktop.paneShell(2);
        assertTrue(desktop.shellInFront(second));
        desktop.focusPane(1);
        idle();
        assertTrue("side by side both show", desktop.shellInFront(second));
        desktop.setPaneLook(foldingLook());
        idle();
        assertFalse("folded", desktop.frontFoldTabs().isEmpty());
        assertFalse(desktop.shellInFront(second));
        assertTrue(desktop.shellInFront(desktop.paneShell(1)));
    }

    @Test public void goToShellGoesToItsOwnPaneNotTheLastWorkspace() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TerminalSession first = desktop.paneShell(desktop.frontFocusedPaneId());
        startWorkspace(desktop);
        idle();
        desktop.goTo(Place.home(0));
        idle();

        assertTrue(desktop.goToShell(first));
        idle();
        assertEquals(Place.workspace(1), desktop.stack().current());
    }

    /** The Assistant's page stands beside Home: a command it types goes where the user worked, not to the first terminal. */
    @Test public void thePaneWorkedInLastIsKnownFromHome() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        TilingDesktop desktop = start();
        // A Float of Home that keeps its focus there while the user works elsewhere.
        desktop.newFloatHere();
        idle();
        long onHome = desktop.stack().focusedPaneId();
        assertTrue(desktop.stack().placeOf(onHome).isHome());
        assertEquals(onHome, desktop.lastFocusedPaneId());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.frontFocusedPaneId();
        startWorkspace(desktop);
        idle();
        long second = desktop.frontFocusedPaneId();
        assertEquals(second, desktop.lastFocusedPaneId());
        assertEquals(desktop.paneShell(second), firstOffered(desktop));
        desktop.goTo(Place.home(0));
        idle();
        assertEquals("from the Workspace left last", second, desktop.lastFocusedPaneId());
        assertEquals(desktop.paneShell(second), firstOffered(desktop));
        assertTrue(desktop.focusPane(first));
        desktop.goTo(Place.home(0));
        idle();
        assertEquals(first, desktop.lastFocusedPaneId());
        assertEquals(desktop.paneShell(first), firstOffered(desktop));
        assertTrue(desktop.focusPane(onHome));
        idle();
        assertEquals("the Float, used since", onHome, desktop.lastFocusedPaneId());
        assertEquals(desktop.paneShell(onHome), firstOffered(desktop));
        assertTrue(desktop.focusPane(second));
        desktop.goTo(Place.home(0));
        idle();
        assertEquals("the Workspace again", second, desktop.lastFocusedPaneId());
        assertTrue(desktop.focusPane(first));
        assertTrue(desktop.focusPane(onHome));
        idle();
        assertEquals("the Float, straight from a Workspace", onHome, desktop.lastFocusedPaneId());
    }

    /** The first of the terminals the Assistant is told of: the one its commands are typed in. */
    private static TerminalSession firstOffered(TilingDesktop desktop) {
        com.termux.app.assistant.AssistantShellRoom.Host room = (com.termux.app.assistant.AssistantShellRoom.Host)
            java.lang.reflect.Proxy.newProxyInstance(TilingDesktopTest.class.getClassLoader(),
                new Class<?>[]{com.termux.app.assistant.AssistantShellRoom.Host.class},
                (proxy, method, args) -> method.getName().equals("desktop") ? desktop : null);
        return new com.termux.app.assistant.AssistantShellRoom(null, room).openTerminals().get(0).shell;
    }

    @Test public void moveWorkspaceFromHomeKeepsTheRememberedWorkspace() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        startWorkspace(desktop);
        startWorkspace(desktop);
        idle();
        assertEquals(Place.workspace(3), desktop.stack().current());
        long remembered = desktop.frontFocusedPaneId();
        desktop.goTo(Place.home(0));
        idle();
        assertEquals(3, desktop.lastWorkspace());

        assertTrue(desktop.moveWorkspace(3, 1));

        assertEquals("the remembered Workspace keeps its identity, not its number", 1, desktop.lastWorkspace());
        boolean found = false;
        for (com.termux.app.tiling.TilingPane pane : desktop.stack().workspace(1).panes()) {
            found |= pane.id() == remembered;
        }
        assertTrue("the Workspace it was in now stands first", found);
    }

    // ---- saved Workspaces (#431) ------------------------------------------------------------------

    @Test public void aSavedWorkspaceLoadsAsANewOneWithItsShellsInTheirDirectories() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.frontFocusedPaneId();
        desktop.stack().setWorkingDirectory(first, "/proj");
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        long second = desktop.frontFocusedPaneId();
        desktop.stack().setWorkingDirectory(second, "/proj/sub");

        SavedWorkspace saved = desktop.frontAsSaved();
        assertNotNull(saved);
        assertEquals(2, saved.paneCount());
        assertTrue(desktop.nameWorkspaceOf(first, "dev", saved.id()));
        assertTrue(desktop.holdsSaved(saved, "dev"));
        host.cwds.clear();

        assertTrue(desktop.loadSaved(saved, "dev copy", true));
        idle();

        assertEquals(Place.workspace(2), desktop.stack().current());
        TilingWorkspace loaded = desktop.stack().workspace(2);
        assertEquals("dev copy", loaded.name());
        assertEquals(2, loaded.panes().size());
        assertTrue(desktop.stack().workspace(3).isEmpty());
        assertTrue("its shells start in their directories as they are drawn",
            host.cwds.containsAll(Arrays.asList("/proj", "/proj/sub")));
        assertEquals("Workspace 1 is untouched", 2, desktop.stack().workspace(1).panes().size());
    }

    @Test public void homeAndAnEmptyWorkspaceHaveNothingToSave() {
        TilingDesktop desktop = start();
        assertNull(desktop.frontAsSaved());
        desktop.goTo(Place.workspace(2));
        assertNull(desktop.frontAsSaved());
    }

    @Test public void aLoadAskedForQuietlyKeepsThePlaceInFront() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        SavedWorkspace saved = desktop.frontAsSaved();
        desktop.run(TilingInput.Command.UP);
        idle();

        assertTrue(desktop.loadSaved(saved, "dev", false));
        idle();

        assertEquals(Place.home(0), desktop.stack().current());
        assertEquals("dev", desktop.stack().workspace(2).name());
    }

    @Test public void aLoadedLinuxAppIsLaunchedAgainAndItsPaneGoesBackInPlace() {
        TilingDesktop desktop = start();
        long waiting = loadWebWorkspace(desktop);
        int panes = desktop.stack().workspace(2).panes().size();

        host.saved.answer.launched(waiting, "firefox.desktop");
        host.saved.keys.put(90L, "firefox.desktop");
        host.saved.started.add(90L);
        desktop.linuxWindowOpened(90, "firefox", "Firefox", false);
        idle();

        assertEquals(waiting, desktop.paneOfLinux(90));
        assertEquals("no new window", panes, desktop.stack().workspace(2).panes().size());
        assertSame(((TilingDesktopView) desktop.view()).frameOf(waiting), host.linux.views.get(90L).getParent());
    }

    @Test public void aPaneTheUserOpensIsNeverClaimedByAWaitingTile() {
        TilingDesktop desktop = start();
        long waiting = loadWebWorkspace(desktop);
        host.saved.answer.launched(waiting, "firefox.desktop");
        host.saved.keys.put(95L, "firefox.desktop");

        desktop.linuxWindowOpened(95, "firefox", "Firefox", false);
        idle();

        long opened = desktop.paneOfLinux(95);
        assertTrue(opened != TilingStack.NO_PANE);
        assertTrue("a window of its own", opened != waiting);
        assertNotNull("the tile still waits for its own app", desktop.stack().pane(waiting));
        assertEquals(desktop.stack().placeOf(opened), desktop.stack().current());
    }

    @Test public void aLinuxAppThatIsNotFoundClosesItsTileAtOnce() {
        TilingDesktop desktop = start();
        long waiting = loadWebWorkspace(desktop);

        host.saved.answer.notFound(waiting);
        idle();

        assertNull(desktop.stack().pane(waiting));
        assertEquals(1, desktop.stack().workspace(2).panes().size());
        assertEquals(PaneKind.SHELL, desktop.stack().workspace(2).panes().get(0).kind());
    }

    @Test public void aLinuxAppThatNeverOpensClosesItsPaneAtTheBackstop() {
        TilingDesktop desktop = start();
        long waiting = loadWebWorkspace(desktop);

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(TilingDesktop.LINUX_RELAUNCH_BACKSTOP_MS + 1));

        assertNull(desktop.stack().pane(waiting));
        desktop.linuxWindowOpened(91, "firefox", null, false);
        assertTrue("a late window is a new one", desktop.paneOfLinux(91) != TilingStack.NO_PANE);
    }

    @Test public void aTileStillWaitingKeepsWaitingThroughARecreate() {
        TilingDesktop first = start();
        long waiting = loadWebWorkspace(first);
        first.onPause();
        restartActivity(first);

        TilingDesktop second = start();
        second.linuxReplayEnded();
        idle();
        assertNotNull("not closed as gone by the replay", second.stack().pane(waiting));

        host.saved.answer.launched(waiting, "firefox.desktop");
        host.saved.keys.put(90L, "firefox.desktop");
        host.saved.started.add(90L);
        second.linuxWindowOpened(90, "firefox", null, false);
        idle();

        assertEquals("the answer reached the desktop alive now", waiting, second.paneOfLinux(90));
    }

    @Test public void renamingASavedWorkspaceRenamesItsWorkspaceAndItIsKnownByItsId() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.frontFocusedPaneId();
        SavedWorkspace saved = desktop.frontAsSaved();
        SavedWorkspace other = desktop.frontAsSaved();
        assertFalse(desktop.holdsSaved(saved, "dev"));

        assertTrue(desktop.nameWorkspaceOf(first, "dev", saved.id()));
        assertTrue(desktop.holdsSaved(saved, "dev"));
        assertFalse("the same name is not the same save", desktop.holdsSaved(other, "dev"));

        desktop.savedRenamed(saved.id(), "dev", "work");
        assertEquals("work", desktop.stack().workspace(1).name());
        assertTrue(desktop.holdsSaved(saved, "work"));
        desktop.stack().renameWorkspace(1, "mine");
        desktop.savedRenamed(saved.id(), "work", "other");
        assertEquals("a name the user gave stays", "mine", desktop.stack().workspace(1).name());
    }

    @Test public void openAtStartLoadsOnceOntoTheDesktopAliveWhenTheFilesAreRead() {
        SavedWorkspaceStore files = new SavedWorkspaceStore(new File(folder.getRoot(), "saved"));
        TilingDesktop first = start();
        first.run(TilingInput.Command.DOWN);
        idle();
        files.save("dev", first.frontAsSaved().withOpenAtStart(true), false);
        List<Runnable> queued = new ArrayList<>();
        SavedWorkspaces.forgetProcessState();
        SavedWorkspaces firstSaved = new SavedWorkspaces(activity, first, files, () -> { }, queued::add, Runnable::run);
        firstSaved.openAtStart(first.startedCold());
        // The activity is recreated before the files are read.
        first.onPause();
        restartActivity(first);
        firstSaved.release();
        TilingDesktop second = start();
        assertFalse(second.startedCold());
        SavedWorkspaces secondSaved = new SavedWorkspaces(activity, second, files, () -> { }, queued::add, Runnable::run);
        secondSaved.openAtStart(second.startedCold());

        for (Runnable task : new ArrayList<>(queued)) task.run();
        idle();

        int dev = 0;
        for (int n = 1; n <= second.stack().workspaceCount(); n++) {
            if ("dev".equals(second.stack().workspace(n).name())) dev++;
        }
        assertEquals(1, dev);
        secondSaved.openAtStart(false);
        assertEquals("once per process", 2, queued.size());
        SavedWorkspaces.forgetProcessState();
    }

    /** Workspace 1 with its terminal and a Linux app, saved and loaded as Workspace 2; its Linux tile's id. */
    private long loadWebWorkspace(@NonNull TilingDesktop desktop) {
        desktop.run(TilingInput.Command.DOWN);
        desktop.linuxWindowOpened(70, "firefox", "Firefox", false);
        idle();
        host.saved.keys.put(70L, "firefox.desktop");
        SavedWorkspace saved = desktop.frontAsSaved();
        assertTrue(desktop.loadSaved(saved, "web", true));
        idle();
        long waiting = desktop.stack().workspace(2).panes().get(1).id();
        assertEquals(PaneKind.LINUX_APP, desktop.stack().pane(waiting).kind());
        assertEquals(Collections.singletonList(waiting + " firefox.desktop firefox"), host.saved.relaunched);
        return waiting;
    }

    /** The user went Home as both start: the saved one fills its tile, the other says it is open, and Home stays. */
    @Test public void appsOpenedAsideStayOutOfSightWhileASavedOneIsAwaited() {
        TilingDesktop desktop = start();
        long waiting = loadWebWorkspace(desktop);
        assertTrue(desktop.goTo(Place.home(0)));
        List<String> told = new ArrayList<>();

        desktop.linuxWindowOpenedAside(80L, "gimp", "GIMP", () -> told.add("gimp"));
        idle();
        assertEquals(Collections.singletonList("gimp"), told);
        assertNotEquals("the saved tile is not GIMP's", waiting, desktop.paneOfLinux(80L));
        assertNotNull(desktop.stack().pane(desktop.paneOfLinux(80L)));

        host.saved.keys.put(90L, "firefox.desktop");
        host.saved.started.add(90L);
        desktop.linuxWindowOpenedAside(90L, "firefox", "Firefox", () -> told.add("firefox"));
        idle();
        assertEquals(waiting, desktop.paneOfLinux(90L));
        assertEquals("a saved Workspace fills unannounced", Collections.singletonList("gimp"), told);
        assertEquals(Place.home(0), desktop.stack().current());
    }

    @Test public void onlyANewProcessIsAColdStart() {
        TilingDesktop first = start();
        assertTrue(first.startedCold());
        first.onPause();
        restartActivity(first);

        TilingDesktop second = start();

        assertFalse("an activity recreated in the same process", second.startedCold());
    }

    @Test public void aReplayedAppNoSavedPaneTakesJoinsWithoutMovingThePlace() {
        TilingDesktop desktop = start();
        desktop.linuxWindowOpened(80, "foot", null, true);
        desktop.linuxReplayEnded();

        assertEquals(Place.home(0), desktop.stack().current());
        assertNotNull(desktop.stack().pane(desktop.paneOfLinux(80)));
    }

    @Test public void theHostStoppingClosesItsPanesButNotTheWaitingOnes() {
        TilingDesktop first = start();
        first.run(TilingInput.Command.DOWN);
        first.linuxWindowOpened(70, "firefox", null, false);
        long firefox = first.paneOfLinux(70);
        first.onPause();
        restartActivity(first);

        TilingDesktop second = start();
        second.linuxWindowsGone();
        assertNotNull("still waiting", second.stack().pane(firefox));
        second.linuxWindowOpened(70, "firefox", null, true);
        second.linuxReplayEnded();
        second.linuxWindowsGone();

        assertNull(second.stack().pane(firefox));
    }

    @Test public void aTouchOnAWindowsBodyGoesToItsContent() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.linuxWindowOpened(70, "firefox", null, false);
        idle();
        View content = host.linux.views.get(70L);
        final int[] touches = {0};
        content.setOnTouchListener((v, e) -> {
            touches[0]++;
            return true;
        });
        int[] at = new int[2];
        int[] origin = new int[2];
        content.getLocationInWindow(at);
        root.getLocationInWindow(origin);
        assertTrue("laid out", content.getWidth() > 0);
        float x = at[0] - origin[0] + content.getWidth() / 2f;
        float y = at[1] - origin[1] + content.getHeight() / 2f;
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        android.view.MotionEvent move = android.view.MotionEvent.obtain(now, now + 16,
            android.view.MotionEvent.ACTION_MOVE, x - 300, y, 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 32,
            android.view.MotionEvent.ACTION_UP, x - 300, y, 0);
        root.dispatchTouchEvent(down);
        root.dispatchTouchEvent(move);
        root.dispatchTouchEvent(up);

        assertEquals("down, move and up all reach the app", 3, touches[0]);
        assertEquals("nothing changes place", desktop.paneOfLinux(70), desktop.stack().focusedPaneId());
        assertEquals(Place.workspace(1), desktop.stack().current());
    }

    // --- review fixes (#419) ---

    @Test public void aWaitingLinuxWindowClosesAtOnce() {
        TilingDesktop first = start();
        first.run(TilingInput.Command.DOWN);
        first.linuxWindowOpened(70, "firefox", null, false);
        long firefox = first.paneOfLinux(70);
        first.onPause();
        restartActivity(first);

        TilingDesktop second = start();
        assertEquals(firefox, second.stack().focusedPaneId());
        second.run(TilingInput.Command.CLOSE);

        assertNull("nothing to ask: it closes", second.stack().pane(firefox));
        assertTrue(host.linux.asked.isEmpty());
    }

    @Test public void anAppIdAndNameLearntLaterAreSavedWithThePane() {
        TilingDesktop first = start();
        first.run(TilingInput.Command.DOWN);
        first.linuxWindowOpened(70, "", "Linux app", false);
        long id = first.paneOfLinux(70);

        first.linuxWindowChanged(70, "org.gnome.Nautilus", "Files");
        first.onPause();
        restartActivity(first);
        TilingDesktop second = start();

        assertEquals("org.gnome.Nautilus", second.stack().pane(id).appId());
        assertEquals("Files", second.stack().pane(id).name());
        second.linuxWindowOpened(91, "org.gnome.Nautilus", null, true);
        second.linuxReplayEnded();
        assertEquals("matched by the app id it learnt", id, second.paneOfLinux(91));
    }

    /** The Dock's marks wear both: no one else tells it (#564). */
    @Test public void aLinuxAppsNameAndIconAreToldToWhoeverReadsTheFront() {
        TilingDesktop desktop = start();
        List<String> told = new ArrayList<>();
        desktop.setFrontListener(new TilingDesktop.FrontListener() {
            @Override public void onFrontChanged() { told.add("front"); }
            @Override public void paneIconsChanged() { told.add("icons"); }
        });

        desktop.linuxAppsChanged();

        assertEquals(Arrays.asList("front", "icons"), told);
    }

    @Test public void savedLinuxWindowsStopWaitingWhenNoReplayComes() {
        TilingDesktop first = start();
        first.run(TilingInput.Command.DOWN);
        first.linuxWindowOpened(70, "firefox", null, false);
        long firefox = first.paneOfLinux(70);
        first.onPause();
        restartActivity(first);

        TilingDesktop second = start();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(TilingDesktop.LINUX_REPLAY_BACKSTOP_MS - 100));
        assertNotNull("still waiting", second.stack().pane(firefox));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200));

        assertNull("the backstop closed it", second.stack().pane(firefox));
        second.linuxWindowOpened(70, "firefox", null, true);
        assertTrue("a late replay opens it as a new window",
            second.paneOfLinux(70) != TilingStack.NO_PANE);
    }

    @Test public void aPressOnAWindowsOuterPixelReachesItAndTheEdgesStripHolds() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.linuxWindowOpened(70, "firefox", null, false);
        idle();
        View content = host.linux.views.get(70L);
        final int[] touches = {0};
        content.setOnTouchListener((v, e) -> {
            touches[0]++;
            return true;
        });
        int[] at = new int[2];
        int[] origin = new int[2];
        content.getLocationInWindow(at);
        root.getLocationInWindow(origin);
        // The pane's top is its titlebar's; the app stands under the bar.
        View pane = content;
        while (!(pane instanceof TilingDesktopView.PaneFrame)) pane = (View) pane.getParent();
        float top = inRoot(pane)[1];
        float bottom = at[1] - origin[1] + content.getHeight();
        float x = at[0] - origin[0] + content.getWidth() / 2f;

        // The edge above it (the window's two rows) takes a 24 dp strip, reaching over the pane's top.
        float strip = TilingInput.GAP_STRIP_DP * activity.getResources().getDisplayMetrics().density;
        tap(x, bottom - 0.5f);
        tap(x, top + strip);
        assertEquals("the outer pixel and the body past the edge's strip reach the app", 4, touches[0]);

        tap(x, top + 0.5f);
        tap(x, bottom + 1f);
        assertEquals("the edge's strip and the air below it are the desktop's", 4, touches[0]);
    }

    // --- navigation mode (#433) ---

    @Test public void inNavigationModePanesTakeNoTouchAndATapFocusesAndLeaves() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.linuxWindowOpened(70, "firefox", null, false);
        idle();
        View content = host.linux.views.get(70L);
        final int[] touches = {0};
        content.setOnTouchListener((v, e) -> {
            touches[0]++;
            return true;
        });
        float[] at = centreOf(content);

        desktop.toggleNavigation();
        idle();
        assertTrue(desktop.isNavigating());
        tap(at[0], at[1]);
        idle();

        assertEquals("the app got nothing", 0, touches[0]);
        assertFalse("the tap left the mode", desktop.isNavigating());
        assertEquals(desktop.paneOfLinux(70), desktop.frontFocusedPaneId());
        tap(at[0], at[1]);
        assertEquals("out of the mode the app has its touches again", 2, touches[0]);
    }

    /** Round 3: the mode shows on the panes (dimmed, white rims), not as a scrim over the screen. */
    @Test public void navigationModeDressesEveryPaneAndTakesItOffAgain() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        Fade look = (Fade) fieldOf(view(desktop), "mModeLook");

        desktop.toggleNavigation();
        idleFade();
        assertEquals(1f, look.now(), 0f);

        desktop.toggleNavigation();
        idleFade();
        assertEquals(0f, look.now(), 0f);
    }

    private static void idleFade() {
        Shadows.shadowOf(Looper.getMainLooper())
            .idleFor(java.time.Duration.ofMillis(StackMotion.FADE_MS + 40L));
    }

    /** Picked up, a pane goes faint and its landing frame comes in over a few frames, not in one. */
    @Test public void aPickUpFadesInAndALetGoFadesOut() {
        float[] at = new float[3];
        TilingDesktop desktop = tearTab(2, false, at);
        TilingDesktopView.PaneFrame held = frame(desktop, 2);
        Fade seen = (Fade) fieldOf(landing(desktop), "mSeen");
        assertTrue("still clear as it is picked up: " + held.getAlpha(), held.getAlpha() > 0.9f);
        assertTrue("the landing frame is only coming in: " + seen.now(), seen.now() < 0.2f);
        idleFade();
        assertEquals(TilingDesktopView.CARRIED_ALPHA, held.getAlpha(), 0.01f);
        assertEquals(1f, seen.now(), 0f);
        long t0 = (long) at[2];
        touch(android.view.MotionEvent.ACTION_CANCEL, t0, t0 + 400, at[0] + 40f, at[1] + 200f);
        assertTrue("the landing frame fades from where it stood: " + seen.now(), seen.now() > 0.8f);
        assertTrue(landing(desktop).drawing());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(StackMotion.MOVE_MS * 2));
        assertFalse(landing(desktop).drawing());
        assertEquals(1f, held.getAlpha(), 0.01f);
    }

    /**
     * The developer, 11-28: in navigation mode the panes wore a blur no look draws. The pages and
     * strips move panes by a transform alone, and the Panes glass reads where its pane
     * stands only as the pane is drawn. At the glass commit ({@code aimGlass}, which the glass
     * service runs each drawn frame) every pane that moved is drawn again, after a slide and after
     * its settle alike; one that did not move is not.
     */
    @Test public void thePanesGlassIsAimedWhereThePaneIsAfterASlideAndItsSettle() {
        TilingDesktop desktop = start();
        final Map<View, int[]> aimedAt = new HashMap<>();
        desktop.setPaneLook(new PaneLook.Source() {
            @Override public int gapDp() { return 8; }
            @Override public int cornerDp() { return 14; }
            @Override public int glassOpacity() { return 30; }
            @Override public int glassBlurDp() { return 6; }
            @Override public android.graphics.drawable.Drawable glass(float radiusPx,
                    @NonNull View anchor, int tintPercent, long paneId, boolean floating) {
                // As SharedFrameDrawable with GlassAnchor.screen: the place is read as it draws.
                return new android.graphics.drawable.ColorDrawable(0x40FFFFFF) {
                    @Override public void draw(@NonNull android.graphics.Canvas canvas) {
                        int[] at = new int[2];
                        anchor.getLocationOnScreen(at);
                        aimedAt.put(anchor, at);
                        super.draw(canvas);
                    }
                };
            }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
        });
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        List<TilingDesktopView.PaneFrame> frames = new ArrayList<>();
        for (TilingPane pane : desktop.stack().workspace(1).panes()) frames.add(view.frameOf(pane.id()));
        TilingDesktopView.PaneFrame first = frames.get(0);
        assertTrue("the window wears the Windows glass", first.wearsGlassPicture());

        desktop.toggleNavigation();
        idle();
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(1000, 2000,
            android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
        root.draw(canvas);
        assertEquals("at rest nothing is drawn again", 0, view.aimGlass());

        // One finger slides the strip sideways (back toward its first column; the newest pane is
        // in front): translations alone. The first move only crosses the touch slop.
        float stripBefore = ((View) first.getParent()).getTranslationX();
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, 300f, 1000f, 0);
        android.view.MotionEvent half = android.view.MotionEvent.obtain(now, now + 16,
            android.view.MotionEvent.ACTION_MOVE, 450f, 1000f, 0);
        android.view.MotionEvent move = android.view.MotionEvent.obtain(now, now + 32,
            android.view.MotionEvent.ACTION_MOVE, 640f, 1000f, 0);
        root.dispatchTouchEvent(down);
        root.dispatchTouchEvent(half);
        root.dispatchTouchEvent(move);
        assertTrue("the strip slid", ((View) first.getParent()).getTranslationX() != stripBefore);
        commitAndDraw(view, frames, canvas);
        assertAimedWhereItIs(frames, aimedAt);

        // Let go: the strip settles on the nearest pane, by its own animation.
        float slid = ((View) first.getParent()).getTranslationX();
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 48,
            android.view.MotionEvent.ACTION_UP, 640f, 1000f, 0);
        root.dispatchTouchEvent(up);
        down.recycle();
        half.recycle();
        move.recycle();
        up.recycle();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1000L));
        assertTrue("the settle moved the strip", ((View) first.getParent()).getTranslationX() != slid);
        commitAndDraw(view, frames, canvas);
        assertAimedWhereItIs(frames, aimedAt);
        assertEquals("settled: nothing is drawn again", 0, view.aimGlass());
        bitmap.recycle();
    }

    /**
     * Pong 12-17: Clear and Prism at no Blur still wear the wallpaper glass (unblurred), and a
     * window slid to the front kept the wallpaper from mid-slide, its edges stretched across it.
     * At no Blur the pane's glass is aimed again after a move as at any Blur.
     */
    @Test public void aPanesGlassAtNoBlurIsAimedAgainAfterItMoves() {
        TilingDesktop desktop = start();
        final Map<View, int[]> aimedAt = new HashMap<>();
        desktop.setPaneLook(unblurredGlass(aimedAt));
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        List<TilingDesktopView.PaneFrame> frames = new ArrayList<>();
        for (TilingPane pane : desktop.stack().workspace(1).panes()) frames.add(view.frameOf(pane.id()));
        TilingDesktopView.PaneFrame first = frames.get(0);
        assertTrue("at no Blur the window still wears the wallpaper glass", first.wearsGlassPicture());

        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(1000, 2000,
            android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
        root.draw(canvas);
        assertEquals("at rest nothing is drawn again", 0, view.aimGlass());

        // The page carries its windows by a transform alone, as a swipe between windows does.
        View strip = (View) first.getParent();
        strip.setTranslationX(strip.getTranslationX() - 300f);
        commitAndDraw(view, frames, canvas);
        assertAimedWhereItIs(frames, aimedAt);
        assertEquals("aimed: nothing is drawn again", 0, view.aimGlass());

        // Out of sight a window waits for the frame that shows it.
        float at = strip.getTranslationX();
        strip.setTranslationX(at - 5000f);
        assertEquals("nobody sees it", 0, view.aimGlass());
        strip.setTranslationX(at - 40f);
        commitAndDraw(view, frames, canvas);
        assertAimedWhereItIs(frames, aimedAt);
        bitmap.recycle();
    }

    /**
     * Motion pass of 01-02: with terminals in tabs, the one folded away asked for its glass in every frame after a slide
     * and was never drawn, so the launcher went on drawing at rest. It is aimed as it comes to the front.
     */
    @Test public void aPaneFoldedIntoATabAsksForNoGlassUntilItComesToTheFront() {
        TilingDesktop desktop = twoRows();
        final Map<View, int[]> aimedAt = new HashMap<>();
        desktop.setPaneLook(unblurredGlass(aimedAt, com.termux.app.tiling.KeyboardFold.Mode.FOLD));
        desktop.setFoldReserve(new com.termux.app.tiling.KeyboardFold.Reserve(0f, 0f, 100f));
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        TilingDesktopView.PaneFrame front = frame(desktop, 2);
        TilingDesktopView.PaneFrame away = frame(desktop, 1);
        assertTrue("folded away", away.hiddenByCover());
        assertTrue(away.wearsGlassPicture());
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(1000, 2000,
            android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
        root.draw(canvas);

        View strip = (View) front.getParent();
        strip.setTranslationY(strip.getTranslationY() - 200f);
        assertEquals("the one in front alone", 1, view.aimGlass());
        front.draw(canvas);
        assertEquals("then nothing is drawn again", 0, view.aimGlass());

        desktop.focusPane(1);
        idle();
        assertFalse(away.hiddenByCover());
        commitAndDraw(view, Collections.singletonList(away), canvas);
        assertAimedWhereItIs(Collections.singletonList(away), aimedAt);
        bitmap.recycle();
    }

    /** The unblurred wallpaper glass, as SharedFrameDrawable draws it: {@code aimedAt} is where each pane's was aimed as it drew. */
    @NonNull
    private static PaneLook.Source unblurredGlass(@NonNull Map<View, int[]> aimedAt) {
        return unblurredGlass(aimedAt, com.termux.app.tiling.KeyboardFold.Mode.SHORTEN);
    }

    @NonNull
    private static PaneLook.Source unblurredGlass(@NonNull Map<View, int[]> aimedAt,
                                                  @NonNull com.termux.app.tiling.KeyboardFold.Mode keyboardMode) {
        return new PaneLook.Source() {
            @NonNull @Override public com.termux.app.tiling.KeyboardFold.Mode keyboardMode() { return keyboardMode; }
            @Override public int gapDp() { return 8; }
            @Override public int cornerDp() { return 14; }
            @Override public int glassOpacity() { return 0; }
            @Override public int glassBlurDp() { return 0; }
            @Override public android.graphics.drawable.Drawable glass(float radiusPx,
                    @NonNull View anchor, int tintPercent, long paneId, boolean floating) {
                // The unblurred wallpaper, as SharedFrameDrawable draws it: aimed as it draws.
                return new android.graphics.drawable.ColorDrawable(0x40FFFFFF) {
                    @Override public void draw(@NonNull android.graphics.Canvas canvas) {
                        int[] at = new int[2];
                        anchor.getLocationOnScreen(at);
                        aimedAt.put(anchor, at);
                        super.draw(canvas);
                    }
                };
            }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
        };
    }

    /**
     * A Float dragged about on Home at rest, on the wallpaper glass: its drag is a transform alone,
     * and the Workspaces' view is hidden there. Its glass is aimed where the Float is, not kept from
     * where the drag took it up.
     */
    @Test public void aHomeFloatsGlassIsAimedAsItIsDragged() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11, 22));
        TilingDesktop desktop = start();
        final Map<View, int[]> aimedAt = new HashMap<>();
        desktop.setPaneLook(unblurredGlass(aimedAt));
        long id = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        desktop.onRoomChanged();
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, id);
        List<TilingDesktopView.PaneFrame> frames = Collections.singletonList(floating.mContent);
        assertTrue(floating.mContent.wearsGlassPicture());
        assertNotEquals("Home at rest hides the Workspaces", View.VISIBLE, view.getVisibility());
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(1000, 2000,
            android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
        root.draw(canvas);

        for (float y : new float[] {-60f, 90f}) {
            floating.setTranslationY(y);
            commitAndDraw(view, frames, canvas);
            assertAimedWhereItIs(frames, aimedAt);
        }
        assertEquals("aimed: nothing is drawn again", 0, view.aimGlass());
        bitmap.recycle();
    }

    /** The glass commit, then the frame's draw as the hardware renderer does it: only what was invalidated. */
    private static void commitAndDraw(@NonNull TilingDesktopView view,
                                      @NonNull List<TilingDesktopView.PaneFrame> frames,
                                      @NonNull android.graphics.Canvas canvas) {
        view.aimGlass();
        for (TilingDesktopView.PaneFrame frame : frames) if (frame.isDirty()) frame.draw(canvas);
    }

    private static void assertAimedWhereItIs(@NonNull List<TilingDesktopView.PaneFrame> frames,
                                             @NonNull Map<View, int[]> aimedAt) {
        for (TilingDesktopView.PaneFrame frame : frames) {
            // One out of sight waits for the frame that shows it.
            if (!frame.isShown() || !frame.getGlobalVisibleRect(new android.graphics.Rect())) continue;
            int[] now = new int[2];
            frame.getLocationOnScreen(now);
            int[] aimed = aimedAt.get(frame);
            assertTrue("drawn once", aimed != null);
            assertEquals("aimed where the window is (x)", now[0], aimed[0]);
            assertEquals("aimed where the window is (y)", now[1], aimed[1]);
        }
    }

    @Test public void onHomeTheModeTakesHomesTouchesAndTheHomePressLeavesIt() {
        TilingDesktop desktop = start();

        desktop.toggleNavigation();
        idle();
        assertEquals("the stack shows over Home", View.VISIBLE, desktop.view().getVisibility());

        desktop.home();
        idle();
        assertFalse(desktop.isNavigating());
        assertEquals(View.INVISIBLE, desktop.view().getVisibility());
        assertFalse("Back finds nothing left", desktop.leaveNavigation());
    }

    @Test public void aSlideSidewaysSettlesOnTheNearestPaneAndStaysInTheMode() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertEquals(2, desktop.frontFocusedPaneId());

        desktop.toggleNavigation();
        idle();
        // The finger pulls the strip right: pane 1, the column before, comes under the middle.
        drag(300f, 1000f, 700f, 0f);
        idle();

        assertEquals(1, desktop.frontFocusedPaneId());
        assertTrue(desktop.isNavigating());
    }

    @Test public void aSlideDownFromWorkspaceOneSettlesOnHome() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();

        desktop.toggleNavigation();
        idle();
        drag(500f, 300f, 0f, 1500f);
        idle();

        assertFalse(desktop.isWorkspaceInFront());
        assertTrue(desktop.isNavigating());
    }

    /** The Workspace last in front is who it is, however the numbers move while Home is in front (#564). */
    @Test public void theLastWorkspaceStaysTheSameOneWhileTheNumbersMove() {
        TilingDesktop desktop = start();
        for (int mix = 0; mix < 40; mix++) {
            Random random = new Random(20270101L + mix);
            long last = 0;
            StringBuilder steps = new StringBuilder("mix " + mix + ":");
            for (int step = 0; step < 25; step++) {
                TilingStack stack = desktop.stack();
                int many = stack.workspaceCount();
                switch (random.nextInt(7)) {
                    case 0: {
                        int to = 1 + random.nextInt(many);
                        steps.append(" go").append(to);
                        desktop.goTo(Place.workspace(to));
                        break;
                    }
                    case 1:
                        steps.append(" home");
                        desktop.goTo(Place.home(0));
                        break;
                    case 2: {
                        int in = 1 + random.nextInt(many);
                        steps.append(" open").append(in);
                        stack.openIn(Place.workspace(in), PaneSpec.shell(null), false);
                        desktop.onRoomChanged();
                        break;
                    }
                    case 3: {
                        List<TilingPane> panes = desktop.workspacePanes(1 + random.nextInt(many));
                        if (panes.isEmpty()) break;
                        long gone = panes.get(random.nextInt(panes.size())).id();
                        steps.append(" close").append(stack.placeOf(gone).workspaceNumber());
                        desktop.closeShellPaneNow(gone);
                        break;
                    }
                    case 4: {
                        int from = 1 + random.nextInt(many), to = 1 + random.nextInt(many);
                        steps.append(" move").append(from).append('-').append(to);
                        desktop.moveWorkspace(from, to);
                        break;
                    }
                    case 5: {
                        // A pane carried away: the Workspace it leaves empty goes, and another may take its number.
                        List<TilingPane> panes = desktop.workspacePanes(1 + random.nextInt(many));
                        if (panes.isEmpty()) break;
                        long carried = panes.get(random.nextInt(panes.size())).id();
                        int to = 1 + random.nextInt(many);
                        steps.append(" pane").append(stack.placeOf(carried).workspaceNumber()).append('-').append(to);
                        desktop.movePane(carried, Place.workspace(to));
                        break;
                    }
                    default:
                        steps.append(" display");
                        if (stack.displayPlaceNumber() > 0) desktop.removeDisplayPlace();
                        else desktop.addDisplayPlace(1 + random.nextInt(many));
                        break;
                }
                idle();
                int front = desktop.isWorkspaceInFront() ? desktop.stack().current().workspaceNumber() : 0;
                if (front > 0 && front != desktop.stack().displayPlaceNumber()) last = desktop.stack().workspace(front).uid();
                int number = last == 0 ? 0 : desktop.stack().numberOfUid(last);
                if (number > 0) assertEquals(steps.toString(), number, desktop.lastWorkspace());
            }
        }
    }

    /** The Workspace in front empties into the next one, which takes its number: that one was in front last (#564). */
    @Test public void aWorkspaceThatTakesTheNumberInFrontIsTheLastOne() {
        TilingDesktop desktop = start();
        TilingStack stack = desktop.stack();
        assertTrue(desktop.goTo(Place.workspace(1)));
        long only = desktop.workspacePanes(1).get(0).id();
        for (int in = 2; in <= 3; in++) {
            stack.openIn(Place.workspace(in), PaneSpec.shell(null), false);
            desktop.onRoomChanged();
        }
        assertTrue(desktop.goTo(Place.workspace(1)));
        idle();
        assertEquals("alone in Workspace 1", 1, desktop.workspacePanes(1).size());

        assertTrue(desktop.movePane(only, Place.workspace(2)));
        idle();
        long joined = stack.workspace(stack.placeOf(only).workspaceNumber()).uid();
        assertEquals("it came along under the same number", 1, stack.current().workspaceNumber());
        desktop.goTo(Place.home(0));
        desktop.moveWorkspace(1, 2);
        idle();
        assertEquals(2, stack.numberOfUid(joined));
        assertEquals(2, desktop.lastWorkspace());
    }

    /** The keyboard a place gets depends on whether Home was in front before it: the commit says so (#564). */
    @Test public void aCommitSaysWhetherHomeWasInFrontBeforeIt() {
        TilingDesktop desktop = start();
        assertTrue(desktop.goTo(Place.workspace(1)));
        desktop.run(TilingInput.Command.NEW_PANE);
        assertTrue(desktop.onTool("window.send.2"));
        assertTrue(desktop.goTo(Place.home(0)));
        idle();
        List<String> said = new ArrayList<>();
        desktop.setCommitListener((front, fromHome) -> said.add((front.isHome() ? "Home" : "W" + front.workspaceNumber())
            + (fromHome ? " from Home" : " from a Workspace")));

        for (Place place : new Place[] {Place.workspace(1), Place.workspace(2), Place.workspace(1), Place.home(0), Place.workspace(2), Place.home(0)}) {
            assertTrue(desktop.goTo(place));
            idle();
        }

        assertEquals(Arrays.asList("W1 from Home", "W2 from a Workspace", "W1 from a Workspace", "Home from a Workspace",
            "W2 from Home", "Home from a Workspace"), said);
    }

    /**
     * Review P2 (terl-integration-5): a drag toward Home that is let go back shows Home on the way
     * but commits nothing, so the Workspace keeps its keyboard; a slide that settles on Home
     * commits Home, where the launcher puts the keyboard down (TrmxKeyboardRest).
     */
    @Test public void aDragTowardHomeLetGoBackCommitsNothingAndASettledOneCommitsHome() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.toggleNavigation();
        idle();
        desktop.setCommitListener((front, fromHome) -> host.commits.add(front));
        host.leastHomeTravel = 1f;

        long now = android.os.SystemClock.uptimeMillis();
        float x = 500f;
        float y = 300f;
        float[][] steps = {{0f, 0f}, {200f, 150f}, {600f, 300f}, {1400f, 20f}, {1600f, 0f}};
        for (int i = 0; i < steps.length; i++) {
            int action = i == 0 ? android.view.MotionEvent.ACTION_DOWN
                : i == steps.length - 1 ? android.view.MotionEvent.ACTION_UP
                : android.view.MotionEvent.ACTION_MOVE;
            android.view.MotionEvent event = android.view.MotionEvent.obtain(now,
                now + (long) steps[i][0], action, x, y + steps[i][1], 0);
            root.dispatchTouchEvent(event);
            event.recycle();
        }
        idle();

        assertTrue("Home showed on the way", host.leastHomeTravel < 1f);
        assertTrue("let go back: still the Workspace", desktop.isWorkspaceInFront());
        for (Place place : host.commits) assertFalse("Home was never committed", place.isHome());

        drag(500f, 300f, 0f, 1500f);
        idle();
        assertFalse(desktop.isWorkspaceInFront());
        assertTrue("the settled slide commits Home", !host.commits.isEmpty()
            && host.commits.get(host.commits.size() - 1).isHome());
    }

    @Test public void aPaneCarriedOntoAnothersCentreJoinsItAsATab() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        float[] from = centreOf(frame(desktop, 2));
        float[] one = centreOf(frame(desktop, 1));

        desktop.toggleNavigation();
        idle();
        carry(from[0], from[1], one[0], one[1]);

        assertEquals(1, desktop.stack().workspace(1).groups().size());
        assertEquals(TileGroup.Mode.TABS, desktop.stack().workspace(1).groups().get(0).mode());
    }

    /** A window closed from its Dock mark takes every tab of its tab groups, not only the tab in front. */
    @Test public void closingAWindowTakesEveryTabOfIt() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertEquals(3, desktop.stack().workspace(1).panes().size());
        float[] from = centreOf(frame(desktop, 3));
        float[] one = centreOf(frame(desktop, 1));
        desktop.toggleNavigation();
        idle();
        carry(from[0], from[1], one[0], one[1]);
        desktop.toggleNavigation();
        idle();
        assertEquals("a tab group and a pane", 2, desktop.stack().workspace(1).groups().size());
        List<com.termux.app.tiling.Windows.Shape> windows = desktop.frontWindows();
        assertEquals(1, windows.size());

        assertTrue(desktop.closeFrontWindow(windows.get(0).lead));
        idle();

        for (long id = 1; id <= 3; id++) assertNull("pane " + id + " closed", desktop.stack().placeOf(id));
        assertFalse("no window holds that pane any more", desktop.closeFrontWindow(windows.get(0).lead));
    }

    /** Overview's trash: a window in another Workspace closes whole where it stands; the front stays. */
    @Test public void aWindowClosesWholeWhereItStands() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        com.termux.app.tiling.Windows.Shape split = desktop.frontWindows().get(1);
        assertEquals(2, split.ids.length);
        assertTrue(desktop.moveWindow(split.lead, Place.workspace(2)));
        idle();
        Place front = desktop.stack().current();
        int[] closed = {0};

        desktop.closeWhereItStands(split.lead, true, () -> closed[0]++);
        idle();

        for (long id : split.ids) assertNull("pane " + id + " closed", desktop.stack().placeOf(id));
        assertEquals("each pane that went", split.ids.length, closed[0]);
        assertEquals("the place in front stays", front, desktop.stack().current());
        assertEquals("the other window stays", 1, desktop.frontWindows().size());
    }

    /** A window carried whole (Overview's title bar) keeps its split and its name in its new Workspace. */
    @Test public void aWholeWindowMovesWithItsSplitAndName() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        List<com.termux.app.tiling.Windows.Shape> windows = desktop.frontWindows();
        assertEquals(2, windows.size());
        com.termux.app.tiling.Windows.Shape split = windows.get(1);
        assertEquals(2, split.ids.length);
        assertTrue(desktop.renameFrontWindow(split.lead, "Logs"));

        assertTrue(desktop.moveWindow(split.lead, Place.workspace(2)));
        idle();

        assertEquals("the other window stays", 1, desktop.frontWindows().size());
        for (long id : split.ids) assertEquals(Place.workspace(2), desktop.stack().placeOf(id));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        List<com.termux.app.tiling.Windows.Shape> there = desktop.frontWindows();
        assertEquals("one window, not two", 1, there.size());
        assertEquals(2, there.get(0).ids.length);
        assertEquals("Logs", there.get(0).name);
        assertFalse("never to Home", desktop.moveWindow(split.lead, Place.home(0)));
    }

    /** A window carried whole keeps its tabs in order, the tab each showed, and its lit pane. */
    @Test public void aWholeWindowKeepsItsTabsAndItsLitPane() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        com.termux.app.tiling.Windows.Shape split = desktop.frontWindows().get(1);
        long top = split.ids[0];
        long bottom = split.ids[1];
        // Two more tabs with the bottom pane: [bottom, t1, t2], bottom shown; the top pane lit.
        long t1 = desktop.stack().openIn(Place.workspace(1), com.termux.app.tiling.PaneSpec.shell("/t1"), false);
        long t2 = desktop.stack().openIn(Place.workspace(1), com.termux.app.tiling.PaneSpec.shell("/t2"), false);
        assertTrue(desktop.joinTab(t1, bottom));
        assertTrue(desktop.joinTab(t2, t1));
        idle();
        assertTrue(desktop.focusPane(bottom));
        assertTrue(desktop.focusPane(top));
        idle();
        assertEquals(2, desktop.frontWindows().get(1).ids.length);

        assertTrue(desktop.moveWindow(top, Place.workspace(2)));
        idle();

        com.termux.app.tiling.TilingWorkspace two = desktop.stack().workspace(2);
        TileGroup tabs = null;
        for (TileGroup group : two.groups()) if (group.panes().size() == 3) tabs = group;
        assertNotNull("the tab group came whole", tabs);
        assertEquals(Arrays.asList(bottom, t1, t2), Arrays.asList(tabs.panes().get(0).id(),
            tabs.panes().get(1).id(), tabs.panes().get(2).id()));
        assertEquals("the tab it showed", bottom, tabs.active().id());
        assertEquals("the lit pane", top, two.focusedPane().id());
        assertEquals("the place in front stays", Place.workspace(1), desktop.stack().current());
    }

    /** A finger pulling a Workspace down toward Home holds it, however far the Dock is below the view. */
    @Test public void aPageFollowsTheFingerTowardHomeWithTheDockSunk() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        desktop.setKeyboardUp(() -> true);
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, 1200));
        idle();
        desktop.onRoomChanged();
        idle();
        TilingDesktopView.Page page = pageOf(frame(desktop, 1));
        desktop.toggleNavigation();
        idle();
        desktop.setDockCover(1800f);

        long now = android.os.SystemClock.uptimeMillis();
        float[] ys = {300f, 400f, 700f};
        float held = 0f;
        for (int i = 0; i < ys.length; i++) {
            if (i == 2) held = page.getTranslationY();
            android.view.MotionEvent event = android.view.MotionEvent.obtain(now, now + 16 * i, i == 0
                ? android.view.MotionEvent.ACTION_DOWN : android.view.MotionEvent.ACTION_MOVE, 500f, ys[i], 0);
            root.dispatchTouchEvent(event);
            event.recycle();
        }
        assertEquals("as far as the finger", 300f, page.getTranslationY() - held, 1f);
    }

    @Test public void aDropLandsWhereTheFingerLiftsNotWhereItLastMoved() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        float[] from = centreOf(frame(desktop, 2));
        float[] one = centreOf(frame(desktop, 1));
        float nearEdge = one[0] - frame(desktop, 1).getWidth() * 0.45f;

        desktop.toggleNavigation();
        idle();
        // The last move is on pane 1's left edge band; the lift, in its centre.
        carry(from[0], from[1], nearEdge, one[1], one[0], one[1]);

        assertEquals("joined as a tab", 1, desktop.stack().workspace(1).groups().size());
        assertEquals(TileGroup.Mode.TABS, desktop.stack().workspace(1).groups().get(0).mode());
    }

    @Test public void aDropBeforeTheFirstWindowOrIntoAnEmptyWorkspaceMovesThePaneThere() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        float[] span = {0f, 0f, 1000f, 2000f};
        List<com.termux.app.tiling.navigation.NavigationDrop.Tile> columns = Arrays.asList(
            new com.termux.app.tiling.navigation.NavigationDrop.Tile(1, 0, 0f, 0f, 1000f, 2000f),
            new com.termux.app.tiling.navigation.NavigationDrop.Tile(2, 1, 1020f, 0f, 2020f, 2000f),
            new com.termux.app.tiling.navigation.NavigationDrop.Tile(3, 2, 2040f, 0f, 3040f, 2000f));

        assertTrue(desktop.dropPane(3, 1,
            com.termux.app.tiling.navigation.NavigationDrop.at(columns, 3, 5f, 500f, 30f, span)));
        // The carry\'s end lays the drop out, as onNavigationDrop does.
        desktop.onRoomChanged();
        idle();
        assertTrue("a bay of its own before the first", bounds(frame(desktop, 3))[0] < bounds(frame(desktop, 1))[0]);

        assertTrue(desktop.dropPane(2, 2, com.termux.app.tiling.navigation.NavigationDrop.at(
            Collections.<com.termux.app.tiling.navigation.NavigationDrop.Tile>emptyList(), 2, 5f, 5f, 30f, span)));
        idle();
        assertEquals(Place.workspace(2), desktop.stack().placeOf(2));
    }

    @Test public void aTabCarriedOutBesideAnotherPaneLeavesItsGroupAndALonePaneStopsBeingOne() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        assertTrue(desktop.joinTab(2, 1));
        idle();
        float[] span = {0f, 0f, 2020f, 2000f};
        List<com.termux.app.tiling.navigation.NavigationDrop.Tile> columns = Arrays.asList(
            new com.termux.app.tiling.navigation.NavigationDrop.Tile(2, 0, 0f, 0f, 1000f, 2000f),
            new com.termux.app.tiling.navigation.NavigationDrop.Tile(3, 1, 1020f, 0f, 2020f, 2000f));

        assertTrue(desktop.dropPane(2, 1,
            com.termux.app.tiling.navigation.NavigationDrop.at(columns, 2, 2010f, 500f, 30f, span)));
        // The carry\'s end lays the drop out, as onNavigationDrop does.
        desktop.onRoomChanged();
        idle();

        List<TileGroup> groups = desktop.stack().workspace(1).groups();
        assertEquals(3, groups.size());
        for (TileGroup group : groups) {
            assertEquals(1, group.panes().size());
            assertEquals("a lone window is no tab group", TileGroup.Mode.STACK, group.mode());
        }
        int[] dropped = bounds(frame(desktop, 2));
        int[] target = bounds(frame(desktop, 3));
        assertTrue("on the right of the window it was dropped on", dropped[0] >= target[0] + target[2]);
        assertEquals(target[1], dropped[1]);
    }

    @Test public void aTabCarriedOntoAnotherPanesCentreJoinsItsGroupAndTheOldGroupKeepsItsOthers() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        assertTrue(desktop.joinTab(2, 1));
        assertTrue(desktop.joinTab(3, 1));
        idle();
        float[] span = {0f, 0f, 2020f, 2000f};
        List<com.termux.app.tiling.navigation.NavigationDrop.Tile> columns = Arrays.asList(
            new com.termux.app.tiling.navigation.NavigationDrop.Tile(3, 0, 0f, 0f, 1000f, 2000f),
            new com.termux.app.tiling.navigation.NavigationDrop.Tile(4, 1, 1020f, 0f, 2020f, 2000f));

        assertTrue(desktop.dropPane(3, 1,
            com.termux.app.tiling.navigation.NavigationDrop.at(columns, 3, 1520f, 1000f, 30f, span)));
        idle();

        List<TileGroup> groups = desktop.stack().workspace(1).groups();
        assertEquals(2, groups.size());
        assertEquals(2, groups.get(0).panes().size());
        assertEquals(TileGroup.Mode.TABS, groups.get(0).mode());
        assertEquals(2, groups.get(1).panes().size());
        assertEquals(TileGroup.Mode.TABS, groups.get(1).mode());
        assertEquals(3, groups.get(1).active().id());
    }

    private static com.termux.app.tiling.navigation.NavigationDrop.Drop emptySpaceDrop(long carried) {
        return com.termux.app.tiling.navigation.NavigationDrop.at(
            Collections.<com.termux.app.tiling.navigation.NavigationDrop.Tile>emptyList(), carried, 5f, 5f, 30f,
            new float[] {0f, 0f, 1000f, 2000f});
    }

    @Test public void aTabCarriedIntoEmptySpaceBecomesAWindowOfItsOwnThere() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        assertTrue(desktop.joinTab(2, 1));
        idle();

        assertTrue(desktop.dropFromHeader(2, false, 1, emptySpaceDrop(2), -1));
        idle();

        List<TileGroup> groups = desktop.stack().workspace(1).groups();
        assertEquals(2, groups.size());
        assertEquals(1, groups.get(0).panes().size());
        assertEquals(1, groups.get(1).panes().size());
        assertEquals(2, groups.get(1).active().id());
    }

    @Test public void aWholeStackCarriedIntoEmptySpaceStaysWhereItWas() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        assertTrue(desktop.joinTab(2, 1));
        idle();

        assertFalse(desktop.dropFromHeader(2, true, 1, emptySpaceDrop(2), -1));

        assertEquals(1, desktop.stack().workspace(1).groups().size());
        assertEquals(2, desktop.stack().workspace(1).groups().get(0).panes().size());
    }

    @Test public void aHoldOnATabTurnsNavigationOnAndTheEndOfItsCarryTurnsItOff() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        assertTrue(desktop.joinTab(2, 1));
        idle();
        assertFalse(desktop.isNavigating());

        assertTrue(desktop.onTabHeld(2));
        assertTrue(desktop.isNavigating());
        assertTrue("for the carry alone", desktop.isNavigatingToCarry());
        desktop.onTabCarryEnded();
        assertFalse(desktop.isNavigating());
        desktop.toggleNavigation();
        assertFalse("turned on by its button", desktop.isNavigatingToCarry());
        desktop.toggleNavigation();
        assertFalse("an unknown window is not picked up", desktop.onTabHeld(99));
    }

    private static Object fieldOf(Object owner, String name) {
        try {
            java.lang.reflect.Field f = owner.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(owner);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private void touch(int action, long down, long at, float x, float y) {
        android.view.MotionEvent ev = android.view.MotionEvent.obtain(down, at, action, x, y, 0);
        root.dispatchTouchEvent(ev);
        ev.recycle();
    }

    /**
     * Panes 1 and 2 one tab group (pane {@code shownFirst ? 1 : 2} shown), pane 3 beside it,
     * motion on; tab {@code carried} torn out of the row: the carry runs, the finger at {@code out}.
     */
    private TilingDesktop tearTab(long carried, boolean shownFirst, float[] out) {
        return tearTab(carried, shownFirst, out, false);
    }

    /** The fingers of the last {@link #tearTab}: 1 tears, 0 is a thumb resting on pane 3, when there is one. */
    private com.termux.app.touch.Fingers tearing;

    private TilingDesktop tearTab(long carried, boolean shownFirst, float[] out, boolean thumb) {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        assertTrue(desktop.joinTab(2, 1));
        desktop.stack().focusPane(shownFirst ? 1 : 2);
        desktop.onRoomChanged();
        idle();
        TilingDesktopView.PaneFrame top = frame(desktop, shownFirst ? 1 : 2);
        int index = -1;
        for (int i = 0; i < top.mTabBar.tabCount(); i++) if (top.mTabBar.tab(i).paneId == carried) index = i;
        assertTrue(index >= 0);
        android.graphics.Rect tab = new android.graphics.Rect();
        top.mTabBar.tabBounds(index, tab);
        int[] at = inRoot(top);
        float x = at[0] + tab.exactCenterX();
        float y = at[1] + tab.exactCenterY();
        float tear = TitleBar.tearPx(activity.getResources().getDisplayMetrics().density);
        long t0 = android.os.SystemClock.uptimeMillis();
        tearing = new com.termux.app.touch.Fingers(root);
        int finger = thumb ? 1 : 0;
        int[] beside = inRoot(frame(desktop, 3));
        if (thumb) tearing.down(0, beside[0] + 60f, beside[1] + frame(desktop, 3).getHeight() / 2f);
        tearing.down(finger, x, y).move(finger, x + 40f, y).move(finger, x + 40f, y + tear + 40f);
        assertTrue("the tear began a carry", desktop.isNavigating());
        out[0] = x;
        out[1] = y;
        out[2] = t0;
        return desktop;
    }

    @SuppressWarnings("unchecked")
    private static List<LandingSlide> slides(TilingDesktop desktop) {
        return (List<LandingSlide>) fieldOf(view(desktop), "mSlides");
    }

    private static LandingOverlay landing(TilingDesktop desktop) {
        return (LandingOverlay) fieldOf(view(desktop), "mLanding");
    }

    @Test public void headerAndTrackpadDropsSlideAfterLeavingNavigation() {
        float[] at = new float[3];
        TilingDesktop desktop = tearTab(2, false, at);
        long t0 = (long) at[2];
        // Let go low on pane 3: a side of it, a landing place.
        TilingDesktopView.PaneFrame target = frame(desktop, 3);
        int[] in = inRoot(target);
        float tx = in[0] + target.getWidth() / 2f;
        float ty = in[1] + target.getHeight() * 0.92f;
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 48, tx, ty);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 64, tx, ty);
        touch(android.view.MotionEvent.ACTION_UP, t0, t0 + 80, tx, ty);

        // Right after the release, before a frame: the mode is off and the slide runs.
        assertFalse("the release ended the mode", desktop.isNavigating());
        assertEquals("it left its group for a place beside window 3", 3, desktop.stack().workspace(1).groups().size());
        List<LandingSlide> running = slides(desktop);
        assertFalse("the slide outlived the mode's exit", running.isEmpty());
        LandingSlide slide = running.get(0);
        assertFalse(slide.recording());
        assertFalse(slide.ended());
        float[] box = new float[4];
        assertTrue("the carried window slides", slide.carriedBox(box, 0f));
        float density = activity.getResources().getDisplayMetrics().density;
        assertEquals("it opens out of the pill", TitleBar.PILL_WIDTH_DP * density, box[2] - box[0], 1f);
        assertNotNull("the terminals wait for the slide's end", fieldOf(view(desktop), "mAfterSlides"));
        assertNull("the new gaps show no handles before the panes stand there", pageOf(target).handlesNow());
        idle();

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(LandingSlide.BACKSTOP_MS + 50L));
        assertNotNull("their handles are there as it lands", pageOf(target).handlesNow());
        assertTrue("the slide ended", slides(desktop).isEmpty());
        assertNull("the terminals sized once, after it", fieldOf(view(desktop), "mAfterSlides"));
    }

    /** The panes a drop moves carry their text as a split's do: the last line stays in sight to the end. */
    @Test public void aFullShellsLastLineStaysInItsPaneAsAnotherIsDroppedBesideIt() {
        float[] at = new float[3];
        TilingDesktop desktop = tearTab(2, false, at);
        long t0 = (long) at[2];
        TilingDesktopView.PaneFrame target = frame(desktop, 3);
        TilingDesktopView.PaneFrame dropped = frame(desktop, 2);
        paneHost.textSizePx = 16;
        for (TilingDesktopView.PaneFrame pane : new TilingDesktopView.PaneFrame[] {target, dropped}) {
            paneHost.configurePaneView(pane.terminal());
            idle();
            fill(pane.terminal());
        }
        int[] in = inRoot(target);
        float tx = in[0] + target.getWidth() / 2f;
        float ty = in[1] + target.getHeight() * 0.92f;
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 48, tx, ty);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 64, tx, ty);
        touch(android.view.MotionEvent.ACTION_UP, t0, t0 + 80, tx, ty);
        for (float share : new float[] {0f, 0.5f, 1f}) {
            holdAt(desktop, share);
            assertLastLineInSight("beside the drop, " + share, target);
        }
        assertTrue("it gave way", target.dragHeight() < target.getHeight() - 1f);
        assertLastLineInSight("dropped", dropped);
    }

    @Test public void cancelledHeaderCarryFliesHomeAfterModeExit() {
        float[] at = new float[3];
        TilingDesktop desktop = tearTab(2, false, at);
        long t0 = (long) at[2];
        idleFade();
        touch(android.view.MotionEvent.ACTION_CANCEL, t0, t0 + 248, at[0] + 40f, at[1] + 200f);
        // Right after the cancel, before a frame: the mode is off, the flight and the fade run.
        assertFalse(desktop.isNavigating());
        assertTrue("the pill still flies home after the mode's exit", landing(desktop).drawing());
        assertTrue("the source still un-fades", frame(desktop, 2).getAlpha() < 1f);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(StackMotion.MOVE_MS * 2));
        assertEquals(1f, frame(desktop, 2).getAlpha(), 0.01f);
    }

    @Test public void noOpTabReleaseFliesHome() {
        float[] at = new float[3];
        TilingDesktop desktop = tearTab(2, false, at);
        long t0 = (long) at[2];
        List<Long> order = new ArrayList<>();
        for (TilingPane w : desktop.stack().workspace(1).groups().get(0).panes()) order.add(w.id());
        // Back onto its own place in its row: nothing changes.
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 48, at[0], at[1]);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 64, at[0], at[1]);
        touch(android.view.MotionEvent.ACTION_UP, t0, t0 + 80, at[0], at[1]);
        assertTrue("the pill flies home", landing(desktop).drawing());
        assertTrue("nothing slides", slides(desktop).isEmpty());
        idle();
        List<Long> after = new ArrayList<>();
        for (TilingPane w : desktop.stack().workspace(1).groups().get(0).panes()) after.add(w.id());
        assertEquals(order, after);
        assertEquals(2L, desktop.stack().workspace(1).groups().get(0).active().id());
    }

    @Test public void inactiveTabPickupAndCancelUseGroupSlot() {
        float[] at = new float[3];
        // Pane 1 shown; pane 2's tab, not shown, is picked up.
        TilingDesktop desktop = tearTab(2, true, at);
        assertNull("the inactive tab has no frame of its own", frameOrNull(desktop, 2));
        assertTrue("the landing frame shows on the group's slot", landing(desktop).drawing());
        long t0 = (long) at[2];
        touch(android.view.MotionEvent.ACTION_CANCEL, t0, t0 + 48, at[0] + 40f, at[1] + 200f);
        assertTrue("it flies home to the group's slot", landing(desktop).drawing());
        idle();
        assertEquals("the selection is kept", 1L, desktop.stack().workspace(1).groups().get(0).active().id());
    }

    @Test public void tabTearHandsOffThroughDrop() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        assertTrue(desktop.joinTab(2, 1));
        idle();
        TilingDesktopView.PaneFrame top = frame(desktop, 2);
        assertTrue(top.mTabBar.tabCount() >= 2);
        android.graphics.Rect tab = new android.graphics.Rect();
        top.mTabBar.tabBounds(0, tab);
        int[] at = inRoot(top);
        float x = at[0] + tab.exactCenterX();
        float y = at[1] + tab.exactCenterY();
        float tear = TitleBar.tearPx(activity.getResources().getDisplayMetrics().density);
        long t0 = android.os.SystemClock.uptimeMillis();

        touch(android.view.MotionEvent.ACTION_DOWN, t0, t0, x, y);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 16, x + 40f, y);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 32, x + 40f, y + tear + 40f);
        assertTrue("the tear began a carry", desktop.isNavigating());
        float carryX = (Float) fieldOf(view(desktop), "mCarryX");
        // The desktop takes the stream at its next event (the strip gets the cancel), then every move is its own.
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 44, x + 100f, y + tear + 100f);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 48, x + 200f, y + tear + 200f);
        assertEquals("moves after the tear update the carry", x + 200f - inRoot(view(desktop))[0],
            (Float) fieldOf(view(desktop), "mCarryX"), 2f);
        assertTrue(carryX != (Float) fieldOf(view(desktop), "mCarryX"));

        touch(android.view.MotionEvent.ACTION_UP, t0, t0 + 64, x + 200f, y + tear + 200f);
        idle();
        assertFalse("the release dropped it and ended the mode", desktop.isNavigating());
        assertEquals((Long) com.termux.app.tiling.navigation.NavigationDrop.NO_PANE,
            (Long) fieldOf(view(desktop), "mCarried"));
    }

    @Test public void aTornTabCarryRunsOnTheCarrysEdgeTickerAsAWindowDoes() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        assertTrue(desktop.joinTab(2, 1));
        idle();
        TilingDesktopView.PaneFrame top = frame(desktop, 2);
        android.graphics.Rect tab = new android.graphics.Rect();
        top.mTabBar.tabBounds(0, tab);
        int[] at = inRoot(top);
        float x = at[0] + tab.exactCenterX();
        float y = at[1] + tab.exactCenterY();
        float tear = TitleBar.tearPx(activity.getResources().getDisplayMetrics().density);
        long t0 = android.os.SystemClock.uptimeMillis();

        touch(android.view.MotionEvent.ACTION_DOWN, t0, t0, x, y);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 16, x + 40f, y);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 32, x + 40f, y + tear + 40f);
        assertTrue("the tear began a carry", desktop.isNavigating());
        assertEquals("a tab is not the whole window", false, fieldOf(view(desktop), "mCarryWhole"));
        assertEquals("the carry's edge ticker runs for the tab", true, fieldOf(view(desktop), "mEdgeFrameQueued"));
        touch(android.view.MotionEvent.ACTION_UP, t0, t0 + 64, x + 40f, y + tear + 40f);
        idle();
    }

    @Test public void aTabTornAndReleasedAtOnceEndsTheCarry() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        assertTrue(desktop.joinTab(2, 1));
        idle();
        TilingDesktopView.PaneFrame top = frame(desktop, 2);
        android.graphics.Rect tab = new android.graphics.Rect();
        top.mTabBar.tabBounds(0, tab);
        int[] at = inRoot(top);
        float x = at[0] + tab.exactCenterX();
        float y = at[1] + tab.exactCenterY();
        float tear = TitleBar.tearPx(activity.getResources().getDisplayMetrics().density);
        long t0 = android.os.SystemClock.uptimeMillis();

        touch(android.view.MotionEvent.ACTION_DOWN, t0, t0, x, y);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 16, x + 40f, y);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 32, x + 40f, y + tear + 40f);
        assertTrue("the tear began a carry", desktop.isNavigating());
        touch(android.view.MotionEvent.ACTION_UP, t0, t0 + 40, x + 40f, y + tear + 40f);
        idle();

        assertFalse("the release ended the mode", desktop.isNavigating());
        assertEquals((Long) com.termux.app.tiling.navigation.NavigationDrop.NO_PANE,
            (Long) fieldOf(view(desktop), "mCarried"));
    }

    @Test public void aPillLiftedAndReleasedAtOnceEndsTheCarry() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        TilingDesktopView.PaneFrame top = frame(desktop, 2);
        TitleBar.Box pill = top.mTabBar.pillBox();
        int[] at = inRoot(top);
        float x = at[0] + pill.centerX();
        float y = at[1] + pill.centerY();
        long t0 = android.os.SystemClock.uptimeMillis();

        touch(android.view.MotionEvent.ACTION_DOWN, t0, t0, x, y);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 16, x - 60f, y + 60f);
        assertTrue("the lift began a carry", desktop.isNavigating());
        touch(android.view.MotionEvent.ACTION_UP, t0, t0 + 24, x - 60f, y + 60f);
        idle();

        assertFalse("the release ended the mode", desktop.isNavigating());
        assertEquals((Long) com.termux.app.tiling.navigation.NavigationDrop.NO_PANE,
            (Long) fieldOf(view(desktop), "mCarried"));
    }

    @Test public void tilePillFirstMoveToEdgeStartsDwell() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        TilingDesktopView.PaneFrame top = frame(desktop, 2);
        TitleBar.Box pill = top.mTabBar.pillBox();
        int[] at = inRoot(top);
        float x = at[0] + pill.centerX();
        float y = at[1] + pill.centerY();
        float before = (Float) fieldOf(view(desktop), "mPosition");
        long t0 = android.os.SystemClock.uptimeMillis();

        touch(android.view.MotionEvent.ACTION_DOWN, t0, t0, x, y);
        // The first move past slop lands in the bottom edge band; the finger then holds still.
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 16, x, view(desktop).getHeight() - 2f);
        assertTrue("the lift began a carry", desktop.isNavigating());
        assertEquals("the carry starts where the finger is", view(desktop).getHeight() - 2f,
            (Float) fieldOf(view(desktop), "mCarryY"), 1f);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(9000L));

        assertTrue("the dwell at the edge moved the place on", (Float) fieldOf(view(desktop), "mPosition") > before);
    }

    @Test public void shownTabCanTearPastItsOwnLastWindow() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        assertTrue(desktop.joinTab(2, 1));
        idle();
        TilingDesktopView.PaneFrame top = frame(desktop, 2);
        android.graphics.Rect tab = new android.graphics.Rect();
        top.mTabBar.tabBounds(top.mTabBar.shownIndex(), tab);
        int[] at = inRoot(top);
        float x = at[0] + tab.exactCenterX();
        float y = at[1] + tab.exactCenterY();
        float tear = TitleBar.tearPx(activity.getResources().getDisplayMetrics().density);
        long t0 = android.os.SystemClock.uptimeMillis();

        touch(android.view.MotionEvent.ACTION_DOWN, t0, t0, x, y);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 16, view(desktop).getWidth() - 2f, y + tear + 40f);
        assertTrue("the tear began a carry", desktop.isNavigating());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(9000L));
        assertFalse("it settled past the end without letting go", desktop.isNavigating());
        touch(android.view.MotionEvent.ACTION_UP, t0, t0 + 9100, view(desktop).getWidth() - 2f, y + tear + 40f);
        desktop.onRoomChanged();
        idle();

        int[] stayed = bounds(frame(desktop, 1));
        int[] landed = bounds(frame(desktop, 2));
        assertTrue("the torn tab stands in a new bay right of the group it left", landed[0] >= stayed[0] + stayed[2]);
    }

    @Test public void bottomTitlebarsFollowVerticalGapDrag() {
        TilingDesktop desktop = twoRows();
        view(desktop).setLook(titleBarLook(true));
        idle();
        TilingDesktopView.PaneFrame tile = frame(desktop, 1);
        assertTrue(tile.mTabBar.atBottom());
        assertEquals("at rest the bar stands where it was laid out", 0f, tile.titleBarShiftPx(), 0f);

        tile.setDragBox(0f, 0f, tile.getWidth(), tile.getHeight() - 120f);
        assertEquals("the bar is drawn flush with the shortened box", -120f, tile.titleBarShiftPx(), 0.01f);
        tile.setDragBox(0f, 0f, tile.getWidth(), tile.getHeight() + 80f);
        assertEquals("and with the grown one", 80f, tile.titleBarShiftPx(), 0.01f);
        tile.clearDragBox();
        assertEquals(0f, tile.titleBarShiftPx(), 0f);

        view(desktop).setLook(titleBarLook(false));
        idle();
        tile.setDragBox(0f, 0f, tile.getWidth(), tile.getHeight() - 120f);
        assertEquals("a top bar needs no shift", 0f, tile.titleBarShiftPx(), 0f);
    }

    @Test public void liftingATopPaneByItsPillAndHoldingItThereStaysOnTheWorkspace() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        for (int i = 0; i < 2; i++) desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        desktop.movePane(2, Place.workspace(2));
        desktop.movePane(3, Place.workspace(2));
        desktop.focusPane(2);
        idle();
        assertEquals(2f, view(desktop).position(), 0f);
        TilingDesktopView.PaneFrame top = frame(desktop, 2);
        TitleBar.Box pill = top.mTabBar.pillBox();
        int[] at = inRoot(top);
        float x = at[0] + pill.centerX();
        float y = at[1] + pill.centerY();
        assertTrue("the pill stands in the top edge's band", y < 48f * activity.getResources().getDisplayMetrics().density);
        long t0 = android.os.SystemClock.uptimeMillis();
        touch(android.view.MotionEvent.ACTION_DOWN, t0, t0, x, y);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 16, x - 60f, y);
        assertTrue("the lift began a carry", desktop.isNavigating());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(3000L));
        assertEquals("lifting it did not ask to leave", 2f, view(desktop).position(), 0f);

        // The first move after the lift only takes the touch over from the pill.
        touch(android.view.MotionEvent.ACTION_MOVE, t0, android.os.SystemClock.uptimeMillis(), x - 60f, y - 1f);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, android.os.SystemClock.uptimeMillis(), x - 60f, -20f);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(3000L));
        assertEquals("pushing on up does", 1f, view(desktop).position(), 0f);
        touch(android.view.MotionEvent.ACTION_CANCEL, t0, android.os.SystemClock.uptimeMillis(), x - 60f, 0f);
        idle();
    }

    /** Pane 1 carried from Workspace 1's middle to the bottom edge; panes 2 and 3, 3 on Workspace 2. */
    private TilingDesktop carriedToTheBottom() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        for (int i = 0; i < 2; i++) desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        desktop.movePane(3, Place.workspace(2));
        desktop.focusPane(1);
        idle();
        float[] from = centreOf(frame(desktop, 1));
        desktop.toggleNavigation();
        idle();
        long now = android.os.SystemClock.uptimeMillis();
        touch(android.view.MotionEvent.ACTION_DOWN, now, now, from[0], from[1]);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 50L));
        touch(android.view.MotionEvent.ACTION_MOVE, now, android.os.SystemClock.uptimeMillis(), 500f,
            view(desktop).getHeight() - 2f);
        return desktop;
    }

    @Test public void aFingerHeldStillAtAnEdgeGoesOnFromPlaceToPlaceWithReducedMotion() {
        TilingDesktop desktop = carriedToTheBottom();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(3000L));
        assertEquals("past Workspace 2, to the new one below", 3f, view(desktop).position(), 0f);
    }

    @Test public void leavingTheModeWhileTheViewSlidesRestsOnAPlace() {
        host.motion = true;
        TilingDesktop desktop = carriedToTheBottom();
        animatorScale(1f);
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16L));
        try {
            for (int i = 0; i < 100 && view(desktop).position() == 1f; i++)
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32L));
            assertTrue("sliding", view(desktop).position() < 2f);
            view(desktop).moveTo(1, false);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400L));
            assertEquals("nothing is added to the place set", 1f, view(desktop).position(), 0f);
        } finally {
            org.robolectric.shadows.ShadowChoreographer.setPaused(false);
            animatorScale(0f);
        }
        assertTrue(desktop.leaveNavigation());
        idle();
        assertEquals(1f, view(desktop).position(), 0f);
    }

    @Test public void aCarryLetGoWhileTheViewSlidesLandsOnThePlaceItWasGoingTo() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        float[] from = centreOf(frame(desktop, 1));
        desktop.toggleNavigation();
        idle();
        float bottom = view(desktop).getHeight() - 2f;
        long now = android.os.SystemClock.uptimeMillis();
        touch(android.view.MotionEvent.ACTION_DOWN, now, now, from[0], from[1]);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 50L));
        touch(android.view.MotionEvent.ACTION_MOVE, now, android.os.SystemClock.uptimeMillis(), 500f, bottom);
        float seen = 1f;
        // Here animators end at once, and an idle runs every frame waiting; this one is watched frame by frame.
        animatorScale(1f);
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16L));
        try {
            for (int i = 0; i < 100 && seen == 1f; i++) {
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32L));
                seen = view(desktop).position();
            }
            assertTrue("the view slides there, not in one jump: " + seen, seen > 1f && seen < 2f);
            touch(android.view.MotionEvent.ACTION_UP, now, android.os.SystemClock.uptimeMillis(), 500f, bottom);
        } finally {
            org.robolectric.shadows.ShadowChoreographer.setPaused(false);
            animatorScale(0f);
        }
        idle();
        assertEquals("pane 1 went along", Place.workspace(2), desktop.stack().placeOf(1));
    }

    /** The finger that brought a pane to its new window does no more: moving back and letting go leaves it there. */
    @Test public void aSettledPaneStaysWhateverTheFingerDoesNext() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        float[] from = centreOf(frame(desktop, 1));
        desktop.toggleNavigation();
        idle();
        long now = android.os.SystemClock.uptimeMillis();
        touch(android.view.MotionEvent.ACTION_DOWN, now, now, from[0], from[1]);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 50L));
        touch(android.view.MotionEvent.ACTION_MOVE, now, android.os.SystemClock.uptimeMillis(),
            view(desktop).getWidth() - 2f, 600f);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(9000L));
        int[] settled = bounds(frame(desktop, 1));
        assertTrue("right of the pane it left", settled[0] > bounds(frame(desktop, 2))[0]);

        touch(android.view.MotionEvent.ACTION_MOVE, now, android.os.SystemClock.uptimeMillis(), from[0], from[1]);
        touch(android.view.MotionEvent.ACTION_UP, now, android.os.SystemClock.uptimeMillis(), from[0], from[1]);
        idle();

        assertArrayEquals(settled, bounds(frame(desktop, 1)));
    }

    @Test public void floatPillReleaseAfterHoldTimeoutOpensControls() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        desktop.onFloatBoxChanged(2, new com.termux.app.tiling.FloatGeometry.Box(20f, 40f, 300f, 300f));
        idle();
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        TitleBar.Box pill = floating.mBar.pillBox();
        float x = left(floating) + pill.centerX();
        float y = top(floating) + pill.centerY();
        long now = android.os.SystemClock.uptimeMillis();

        touch(android.view.MotionEvent.ACTION_DOWN, now, now, x, y);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 100L));
        touch(android.view.MotionEvent.ACTION_UP, now, android.os.SystemClock.uptimeMillis(), x, y);
        idle();

        assertTrue("a long still press on the pill opens its controls", floatFrame(desktop, 2).mBar.buttonsShowing());
    }

    @Test public void aPaneDroppedOnAnotherPanesTopHalfStandsAboveIt() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        float[] span = {0f, 0f, 1000f, 2000f};
        List<com.termux.app.tiling.navigation.NavigationDrop.Tile> columns = Arrays.asList(
            new com.termux.app.tiling.navigation.NavigationDrop.Tile(1, 0, 0f, 0f, 1000f, 2000f),
            new com.termux.app.tiling.navigation.NavigationDrop.Tile(2, 1, 1020f, 0f, 2020f, 2000f));

        assertTrue(desktop.dropPane(2, 1,
            com.termux.app.tiling.navigation.NavigationDrop.at(columns, 2, 500f, 100f, 30f, span)));
        // The carry\'s end lays the drop out, as onNavigationDrop does.
        desktop.onRoomChanged();
        idle();
        int[] dropped = bounds(frame(desktop, 2));
        int[] target = bounds(frame(desktop, 1));
        assertTrue("it stands over the window it was dropped on", dropped[1] + dropped[3] <= target[1]);
        assertEquals("in its pane, as wide", target[2], dropped[2]);
    }

    @Test public void theTopOfAStackCarriedIntoTheGapBesideItGetsAColumnOfItsOwn() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        assertTrue(desktop.stack().stack(2, 1));
        idle();
        assertEquals(2, desktop.stack().workspace(1).groups().size());
        float[] span = {0f, 0f, 1000f, 2000f};
        List<com.termux.app.tiling.navigation.NavigationDrop.Tile> columns = Arrays.asList(
            new com.termux.app.tiling.navigation.NavigationDrop.Tile(1, 0, 0f, 0f, 1000f, 990f),
            new com.termux.app.tiling.navigation.NavigationDrop.Tile(2, 0, 0f, 1010f, 1000f, 2000f),
            new com.termux.app.tiling.navigation.NavigationDrop.Tile(3, 1, 1020f, 0f, 2020f, 2000f));

        assertTrue(desktop.dropPane(1, 1,
            com.termux.app.tiling.navigation.NavigationDrop.at(columns, 1, 1010f, 500f, 30f, span)));
        idle();
        List<com.termux.app.tiling.TileGroup> groups = desktop.stack().workspace(1).groups();
        assertEquals("window 1 left the stack for a column of its own", 3, groups.size());
        assertEquals(2, groups.get(0).panes().get(0).id());
        assertEquals(1, groups.get(1).panes().get(0).id());
        assertEquals(3, groups.get(2).panes().get(0).id());
    }

    /** Picks pane {@code id} up at its centre, holds at ({@code x}, {@code y}) for {@code holdMs}, lets go there. */
    private void carryAndHold(@NonNull TilingDesktop desktop, long id, float x, float y, long holdMs,
                              @NonNull Runnable whileHeld) {
        float[] from = centreOf(frame(desktop, id));
        desktop.toggleNavigation();
        idle();
        long now = android.os.SystemClock.uptimeMillis();
        touch(android.view.MotionEvent.ACTION_DOWN, now, now, from[0], from[1]);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 50L));
        touch(android.view.MotionEvent.ACTION_MOVE, now, android.os.SystemClock.uptimeMillis(), x, y);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(holdMs));
        whileHeld.run();
        touch(android.view.MotionEvent.ACTION_UP, now, android.os.SystemClock.uptimeMillis(), x, y);
        idle();
    }

    /** A lone window just dropped has its title line at once, not from the next touch on. */
    @Test public void aWindowCarriedIntoAnEmptyWorkspaceShowsItsTitleLine() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(new PaneLook.Source() {
            @Override public int gapDp() { return 4; }
            @Override public int cornerDp() { return 12; }
            @Override public int glassOpacity() { return 100; }
            @Override public int glassBlurDp() { return 0; }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @Override public boolean frameSinglePane() { return false; }
        });
        float[] share = {-1f};
        desktop.setTitleLineSink((windows, atBottom, atOnce) -> { });
        desktop.setTitleLineShare((s, atOnce) -> share[0] = s);
        desktop.setTitleLineBand(new android.graphics.Rect(0, 0, 400, 40), 0f, false);
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();

        // Asked soon after, the finger still down: its lift, or the rest a while later, renders again.
        carryAndHold(desktop, 1, 200f, view(desktop).getHeight() - 2f, 1500L, () -> {
            assertEquals(Place.workspace(2), desktop.stack().placeOf(1));
            assertTrue(frame(desktop, 1).inLine());
            assertEquals(1f, share[0], 0.001f);
        });
    }

    @Test public void aCarryHeldAtTheBottomMakesAWorkspaceBelowAndNeverReachesHome() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        float[] from = centreOf(frame(desktop, 2));
        desktop.toggleNavigation();
        idle();
        long now = android.os.SystemClock.uptimeMillis();
        touch(android.view.MotionEvent.ACTION_DOWN, now, now, from[0], from[1]);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 50L));
        // Up into Home: blocked, the view never leaves the first Workspace.
        touch(android.view.MotionEvent.ACTION_MOVE, now, android.os.SystemClock.uptimeMillis(), from[0], 4f);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(4000L));
        assertTrue("Home stays out of reach: " + view(desktop).position(), view(desktop).position() >= 0.99f);
        touch(android.view.MotionEvent.ACTION_MOVE, now, android.os.SystemClock.uptimeMillis(), from[0], 1995f);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(4000L));
        touch(android.view.MotionEvent.ACTION_UP, now, android.os.SystemClock.uptimeMillis(), from[0], 1995f);
        idle();

        assertEquals("a Workspace below the last, and the drop lands there", Place.workspace(2),
            desktop.stack().placeOf(2));
        assertEquals(Place.workspace(1), desktop.stack().placeOf(1));
    }

    @Test public void aTapThatStopsASettleFindsThePaneWhereItIsDrawn() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.toggleNavigation();
        idle();
        float height = view(desktop).getHeight();

        // Slid most of the way to Home and let go: the view settles on Home, still sliding.
        drag(500f, 300f, 0f, height * 0.6f);
        assertTrue("the settle is still on its way: " + view(desktop).position() + " moving=" + view(desktop).isMoving(),
            view(desktop).position() > 0.1f);
        // Workspace 1's pane is still drawn on the lower part of the screen: a tap there takes it.
        tap(500f, height * 0.85f);
        idle();

        assertFalse("the tap took a window and left the mode", desktop.isNavigating());
        assertEquals(Place.workspace(1), desktop.front());
        assertEquals(1, desktop.frontFocusedPaneId());
    }

    @Test public void aLongPressOnAFloatPicksNothingUpAndATapTakesTheFloat() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FLOAT));
        desktop.stack().focusPane(1);
        idle();
        float[] onFloat = centreOf(floatFrame(desktop, 2));

        desktop.toggleNavigation();
        idle();
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, onFloat[0], onFloat[1], 0);
        root.dispatchTouchEvent(down);
        down.recycle();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 50L));
        assertEquals("the tile under the Float is not picked up", 1f, frame(desktop, 1).getAlpha(), 0.001f);
        // Nothing picked up, the lift where it landed is a tap: on the Float, not the tile.
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, android.os.SystemClock.uptimeMillis(),
            android.view.MotionEvent.ACTION_UP, onFloat[0], onFloat[1], 0);
        root.dispatchTouchEvent(up);
        up.recycle();
        idle();
        assertFalse(desktop.isNavigating());
        assertEquals("the Float over the tile took the tap", 2, desktop.stack().focusedPaneId());
    }

    @Test public void overlappingFloatsGiveTheTapToTheOneDrawnOnTop() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FLOAT));
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FLOAT));
        desktop.stack().focusPane(1);
        idle();
        TilingDesktopView.FloatFrame a = floatFrame(desktop, 2);
        TilingDesktopView.FloatFrame b = floatFrame(desktop, 3);
        assertSame(a.getParent(), b.getParent());
        android.view.ViewGroup layer = (android.view.ViewGroup) a.getParent();
        long onTop = layer.indexOfChild(b) > layer.indexOfChild(a) ? 3 : 2;
        int[] pa = bounds(a);
        int[] pb = bounds(b);
        // A point both hold.
        float x = (Math.max(pa[0], pb[0]) + Math.min(pa[0] + pa[2], pb[0] + pb[2])) / 2f;
        float y = (Math.max(pa[1], pb[1]) + Math.min(pa[1] + pa[3], pb[1] + pb[3])) / 2f;
        assertTrue("the two Floats overlap", x > Math.max(pa[0], pb[0]) && y > Math.max(pa[1], pb[1]));
        int[] origin = new int[2];
        int[] layerAt = new int[2];
        root.getLocationInWindow(origin);
        layer.getLocationInWindow(layerAt);

        desktop.toggleNavigation();
        idle();
        tap(x + layerAt[0] - origin[0], y + layerAt[1] - origin[1]);
        idle();
        assertFalse(desktop.isNavigating());
        assertEquals(onTop, desktop.stack().focusedPaneId());
    }

    @Test public void aTapOnAHomeFloatTakesItAndLeavesTheMode() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11, 22));
        TilingDesktop desktop = start();
        long id = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        desktop.onRoomChanged();
        idle();
        float[] at = centreOf(floatFrame(desktop, id));

        desktop.toggleNavigation();
        idle();
        tap(at[0], at[1]);
        idle();

        assertFalse("the tap left the mode", desktop.isNavigating());
        assertEquals(id, desktop.stack().focusedPaneId());
    }

    @Test public void aPanePickedUpInTheEdgeBandPansWithoutMoving() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        float[] mid = centreOf(frame(desktop, 2));
        float x = mid[0];
        float y = mid[1] + frame(desktop, 2).getHeight() / 2f - 4f;

        desktop.toggleNavigation();
        idle();
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        root.dispatchTouchEvent(down);
        down.recycle();
        // Picked up and held still, no move at all.
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(3000L));
        assertTrue("the view moved on", view(desktop).position() > 1.5f);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, android.os.SystemClock.uptimeMillis(),
            android.view.MotionEvent.ACTION_UP, x, y, 0);
        root.dispatchTouchEvent(up);
        up.recycle();
        idle();
        assertEquals(Place.workspace(2), desktop.stack().placeOf(2));
    }

    /** A long press at ({@code x}, {@code y}), moved last to ({@code moveX}, {@code moveY}), let go at ({@code upX}, {@code upY}). */
    private void carry(float x, float y, float moveX, float moveY, float upX, float upY) {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        root.dispatchTouchEvent(down);
        down.recycle();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 50L));
        long later = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent move = android.view.MotionEvent.obtain(now, later,
            android.view.MotionEvent.ACTION_MOVE, moveX, moveY, 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, later + 16,
            android.view.MotionEvent.ACTION_UP, upX, upY, 0);
        root.dispatchTouchEvent(move);
        root.dispatchTouchEvent(up);
        move.recycle();
        up.recycle();
        idle();
    }

    /** A long press at ({@code x}, {@code y}) in navigation mode, carried to ({@code toX}, {@code toY}) and let go. */
    private void carry(float x, float y, float toX, float toY) {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        root.dispatchTouchEvent(down);
        down.recycle();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 50L));
        long later = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent move = android.view.MotionEvent.obtain(now, later,
            android.view.MotionEvent.ACTION_MOVE, toX, toY, 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, later + 16,
            android.view.MotionEvent.ACTION_UP, toX, toY, 0);
        root.dispatchTouchEvent(move);
        root.dispatchTouchEvent(up);
        move.recycle();
        up.recycle();
        idle();
    }

    /** {@code view}'s middle in the root's coordinates. */
    @NonNull private float[] centreOf(@NonNull View view) {
        int[] at = new int[2];
        int[] origin = new int[2];
        view.getLocationInWindow(at);
        root.getLocationInWindow(origin);
        return new float[] {at[0] - origin[0] + view.getWidth() / 2f, at[1] - origin[1] + view.getHeight() / 2f};
    }

    private void tap(float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 16,
            android.view.MotionEvent.ACTION_UP, x, y, 0);
        root.dispatchTouchEvent(down);
        root.dispatchTouchEvent(up);
        down.recycle();
        up.recycle();
    }

    // --- full screen (#426) ---

    @Test public void aFullScreenPaneTakesTheWholeRoomAndTheOthersWait() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        View view = desktop.view();
        long focused = desktop.stack().focusedPaneId();
        int[] before = bounds(frame(desktop, focused));
        assertTrue("air round a tiled window", before[2] < view.getWidth());
        assertNotNull(frameOrNull(desktop, 1));

        assertTrue(desktop.setFrontFullScreen(true));
        idle();

        assertTrue(desktop.frontFullScreen());
        int[] full = bounds(frame(desktop, focused));
        assertEquals(view.getWidth(), full[2]);
        assertEquals(view.getHeight(), full[3]);
        assertEquals(0, full[0]);
        assertEquals(0, full[1]);
        assertNull(frameOrNull(desktop, 1));

        assertTrue(desktop.setFrontFullScreen(false));
        idle();
        assertFalse(desktop.frontFullScreen());
        assertEquals(before[2], bounds(frame(desktop, focused))[2]);
        assertNotNull(frameOrNull(desktop, 1));
    }

    /** The camera in the middle of the test's 1000 px wide window. */
    private static final int[] CAMERA = {430, 0, 570, 136};

    @Test public void aFullScreenPanesGroundRunsToTheScreensEdgesWithItsTextUnderTheCamera() {
        TilingDesktop desktop = start();
        boolean[] bare = {false};
        desktop.setBareGroundSink((ground, isBare) -> bare[0] = isBare);
        desktop.setFullScreenTop(true, CAMERA, 0f);
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        idle();
        long focused = desktop.stack().focusedPaneId();
        assertFalse("split: framed", bare[0]);

        assertTrue(desktop.setFrontFullScreen(true));
        idle();
        TilingDesktopView.PaneFrame full = frame(desktop, focused);
        assertTrue("no rim or corners, its ground told to the screen's edges", full.bare() && bare[0]);
        assertEquals(0, bounds(full)[1]);
        assertEquals("text clear of the camera", 136, textTop(full));

        assertTrue(desktop.setFrontFullScreen(false));
        idle();
        assertFalse("framed again", frame(desktop, focused).bare() || bare[0]);
    }

    @Test public void inFullScreenSplitPanesRunUpToTheScreensTopWithTheirNameBesideTheCamera() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        idle();
        long lower = desktop.stack().focusedPaneId();
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        int underBars = textTop(top);

        desktop.setFullScreenTop(true, CAMERA, 0f);
        idle();
        assertEquals("text clear of the camera", 136, screenTop(top) + textTop(top));
        TilingTabStrip bar = (TilingTabStrip) fieldOf(top, "mTabBar");
        assertEquals("the name beside it, at the pane's own top", 0f, bar.topOffset(), 0f);
        assertEquals("the pane below keeps its text", underBars, textTop(frame(desktop, lower)));

        desktop.setFullScreenTop(false, null, 0f);
        idle();
        assertEquals("as it was", underBars, textTop(top));
    }

    /** A pane is measured where its window rests: scrolling to the next window resizes no shell. */
    @Test public void inFullScreenTheNextWindowsPanesClearTheCameraBeforeTheyAreInFront() {
        TilingDesktop desktop = start();
        desktop.setFullScreenTop(true, CAMERA, 0f);
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        desktop.split();
        idle();
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        assertEquals("the window behind", 136, screenTop(top) + textTop(top));
        TilingDesktopView.PaneFrame front = frame(desktop, 3);
        assertEquals("the window in front", 136, screenTop(front) + textTop(front));
    }

    /** Lines that scrolled away would show behind the camera. */
    @Test public void aFullScreenPaneShowsNoOldLinesBehindTheCamera() {
        TilingDesktop desktop = start();
        desktop.setTopRowShowsHistory(true);
        desktop.run(TilingInput.Command.DOWN);
        assertTrue(desktop.setFrontFullScreen(true));
        desktop.setFullScreenTop(true, CAMERA, 0f);
        idle();
        assertFalse((Boolean) fieldOf(frame(desktop, desktop.stack().focusedPaneId()), "mBareHistory"));
    }

    /** How far down the frame its text starts, px. */
    private static int textTop(TilingDesktopView.PaneFrame frame) {
        return frame.getPaddingTop() + frame.textTopInsetPx();
    }

    private static int screenTop(View view) {
        int[] at = new int[2];
        view.getLocationInWindow(at);
        return at[1];
    }

    @Test public void aFloatInFullScreenFillsTheRoomWithoutAFloatFrameAndComesBack() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        idle();
        long id = desktop.stack().focusedPaneId();
        assertTrue(desktop.stack().pane(id).isFloat());
        View view = desktop.view();
        int[] count = new int[1];
        ((TilingDesktopView) view).forEachFloat((paneId, frame) -> { if (paneId == id) count[0]++; });
        assertEquals("a Float in its box", 1, count[0]);

        assertTrue(desktop.setFrontFullScreen(true));
        idle();

        count[0] = 0;
        ((TilingDesktopView) view).forEachFloat((paneId, frame) -> { if (paneId == id) count[0]++; });
        assertEquals("no float frame under the full-screen one", 0, count[0]);
        int[] full = bounds(frame(desktop, id));
        assertEquals(view.getWidth(), full[2]);
        assertEquals(view.getHeight(), full[3]);

        assertTrue(desktop.setFrontFullScreen(false));
        idle();
        count[0] = 0;
        ((TilingDesktopView) view).forEachFloat((paneId, frame) -> { if (paneId == id) count[0]++; });
        assertEquals("back in its box", 1, count[0]);
    }

    @Test public void aFullScreenPaneIsResizedInALayoutPassOfItsOwnNotInsideTheDesktops() {
        // Round 2: entering full screen rendered the panes from inside the layout pass that grew
        // the desktop (onSizeChanged); the pane kept the room it had and stopped where the bar had
        // stood. The grown room is rendered after that pass and laid out in the next one.
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        long focused = desktop.stack().focusedPaneId();
        View view = desktop.view();
        assertTrue(desktop.setFrontFullScreen(true));
        idle();
        int before = bounds(frame(desktop, focused))[3];

        // The bar goes down to its handle: the desktop's layout pass grows it over the bar's room.
        view.setLayoutParams(new FrameLayout.LayoutParams(1000, 2240));
        View top = root.getRootView();
        top.measure(View.MeasureSpec.makeMeasureSpec(top.getWidth(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(top.getHeight(), View.MeasureSpec.EXACTLY));
        top.layout(top.getLeft(), top.getTop(), top.getRight(), top.getBottom());
        assertEquals(2240, view.getHeight());
        assertEquals("no window layout written inside the desktop's layout pass", before,
            bounds(frame(desktop, focused))[3]);

        idle();
        assertEquals("down to the handle", view.getHeight(), bounds(frame(desktop, focused))[3]);
    }

    /**
     * 12-16: entering full screen resized the pane's shell two or three times. The render laid
     * the panes out for the old room, and the pass that grew the desktop gave the pane that stale
     * size before the render it posted gave the right one. The grid holds from the start of that
     * pass to the layout of that render: the shell hears one size, the last.
     */
    @Test public void enteringFullScreenReachesTheShellAsOneSize() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        holdTheGridThroughAScheduler();
        long focused = desktop.stack().focusedPaneId();
        TerminalView view = host.panes.getViewForSession(host.live.get(desktop.handleOf(focused)));
        assertNotNull(view);
        List<Integer> heard = new ArrayList<>();
        view.setSizeUpdateObserverForTests(v -> heard.add(v.getHeight()));

        // The bar's room goes to the Workspaces in the same step as the pane goes full screen.
        assertTrue(desktop.setFrontFullScreen(true));
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 2240));
        idle();

        assertEquals("the shell hears one size, the full-screen one: " + heard,
            java.util.Collections.singletonList(view.getHeight()), heard);
        assertEquals(desktop.view().getHeight(), bounds(frame(desktop, focused))[3]);
    }

    /**
     * Review of fix/full-screen-one-resize: the hold for a room change dropped the size of the
     * panes laid out but not shown (the next Workspace, kept warm), so they slid in on the old
     * grid and reflowed only on landing. They take the new room with the ones shown.
     */
    @Test public void aRoomChangeSizesTheHiddenNeighboursPanesToo() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        startWorkspace(desktop);
        idle();
        long next = desktop.stack().focusedPaneId();
        desktop.run(TilingInput.Command.UP);
        idle();
        holdTheGridThroughAScheduler();
        TerminalView view = host.panes.getViewForSession(host.live.get(desktop.handleOf(next)));
        assertNotNull("the next Workspace's pane is kept warm", view);
        assertFalse("and is not shown", view.isShown());
        List<Integer> heard = new ArrayList<>();
        view.setSizeUpdateObserverForTests(v -> heard.add(v.getHeight()));

        // The keyboard comes up: the Workspaces' room gets shorter.
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 1400));
        idle();

        assertTrue("laid out shorter", view.getHeight() > 0 && view.getHeight() < 1400);
        assertEquals("its shell hears the new room before it slides in: " + heard,
            java.util.Collections.singletonList(view.getHeight()), heard);
    }

    /** The grid's holds go through a scheduler on the main looper, as the activity wires them. */
    private void holdTheGridThroughAScheduler() {
        android.os.Handler handler = new android.os.Handler(Looper.getMainLooper());
        TerminalPaneController panes = host.panes;
        panes.setGeometryScheduler(new com.termux.app.terminal.GeometryScheduler(
            new com.termux.app.terminal.GeometryScheduler.Host() {
                @Override public void postFrame(@NonNull Runnable frame) { handler.post(frame); }
                @Override public void postAfterLayout(@NonNull Runnable afterLayout) { handler.post(afterLayout); }
                @Override public void postDelayed(@NonNull Runnable runnable, long delayMs) {
                    handler.postDelayed(runnable, delayMs);
                }
                @Override public void removeCallbacks(@NonNull Runnable runnable) { handler.removeCallbacks(runnable); }
                @Override public void runPass(@NonNull com.termux.app.terminal.GeometryScheduler.Reason reason) { }
                @Override public void beginGridHold() { panes.beginHostSurfaceResize(); }
                @Override public void finishGridHold() { panes.finishHostSurfaceResizeKeepingBottom(); }
                @Override public long layoutInputsKey() { return 0L; }
                @Override public boolean isAlive() { return true; }
            }));
    }

    @Test public void aTerminalResizedWhileHiddenUnderAHoldIsSizedWhenShownAgain() {
        // Review of round 2 (landscape): a pane laid out at the rotated width while the grid was
        // held, and hidden when the hold ended, lost that size; shown again at the same pixel size
        // its shell kept the old columns. The desktop sizes its shown terminals after each render.
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TerminalSession shell = host.live.get(desktop.handleOf(1));
        TerminalView view = host.panes.getViewForSession(shell);
        assertNotNull(view);
        int portrait = view.getWidth();
        List<Integer> sizedAt = new ArrayList<>();
        view.setSizeUpdateObserverForTests(v -> {
            if (v.isShown()) sizedAt.add(v.getWidth());
        });

        // A rotation: the grid is held while the desktop widens; the pane is hidden (Home in
        // front) when the hold ends, so the size it was laid out at is dropped.
        host.panes.beginHostSurfaceResize();
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1800, 1000));
        idle();
        desktop.run(TilingInput.Command.UP);
        idle();
        host.panes.finishHostSurfaceResizeKeepingBottom();
        idle();
        int wide = view.getWidth();
        assertTrue("laid out wider: " + wide + " vs " + portrait, wide > portrait);
        sizedAt.clear();

        desktop.run(TilingInput.Command.DOWN);
        idle();
        assertTrue("shown again, its grid is sized at the width it stands at: " + sizedAt,
            sizedAt.contains(wide));
    }

    @Test public void aPortraitWorkspaceWiderThanTallStillOpensPortraitWidths() {
        // Review of round 2: the keyboard can leave a portrait Workspace wider than tall; it is still
        // a portrait one. Round 3's review ruling: Split follows the pane's own shape, so a pane
        // wider than tall splits side by side even there.
        TilingDesktop desktop = start();
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 600));
        idle();
        desktop.run(TilingInput.Command.DOWN);
        desktop.split();
        idle();

        assertFalse(desktop.landscapeNow());
        assertEquals("side by side, two columns", 2, desktop.stack().workspace(1).groups().size());
    }

    @Test public void theFullScreenToolTogglesAndHomeHasNone() {
        TilingDesktop desktop = start();
        assertFalse(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FULLSCREEN));
        assertFalse(desktop.setFrontFullScreen(true));
        desktop.run(TilingInput.Command.DOWN);
        idle();

        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FULLSCREEN));
        assertTrue(desktop.frontFullScreen());
        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FULLSCREEN));
        assertFalse(desktop.frontFullScreen());
    }

    @Test public void renamingAWorkspaceReDrawsAndIsSaved() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        int[] told = {0};
        desktop.setFrontListener(() -> told[0]++);

        assertTrue(desktop.renameWorkspace(1, "Mail"));
        idle();

        assertEquals("Mail", desktop.stack().workspace(1).name());
        assertTrue("the front is told, so the bar draws it again", told[0] > 0);
        desktop.onPause();
        TilingDesktopStore.Saved saved = store.load();
        assertNotNull(saved);
        assertEquals("Mail", saved.stack.workspace(1).name());
        assertFalse("no such Workspace", desktop.renameWorkspace(99, "x"));
    }

    @Test public void fullScreenIsSavedAndComesBackAfterARestart() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        desktop.setFrontFullScreen(true);
        desktop.onPause();
        TilingDesktopStore.Saved saved = store.load();
        assertNotNull(saved);
        assertNotNull(saved.stack.fullScreenPane(saved.stack.current().workspaceNumber()));
    }

    @Test public void everyPageStandsInItsOwnRoomAcrossAFullScreenAndATiledWorkspace() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        startWorkspace(desktop);
        desktop.run(TilingInput.Command.UP);
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        int[] normal = view.pageAt(1).viewportBounds();
        assertTrue("air round a tiled page", normal[0] > 0 && normal[2] < view.getWidth());

        // Workspace 1 full screen, Workspace 2 (a neighbour in the crossing) tiled.
        assertTrue(desktop.setFrontFullScreen(true));
        idle();
        int[] full = view.pageAt(1).viewportBounds();
        assertEquals(0, full[0]);
        assertEquals(view.getWidth(), full[2]);
        assertArrayEquals(normal, view.pageAt(2).viewportBounds());

        // Stepping to the tiled Workspace: the full-screen one stays a neighbour in its own room.
        desktop.run(TilingInput.Command.DOWN);
        idle();
        assertEquals(view.getWidth(), view.pageAt(1).viewportBounds()[2]);
        assertArrayEquals(normal, view.pageAt(2).viewportBounds());

        // The tiled one in front goes full screen too; a neighbour that is itself full screen is laid out so.
        assertTrue(desktop.setFrontFullScreen(true));
        idle();
        assertEquals(view.getWidth(), view.pageAt(2).viewportBounds()[2]);
        assertEquals(view.getWidth(), view.pageAt(1).viewportBounds()[2]);
        assertEquals(view.getWidth(), bounds(frame(desktop, desktop.stack().focusedPaneId()))[2]);
        desktop.run(TilingInput.Command.UP);
        idle();
        assertEquals(view.getWidth(), bounds(frame(desktop, desktop.stack().focusedPaneId()))[2]);
    }

    // --- Dwindle (#420) ---

    // --- Floats and Pin (#421) ---

    @Test public void floatingTheFocusedPaneLiftsItAboveItsWorkspacesTilesAndKeepsTheKeyboard() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();

        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FLOAT));
        idle();

        assertTrue(desktop.stack().pane(2).isFloat());
        assertEquals("floating never moves the focus", 2, desktop.stack().focusedPaneId());
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        assertTrue("on its Workspace's page, over the tiles", pageOf(floating) != null);
        assertFalse(floating.getParent() == view(desktop).pinnedLayer());
        assertTrue(shown(floating, host.created.get(1)));
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(2)), host.panes.focusedHomeFloat());
        assertNotNull("a Float is given a box where a new one opens", desktop.stack().pane(2).floatBox());
        assertEquals("the tile left has the Workspace's whole width",
            bounds(frame(desktop, 1))[2], (int) Math.round(view(desktop).getWidth()
                - 2 * TilingDesktopView.EDGE_DP * activity.getResources().getDisplayMetrics().density));

        assertTrue(desktop.toggleFrontFloat());
        idle();
        assertFalse(desktop.stack().pane(2).isFloat());
        assertNull(view(desktop).floatFrameOf(2));
        assertTrue("a tile again", shown(frame(desktop, 2), host.created.get(1)));
    }

    /** A Float's place survives the render its own toggle runs: it tiles back where it left. */
    @Test public void aFloatReturnsToItsFirstWindowAfterRendering() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        int[] first = bounds(frame(desktop, 1));
        int[] second = bounds(frame(desktop, 2));
        assertTrue(desktop.focusPane(1));
        assertTrue(desktop.toggleFrontFloat());
        idle();
        assertTrue(desktop.stack().pane(1).isFloat());
        assertTrue(desktop.toggleFrontFloat());
        idle();
        assertFalse(desktop.stack().pane(1).isFloat());
        assertArrayEquals("window 1 is where it was", first, bounds(frame(desktop, 1)));
        assertArrayEquals("window 2 is where it was", second, bounds(frame(desktop, 2)));
    }

    @Test public void pinShowsTheFloatOnEveryWorkspaceAndUnpinReturnsItToItsOwn() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_PIN));
        idle();
        assertTrue(desktop.stack().pane(2).isPinned());
        assertSame("one frame, over every page", view(desktop).pinnedLayer(), floatFrame(desktop, 2).getParent());

        // Three Workspaces down, after the dwell, Workspace 1 is no longer live: its tile parks,
        // its pinned Float shows (live pane residency: two away is the band, where it stays).
        startWorkspace(desktop);
        startWorkspace(desktop);
        startWorkspace(desktop);
        idle();
        pastTheDwell();
        assertEquals(Place.workspace(4), desktop.front());
        assertNull(frameOrNull(desktop, 1));
        assertSame(view(desktop).pinnedLayer(), floatFrame(desktop, 2).getParent());
        assertTrue(shown(floatFrame(desktop, 2), host.created.get(1)));
        assertEquals("still Workspace 1's", Place.workspace(1), desktop.stack().placeOf(2));

        for (int i = 0; i < 3; i++) desktop.run(TilingInput.Command.UP);
        idle();
        assertTrue(desktop.focusPane(2));
        assertTrue(desktop.toggleFrontPin());
        idle();
        assertFalse(desktop.stack().pane(2).isPinned());
        assertNotNull("back on its own page", pageOf(floatFrame(desktop, 2)));
        for (int i = 0; i < 3; i++) desktop.run(TilingInput.Command.DOWN);
        idle();
        pastTheDwell();
        assertNull("not shown on another Workspace", frameOrNull(desktop, 2));
    }

    @Test public void onHomeThePinnedFloatsLeaveWithTheWorkspaces() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        desktop.toggleFrontPin();

        desktop.home();
        idle();

        assertNull("pinned Floats show on Workspaces, not Home", view(desktop).floatFrameOf(2));
        assertNull(host.panes.focusedHomeFloat());
    }

    @Test public void aPressOnAPinnedFloatOfAnotherWorkspaceBringsItIntoThisOne() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        desktop.toggleFrontPin();
        startWorkspace(desktop);
        idle();
        assertEquals(3, desktop.frontFocusedPaneId());

        desktop.onPanePressed(2, TilingDesktop.NO_TOUCH);
        idle();

        assertEquals(Place.workspace(2), desktop.stack().placeOf(2));
        assertEquals(2, desktop.frontFocusedPaneId());
        assertTrue(desktop.stack().pane(2).isPinned());
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(2)), host.panes.focusedHomeFloat());
    }

    @Test public void floatsTheirBoxesAndPinsSurviveARestart() {
        TilingDesktop first = start();
        first.run(TilingInput.Command.DOWN);
        first.run(TilingInput.Command.NEW_PANE);
        first.run(TilingInput.Command.NEW_PANE);
        first.toggleFrontFloat();
        first.toggleFrontPin();
        first.focusPane(2);
        first.toggleFrontFloat();
        com.termux.app.tiling.FloatGeometry.Box box = new com.termux.app.tiling.FloatGeometry.Box(20f, 30f, 400f, 300f);
        first.onFloatBoxChanged(2, box);
        idle();
        first.onPause();
        restartActivity(first);

        TilingDesktop second = start();

        assertTrue(second.stack().pane(2).isFloat());
        assertFalse(second.stack().pane(2).isPinned());
        assertEquals(box, second.stack().pane(2).floatBox());
        assertTrue(second.stack().pane(3).isFloat());
        assertTrue(second.stack().pane(3).isPinned());
        assertNotNull(second.stack().pane(3).floatBox());
        assertSame(view(second).pinnedLayer(), floatFrame(second, 3).getParent());
        assertNotNull(pageOf(floatFrame(second, 2)));
        float density = activity.getResources().getDisplayMetrics().density;
        assertEquals(Math.round(400f * density), floatFrame(second, 2).getLayoutParams().width);
    }

    @Test public void aDragOnTheNameStripMovesTheFloatAndACornerDragSizesIt() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        desktop.onFloatBoxChanged(2, new com.termux.app.tiling.FloatGeometry.Box(20f, 40f, 300f, 300f));
        idle();
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        float density = activity.getResources().getDisplayMetrics().density;
        float x = left(floating) + 40f * density;
        float y = top(floating) + 6f * density;

        drag(x, y, 60f * density, 50f * density);
        idle();

        com.termux.app.tiling.FloatGeometry.Box moved = desktop.stack().pane(2).floatBox();
        assertEquals(80f, moved.left, 0.6f);
        assertEquals(90f, moved.top, 0.6f);
        assertEquals(300f, moved.width, 0.01f);

        floating = floatFrame(desktop, 2);
        assertEquals("the move's offset went with the new margins", 0f, floating.getTranslationX(), 0.01f);
        float cornerX = left(floating) + floating.getWidth() - 8f * density;
        float cornerY = top(floating) + floating.getHeight() - 8f * density;
        drag(cornerX, cornerY, 40f * density, 30f * density);
        idle();

        com.termux.app.tiling.FloatGeometry.Box sized = desktop.stack().pane(2).floatBox();
        assertEquals(80f, sized.left, 0.6f);
        assertEquals(340f, sized.width, 0.6f);
        assertEquals(330f, sized.height, 0.6f);
        assertEquals(Math.round(340f * density), floatFrame(desktop, 2).getLayoutParams().width);
    }

    /**
     * Review of round 3: Overview's Home page card drove the desktop before the wall, which owns
     * Home's page; the desktop read the wall's old page back. The desktop follows the wall: going
     * to a Home page lands where the wall stands, so the wall must move first.
     */
    @Test public void goingToAHomePageFollowsTheWallsPage() {
        host.homeIds = new ArrayList<>(Arrays.asList(11, 22));
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();

        // The wall has moved first (the activity's order): the desktop lands on that page.
        host.homePage = 1;
        assertTrue(desktop.goTo(Place.home(1)));
        idle();
        assertEquals(Place.home(1), desktop.front());

        // With the wall left behind, the desktop reads its old page back: the order matters.
        desktop.run(TilingInput.Command.DOWN);
        idle();
        host.homePage = 0;
        desktop.goTo(Place.home(1));
        idle();
        assertEquals(Place.home(0), desktop.front());
    }

    @Test public void focusingAFloatOfAnotherHomePageTurnsHomeThereAndShowsIt() {
        host.homeIds = new ArrayList<>(Arrays.asList(11, 22));
        TilingDesktop desktop = start();
        desktop.setHomeTurner(host::showHomePage);
        long id = desktop.stack().openIn(Place.home(1), PaneSpec.shell(null), true);
        idle();
        assertTrue(desktop.setPaneMinimised(id, true));
        idle();

        assertTrue(desktop.focusPane(id));
        idle();

        assertEquals("Home turned to the Float's page", Arrays.asList(1), host.shownPages);
        assertEquals(Place.home(1), desktop.front());
        assertFalse("it is back", desktop.stack().pane(id).isMinimised());
        assertEquals(id, desktop.stack().focusedPaneId());
    }

    @Test public void focusingAFloatOfTheHomePageShownTurnsNothing() {
        TilingDesktop desktop = start();
        desktop.setHomeTurner(host::showHomePage);
        desktop.newFloatHere();
        idle();
        long id = desktop.stack().focusedPaneId();
        desktop.setPaneMinimised(id, true);
        idle();

        assertTrue(desktop.focusPane(id));

        assertTrue(host.shownPages.isEmpty());
        assertFalse(desktop.stack().pane(id).isMinimised());
    }

    @Test public void theMinimisedPanesInFrontAreTheHomePageShownsOnly() {
        host.homeIds = new ArrayList<>(Arrays.asList(11, 22));
        TilingDesktop desktop = start();
        long here = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        long open = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        long there = desktop.stack().openIn(Place.home(1), PaneSpec.shell(null), true);
        idle();
        desktop.setPaneMinimised(here, true);
        desktop.setPaneMinimised(there, true);
        idle();

        List<Long> ids = new ArrayList<>();
        for (TilingPane pane : desktop.frontMinimised()) ids.add(pane.id());
        assertEquals(Arrays.asList(here), ids);
        assertNotEquals("each Float of a page has its own hue", desktop.hueOf(here), desktop.hueOf(open));
    }

    @Test public void aTurnBetweenPagesWithoutFloatsRendersOnceThePageStands() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11, 22, 33));
        TilingDesktop desktop = start();
        long id = desktop.stack().openIn(Place.home(2), PaneSpec.shell(null), true);
        desktop.onRoomChanged();
        idle();
        int[] fronts = {0};
        desktop.setFrontListener(() -> fronts[0]++);

        host.homePage = 1;
        desktop.onHomePagesChanged(true);
        assertEquals("the page is known at once", Place.home(1), desktop.front());
        assertEquals("nothing in sight to render: the Dock's pages hear of the turn, and that is all", 1, fronts[0]);
        desktop.onHomePageAtRest();
        int rendered = fronts[0];
        assertNotEquals("rendered as it stands", 1, rendered);
        desktop.onHomePageAtRest();
        assertEquals("rendered once", rendered, fronts[0]);
        desktop.onHomePagesChanged(false);
        assertEquals("the same page again: heard, not rendered", rendered + 1, fronts[0]);

        host.homePage = 2;
        desktop.onHomePagesChanged(true);
        assertNotNull("a page with a Float shows it as it comes in", view(desktop).floatFrameOf(id));
    }

    @Test public void aHomePagesFloatStandsInHomesFloatLayerOnItsPageOnly() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11, 22));
        TilingDesktop desktop = start();
        assertEquals(2, desktop.stack().homePageCount());
        long id = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        desktop.onRoomChanged();
        idle();

        TilingDesktopView.FloatFrame floating = floatFrame(desktop, id);
        assertSame(host.homeLayer, floating.getParent());
        assertTrue(shown(floating, host.created.get(host.created.size() - 1)));
        desktop.onPanePressed(id, TilingDesktop.NO_TOUCH);
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(id)), host.panes.focusedHomeFloat());
        assertFalse("Home's windows are all Floats", desktop.toggleFrontFloat());

        host.homePage = 1;
        desktop.onHomePagesChanged(false);
        idle();
        assertEquals(Place.home(1), desktop.front());
        assertNull("another page's Float is not shown", view(desktop).floatFrameOf(id));
        assertNull(host.panes.focusedHomeFloat());

        host.homePage = 0;
        desktop.onHomePagesChanged(false);
        desktop.onPanePressed(id, TilingDesktop.NO_TOUCH);
        assertTrue(desktop.toggleFrontPin());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        assertSame("pinned, it stands over the Workspace", view(desktop).pinnedLayer(),
            floatFrame(desktop, id).getParent());
        assertEquals(Place.home(0), desktop.stack().placeOf(id));
    }

    /** The first finger's lift puts the Float down, or sizes it, where it stood; one still on it changes nothing. */
    @Test public void aSecondFingerDoesNotTakeAFloat() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        desktop.onFloatBoxChanged(2, new com.termux.app.tiling.FloatGeometry.Box(20f, 40f, 300f, 300f));
        idle();
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        float density = activity.getResources().getDisplayMetrics().density;
        float x = left(floating) + 4f * density;
        float y = top(floating) + 150f * density;
        new com.termux.app.touch.Fingers(root).down(0, x, y).move(0, x + 30f * density, y)
            .down(1, x + 200f * density, y + 100f * density).up(0).move(1, x + 210f * density, y + 110f * density).up(1);
        idle();
        assertEquals("moved by the first finger", 50f, desktop.stack().pane(2).floatBox().left, 0.6f);
        assertEquals("and by nothing else", 40f, desktop.stack().pane(2).floatBox().top, 0.6f);

        floating = floatFrame(desktop, 2);
        x = left(floating) + floating.getWidth() - 8f * density;
        y = top(floating) + floating.getHeight() - 8f * density;
        new com.termux.app.touch.Fingers(root).down(0, x, y).move(0, x + 40f * density, y + 30f * density)
            .down(1, x - 100f * density, y - 100f * density).up(0).move(1, x - 110f * density, y - 110f * density).up(1);
        idle();
        assertEquals("sized by the first finger", 340f, desktop.stack().pane(2).floatBox().width, 0.6f);
        assertEquals(330f, desktop.stack().pane(2).floatBox().height, 0.6f);
    }

    /** Emulator, 12-31: the gap dragged up ran down to a second finger, and stayed there. */
    @Test public void aSecondFingerDoesNotTakeAGap() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        int before = top.getHeight();
        float slop = android.view.ViewConfiguration.get(activity).getScaledTouchSlop();
        int[] below = inRoot(frame(desktop, 2));
        float x = below[0] + 40f;
        float y = below[1] - 2f;
        new com.termux.app.touch.Fingers(root).down(0, x, y).move(0, x, y - slop - 1f).move(0, x, y - slop - 100f)
            .down(1, x, y + 500f).up(0).move(1, x, y + 520f).up(1);
        idle();
        assertEquals("where the first finger left it", before - 100f, frame(desktop, 1).getHeight(), 2f);
    }

    /** Emulator, 12-31: a carried pane's pill ran to a second finger, and would drop where that one lifted. */
    @Test public void aSecondFingerDoesNotTakeACarriedPane() {
        float[] at = new float[3];
        TilingDesktop desktop = tearTab(2, false, at);
        TilingDesktopView.PaneFrame target = frame(desktop, 3);
        int[] in = inRoot(target);
        float tx = in[0] + target.getWidth() / 2f;
        float ty = in[1] + target.getHeight() * 0.92f;
        com.termux.app.touch.Fingers fingers = tearing.move(0, tx, ty).move(0, tx, ty).down(1, 40f, 300f);
        assertTrue("another finger ends nothing", desktop.isNavigating());
        fingers.up(0);
        assertFalse("the first finger's lift drops it", desktop.isNavigating());
        assertEquals("beside window 3, where that finger was", 3, desktop.stack().workspace(1).groups().size());
        fingers.move(1, 60f, 320f).up(1);
        landSlides();
        idle();
        assertEquals(3, desktop.stack().workspace(1).groups().size());
        assertFalse(desktop.isNavigating());
    }

    /** Emulator, 12-31: a thumb resting on one pane took over the pane another finger had picked up. */
    @Test public void aCarryEndsWithTheFingerThatPickedItUp() {
        TilingDesktop desktop = tearTab(2, false, new float[3], true);
        tearing.up(1);
        assertFalse(desktop.isNavigating());
    }

    @Test public void aRestingThumbTakesNoCarryAndItsLiftEndsNone() {
        float[] at = new float[3];
        TilingDesktop desktop = tearTab(2, false, at, true);
        // The first move only takes the touch from the header.
        tearing.move(1, at[0] + 60f, at[1] + 400f).move(1, at[0] + 60f, at[1] + 400f);
        assertEquals("the pill is at the finger that picked it up", at[0] + 60f, (Float) fieldOf(view(desktop), "mCarryX"), 1f);
        tearing.up(0);
        assertTrue(desktop.isNavigating());
        tearing.up(1);
        assertFalse(desktop.isNavigating());
    }

    @Test public void aSecondFingerDoesNotTakeAPanInNavigation() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleNavigation();
        idle();
        View strip = (View) frame(desktop, 1).getParent();
        com.termux.app.touch.Fingers fingers = new com.termux.app.touch.Fingers(root)
            .down(0, 300f, 1000f).move(0, 450f, 1000f).move(0, 640f, 1000f).down(1, 900f, 1400f).up(0);
        idle();
        float settled = strip.getTranslationX();
        float place = (Float) fieldOf(view(desktop), "mPosition");
        fingers.move(1, 700f, 1300f).move(1, 400f, 900f);
        assertEquals("the first finger's lift ended the pan", settled, strip.getTranslationX(), 0f);
        assertEquals(place, (Float) fieldOf(view(desktop), "mPosition"), 0f);
        fingers.up(1);
        idle();
        assertTrue(desktop.isNavigating());
    }

    @Test public void aDragOnAFloatsSideOrBottomEdgeMovesItToo() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        desktop.onFloatBoxChanged(2, new com.termux.app.tiling.FloatGeometry.Box(20f, 40f, 300f, 300f));
        idle();
        float density = activity.getResources().getDisplayMetrics().density;
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);

        drag(left(floating) + 4f * density, top(floating) + 150f * density, 30f * density, 0f);
        idle();
        assertEquals("the left edge", 50f, desktop.stack().pane(2).floatBox().left, 0.6f);

        floating = floatFrame(desktop, 2);
        drag(left(floating) + 150f * density, top(floating) + floating.getHeight() - 4f * density, 0f, 20f * density);
        idle();
        assertEquals("the bottom edge", 60f, desktop.stack().pane(2).floatBox().top, 0.6f);
        assertEquals(300f, desktop.stack().pane(2).floatBox().width, 0.01f);
    }

    @Test public void aPressOnAFloatsBodyNeverReachesTheTileBeneath() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        desktop.onFloatBoxChanged(2, new com.termux.app.tiling.FloatGeometry.Box(20f, 40f, 300f, 300f));
        idle();
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        desktop.focusPane(1);
        idle();
        floating = floatFrame(desktop, 2);
        // The content holds nothing that takes a touch.
        floating.mContent.removeAllViews();
        float density = activity.getResources().getDisplayMetrics().density;

        tap(left(floating) + 150f * density, top(floating) + 150f * density);
        idle();

        assertEquals(2, desktop.frontFocusedPaneId());
    }

    @Test public void aFloatRisesWholeOverTheKeyboardNameStripAndAll() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        idle();

        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        assertSame(floating, floating.mContent.liftTarget());
        assertSame("a tile lifts itself", frame(desktop, 1), frame(desktop, 1).liftTarget());
    }

    @Test public void floatAndPinSayWhenTheyChangedNothing() {
        TilingDesktop desktop = start();
        String float_ = com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FLOAT;
        String pin = com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_PIN;

        assertFalse("Home has nothing to float", desktop.onTool(float_));
        desktop.run(TilingInput.Command.DOWN);
        assertFalse("a tile has no pin", desktop.onTool(pin));
        assertTrue(desktop.onTool(float_));
        assertTrue(desktop.onTool(pin));
    }

    @Test public void thePinnedFloatsSlideAwayWithTheWorkspacesThenParkOnHome() {
        host.motion = true;
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        desktop.toggleFrontPin();
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        assertNotNull(view(desktop).floatFrameOf(2));

        // The move to Home begins: the pinned layer is still there, sliding with Workspace 1.
        desktop.home();
        assertTrue(view(desktop).isMoving());
        assertSame(view(desktop).pinnedLayer(), floatFrame(desktop, 2).getParent());

        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        assertFalse(view(desktop).isMoving());
        assertNull("at rest on Home it parks", view(desktop).floatFrameOf(2));
    }

    @Test public void aRemovedOrMovedHomePageKeepsEveryOtherPagesFloats() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11, 22, 33));
        TilingDesktop desktop = start();
        long onB = desktop.stack().openIn(Place.home(1), PaneSpec.shell(null), true);
        long onC = desktop.stack().openIn(Place.home(2), PaneSpec.shell(null), true);

        host.homeIds = new ArrayList<>(Arrays.asList(22, 33));
        desktop.onHomePagesChanged(false);
        assertEquals(Place.home(0), desktop.stack().placeOf(onB));
        assertEquals(Place.home(1), desktop.stack().placeOf(onC));

        // A move tells no one: the next pass follows it.
        host.homeIds = new ArrayList<>(Arrays.asList(33, 22));
        desktop.onRoomChanged();
        idle();
        assertEquals(Place.home(1), desktop.stack().placeOf(onB));
        assertEquals(Place.home(0), desktop.stack().placeOf(onC));
        assertSame("the page in front shows its own Float", host.homeLayer, floatFrame(desktop, onC).getParent());
        assertNull(view(desktop).floatFrameOf(onB));
    }

    @Test public void aFloatTappedAwayFromKeepsNoFocusAcrossAPageTurn() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11, 22));
        TilingDesktop desktop = start();
        long id = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        desktop.onRoomChanged();
        idle();
        desktop.onPanePressed(id, TilingDesktop.NO_TOUCH);
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(id)), host.panes.focusedHomeFloat());

        // A page turned away and back gives the focus back.
        host.homePage = 1;
        desktop.onHomePagesChanged(false);
        host.homePage = 0;
        desktop.onHomePagesChanged(false);
        idle();
        assertNotNull(host.panes.focusedHomeFloat());
        assertSame(host.panes.hostedFloatFor(HostedOwner.workspacePane(id)), host.panes.focusedHomeFloat());

        // A tap beside the Floats lets it go (the float layer releases, then tells the desktop): it
        // stays gone.
        host.panes.releaseHomeFloatFocus(com.termux.app.terminal.TerminalFocus.Cause.TAPPED_BESIDE);
        desktop.onTapBesideHomeFloats();
        host.homePage = 1;
        desktop.onHomePagesChanged(false);
        host.homePage = 0;
        desktop.onHomePagesChanged(false);
        desktop.onRoomChanged();
        idle();
        assertNotNull(view(desktop).floatFrameOf(id));
        assertNull(host.panes.focusedHomeFloat());
        assertEquals(TilingStack.NO_PANE, desktop.stack().focusedPaneId());
    }

    /** A press that gives focus with none to move from (a tap beside the Floats let it go) is no switch. */
    @Test public void aPressThatOnlyGivesFocusIsNoSwitch() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11, 22));
        TilingDesktop desktop = start();
        long id = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        desktop.onRoomChanged();
        idle();
        host.panes.releaseHomeFloatFocus(com.termux.app.terminal.TerminalFocus.Cause.TAPPED_BESIDE);
        desktop.onTapBesideHomeFloats();
        idle();
        assertEquals(TilingStack.NO_PANE, desktop.stack().focusedPaneId());

        desktop.onPanePressed(id, 100L);
        idle();
        assertEquals(id, desktop.stack().focusedPaneId());
        assertFalse("nothing was focused to switch from", desktop.touchMovedFocus(100L));
    }

    /** The Workspaces keep a room cut short by a keyboard while Home is in front; its Floats stood in it too. */
    @Test public void aHomeFloatUsesHomesWholeRoomWhateverTheWorkspacesHave() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11));
        TilingDesktop desktop = start();
        long id = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(1000, 900));
        idle();
        float density = activity.getResources().getDisplayMetrics().density;
        float edge = TilingDesktopView.EDGE_DP * density;

        desktop.onFloatBoxChanged(id, new com.termux.app.tiling.FloatGeometry.Box(0f, 9000f, 300f, 300f));
        idle();
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, id);
        assertEquals("down to Home's foot", 2000f - edge, top(floating) + floating.getHeight(), 2f);

        host.homeLayer.setLayoutParams(new FrameLayout.LayoutParams(1000, 1500));
        idle();
        assertEquals("Home's own room changed", 1500f - edge, top(floating) + floating.getHeight(), 2f);
    }

    /** The Dock rides up on Home's keyboard: a low Float's prompt was under the two. */
    @Test public void aHomeFloatStandsOverTheKeyboardsDockAndGoesBackAsItWas() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11));
        TilingDesktop desktop = start();
        long low = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        long tall = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        float density = activity.getResources().getDisplayMetrics().density;
        float edge = TilingDesktopView.EDGE_DP * density;
        desktop.onFloatBoxChanged(low, new com.termux.app.tiling.FloatGeometry.Box(0f, 9000f, 300f, 300f));
        desktop.onFloatBoxChanged(tall, new com.termux.app.tiling.FloatGeometry.Box(0f, 0f, 300f, 9000f));
        desktop.onRoomChanged();
        idle();
        TilingDesktopView.FloatFrame lowFrame = floatFrame(desktop, low);
        TilingDesktopView.FloatFrame tallFrame = floatFrame(desktop, tall);
        int lowTop = top(lowFrame);
        int tallHeight = tallFrame.getHeight();

        desktop.setHomeFloor(1600f, false);
        assertEquals("on the way it stands on the Dock as drawn", 1600f - edge,
            lowFrame.getBottom() + lowFrame.getTranslationY(), 2f);
        assertEquals("laid out as before", lowTop, top(lowFrame));

        desktop.setHomeFloor(1200f, false);
        desktop.setHomeFloor(1200f, true);
        idle();
        assertEquals(1200f - edge, lowFrame.getBottom() + lowFrame.getTranslationY(), 2f);
        assertEquals("one too tall for the room is shorter", 1200f - edge,
            tallFrame.getBottom() + tallFrame.getTranslationY(), 2f);

        // Moved sideways meanwhile, it still has its own height after.
        com.termux.app.tiling.FloatGeometry.Box shown = new com.termux.app.tiling.FloatGeometry.Box(20f, 0f,
            300f, tallFrame.getHeight() / density);
        desktop.onFloatBoxChanged(tall, shown);
        desktop.setHomeFloor(Float.NaN, true);
        idle();
        assertEquals(lowTop, top(lowFrame));
        assertEquals(0f, lowFrame.getTranslationY(), 0f);
        assertEquals(tallHeight, tallFrame.getHeight());
    }

    /** Sized while a keyboard has it raised, it stands as the outline showed, not back towards its own place. */
    @Test public void aRaisedHomeFloatSizedByItsCornerStaysWhereTheHandLeftIt() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11));
        TilingDesktop desktop = start();
        long id = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        float density = activity.getResources().getDisplayMetrics().density;
        desktop.onFloatBoxChanged(id, new com.termux.app.tiling.FloatGeometry.Box(0f, 9000f, 300f, 300f));
        desktop.onRoomChanged();
        desktop.setHomeFloor(1200f, true);
        idle();
        TilingDesktopView.FloatFrame frame = floatFrame(desktop, id);
        int top = top(frame);
        int edge = Math.round(TilingDesktopView.EDGE_DP * density);
        float shorter = frame.getHeight() / density - 60f;

        desktop.onFloatBoxChanged(id, new com.termux.app.tiling.FloatGeometry.Box(0f, (top - edge) / density,
            300f, shorter));
        idle();

        assertEquals(top, top(frame), 2f);
        assertEquals(shorter * density, frame.getHeight(), 2f);
    }

    /** Home's room begins higher on the screen than a Workspace's, and its box was read in both. */
    @Test public void aPinnedHomeFloatStandsAtTheSamePlaceOverAWorkspace() {
        host.homeLayer = new FrameLayout(activity);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(1000, 1700);
        at.topMargin = 200;
        root.addView(host.homeLayer, at);
        host.homeIds = new ArrayList<>(Arrays.asList(11));
        TilingDesktop desktop = start();
        long id = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        desktop.onFloatBoxChanged(id, new com.termux.app.tiling.FloatGeometry.Box(10f, 300f, 300f, 300f));
        desktop.onRoomChanged();
        idle();
        desktop.onPanePressed(id, TilingDesktop.NO_TOUCH);
        int onHome = 200 + top(floatFrame(desktop, id));
        assertTrue(desktop.toggleFrontPin());

        desktop.run(TilingInput.Command.DOWN);
        idle();
        assertEquals(onHome, top(floatFrame(desktop, id)), 2f);

        desktop.onPanePressed(id, TilingDesktop.NO_TOUCH);
        idle();
        assertFalse("used here, it is this Workspace's", desktop.stack().placeOf(id).isHome());
        assertEquals(onHome, top(floatFrame(desktop, id)), 2f);
    }

    @Test public void aFloatThatHasTheFocusBehindAPinnedOneComesOverItAsItIsPressed() {
        TilingDesktop desktop = start();
        TilingStack stack = desktop.stack();
        long first = stack.openIn(Place.workspace(1), PaneSpec.shell(null), true);
        long second = stack.openIn(Place.workspace(2), PaneSpec.shell(null), true);
        stack.setPinned(first, true);
        stack.setPinned(second, true);
        stack.goTo(Place.workspace(1));
        desktop.onRoomChanged();
        idle();
        assertEquals(first, stack.focusedPaneId());
        assertTrue(drawnOver(floatFrame(desktop, second), floatFrame(desktop, first)));

        desktop.onPanePressed(first, TilingDesktop.NO_TOUCH);
        idle();
        assertTrue(drawnOver(floatFrame(desktop, first), floatFrame(desktop, second)));
    }

    @Test public void aHomeFloatStaysUnderTheCameraInFullScreen() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11));
        TilingDesktop desktop = start();
        long id = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        desktop.onFloatBoxChanged(id, new com.termux.app.tiling.FloatGeometry.Box(0f, 0f, 300f, 300f));
        desktop.setFullScreenTop(true, CAMERA, 0f);
        idle();
        assertEquals(CAMERA[3], top(floatFrame(desktop, id)), 2f);
    }

    @Test public void aPressedHomeFloatComesOverTheOthersAndTheNextOneIsInFrontAsItCloses() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11));
        TilingDesktop desktop = start();
        long first = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        long second = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        long third = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        desktop.onRoomChanged();
        idle();
        assertTrue(drawnOver(floatFrame(desktop, third), floatFrame(desktop, first)));

        desktop.onPanePressed(first, TilingDesktop.NO_TOUCH);
        idle();
        assertTrue(drawnOver(floatFrame(desktop, first), floatFrame(desktop, third)));
        assertTrue(drawnOver(floatFrame(desktop, third), floatFrame(desktop, second)));

        desktop.stack().close(first);
        assertEquals(third, desktop.stack().focusedPaneId());
    }

    /** The AI page in front slides Home's page aside: what holds the float layer moves, not the layer. */
    @Test public void aHomeFloatStaysWhereItStandsWhileAnotherPageIsInFront() {
        FrameLayout homePage = new FrameLayout(activity);
        root.addView(homePage, new FrameLayout.LayoutParams(1000, 2000));
        host.homeLayer = new FrameLayout(activity);
        homePage.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11));
        TilingDesktop desktop = start();
        desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        desktop.onRoomChanged();
        idle();
        assertEquals(1, host.homeLayer.getChildCount());
        ViewGroup.LayoutParams before = host.homeLayer.getChildAt(0).getLayoutParams();
        int width = before.width;

        homePage.setTranslationX(1000f);
        desktop.onRoomChanged();
        idle();

        assertEquals("the Float is still Home's to show on the way back", 1, host.homeLayer.getChildCount());
        assertEquals(width, host.homeLayer.getChildAt(0).getLayoutParams().width);
    }

    @Test public void withoutHomeNoFrameStaysInHomesFloatLayer() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11));
        TilingDesktop desktop = start();
        long id = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        desktop.onRoomChanged();
        idle();
        assertEquals(1, host.homeLayer.getChildCount());

        desktop.setHasHome(false);
        idle();

        assertEquals(0, host.homeLayer.getChildCount());
        assertTrue(desktop.stack().pane(id).isFloat());
        assertFalse(desktop.stack().placeOf(id).isHome());
    }

    private static int left(@NonNull View view) {
        return ((FrameLayout.LayoutParams) view.getLayoutParams()).leftMargin;
    }

    private static int top(@NonNull View view) {
        return ((FrameLayout.LayoutParams) view.getLayoutParams()).topMargin;
    }

    private void drag(float x, float y, float dx, float dy) {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        android.view.MotionEvent half = android.view.MotionEvent.obtain(now, now + 16,
            android.view.MotionEvent.ACTION_MOVE, x + dx / 2f, y + dy / 2f, 0);
        android.view.MotionEvent move = android.view.MotionEvent.obtain(now, now + 32,
            android.view.MotionEvent.ACTION_MOVE, x + dx, y + dy, 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 48,
            android.view.MotionEvent.ACTION_UP, x + dx, y + dy, 0);
        for (android.view.MotionEvent event : new android.view.MotionEvent[] {down, half, move, up}) {
            root.dispatchTouchEvent(event);
            event.recycle();
        }
    }

    @NonNull private static TilingDesktopView view(@NonNull TilingDesktop desktop) {
        return (TilingDesktopView) desktop.view();
    }

    @NonNull private static TilingDesktopView.FloatFrame floatFrame(@NonNull TilingDesktop desktop, long id) {
        TilingDesktopView.FloatFrame frame = view(desktop).floatFrameOf(id);
        assertNotNull("window " + id + " is a Float on screen", frame);
        return frame;
    }

    @Nullable private static TilingDesktopView.Page pageOf(@NonNull View view) {
        for (android.view.ViewParent parent = view.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof TilingDesktopView.Page) return (TilingDesktopView.Page) parent;
        }
        return null;
    }

    @NonNull private static TilingDesktopView.PaneFrame frame(@NonNull TilingDesktop desktop, long id) {
        TilingDesktopView.PaneFrame frame = frameOrNull(desktop, id);
        assertNotNull("window " + id + " has a frame", frame);
        return frame;
    }

    @Nullable private static TilingDesktopView.PaneFrame frameOrNull(@NonNull TilingDesktop desktop, long id) {
        return ((TilingDesktopView) desktop.view()).frameOf(id);
    }

    @NonNull private static int[] bounds(@NonNull View view) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        return new int[] {params.leftMargin, params.topMargin, params.width, params.height};
    }

    @Nullable private static <T extends View> T find(@NonNull View view, @NonNull Class<T> type) {
        if (type.isInstance(view)) return type.cast(view);
        if (!(view instanceof android.view.ViewGroup)) return null;
        android.view.ViewGroup group = (android.view.ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            T found = find(group.getChildAt(i), type);
            if (found != null) return found;
        }
        return null;
    }

    // --- helpers ---

    @Test public void useAsTerminalDropsHomeAndHomeScreenBringsItBack() {
        TilingDesktop desktop = start();
        long floating = desktop.stack().openIn(Place.home(0), PaneSpec.assistant(), true);
        assertTrue(desktop.hasHome());
        assertEquals(Place.home(0), desktop.stack().current());

        desktop.setHasHome(false);
        idle();
        assertFalse(desktop.hasHome());
        assertEquals(Place.workspace(1), desktop.stack().current());
        Place waiting = desktop.stack().placeOf(floating);
        assertFalse(waiting.isHome());
        assertTrue(desktop.stack().pane(floating).isFloat());
        assertEquals(View.VISIBLE, desktop.view().getVisibility());
        assertTrue("without Home nothing of v1 stands behind the Workspaces", host.homeAway);

        desktop.setHasHome(true);
        idle();
        assertTrue(desktop.hasHome());
        assertEquals(Place.workspace(1), desktop.stack().current());
        assertEquals(waiting, desktop.stack().placeOf(floating));
    }

    @Test public void emptyStackReportsNoWallpaperTravel() {
        TilingDesktop desktop = start();
        int[] told = {-1, -1};
        desktop.setStackWatcher((position, step, first, last) -> {
            told[0] = first;
            told[1] = last;
        });
        idle();
        assertEquals("Home to the Workspace holding a window", 0, told[0]);
        assertEquals(1, told[1]);

        long shell = desktop.stack().workspace(1).panes().get(0).id();
        desktop.onPaneButton(shell, TilingTabStrip.Button.CLOSE, new android.graphics.Rect());
        idle();

        assertEquals(0, desktop.stack().lastOccupiedWorkspace());
        assertEquals("no window, no travel", told[0], told[1]);
    }

    /** The terminals of {@code desktop}, by the Workspace they stand in, from 1; the waiting one is last. */
    private static List<Integer> panesIn(@NonNull TilingDesktop desktop) {
        List<Integer> panes = new ArrayList<>();
        for (int n = 1; n <= desktop.stack().workspaceCount(); n++) panes.add(desktop.workspacePanes(n).size());
        return panes;
    }

    /** Practice's windows: never saved as the user's, joined by nobody, and closed without a program started there. */
    @Test public void whatIsMadeUpLeavesNothingBehindButWhatTheUserStartedThere() throws Exception {
        TilingDesktop desktop = start();
        assertEquals(Arrays.asList(1, 0), panesIn(desktop));
        desktop.holdSavedForm(true);
        TilingDesktop.Opened opened = desktop.openMadeUp(Arrays.asList(
            new TilingDesktop.MadeUp(Arrays.asList("sh", "-c", "rain"), "Rain", TilingDesktop.MadeUp.Stands.NEW_WINDOW),
            new TilingDesktop.MadeUp(Collections.<String>emptyList(), null, TilingDesktop.MadeUp.Stands.NEW_WINDOW)));
        assertNotNull(opened);
        desktop.keepApart(opened.workspace);
        desktop.focusPane(opened.panes[1]);
        idle();
        assertEquals(Arrays.asList(2, 1, 0), panesIn(desktop));

        // A plug-in's shell, quietly and gone to, and a script's split: none joins what is about to close.
        assertTrue(desktop.adoptShell(newShell(), false));
        assertTrue(desktop.adoptShell(newShell(), true));
        desktop.focusPane(opened.panes[1]);
        assertNotNull(openFor(desktop, PaneRequest.pane(Arrays.asList("make")), true));
        idle();
        assertEquals(2, desktop.workspacePanes(desktop.numberOf(opened.workspace)).size());
        desktop.focusPane(opened.panes[1]);
        openShell(desktop, 4321, true);
        desktop.onPause();
        TilingDesktopStore.Saved saved = store.load();
        assertNotNull(saved);
        assertEquals("a process that ends now finds the user's own", 1, saved.stack.workspace(1).panes().size());
        assertEquals(2, saved.stack.workspaceCount());

        desktop.closeMadeUp(opened, true);
        desktop.holdSavedForm(false);
        idle();
        assertEquals("the job goes on, alone", 1, desktop.workspacePanes(desktop.numberOf(opened.workspace)).size());
        assertFalse(host.killed.contains(host.created.get(host.created.size() - 1)));
        assertEquals(2, host.killed.size());
        assertEquals("and is the user's from now on", panesIn(desktop).size(), store.load().stack.workspaceCount());
    }

    /** The Assistant sets a Workspace up while the user may be anywhere, and typing. */
    @Test public void aWorkspaceIsSetUpPaneByPaneWithoutTakingThePlaceOrTheFocus() throws Exception {
        TilingDesktop desktop = start();
        com.termux.app.tiling.Place front = desktop.front();
        TerminalSession first = newShell(), second = newShell(), third = newShell();
        long show = desktop.addTo(0L, first, "Show");
        assertEquals(show, desktop.addTo(show, second, "Show"));
        assertEquals(show, desktop.addTo(show, third, "Show"));
        idle();
        int number = desktop.numberOf(show);
        assertEquals(Arrays.asList(1, 3, 0), panesIn(desktop));
        assertEquals("Show", desktop.stack().workspace(number).name());
        assertEquals(front, desktop.front());

        assertTrue(desktop.goToShell(first));
        idle();
        List<TilingDesktopView.PaneFrame> frames = new ArrayList<>();
        for (TilingPane pane : desktop.stack().workspace(number).panes()) {
            TilingDesktopView.PaneFrame frame = ((TilingDesktopView) desktop.view()).frameOf(pane.id());
            assertTrue("in one window, each in view", frame.getLeft() >= 0 && frame.getRight() <= 1000);
            for (TilingDesktopView.PaneFrame other : frames) {
                assertFalse(android.graphics.Rect.intersects(new android.graphics.Rect(frame.getLeft(), frame.getTop(), frame.getRight(), frame.getBottom()),
                    new android.graphics.Rect(other.getLeft(), other.getTop(), other.getRight(), other.getBottom())));
            }
            frames.add(frame);
        }

        for (TilingPane pane : new ArrayList<>(desktop.stack().workspace(number).panes())) desktop.closeShellPaneNow(pane.id());
        idle();
        assertEquals("closed by the user meanwhile", 0L, desktop.addTo(show, newShell(), "Show"));
    }

    /** Practice's own end asked nobody: it closed a terminal somebody had worked in, and one brought from elsewhere. */
    @Test public void whatIsMadeUpEndsByItselfWithoutTheTerminalsThatWereUsed() throws Exception {
        TilingDesktop desktop = start();
        long own = desktop.workspacePanes(1).get(0).id();
        TilingDesktop.Opened opened = desktop.openMadeUp(Arrays.asList(
            new TilingDesktop.MadeUp(Arrays.asList("sh", "-c", "rain"), "Rain", TilingDesktop.MadeUp.Stands.NEW_WINDOW),
            new TilingDesktop.MadeUp(Collections.<String>emptyList(), null, TilingDesktop.MadeUp.Stands.NEW_WINDOW)));
        assertNotNull(opened);
        desktop.focusPane(opened.panes[1]);
        long used = openShell(desktop, 0, true);
        long fishFromBashrc = openShell(desktop, 4321, false);
        assertTrue(desktop.movePane(own, com.termux.app.tiling.Place.workspace(desktop.numberOf(opened.workspace))));
        idle();

        assertFalse("closing is what the card's button says", desktop.outlives(opened, used, true));
        desktop.closeMadeUp(opened, false);
        idle();

        assertNotNull("typed in", desktop.stack().pane(used));
        assertNotNull("the user's from before", desktop.stack().pane(own));
        assertNull("never typed in", desktop.stack().pane(fishFromBashrc));
        for (long made : opened.panes) assertNull(desktop.stack().pane(made));
    }

    /** Opens a terminal that was typed in or not, with {@code program} in front of its shell. */
    private long openShell(@NonNull TilingDesktop desktop, int program, boolean typed) {
        host.next = new TerminalSession("/bin/sh", "/", new String[0], new String[0], 2000, null) {
            @Override public int getForegroundProcessGroup() { return program; }
            @Override public long getLastTypedUptimeMs() { return typed ? 1L : 0L; }
        };
        host.next.setSizeUpdateObserverForTests((columns, rows, cellWidth, cellHeight) -> true);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        return desktop.stack().focusedPaneId();
    }

    /** Practice left alone ends, but not under someone busy elsewhere on the launcher, nor from under their hands. */
    @Test public void practiceEndsByItselfOnlyWhenLeftAloneAndLeavesTheUserWhereTheyAre() throws Exception {
        TilingDesktop desktop = start();
        FrameLayout notices = new FrameLayout(activity);
        notices.setId(com.termux.R.id.window_layer_notices);
        root.addView(notices);
        com.termux.app.setup.practice.PracticeCoach coach = coach(desktop);
        assertTrue(coach.begin(true));
        coach.show();
        idle();
        long own = desktop.workspacePanes(2).get(0).id();
        desktop.focusPane(own);
        for (int i = 0; i < 3; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(6));
            assertTrue("still at it", com.termux.app.setup.practice.PracticeCoach.isOn());
            coach.touched();
        }
        coach.setInFront(false);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(30));
        coach.setInFront(true);
        idle();
        assertTrue("back from another app", com.termux.app.setup.practice.PracticeCoach.isOn());

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(11));

        assertFalse(com.termux.app.setup.practice.PracticeCoach.isOn());
        assertEquals("not taken Home from it", own, desktop.frontFocusedPaneId());
        assertEquals(Arrays.asList(1, 0), panesIn(desktop));
    }

    /** Closing the practice windows by hand left the user on whatever Workspace came next, an empty one too. */
    @Test public void practiceWhoseWindowsAreClosedByHandLeadsToTheUsersOwnPlace() throws Exception {
        TilingDesktop desktop = start();
        FrameLayout notices = new FrameLayout(activity);
        notices.setId(com.termux.R.id.window_layer_notices);
        root.addView(notices);
        com.termux.app.setup.practice.PracticeCoach coach = coach(desktop);
        assertTrue(coach.begin(true));
        coach.show();
        desktop.goTo(com.termux.app.tiling.Place.workspace(1));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
        coach.touched();
        for (TilingPane pane : new java.util.ArrayList<>(desktop.workspacePanes(1))) desktop.closeShellPaneNow(pane.id());

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3));

        assertFalse(com.termux.app.setup.practice.PracticeCoach.isOn());
        assertTrue(desktop.front().isHome());
    }

    /** The screen was built again while practice was being left: its card stayed, and nothing on it worked. */
    @Test public void practiceLeftWhileTheActivityIsBuiltAgainEndsOnTheNewOne() throws Exception {
        TilingDesktop desktop = start();
        FrameLayout notices = new FrameLayout(activity);
        notices.setId(com.termux.R.id.window_layer_notices);
        root.addView(notices);
        com.termux.app.setup.practice.PracticeCoach first = coach(desktop);
        assertTrue(first.begin(false));
        first.show();
        idle();
        assertEquals(1, notices.getChildCount());
        first.leave(() -> { });
        first.release();
        desktop.onDestroy();
        root.removeView(desktop.view());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3));
        assertTrue("it is the next one's to end", com.termux.app.setup.practice.PracticeCoach.isOn());

        TilingDesktop again = start();
        assertEquals("the practice windows are still there", 3, panesIn(again).size());
        coach(again).setInFront(true);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3));

        assertFalse(com.termux.app.setup.practice.PracticeCoach.isOn());
        assertEquals(Arrays.asList(1, 0), panesIn(again));
        assertEquals("the user's changes are saved again", 2, store.load().stack.workspaceCount());
    }

    @NonNull private com.termux.app.setup.practice.PracticeCoach coach(@NonNull TilingDesktop desktop) {
        com.termux.app.controlbar.ControlBar dock = new com.termux.app.controlbar.ControlBar(activity,
            none(com.termux.app.controlbar.ControlBar.Host.class), none(com.termux.app.controlbar.ControlBar.Desktop.class));
        com.termux.app.overview.StackOverview overview = new com.termux.app.overview.StackOverview(activity);
        return new com.termux.app.setup.practice.PracticeCoach(new com.termux.app.setup.practice.PracticeCoach.Launcher() {
            @NonNull @Override public Activity activity() { return activity; }
            @Override public TilingDesktop desktop() { return desktop; }
            @Override public com.termux.app.controlbar.ControlBar dock() { return dock; }
            @NonNull @Override public com.termux.app.overview.StackOverview overview() { return overview; }
            @NonNull @Override public com.termux.app.setup.TerminalState terminal() {
                return com.termux.app.setup.TerminalState.READY;
            }
            @Override public boolean hasHome() { return true; }
            @Override public boolean swipes() { return true; }
            @Override public boolean swipesFollow() { return true; }
            @Override public void putKeyboardAway() { }
            @Override public void landed() { }
        });
    }

    /** A {@code type} that does nothing and knows nothing. */
    @NonNull private static <T> T none(@NonNull Class<T> type) {
        return type.cast(java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
            (proxy, method, args) -> {
                Class<?> gives = method.getReturnType();
                return gives == boolean.class ? (Object) false : gives == int.class ? (Object) 0
                    : gives == long.class ? (Object) 0L : gives == float.class ? (Object) 0f
                    : List.class == gives ? Collections.emptyList() : null;
            }));
    }

    /** A restart (the theme changed) shows the window you were in where it stood: it came in from the side again. */
    @Test public void aRestartShowsTheWindowItLeftWhereItStood() {
        TilingDesktop before = start();
        before.setPaneLook(foldingLook());
        before.run(TilingInput.Command.DOWN);
        before.run(TilingInput.Command.NEW_WINDOW);
        idle();
        long focused = before.stack().focusedPaneId();
        float stood = shownAt(frame(before, focused));
        before.onDestroy();
        root.removeView(before.view());

        host.motion = true;
        animatorScale(1f);
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        try {
            paneHost = new SilentPaneHost();
            host.panes = new TerminalPaneController(paneHost, new FrameLayout(activity), LayoutInflater.from(activity));
            TilingDesktop after = new TilingDesktop(activity, host, store, true, Runnable::run);
            started.add(after);
            after.setPaneLook(foldingLook());
            // The terminals still run: they are there before the screen has a size.
            after.onServiceConnected();
            after.onShellsReady();
            root.addView(after.view(), new FrameLayout.LayoutParams(1000, 2000));
            boolean seen = false;
            for (int frame = 0; frame < 20; frame++) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS);
                if (after.view().getWidth() == 0 || frame(after, focused).getWidth() == 0) continue;
                seen = true;
                assertEquals("frame " + frame, stood, shownAt(frame(after, focused)), 1f);
            }
            assertTrue(seen);
        } finally {
            org.robolectric.shadows.ShadowChoreographer.setPaused(false);
            animatorScale(0f);
        }
    }

    /** Where {@code view} shows across the window, whatever its parents are moved by. */
    private static float shownAt(@NonNull View view) {
        float x = 0f;
        for (View at = view; at != null; at = at.getParent() instanceof View ? (View) at.getParent() : null) {
            x += at.getX() - at.getScrollX();
        }
        return x + view.getScrollX();
    }

    @NonNull private TilingDesktop start() {
        paneHost = new SilentPaneHost();
        host.panes = new TerminalPaneController(paneHost, new FrameLayout(activity),
            LayoutInflater.from(activity));
        TilingDesktop desktop = new TilingDesktop(activity, host, store, true, Runnable::run);
        started.add(desktop);
        root.addView(desktop.view(), new FrameLayout.LayoutParams(1000, 2000));
        idle();
        host.ready = true;
        desktop.onServiceConnected();
        desktop.onShellsReady();
        idle();
        return desktop;
    }

    /** A finger on the Dock drags the screen {@code dx}, {@code dy} and lifts at rest. */
    private int drag(@NonNull TilingDesktop desktop, float dx, float dy) {
        com.termux.app.touch.ScreenDrag screen = desktop.screenDrag();
        assertNotNull(screen);
        boolean sideways = Math.abs(dx) > Math.abs(dy);
        float travel = sideways ? dx : dy;
        if (!screen.begin(sideways, com.termux.app.tiling.ScreenDragPolicy.heading(travel))) return 0;
        screen.follow(travel / 2f, screen.commitPx());
        screen.follow(travel, screen.commitPx());
        int step = screen.end(travel, 0f, screen.commitPx());
        idle();
        return step;
    }

    /** Developer, 12-23: the Dock drags the screen: far enough lands the next place, short of it goes back. */
    @Test public void aDragUpBringsTheWorkspaceBelowAndAShortOneGoesBack() {
        TilingDesktop desktop = start();
        assertEquals("short of landing", 0, drag(desktop, 0f, -100f));
        assertEquals(Place.home(0), desktop.stack().current());
        assertEquals("Home is back at rest", 0f, host.homeTravel, 0f);

        assertEquals(1, drag(desktop, 0f, -300f));
        assertEquals(Place.workspace(1), desktop.stack().current());
        assertTrue(host.homeAway);

        assertEquals("the last place: it gives and comes back", 0, drag(desktop, 0f, -300f));
        assertEquals(Place.workspace(1), desktop.stack().current());
        assertEquals(1f, ((TilingDesktopView) desktop.view()).position(), 0f);

        assertEquals(-1, drag(desktop, 0f, 300f));
        assertEquals(Place.home(0), desktop.stack().current());
    }

    /**
     * Home is put behind a Workspace once that one rests. Going to a window its row does not stand on makes the row
     * jump, which is a rest of its own, while the Assistant's page still slides away (review, 2026-12-31).
     */
    @Test public void theHostHearsRestOnlyOnceThePlaceInFrontStands() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        long first = desktop.stack().focusedPaneId();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.run(TilingInput.Command.UP);
        idle();
        host.restsOf = desktop;
        host.motion = true;
        animatorScale(1f);
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        try {
            assertTrue(desktop.focusPane(first));
            for (int frame = 0; frame < 5; frame++)
                org.robolectric.shadows.ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS);
            assertTrue("the slide is under way", ((TilingDesktopView) desktop.view()).isMoving());
            assertEquals("not yet", Collections.emptyList(), host.rests);
            for (int frame = 0; frame < 60; frame++)
                org.robolectric.shadows.ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS);
            assertTrue("once it stands", host.rests.contains(Place.workspace(1) + " still"));
        } finally {
            org.robolectric.shadows.ShadowChoreographer.setPaused(false);
            animatorScale(0f);
        }
        for (boolean motion : new boolean[] {false, true}) {
            host.motion = motion;
            desktop.run(TilingInput.Command.UP);
            idle();
            host.rests.clear();
            desktop.run(TilingInput.Command.DOWN);
            idle();
            assertTrue("without a slide too", host.rests.contains(Place.workspace(1) + " still"));
        }
    }

    // ---- the Assistant beside every Workspace (the developer, 2026-12-31) ----------------------------

    /** {@code count} Workspaces with a terminal each, the Assistant's page on, Workspace {@code front} in front. */
    @NonNull private TilingDesktop besideTheAssistant(int count, int front) throws Exception {
        TilingStack stack = TilingStack.firstStart(1, null);
        for (int level = 2; level <= count; level++) stack.openIn(Place.workspace(level), PaneSpec.shell(null), false);
        stack.goTo(Place.workspace(front));
        store.save(TilingDesktopStore.encode(stack, new HashMap<>()));
        host.assistant = true;
        TilingDesktop desktop = start();
        host.desktop = desktop;
        assertTrue(desktop.goToLevel(front));
        idle();
        return desktop;
    }

    /** What is in front: "W3", "A3" the Assistant beside Workspace 3, "A" beside Home, "H" Home. */
    @NonNull private String inFront(@NonNull TilingDesktop desktop) {
        if (!desktop.front().isHome()) return "W" + desktop.front().workspaceNumber();
        if (!host.onAssistant) return "H";
        return desktop.assistantStandsBy() == 0 ? "A" : "A" + desktop.assistantStandsBy();
    }

    /** Seen on a phone on 2027-01-01: from the Assistant beside Workspace 2 on, Home came in without its Floats. */
    @Test public void homesFloatsAreThereWhenTheAssistantBesideAnyWorkspaceTurnsToHome() throws Exception {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        TilingDesktop desktop = besideTheAssistant(4, 3);
        long id = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        desktop.onRoomChanged();
        for (int by = 1; by <= 4; by++) {
            assertTrue(desktop.goToLevel(by));
            idle();
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(5));
            desktop.onRoomChanged();
            assertTrue(desktop.goToAssistant());
            idle();
            assertEquals("A" + by, inFront(desktop));
            host.turnToHome(true);
            TilingDesktopView.FloatFrame shown = ((TilingDesktopView) desktop.view()).floatFrameOf(id);
            assertNotNull("as Home comes in, from beside Workspace " + by, shown);
            assertSame(host.homeLayer, shown.getParent());
            idle();
            assertEquals("H", inFront(desktop));
            assertNotNull("and stays", ((TilingDesktopView) desktop.view()).floatFrameOf(id));
        }
    }

    @Test public void theAssistantComesInFromTheLeftOfAWorkspaceAndGoesBackThere() throws Exception {
        TilingDesktop desktop = besideTheAssistant(4, 3);
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        com.termux.app.touch.ScreenDrag screen = desktop.screenDrag();
        assertTrue(screen.begin(true, -1));
        assertTrue("its page is ready before it shows", host.onAssistant);
        screen.follow(250f, screen.commitPx());
        assertEquals("the Workspace goes with the finger", 250f, view.pageAt(3).getTranslationX(), 0.5f);
        assertEquals("not down", 0f, view.pageAt(3).getTranslationY(), 0f);
        assertEquals(0.75f, host.homeTravel, 1e-3f);
        for (int other : new int[] {1, 2, 4}) if (view.hasPage(other))
            assertEquals("Workspace " + other, View.INVISIBLE, view.pageAt(other).getVisibility());
        assertEquals(-1, screen.end(250f, 0f, 200f));
        idle();
        assertEquals("A3", inFront(desktop));
        assertEquals(0f, host.homeTravel, 0f);

        assertEquals(1, drag(desktop, -300f, 0f));
        assertEquals("W3", inFront(desktop));
        assertFalse("Home waits behind it again", host.onAssistant);
        assertEquals(3f, view.position(), 0f);
    }

    /**
     * Omen 2, 01-01: on its side the Dock stands beside the Workspaces, and Android's buttons beside it. The
     * Assistant's page went further than the Workspace, which went as far as its own view is wide, so the two slid
     * over each other.
     */
    @Test public void aStepSidewaysGoesAcrossTheScreenPastADockAtTheSide() throws Exception {
        TilingDesktop desktop = besideTheAssistant(3, 3);
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        int wide = view.getWidth(), high = view.getHeight(), screenWide = wide + 200;
        if (view.getParent() != null) ((android.view.ViewGroup) view.getParent()).removeView(view);
        FrameLayout layer = new FrameLayout(view.getContext());
        layer.addView(view, new FrameLayout.LayoutParams(wide, high));
        FrameLayout window = new FrameLayout(view.getContext());
        window.addView(layer, new FrameLayout.LayoutParams(wide + 100, high));
        window.measure(View.MeasureSpec.makeMeasureSpec(screenWide, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(high, View.MeasureSpec.EXACTLY));
        window.layout(0, 0, screenWide, high);
        idle();
        assertEquals(wide, view.getWidth());
        com.termux.app.touch.ScreenDrag screen = desktop.screenDrag();
        assertTrue(screen.begin(true, -1));
        screen.follow(300f, screen.commitPx());
        assertEquals("with the finger", 300f, view.pageAt(3).getTranslationX(), 0.5f);
        // The Assistant's right edge is the Workspace's left one.
        assertEquals(300f, (1f - host.homeTravel) * screenWide, 0.5f);
        screen.cancel();
        idle();
        assertEquals(0f, view.pageAt(3).getTranslationX(), 0f);
    }

    /** Previous window leads from the first window to the Assistant; Next window leads back, up and down go on. */
    @Test public void theWindowActionsLeadToTheAssistantAndBack() throws Exception {
        TilingDesktop desktop = besideTheAssistant(3, 2);
        for (String back : new String[] {LauncherToolRegistry.TOOL_WINDOW_NEXT,
                LauncherToolRegistry.TOOL_PANE_FOCUS_RIGHT}) {
            assertTrue(desktop.onTool(LauncherToolRegistry.TOOL_WINDOW_PREVIOUS));
            idle();
            assertEquals("A2", inFront(desktop));
            assertFalse("nothing further left", desktop.onTool(LauncherToolRegistry.TOOL_WINDOW_PREVIOUS));
            assertFalse("no pane in front to close", desktop.onTool(LauncherToolRegistry.TOOL_PANE_CLOSE_FOCUSED));
            assertTrue(back, desktop.onTool(back));
            idle();
            assertEquals("W2", inFront(desktop));
        }
        assertTrue(desktop.onTool(LauncherToolRegistry.TOOL_WINDOW_PREVIOUS));
        idle();
        assertTrue(desktop.onTool(LauncherToolRegistry.TOOL_WORKSPACE_PREVIOUS));
        idle();
        assertEquals("W1", inFront(desktop));
    }

    @Test public void aDragToTheAssistantLetGoGoesBackAndHomeWaitsAgain() throws Exception {
        TilingDesktop desktop = besideTheAssistant(3, 2);
        assertEquals(0, drag(desktop, 60f, 0f));
        assertEquals("W2", inFront(desktop));
        assertFalse(host.onAssistant);
        assertEquals(2f, ((TilingDesktopView) desktop.view()).position(), 0f);
        assertEquals("up from there is Workspace 1, not the Assistant", -1, drag(desktop, 0f, 300f));
        assertEquals("W1", inFront(desktop));
    }

    /** One finger, up and then down over where it began: Workspace 4 comes from below, Workspace 2 from above. */
    @Test public void upAndDownOnTheAssistantBringTheNeighbours() throws Exception {
        TilingDesktop desktop = besideTheAssistant(4, 3);
        assertTrue(desktop.goToAssistant());
        idle();
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        com.termux.app.touch.ScreenDrag screen = desktop.screenDrag();
        assertTrue(screen.begin(false, 1));
        screen.follow(-500f, screen.commitPx());
        assertEquals(1500f, view.pageAt(4).getTranslationY(), 0.5f);
        assertEquals(View.VISIBLE, view.pageAt(4).getVisibility());
        screen.follow(400f, screen.commitPx());
        assertEquals(View.INVISIBLE, view.pageAt(4).getVisibility());
        assertEquals("Workspace 2 follows from above", -1600f, view.pageAt(2).getTranslationY(), 0.5f);
        assertEquals(-1, screen.end(400f, 0f, screen.commitPx()));
        idle();
        assertEquals("W2", inFront(desktop));
        assertEquals(2f, view.position(), 0f);
        assertEquals(0f, view.pageAt(2).getTranslationY(), 0f);
    }

    /** Past the last window lies nothing: no tick, no lean, and the marks stay (review, 2026-12-31). */
    @Test public void aDragPastTheLastWindowHasNowhereToGo() throws Exception {
        TilingDesktop desktop = besideTheAssistant(3, 2);
        List<Float> shares = new ArrayList<>();
        com.termux.app.touch.ScreenDrag screen = desktop.screenDrag();
        desktop.setScreenDragWatcher(new com.termux.app.touch.ScreenDrag.Watcher() {
            @Override public void onScreenDragged(boolean sideways, int step, float share) { shares.add(share); }
            @Override public void onScreenDragEnded(boolean sideways, int step) {}
        });
        for (boolean assistant : new boolean[] {true, false}) {
            host.assistant = assistant;
            assertTrue("the row gives a little", screen.begin(true, 1));
            assertFalse(screen.canStep(1));
            screen.follow(-300f, screen.commitPx());
            assertEquals(0, screen.end(-300f, 0f, screen.commitPx()));
            idle();
            assertEquals("W2", inFront(desktop));
        }
        assertEquals(java.util.Arrays.asList(0f, 0f), shares);
        host.assistant = true;
        assertTrue(screen.begin(true, 1));
        assertTrue("the other way the Assistant stands", screen.canStep(-1));
        screen.cancel();
    }

    /** The Workspace it stands beside closes: the Assistant stays, beside the one that has its place now. */
    @Test public void theAssistantStaysWhenItsWorkspaceCloses() throws Exception {
        TilingDesktop desktop = besideTheAssistant(4, 4);
        assertTrue(desktop.goToAssistant());
        idle();
        for (TilingPane pane : new ArrayList<>(desktop.stack().workspace(4).panes())) desktop.onHostedShellEnded(pane.id());
        idle();
        assertEquals("A3", inFront(desktop));
        for (TilingPane pane : new ArrayList<>(desktop.stack().workspace(1).panes())) desktop.onHostedShellEnded(pane.id());
        idle();
        assertEquals("the one it stands by has another number", "A2", inFront(desktop));
        assertTrue(desktop.goBeyond(Windows.RIGHT));
        idle();
        assertEquals("W2", inFront(desktop));
    }

    /** Mixes of swipes, keys and taps, each held against where the places stand. */
    @Test public void everyWayToMoveAgreesOnWhereThePlacesStand() throws Exception {
        for (com.termux.app.tiling.StackAxis axis : com.termux.app.tiling.StackAxis.values()) {
            TilingDesktop desktop = besideTheAssistant(4, 2);
            desktop.setStackAxis(axis);
            idle();
            boolean beside = axis.sideways();
            Random random = new Random(20261231);
            String at = "W2";
            for (int step = 0; step < 400; step++) {
                int direction = random.nextInt(4);
                int how = random.nextInt(3);
                String want = placeBeyond(at, direction, beside);
                // Home's own pages, the Assistant's beside Home among them, are the wall's, which is not here.
                boolean walls = !at.startsWith("W") && at.length() == 1 && direction <= Windows.RIGHT && !(beside && direction == Windows.RIGHT);
                if (walls) continue;
                String what = axis + " step " + step + " from " + at + " " + direction + " by " + how;
                switch (how) {
                    case 0:
                        drag(desktop, direction == Windows.LEFT ? 400f : direction == Windows.RIGHT ? -400f : 0f,
                            direction == Windows.UP ? 400f : direction == Windows.DOWN ? -400f : 0f);
                        break;
                    case 1:
                        desktop.run(new TilingInput.Command[] {TilingInput.Command.LEFT, TilingInput.Command.RIGHT,
                            TilingInput.Command.UP, TilingInput.Command.DOWN}[direction]);
                        break;
                    default:
                        // A tap on the Dock: the Assistant, or a Workspace by its number, wherever it is.
                        if (random.nextBoolean() && at.startsWith("W")) {
                            boolean stands = desktop.goToAssistant();
                            assertEquals(what, !(beside && at.equals("W1")), stands);
                            want = stands ? "A" + at.substring(1) : at;
                        } else {
                            int number = 1 + random.nextInt(4);
                            desktop.goToLevel(number);
                            want = "W" + number;
                        }
                        break;
                }
                idle();
                at = inFront(desktop);
                assertEquals(what, want, at);
                TilingDesktopView view = (TilingDesktopView) desktop.view();
                int level = at.startsWith("W") ? Integer.parseInt(at.substring(1)) : 0;
                assertEquals(what, level, view.position(), 0f);
                assertEquals(what, level > 0, host.homeAway);
                for (int n = 1; n <= 4; n++) if (view.hasPage(n))
                    assertEquals(what + ": Workspace " + n, n == level ? View.VISIBLE : View.INVISIBLE, view.pageAt(n).getVisibility());
            }
        }
    }

    @NonNull private static String placeBeyond(@NonNull String at, int direction, boolean beside) {
        int number = at.length() > 1 ? Integer.parseInt(at.substring(1)) : 0;
        if (at.startsWith("W")) {
            if (direction == Windows.LEFT) return beside && number == 1 ? "H" : "A" + number;
            if (direction == Windows.RIGHT) return at;
        } else if (number > 0) {
            if (direction == Windows.LEFT) return at;
            if (direction == Windows.RIGHT) return "W" + number;
        } else {
            if (beside) return direction == Windows.RIGHT ? "W1" : at;
            return direction == Windows.DOWN ? "W1" : at;
        }
        if (direction == Windows.DOWN) return number == 4 ? at : "W" + (number + 1);
        if (number > 1) return "W" + (number - 1);
        return beside ? at : "H";
    }

    /** Workspace 1 of a desktop in a wide room, four windows with the third in focus: the second and third are in view. */
    private TilingDesktop wideOnTheThirdWindow() {
        TilingDesktop desktop = start();
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(2000, 1000));
        idle();
        desktop.run(TilingInput.Command.DOWN);
        for (int i = 1; i < 4; i++) desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        for (int i = 1; i < 4; i++) { desktop.run(TilingInput.Command.LEFT); idle(); }
        for (int i = 1; i < 3; i++) { desktop.run(TilingInput.Command.RIGHT); idle(); }
        assertEquals(1f, desktop.columnAt(1), 0f);
        return desktop;
    }

    @Test public void aWideDeviceTurnedAndTurnedBackShowsTheSameWindows() {
        TilingDesktop desktop = wideOnTheThirdWindow();
        long focused = desktop.stack().focusedPaneId();
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(700, 2000));
        idle();
        assertEquals("upright, the one in focus alone", 2f, desktop.columnAt(1), 0f);
        desktop.view().setLayoutParams(new FrameLayout.LayoutParams(2000, 1000));
        idle();
        assertEquals("the second and the third again", 1f, desktop.columnAt(1), 0f);
        assertEquals(focused, desktop.stack().focusedPaneId());
    }

    @Test public void aWideDeviceShowsTheSameWindowsAfterARestart() {
        TilingDesktop desktop = wideOnTheThirdWindow();
        desktop.onDestroy();
        started.remove(desktop);
        root.removeAllViews();
        TilingDesktop.forgetProcessCopy();
        host.ready = false;
        TilingDesktop again = new TilingDesktop(activity, host, store, true, Runnable::run);
        started.add(again);
        root.addView(again.view(), new FrameLayout.LayoutParams(2000, 1000));
        host.ready = true;
        again.onServiceConnected();
        again.onShellsReady();
        idle();
        if (again.stack().current().isHome()) again.run(TilingInput.Command.DOWN);
        idle();
        assertEquals(1f, again.columnAt(1), 0f);
    }

    /** What the wallpaper is told as the windows move: "slides", or "stands" for one that has another number at once. */
    private static List<String> windowsTold(@NonNull TilingDesktop desktop) {
        List<String> told = new ArrayList<>();
        desktop.setWindowsWatcher(slides -> told.add(slides ? "slides" : "stands"));
        return told;
    }

    /** The wallpaper goes with the windows: with the finger, and with the slide a new window or a focus starts. */
    @Test public void theWindowInViewIsSaidAsItSlides() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        assertEquals(0f, desktop.columnAt(1), 0f);
        List<String> told = windowsTold(desktop);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        assertEquals("the second window", 1f, desktop.columnAt(1), 0f);

        told.clear();
        com.termux.app.touch.ScreenDrag screen = desktop.screenDrag();
        assertTrue(screen.begin(true, -1));
        float width = ((TilingDesktopView) desktop.view()).pageAt(1).getWidth();
        screen.follow(width / 4f, screen.commitPx());
        assertEquals("a quarter of the way to the first", 0.75f, desktop.columnAt(1), 0.03f);
        assertEquals(Collections.singletonList("slides"), told);
        screen.cancel();
        idle();
        assertEquals("back where it was", 1f, desktop.columnAt(1), 0f);
        assertFalse(told.contains("stands"));
    }

    /** The pane's spot is where it stands on the screen now, in window {@code column} of the place at {@code level}. */
    private static void standsOnItsSpot(@NonNull TilingDesktop desktop, long pane, int level, int column) {
        com.termux.app.glass.WindowSpot spot = frame(desktop, pane).spot();
        assertEquals("pane " + pane, onScreen(desktop, pane), spot.onScreen);
        assertEquals("pane " + pane, level, spot.level);
        assertEquals("pane " + pane, column, spot.column);
    }

    /**
     * What a terminal's text stands on is read at its window's spot, which is known before the window comes in view
     * and is the same all through the slide there: read where it slid, the text changed its colours on landing.
     */
    @Test public void aWindowsSpotIsWhereItWillRest() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.stack().focusedPaneId();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        long second = desktop.stack().focusedPaneId();
        standsOnItsSpot(desktop, second, 1, 1);
        android.graphics.Rect away = frame(desktop, first).spot().onScreen;

        com.termux.app.touch.ScreenDrag screen = desktop.screenDrag();
        assertTrue(screen.begin(true, -1));
        screen.follow(((TilingDesktopView) desktop.view()).pageAt(1).getWidth() / 4f, screen.commitPx());
        assertEquals("on its way", away, frame(desktop, first).spot().onScreen);
        screen.cancel();
        idle();
        desktop.focusPane(first);
        idle();
        standsOnItsSpot(desktop, first, 1, 0);
        assertEquals("where it was said to rest", away, frame(desktop, first).spot().onScreen);
    }

    /**
     * A pane that slides is laid out at its old place until it lands, and nothing dresses it after that: put back
     * from maximised, its text kept the colours of the whole screen's wallpaper.
     */
    @Test public void aWindowOnItsWayIsReadWhereItWillLand() {
        host.motion = true;
        TilingDesktop desktop = twoRows();
        landSlides();
        List<android.graphics.Rect> asked = new ArrayList<>();
        desktop.setPaneLook(spotsLook(asked));
        landSlides();
        idle();
        long pane = desktop.stack().focusedPaneId();
        android.graphics.Rect tile = onScreen(desktop, pane);

        for (boolean maximised : new boolean[] {true, false}) {
            asked.clear();
            desktop.run(TilingInput.Command.MAXIMISE);
            assertEquals("it slides", 1, slides(desktop).size());
            android.graphics.Rect said = frame(desktop, pane).spot().onScreen;
            landSlides();
            idle();
            assertEquals("said as it set out", onScreen(desktop, pane), said);
            assertTrue("its text is read there: " + asked, asked.contains(said));
            assertEquals(maximised, !said.equals(tile));
        }
    }

    /**
     * A titlebar eases out into its window's ground. The bar kept the ground it had been told with its last size or
     * Look: after a start in light, the Float on Home had a black edge under its bar over a dark wallpaper.
     */
    @Test public void aTitlebarEndsOnTheGroundItsWindowWearsNow() {
        TilingDesktop desktop = twoRows();
        long floated = desktop.stack().focusedPaneId();
        desktop.toggleFrontFloat();
        idle();
        int[] ground = {0xFF203040};
        desktop.setPaneLook(groundLook(ground));
        idle();
        TilingTabStrip onFloat = (TilingTabStrip) fieldOf(floatFrame(desktop, floated), "mBar");
        TilingTabStrip onTile = (TilingTabStrip) fieldOf(frame(desktop, 1), "mTabBar");
        for (int colour : new int[] {0xFFE0E4F0, 0xFF101418}) {
            ground[0] = colour;
            host.panes.layGroundsAgain();
            int worn = androidx.core.graphics.ColorUtils.setAlphaComponent(colour, PaneLook.glassAlpha(60));
            assertEquals("the Float's", Integer.toHexString(worn), Integer.toHexString((int) fieldOf(onFloat, "mGround")));
            assertEquals("the tile's", Integer.toHexString(worn), Integer.toHexString((int) fieldOf(onTile, "mGround")));
            // As a shell's restart leaves it: the bar told of no ground while the pane held none, then the same one.
            onTile.setGround(android.graphics.Color.TRANSPARENT);
            host.panes.layGroundsAgain();
            assertEquals("after a restart", Integer.toHexString(worn), Integer.toHexString((int) fieldOf(onTile, "mGround")));
        }
    }

    /** {@link #shorteningLook} with see-through windows whose terminals stand on {@code ground}'s colour. */
    @NonNull private static PaneLook.Source groundLook(@NonNull int[] ground) {
        PaneLook.Source solid = shorteningLook();
        return new PaneLook.Source() {
            @Override public int gapDp() { return solid.gapDp(); }
            @Override public int cornerDp() { return solid.cornerDp(); }
            @Override public int glassOpacity() { return 60; }
            @Override public int glassBlurDp() { return solid.glassBlurDp(); }
            @Override public boolean rimOn() { return solid.rimOn(); }
            @NonNull @Override public String rimColour() { return solid.rimColour(); }
            @Override public int unfocusedDimPercent() { return solid.unfocusedDimPercent(); }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @NonNull @Override public com.termux.app.tiling.KeyboardFold.Mode keyboardMode() { return solid.keyboardMode(); }
            @Override public int shellGroundColour(int background) { return ground[0]; }
        };
    }

    @NonNull private static android.graphics.Rect onScreen(@NonNull TilingDesktop desktop, long pane) {
        TilingDesktopView.PaneFrame frame = frame(desktop, pane);
        int[] at = new int[2];
        frame.getLocationOnScreen(at);
        return new android.graphics.Rect(at[0], at[1], at[0] + frame.getWidth(), at[1] + frame.getHeight());
    }

    /** {@link #shorteningLook} with see-through windows, which writes down each spot it is asked about. */
    @NonNull private static PaneLook.Source spotsLook(@NonNull List<android.graphics.Rect> asked) {
        PaneLook.Source solid = shorteningLook();
        return new PaneLook.Source() {
            @Override public int gapDp() { return solid.gapDp(); }
            @Override public int cornerDp() { return solid.cornerDp(); }
            @Override public int glassOpacity() { return 30; }
            @Override public int glassBlurDp() { return solid.glassBlurDp(); }
            @Override public boolean rimOn() { return solid.rimOn(); }
            @NonNull @Override public String rimColour() { return solid.rimColour(); }
            @Override public int unfocusedDimPercent() { return solid.unfocusedDimPercent(); }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @NonNull @Override public com.termux.app.tiling.KeyboardFold.Mode keyboardMode() { return solid.keyboardMode(); }
            @Override public int behindShell(@NonNull com.termux.app.glass.WindowSpot spot, int foreground) {
                asked.add(spot.onScreen);
                return 0xFF808080;
            }
        };
    }

    /** Folded, every tab is a window of its own, and a Float is over the one in view. */
    @Test public void aTabAndAFloatHaveTheSpotOfTheWindowTheyShowIn() {
        TilingDesktop desktop = twoRows();
        desktop.setPaneLook(foldingLook());
        idle();
        List<com.termux.app.tiling.KeyboardFold.Tab> tabs = desktop.frontFoldTabs();
        assertEquals(2, tabs.size());
        for (int i = 0; i < tabs.size(); i++) {
            desktop.focusPane(tabs.get(i).paneId);
            idle();
            standsOnItsSpot(desktop, tabs.get(i).paneId, 1, i);
        }
        desktop.run(TilingInput.Command.TOGGLE_FULLSCREEN);
        idle();
        assertEquals("the wallpaper stands at the tab still", 1f, desktop.columnAt(1), 0f);
        standsOnItsSpot(desktop, tabs.get(1).paneId, 1, 1);
        desktop.run(TilingInput.Command.TOGGLE_FULLSCREEN);
        idle();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.run(TilingInput.Command.FLOAT);
        idle();
        long floating = desktop.stack().focusedPaneId();
        assertTrue(desktop.stack().pane(floating).isFloat());
        standsOnItsSpot(desktop, floating, 1, Math.round(desktop.columnAt(1)));
    }

    /** A window closed left of the one in view: that one has another number now, and the wallpaper is told. */
    @Test public void aWindowClosedBeforeTheOneInViewIsSaid() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.stack().focusedPaneId();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        assertEquals(1f, desktop.columnAt(1), 0f);
        List<String> told = windowsTold(desktop);
        desktop.onPaneButton(first, TilingTabStrip.Button.CLOSE, new android.graphics.Rect());
        idle();
        assertEquals(0f, desktop.columnAt(1), 0f);
        assertFalse("somebody is told", told.isEmpty());
    }

    /** Chosen from two places away (Overview, a chat's card), a pane comes in front with a fade: its own window is said. */
    @Test public void aPaneChosenFromFarAwayHasItsOwnPartOfTheWallpaper() throws Exception {
        TilingStack saved = TilingStack.firstStart(1, null);
        saved.openIn(Place.workspace(2), PaneSpec.shell(null), false);
        for (int pane = 0; pane < 2; pane++) saved.openIn(Place.workspace(3), PaneSpec.shell(null), false);
        saved.goTo(Place.workspace(1));
        store.save(TilingDesktopStore.encode(saved, new HashMap<>()));
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook(foldingLook()));
        idle();
        long first = desktop.stack().workspace(3).panes().get(0).id();
        long last = desktop.stack().workspace(3).panes().get(1).id();
        desktop.focusPane(last);
        idle();
        assertEquals(1f, desktop.columnAt(3), 0f);
        desktop.goTo(Place.workspace(1));
        idle();
        assertEquals(Place.workspace(1), desktop.stack().current());

        float[] read = {Float.NaN};
        desktop.setWindowsWatcher(slides -> read[0] = desktop.columnAt(3));
        desktop.setStackWatcher((position, step, from, to) -> read[0] = desktop.columnAt(3));
        desktop.focusPane(first);
        idle();
        assertEquals(Place.workspace(3), desktop.stack().current());
        assertEquals(0f, desktop.columnAt(3), 0f);
        assertEquals("read last when it was so", 0f, read[0], 0f);
    }

    /** Folded, every pane is a window of its own, two of one split too, and a tap on a tab slides nothing. */
    @Test public void foldedEveryTabIsAWindowOfItsOwn() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook(foldingLook()));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        long first = desktop.stack().focusedPaneId();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        assertEquals(3, desktop.frontFoldTabs().size());
        assertEquals(2f, desktop.columnAt(1), 0f);
        List<String> told = windowsTold(desktop);
        desktop.focusPane(first);
        idle();
        assertEquals(0f, desktop.columnAt(1), 0f);
        assertEquals(Collections.singletonList("stands"), told);

        // Full screen or maximised out of the fold it is the same window still.
        long last = desktop.stack().workspace(1).panes().get(2).id();
        desktop.focusPane(last);
        idle();
        assertEquals(2f, desktop.columnAt(1), 0f);
        told.clear();
        desktop.run(TilingInput.Command.MAXIMISE);
        idle();
        assertEquals(2f, desktop.columnAt(1), 0f);
        assertTrue(told.isEmpty());
        desktop.focusPane(first);
        idle();
        assertEquals("the pane before it", 0f, desktop.columnAt(1), 0f);
    }

    /** A terminal that printed out of sight comes in up to date under the finger, not at the landing. */
    @Test public void aDragBringsInATerminalWithTheOutputItMissed() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.UP);
        idle();
        com.termux.view.TerminalView terminal =
            host.panes().getViewForSession(desktop.paneShell(desktop.stack().workspace(1).panes().get(0).id()));
        assertNotNull(terminal);
        terminal.noteScreenMissed();

        com.termux.app.touch.ScreenDrag screen = desktop.screenDrag();
        assertTrue(screen.begin(false, 1));
        screen.follow(-500f, screen.commitPx());

        assertFalse("drawn as it comes in", terminal.isScreenMissed());
        screen.cancel();
        idle();

        // A window beside the one in front, the same.
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        assertFalse("the first window left the screen", terminal.isPaneOnScreen());
        terminal.noteScreenMissed();
        assertTrue(screen.begin(true, -1));
        screen.follow(500f, screen.commitPx());
        assertFalse(terminal.isScreenMissed());
        screen.cancel();
        idle();
    }

    /** Landed on Workspace 1 from Home, with two terminals in Workspace 2 that hold no views yet. */
    @NonNull private TilingDesktop landedBesideAColdWorkspace() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, null);
        for (int pane = 0; pane < 2; pane++) stack.openIn(Place.workspace(2), PaneSpec.shell(null), false);
        stack.goTo(Place.home(1));
        store.save(TilingDesktopStore.encode(stack, new HashMap<>()));
        TilingDesktop desktop = start();
        host.motion = true;
        assertEquals("Workspace 1's alone", 1, host.panes.hostedFloats().size());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        assertEquals(1f, ((TilingDesktopView) desktop.view()).position(), 0f);
        return desktop;
    }

    /** A landing opens none of the next place's terminals in its own frame, then one after another. */
    @Test public void aLandingOpensTheNextPlacesTerminalsOneAtATime() throws Exception {
        landedBesideAColdWorkspace();
        assertEquals("the landing opens none", 1, host.panes.hostedFloats().size());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(45L));
        assertEquals("then one", 2, host.panes.hostedFloats().size());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(45L));
        assertEquals("then the next", 3, host.panes.hostedFloats().size());
    }

    @Test public void aFingerOpensTheTerminalsALandingLeftForLater() throws Exception {
        TilingDesktop desktop = landedBesideAColdWorkspace();
        com.termux.app.touch.ScreenDrag screen = desktop.screenDrag();
        assertTrue(screen.begin(false, 1));
        assertEquals("no pane comes in empty", 3, host.panes.hostedFloats().size());
        screen.cancel();
        idle();
    }

    /** Navigation mode's pan goes past the landing's place too, by its own way in. */
    @Test public void aNavigationPanOpensTheTerminalsALandingLeftForLater() throws Exception {
        TilingDesktop desktop = landedBesideAColdWorkspace();
        assertTrue(desktop.onTabHeld(desktop.stack().focusedPaneId()));
        desktop.onNavigationMoved();
        assertEquals("no pane comes in empty", 3, host.panes.hostedFloats().size());
        idle();
    }

    /** Terminals that cannot start (no shell yet, or too many open) are asked for once, not on every turn. */
    @Test public void terminalsThatCannotStartAreNotAskedForAgainAndAgain() throws Exception {
        TilingDesktop desktop = landedBesideAColdWorkspace();
        host.refused = 0;
        host.refuseShells = true;
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(45L));
        assertEquals("both asked for", 2, host.refused);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2L));
        assertEquals("and left at that", 2, host.refused);
        host.refuseShells = false;
        idle();
    }

    @Test public void aStepOpensTheTerminalsOfThePlaceItGoesTo() throws Exception {
        TilingDesktop desktop = landedBesideAColdWorkspace();
        desktop.run(TilingInput.Command.DOWN);
        assertEquals("no pane slides in empty", 3, host.panes.hostedFloats().size());
        idle();
    }

    /** The stack stands under the finger while it drags, whoever else touches a bar. */
    @Test public void theStackStandsUnderTheFingerWhileItDrags() {
        TilingDesktop desktop = start();
        com.termux.app.touch.ScreenDrag screen = desktop.screenDrag();
        assertTrue(screen.begin(false, 1));
        screen.follow(-500f, screen.commitPx());
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        assertEquals("a quarter of the 2000 px screen", 0.25f, view.position(), 0.01f);
        assertEquals("the Workspace below already shows", View.VISIBLE, view.getVisibility());
        assertFalse("a finger on another bar does not take it away", screen.begin(true, 1));
        screen.follow(-600f, screen.commitPx());
        assertEquals("the first goes on", 0.3f, view.position(), 0.01f);
        screen.cancel();
        idle();
        assertEquals(0f, view.position(), 0f);
        assertEquals(View.INVISIBLE, view.getVisibility());
    }

    /** Sideways is the next window, never a pane beside the one in front. */
    @Test public void aSidewaysDragGoesToTheNextWindow() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        long first = desktop.stack().focusedPaneId();
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        long second = desktop.stack().focusedPaneId();
        assertNotEquals(first, second);

        assertEquals("nothing past the last window", 0, drag(desktop, -300f, 0f));
        assertEquals(second, desktop.stack().focusedPaneId());
        assertEquals(-1, drag(desktop, 300f, 0f));
        assertEquals(first, desktop.stack().focusedPaneId());
        assertEquals(1, drag(desktop, -300f, 0f));
        assertEquals(second, desktop.stack().focusedPaneId());
    }

    /**
     * Developer, 12-23: a pane carried on to a place with nothing in it settles there by itself, and the
     * finger that brought it does no more.
     */
    @Test public void aPaneCarriedToAnEmptyWorkspaceSettlesWithoutLettingGo() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        long carried = desktop.stack().focusedPaneId();
        assertTrue(desktop.stack().workspace(2).isEmpty());
        TilingDesktopView view = (TilingDesktopView) desktop.view();
        TilingDesktopView.PaneFrame frame = view.frameOf(carried);
        assertNotNull(frame);

        view.carryFromTab(carried, 500f, 1000f, true);
        assertTrue(desktop.isNavigating());
        long t = SystemClock.uptimeMillis();
        touchView(view, MotionEvent.ACTION_MOVE, 500f, 1000f, t);
        touchView(view, MotionEvent.ACTION_MOVE, 500f, 1990f, t + 10);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1500L));

        assertFalse("the carry is over", desktop.isNavigating());
        assertEquals("it stands in the Workspace below", 1, desktop.stack().workspace(2).panes().size());
        assertEquals(carried, desktop.stack().workspace(2).panes().get(0).id());
        assertEquals(Place.workspace(2), desktop.stack().current());
    }

    private static void touchView(@NonNull View view, int action, float x, float y, long at) {
        MotionEvent event = MotionEvent.obtain(at, at, action, x, y, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    /** The activity goes and comes back: the views and the pane controller go, the shells stay. */
    private void restartActivity(@NonNull TilingDesktop desktop) {
        desktop.onDestroy();
        started.remove(desktop);
        root.removeView(desktop.view());
        host.ready = false;
    }

    private static boolean shown(@NonNull View view, @NonNull TerminalSession shell) {
        if (view instanceof TerminalView) return ((TerminalView) view).getCurrentSession() == shell;
        if (!(view instanceof android.view.ViewGroup)) return false;
        android.view.ViewGroup group = (android.view.ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) if (shown(group.getChildAt(i), shell)) return true;
        return false;
    }

    /** Whether {@code view} is {@code target} or holds it. */
    private static boolean isOrHolds(@NonNull android.view.View view, @NonNull android.view.View target) {
        for (android.view.View at = target; at != null;
             at = at.getParent() instanceof android.view.View ? (android.view.View) at.getParent() : null) {
            if (at == view) return true;
        }
        return false;
    }

    private static boolean recordsBeneath(@NonNull FrameLayout root, @NonNull android.view.View glass,
                                          @NonNull android.view.View under) {
        for (android.view.View view : com.termux.app.chrome.LiveBackdrop.beneathForTest(root, glass)) {
            if (isOrHolds(view, under)) return true;
        }
        return false;
    }

    /** The system's animator scale: 0 in these tests, so animators end at once. */
    private static void animatorScale(float scale) {
        org.robolectric.util.ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class, "setDurationScale",
            org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class, scale));
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** The clock runs past live pane residency's dwell: a rest render lets far places go. */
    private static void pastTheDwell() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(com.termux.app.glass.GlassResidency.DWELL_MS + 1L));
    }

    @NonNull private static TerminalSession newShell() {
        TerminalSession shell = new TerminalSession("/bin/sh", "/", new String[0], new String[0], 2000, null);
        // A size would start the shell's process, which a JVM test has no code for.
        shell.setSizeUpdateObserverForTests((columns, rows, cellWidth, cellHeight) -> true);
        return shell;
    }

    private final class FakeHost implements TilingDesktop.Host, HomeRow {
        @Override @NonNull public HomeRow homeRow() { return this; }

        TerminalPaneController panes;
        final Map<String, TerminalSession> live = new HashMap<>();
        final List<TerminalSession> created = new ArrayList<>();
        final List<String> cwds = new ArrayList<>();
        final List<TerminalSession> killed = new ArrayList<>();
        boolean ready;
        @Nullable FrameLayout homeLayer;
        List<Integer> homeIds = new ArrayList<>();
        boolean motion;
        int homePage;
        float homeTravel;
        boolean homeAway;

        @Override public void moveHome(float travel, @NonNull com.termux.app.tiling.StackStep step) {
            homeTravel = travel;
            homeAway = travel >= 1f;
            leastHomeTravel = Math.min(leastHomeTravel, travel);
        }

        /** What was in front and whether it stood still, each time the place in front came to rest. */
        final List<String> rests = new ArrayList<>();
        @Nullable TilingDesktop restsOf;
        @Override public void atRest() {
            TilingDesktopView view = restsOf == null ? null : (TilingDesktopView) restsOf.view();
            if (view != null) rests.add(restsOf.stack().current() + (view.isMoving() ? " moving" : " still"));
            // The activity's rule: Home waits behind a Workspace.
            if (onAssistant && !desktop.front().isHome()) turnToHome(false);
        }

        /** Whether Home's row has the Assistant's page, and whether it stands on it. */
        boolean assistant;
        boolean onAssistant;
        TilingDesktop desktop;
        @Override public boolean assistantShows() { return assistant; }
        @Override public boolean rowOnAssistant() { return onAssistant; }
        @Override public void turnToAssistant() { onAssistant = true; }
        @Override public void turnToHome(boolean slide) {
            onAssistant = false;
            desktop.onRowOnHome();
        }

        /** The least Home travel seen since it was last reset: below 1, Home showed. */
        float leastHomeTravel = 1f;
        /** Every place the desktop committed in front, in order (its CommitListener). */
        final List<Place> commits = new ArrayList<>();

        @Override @Nullable public android.view.ViewGroup homeFloatLayer() { return homeLayer; }
        @Override @NonNull public List<Integer> homePageIds() { return homeIds; }
        @Override public int homePageInFront() { return homePage; }
        /** Every page Home was asked to turn to ({@link TilingDesktop.HomeTurner}); the wall follows at once. */
        final List<Integer> shownPages = new ArrayList<>();
        void showHomePage(int page) {
            shownPages.add(page);
            homePage = page;
        }

        @Override @Nullable public TerminalPaneController panes() { return panes; }
        @Override public boolean shellsReady() { return ready; }
        /** The terminal's setup failed, and how often that was explained. */
        boolean setupFailed;
        int explained;
        @Override @Nullable public TerminalSession liveShell(@NonNull String handle) { return live.get(handle); }
        /** The shell the next terminal gets; null for a plain one. */
        @Nullable TerminalSession next;
        boolean refuseShells;
        /** Shells still given while {@link #refuseShells}. */
        int shellsLeft;
        /** Shells asked for and not given. */
        int refused;
        /** Of each terminal opened as its own, whether its welcome plays. */
        final List<Boolean> welcomes = new ArrayList<>();
        @Override @Nullable public TerminalSession createShell(@Nullable String cwd, boolean welcome) {
            welcomes.add(welcome);
            if (refuseShells && shellsLeft-- <= 0) {
                refused++;
                return null;
            }
            TerminalSession shell = next == null ? newShell() : next;
            next = null;
            created.add(shell);
            cwds.add(cwd);
            live.put(shell.mHandle, shell);
            return shell;
        }
        /** The failsafe shells started; ready as after a setup that failed. */
        final List<TerminalSession> failsafe = new ArrayList<>();
        final TilingDesktop.FailsafeShells failsafeShells = new TilingDesktop.FailsafeShells() {
            @Override public boolean ready() { return ready || setupFailed; }
            @Override @Nullable public TerminalSession create(@Nullable String cwd) {
                TerminalSession shell = createShell(cwd, false);
                if (shell != null) failsafe.add(shell);
                return shell;
            }
        };
        /** Command shells asked for, with whether each stays behind its command; refused while {@link #refuseCommands}. */
        final List<Boolean> commandStays = new ArrayList<>();
        boolean refuseCommands;
        @Override @Nullable public TerminalSession createCommandShell(@NonNull List<String> command,
                                                                      @Nullable String cwd, @Nullable String title,
                                                                      boolean stayBehind) {
            if (refuseCommands) return null;
            commandStays.add(stayBehind);
            return createShell(cwd, false);
        }
        /** Programs started again in new shells, each with the folder it was asked for. */
        final List<com.termux.app.tiling.PaneProgram> restored = new ArrayList<>();
        final List<String> restoredCwds = new ArrayList<>();
        final List<TerminalSession> restoredShells = new ArrayList<>();
        /** What has each shell's terminal, as Shell watch last read it; a shell not here is unread. */
        final Map<TerminalSession, List<String>> foreground = new HashMap<>();
        @Override @NonNull public TilingDesktop.ShellPrograms shellPrograms() {
            return new TilingDesktop.ShellPrograms() {
                @Override @Nullable public List<String> foregroundCommand(@NonNull TerminalSession shell) {
                    return foreground.get(shell);
                }

                @Override @Nullable public TerminalSession createRestoredShell(
                        @NonNull com.termux.app.tiling.PaneProgram program, @Nullable String cwd) {
                    TerminalSession shell = newShell();
                    restored.add(program);
                    restoredCwds.add(cwd);
                    restoredShells.add(shell);
                    live.put(shell.mHandle, shell);
                    return shell;
                }
            };
        }
        @Override public void killShell(@NonNull TerminalSession shell) {
            killed.add(shell);
            live.remove(shell.mHandle);
        }
        @Override public boolean reducedMotion() { return !motion; }
        FakeContent linux = new FakeContent();
        final FakeContent display = new FakeContent();
        @Override @Nullable public TilingPaneContent content(@NonNull PaneKind kind) {
            switch (kind) {
                case LINUX_APP: return linux;
                case DISPLAY: return display;
                default: return null;
            }
        }
        /** Shells that run a program: closing one waits in {@link #asked} for an answer. */
        final List<TerminalSession> busy = new ArrayList<>();
        final List<Runnable> asked = new ArrayList<>();
        @Override public void confirmClose(@NonNull TerminalSession shell, @Nullable android.graphics.Rect over,
                                           @NonNull Runnable close) {
            if (busy.contains(shell)) asked.add(close);
            else close.run();
        }
        final FakeSavedApps saved = new FakeSavedApps();
        boolean noSavedApps;
        @Override @Nullable public TilingDesktop.SavedLinuxApps savedLinuxApps() { return noSavedApps ? null : saved; }
    }

    /** The Linux side of saved Workspaces: launch keys by host window, relaunches asked and answered by hand. */
    private static final class FakeSavedApps implements TilingDesktop.SavedLinuxApps {
        final Map<Long, String> keys = new HashMap<>();
        final List<String> relaunched = new ArrayList<>();
        /** Host windows the relaunch started: only these are claimed. */
        final java.util.Set<Long> started = new java.util.HashSet<>();
        @Nullable TilingDesktop.RelaunchAnswer answer;
        @Override @Nullable public String launchKey(long linuxId) { return keys.get(linuxId); }
        @Override public void relaunch(@NonNull List<SavedWorkspace.Relaunch> apps,
                                       @NonNull TilingDesktop.RelaunchAnswer answer) {
            for (SavedWorkspace.Relaunch app : apps) relaunched.add(app.paneId + " " + app.key + " " + app.appId);
            this.answer = answer;
        }
        @Override @Nullable public String claimRelaunched(long linuxId) {
            return started.remove(linuxId) ? keys.get(linuxId) : null;
        }
    }

    /** A kind's content: one plain view per content id, parked and focused as asked. */
    private final class FakeContent implements TilingPaneContent {
        final Map<Long, View> views = new HashMap<>();
        final List<Long> asked = new ArrayList<>();
        @Nullable Long focused;
        boolean attached;
        boolean focusedNow;

        @Override public boolean attach(long paneId, long contentId, @NonNull android.view.ViewGroup frame) {
            View view = views.get(contentId);
            if (view == null) {
                view = new View(activity);
                views.put(contentId, view);
            }
            TilingPaneContent.place(view, frame);
            attached = true;
            return true;
        }
        /** As the real one: an app's own view stays in its frame as its window goes. */
        boolean keepsParked;
        @Override public void park(long paneId, long contentId) {
            if (!keepsParked) TilingPaneContent.unplace(views.get(contentId));
            attached = false;
        }
        @Override public void focus(long paneId, long contentId, boolean on) {
            focused = on ? contentId : null;
            focusedNow = on;
        }
        @Override public boolean close(long paneId, long contentId) {
            if (contentId == 0L) return true;
            asked.add(contentId);
            return false;
        }
        final List<String> tools = new ArrayList<>();
        boolean hasMouseMode = true;
        @Override public boolean toggleKeyboard(long paneId, long contentId) {
            tools.add("keyboard " + contentId);
            return true;
        }
        boolean scales = true;
        @Override public boolean takesScale(long paneId, long contentId) { return scales; }
        @Override public boolean showScale(long paneId, long contentId) {
            tools.add("scale " + contentId);
            return scales;
        }
    }

    private static final class SilentPaneHost implements TerminalPaneController.Host {
        /** Times the focused float let focus go: the activity puts the keyboard down on each. */
        int focusReleased;
        @Override public void onTerminalFocusGivenUp(
            @androidx.annotation.NonNull com.termux.app.terminal.TerminalFocus.Change change) {
            switch (change.cause) {
                case CLOSED: focusClosed++; break;
                case WORKSPACE_HANDOVER: handedOver++; break;
                default: if (com.termux.app.terminal.inappkeyboard.KeyboardOwner.eventFor(change.cause)
                    == com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event.HOME_TERMINAL_PUT_AWAY) focusReleased++;
            }
        }
        /** Times the focused float closed (its pane or its shell went): the keyboard stays. */
        int focusClosed;
        /** Times the focused float handed focus to another pane: the keyboard stays. */
        int handedOver;
        /** The size a shell's text is drawn at, px; 0 leaves every shell with none, as most tests do. */
        int textSizePx;

        /** Set where a pane's switch-off is asked about, as the activity asks its desktop. */
        @Nullable TilingDesktop desktop;
        @Override public boolean onHostedFloatSwitchesOff(@NonNull HostedOwner owner) {
            return desktop != null && desktop.onPaneSwitchesOff(owner.paneId());
        }

        @Override public void configurePaneView(TerminalView view) {
            if (textSizePx == 0) return;
            view.setTerminalViewClient(new com.termux.shared.termux.terminal.TermuxTerminalViewClientBase());
            view.setTextSize(textSizePx);
        }
        @Override public void onActivePaneChanged() { }
    }

    // ---- the leader's tools (#439) ---------------------------------------------------------------

    /**
     * A new Workspace below the last, the way the user makes one: a terminal opens in the front
     * Workspace, is sent down to the waiting one (which then holds a pane), and the view follows.
     */
    private void startWorkspace(@NonNull TilingDesktop desktop) {
        desktop.run(TilingInput.Command.NEW_PANE);
        int waiting = desktop.workspaceCount();
        assertTrue(desktop.onTool("window.send." + waiting));
        assertTrue(desktop.goTo(Place.workspace(waiting)));
    }

    @Test public void goingToAWorkspaceByNumber() {
        TilingDesktop desktop = start();
        assertTrue(desktop.onTool("workspace.go.1"));
        idle();
        assertEquals(Place.workspace(1), desktop.stack().current());
        startWorkspace(desktop);
        desktop.goTo(Place.workspace(1));
        idle();
        assertFalse("the empty Workspace waiting at the end is not a place", desktop.onTool("workspace.go.3"));
        assertTrue(desktop.onTool("workspace.go.2"));
        idle();
        assertEquals(Place.workspace(2), desktop.stack().current());
        assertFalse("one that is not there is declined", desktop.onTool("workspace.go.9"));
        assertEquals(Place.workspace(2), desktop.stack().current());
    }

    @Test public void sendingTheFocusedPaneToAWorkspaceByNumber() {
        TilingDesktop desktop = start();
        desktop.onTool("workspace.go.1");
        idle();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        long pane = desktop.stack().focusedPaneId();
        assertTrue(desktop.onTool("window.send.2"));
        idle();
        assertEquals(Place.workspace(2), desktop.stack().placeOf(pane));
        assertEquals("the view stays", Place.workspace(1), desktop.stack().current());
    }

    @Test public void movingTheFocusedPaneDownFollowsIt() {
        TilingDesktop desktop = start();
        desktop.onTool("workspace.go.1");
        idle();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        long pane = desktop.stack().focusedPaneId();
        assertTrue(desktop.onTool("window.move_down"));
        idle();
        assertEquals(desktop.stack().placeOf(pane), desktop.stack().current());
        assertEquals(pane, desktop.stack().focusedPaneId());
        assertEquals(Place.workspace(2), desktop.stack().current());
    }

    @Test public void movingLeftSwapsWithTheNeighbourAndTabJoinsIt() {
        TilingDesktop desktop = start();
        desktop.onTool("workspace.go.1");
        idle();
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        long moved = desktop.stack().focusedPaneId();
        long left = moved - 1;
        int[] leftAt = bounds(frame(desktop, left));
        assertTrue(desktop.onTool("window.move_left"));
        idle();
        assertEquals("it stands where its neighbour stood", leftAt[0], bounds(frame(desktop, moved))[0]);
        int groups = desktop.stack().workspace(1).groups().size();
        assertTrue(desktop.onTool("window.tab"));
        assertEquals(groups - 1, desktop.stack().workspace(1).groups().size());
    }

    @Test public void theTabGroupKeyLeavesTheGroupItIsIn() {
        TilingDesktop desktop = start();
        desktop.onTool("workspace.go.1");
        idle();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        int groups = desktop.stack().workspace(1).groups().size();
        assertTrue(desktop.onTool("window.tab"));
        assertEquals(groups - 1, desktop.stack().workspace(1).groups().size());
        assertTrue(desktop.onTool("window.tab"));
        assertEquals("a second press takes it out again", groups,
            desktop.stack().workspace(1).groups().size());
    }

    // ---- Live pane residency: glass on glass (review P1-1) ------------------------------------

    @Test public void aFloatsGlassRecordsTheTileBeneathIt() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        idle();
        assertTrue(desktop.stack().pane(2).isFloat());
        assertTrue("the Float's Live picture holds the tile under it",
            recordsBeneath(root, frame(desktop, 2), frame(desktop, 1)));
    }

    @Test public void aPinnedFloatsGlassRecordsTheWorkspaceBeneathIt() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        desktop.toggleFrontPin();
        idle();
        assertTrue(desktop.stack().pane(2).isPinned());
        assertTrue("the pinned Float's Live picture holds the place in front's tiles",
            recordsBeneath(root, frame(desktop, 2), frame(desktop, 1)));
    }

    // ---- Live pane residency: decided at rest (review P2-3, P3-5, P3-1) -----------------------

    /** A glass service on the test's window, Live on, as the activity installs one. */
    private com.termux.app.glass.GlassService glassService() {
        com.termux.app.glass.GlassService service = new com.termux.app.glass.GlassService(null);
        service.setLiveOn(true);
        com.termux.app.glass.GlassService.install(root.getRootView(), service);
        return service;
    }

    /** Float 2 on Workspace 1, its glass an entry of {@code service}, at rest. */
    private TilingDesktop floatOnWorkspaceOne(com.termux.app.glass.GlassService service) {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        // The Float's window glass, as its pane's wear names it.
        service.named(com.termux.app.chrome.TrmxGlassWear.paneElement(2), frame(desktop, 2),
            com.termux.app.window.WindowLayer.PAGES, com.termux.app.glass.GlassEntry.PRIORITY_FLOAT)
            .want(com.termux.app.glass.GlassKind.LIVE, null);
        assertTrue("the Float in front holds its area", service.effectAreaPx() > 0L);
        return desktop;
    }

    @Test public void noGrantMovesWhileTheStackSlidesOnlyAtRest() {
        com.termux.app.glass.GlassService service = glassService();
        host.motion = true;
        TilingDesktop desktop = floatOnWorkspaceOne(service);
        long before = service.effectAreaPx();
        startWorkspace(desktop);
        assertTrue(view(desktop).isMoving());
        assertEquals("mid-slide the Float keeps its grant", before, service.effectAreaPx());
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        assertFalse(view(desktop).isMoving());
        assertEquals("at rest on Workspace 2 it is off screen: no area", 0L, service.effectAreaPx());
    }

    @Test public void aFarJumpFadesAndIsAtRestOnlyWhenTheFadeEnds() {
        com.termux.app.glass.GlassService service = glassService();
        host.motion = true;
        TilingDesktop desktop = floatOnWorkspaceOne(service);
        assertEquals(Place.workspace(1), desktop.stack().placeOf(2));
        for (int i = 0; i < 3; i++) startWorkspace(desktop);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue(desktop.goTo(Place.workspace(1)));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        long rest = service.effectAreaPx();
        assertTrue(rest > 0L);
        assertTrue(desktop.goTo(Place.workspace(4)));
        assertTrue("a jump of three places fades", view(desktop).isFading());
        assertFalse(view(desktop).isMoving());
        assertEquals("nothing is decided while it fades", rest, service.effectAreaPx());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(StackMotion.FADE_MS + 20));
        assertFalse(view(desktop).isFading());
        assertEquals("at rest the Float behind is off screen", 0L, service.effectAreaPx());
    }

    /** Review P3-1: a terminal pane's frame wears the glass its look hands it, and asks again at no blur. */
    @Test public void aShellPaneWearsTheGlassItsLookHandsIt() {
        TilingDesktop desktop = start();
        final android.graphics.drawable.ColorDrawable worn = new android.graphics.drawable.ColorDrawable(0x40000000);
        final int[] blur = {7};
        final List<Integer> asked = new ArrayList<>();
        PaneLook.Source look = new PaneLook.Source() {
            @Override public int gapDp() { return 8; }
            @Override public int cornerDp() { return 14; }
            @Override public int glassOpacity() { return 46; }
            @Override public int glassBlurDp() { return blur[0]; }
            @Override public android.graphics.drawable.Drawable glass(float radiusPx, @NonNull View anchor,
                                                                      int tintPercent, long paneId, boolean floating) {
                asked.add(blur[0]);
                return blur[0] > 0 ? worn : null;
            }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
        };
        desktop.setPaneLook(look);
        idle();
        assertSame("the shell's frame wears its glass", worn, frame(desktop, 1).getBackground());
        blur[0] = 0;
        desktop.setPaneLook(new PaneLook.Source() {
            @Override public int gapDp() { return 8; }
            @Override public int cornerDp() { return 14; }
            @Override public int glassOpacity() { return 46; }
            @Override public int glassBlurDp() { return 0; }
            @Override public android.graphics.drawable.Drawable glass(float radiusPx, @NonNull View anchor,
                                                                      int tintPercent, long paneId, boolean floating) {
                asked.add(0);
                return null;
            }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
        });
        idle();
        assertTrue("asked at no blur too, so its entry is let go", asked.contains(0));
        assertNull(frame(desktop, 1).getBackground());
    }

    /**
     * 2026-12-11: under Prism (no Blur) a Float on Home was a solid card, its ground drawn under a
     * pane that wore no glass; a tile was clear. The Float's ground stands under a picture only.
     */
    @Test public void aFloatsSolidGroundStandsOnlyUnderAGlassPicture() {
        TilingDesktop desktop = start();
        final android.graphics.drawable.ColorDrawable worn = new android.graphics.drawable.ColorDrawable(0x40000000);
        final int[] blur = {7};
        desktop.setPaneLook(lookWithBlur(blur, worn));
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        idle();
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        assertTrue("under a glass picture the ground is drawn", floating.backingDraws());
        blur[0] = 0;
        desktop.setPaneLook(lookWithBlur(blur, worn));
        idle();
        floating = floatFrame(desktop, 2);
        assertNull(floating.mContent.getBackground());
        assertFalse("no picture: the window's own ground is all there is", floating.backingDraws());
    }

    @NonNull private static PaneLook.Source lookWithBlur(@NonNull int[] blur,
                                                           @NonNull android.graphics.drawable.Drawable worn) {
        return new PaneLook.Source() {
            @Override public int gapDp() { return 8; }
            @Override public int cornerDp() { return 14; }
            @Override public int glassOpacity() { return 4; }
            @Override public int glassBlurDp() { return blur[0]; }
            @Override public android.graphics.drawable.Drawable glass(float radiusPx, @NonNull View anchor,
                                                                      int tintPercent, long paneId, boolean floating) {
                return blur[0] > 0 ? worn : null;
            }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return 100; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
        };
    }

    // ---- the Workspace cursor on the chrome: a finger's touch, handed through the views -------------

    /** Workspace Trackpad mode on over the Workspace in front: the cursor's hands. */
    @NonNull private static WorkspaceTrackpad trackpadOn(@NonNull TilingDesktop desktop) {
        assertTrue(desktop.toggleFrontMouseMode());
        idle();
        WorkspaceTrackpad trackpad = view(desktop).trackpad();
        assertNotNull(trackpad);
        assertTrue(trackpad.isActive());
        return trackpad;
    }

    @Test public void theCursorDragsAnEdgeBetweenRowsAsAFingerDoes() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView view = view(desktop);
        WorkspaceTrackpad trackpad = trackpadOn(desktop);
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
        int[] topBefore = bounds(top);
        int[] at = inRoot(bottom);
        // Beside the bottom pane's pill, just above its top: the edge's strip.
        float x = at[0] + bottom.getWidth() / 4f;
        float y = at[1] - 2f;

        trackpad.warpForTest(x, y);
        assertEquals("the cursor shows the edge resizes up and down", CursorShape.RESIZE_NS,
            trackpad.shapeForTest());
        long now = android.os.SystemClock.uptimeMillis();
        trackpad.button(TrackpadGesture.LEFT, true, now);
        for (int i = 1; i <= 5; i++) {
            trackpad.moveForTest(x, y + 20f * i, now + 16L * i);
            idle();
        }
        assertTrue("the edge's drag runs, its handle shows", view.showsGapHandle());
        assertNotNull(view.gapHandleCentre());
        assertEquals("the handle went with the cursor", y + 100f - slop(), view.gapHandleCentre()[1], 6f);
        trackpad.button(TrackpadGesture.LEFT, false, now + 100L);
        idle();

        assertFalse(view.showsGapHandle());
        assertEquals("the top window grew by the drag", topBefore[3] + 100 - slop(), bounds(top)[3], 6);
    }

    @Test public void theModeGoingOffMidDragCancelsTheCursorsTouch() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView view = view(desktop);
        WorkspaceTrackpad trackpad = trackpadOn(desktop);
        TilingDesktopView.PaneFrame bottom = frame(desktop, 2);
        int[] at = inRoot(bottom);
        float x = at[0] + bottom.getWidth() / 4f;
        float y = at[1] - 2f;
        trackpad.warpForTest(x, y);
        long now = android.os.SystemClock.uptimeMillis();
        trackpad.button(TrackpadGesture.LEFT, true, now);
        trackpad.moveForTest(x, y + 60f, now + 16L);
        assertTrue(view.showsGapHandle());

        assertTrue(desktop.toggleFrontMouseMode());
        idle();

        assertFalse("the drag ended with the touch", view.showsGapHandle());
        assertFalse(trackpad.isActive());
        // A later lift reaches nothing: the touch is over.
        trackpad.button(TrackpadGesture.LEFT, false, now + 48L);
        assertFalse(view.showsGapHandle());
    }

    @Test public void theCursorMovesAFloatByItsStripWithTheScreensTravelWhileTheFloatMovesUnderIt() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FLOAT));
        desktop.stack().focusPane(1);
        idle();
        WorkspaceTrackpad trackpad = trackpadOn(desktop);
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        int[] before = inRoot(floating);
        float x = before[0] + floating.getWidth() / 2f;
        float y = before[1] + 5f;
        // Toward the screen's middle, so the room never stops it.
        float sx = x < 500f ? 1f : -1f;
        float sy = y < 1000f ? 1f : -1f;

        trackpad.warpForTest(x, y);
        assertEquals("the name strip shows it moves", CursorShape.MOVE, trackpad.shapeForTest());
        long now = android.os.SystemClock.uptimeMillis();
        trackpad.button(TrackpadGesture.LEFT, true, now);
        // Three steps: well past the slop, short of the room's sides.
        for (int i = 1; i <= 3; i++) {
            trackpad.moveForTest(x + sx * 24f * i, y + sy * 32f * i, now + 16L * i);
            // The Float is translated under the touch; the travel it reads stays the cursor's.
            assertEquals("step " + i, sx * 24f * i, floating.getTranslationX(), 1f);
            assertEquals("step " + i, sy * 32f * i, floating.getTranslationY(), 1f);
        }
        trackpad.button(TrackpadGesture.LEFT, false, now + 100L);
        idle();

        int[] after = inRoot(floating);
        assertEquals(before[0] + sx * 72f, after[0], 2f);
        assertEquals(before[1] + sy * 96f, after[1], 2f);
        assertEquals("laid out where it was dropped", 0f, floating.getTranslationX(), 0.01f);
    }

    @Test public void theCursorSizesAFloatByItsCorner() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FLOAT));
        desktop.stack().focusPane(1);
        idle();
        WorkspaceTrackpad trackpad = trackpadOn(desktop);
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        int widthBefore = floating.getWidth();
        int[] at = inRoot(floating);
        float x = at[0] + floating.getWidth() - 4f;
        float y = at[1] + floating.getHeight() - 4f;

        trackpad.warpForTest(x, y);
        assertEquals(CursorShape.RESIZE_NWSE, trackpad.shapeForTest());
        long now = android.os.SystemClock.uptimeMillis();
        trackpad.button(TrackpadGesture.LEFT, true, now);
        for (int i = 1; i <= 4; i++) trackpad.moveForTest(x - 15f * i, y, now + 16L * i);
        trackpad.button(TrackpadGesture.LEFT, false, now + 100L);
        idle();

        assertEquals("narrower by the drag", widthBefore - 60, floating.getWidth(), 2);
    }

    @Test public void aRightClickOnAPillPicksItsPaneUpAndAClickPutsItDown() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView view = view(desktop);
        WorkspaceTrackpad trackpad = trackpadOn(desktop);
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        assertTrue("a tile wears its pill", top.hasTabBar());
        int[] at = inRoot(top);
        trackpad.warpForTest(at[0] + top.getWidth() / 2f, at[1] + 4f);
        assertEquals("over the pill, a hand", CursorShape.GRAB, trackpad.shapeForTest());
        long now = android.os.SystemClock.uptimeMillis();

        trackpad.button(TrackpadGesture.RIGHT, true, now);
        trackpad.button(TrackpadGesture.RIGHT, false, now);
        idle();

        assertTrue("picked up at once, as a long press does", view.trackpadCarrying());
        assertEquals(TilingDesktopView.CARRIED_ALPHA, top.getAlpha(), 0.001f);
        assertEquals(CursorShape.GRABBING, trackpad.shapeForTest());

        trackpad.button(TrackpadGesture.LEFT, true, now + 500L);
        trackpad.button(TrackpadGesture.LEFT, false, now + 500L);
        idle();

        assertFalse("the click put it down", view.trackpadCarrying());
        assertFalse(desktop.isNavigating());
        assertEquals(1f, frame(desktop, 1).getAlpha(), 0.001f);
    }

    @Test public void aClickOnAPillShowsItsButtonsNotTheCard() {
        TilingDesktop desktop = twoRows();
        WorkspaceTrackpad trackpad = trackpadOn(desktop);
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        int[] at = inRoot(top);
        TitleBar.Box pill = top.mTabBar.pillBox();
        float x = at[0] + pill.centerX();
        float y = at[1] + pill.centerY();
        trackpad.warpForTest(x, y);
        long now = android.os.SystemClock.uptimeMillis();
        trackpad.button(TrackpadGesture.LEFT, true, now);
        trackpad.button(TrackpadGesture.LEFT, false, now);
        idle();

        assertEquals("the pill's own tap took the window", 1, desktop.stack().focusedPaneId());
        assertTrue("its four buttons float off the bar", top.mTabBar.buttonsShowing());
    }

    /** The default pane look with the titlebar on the chosen side. */
    private static PaneLook.Source titleBarLook(boolean bottom) {
        return new PaneLook.Source() {
            @Override public int gapDp() { return PaneLook.DEFAULT.gapDp(); }
            @Override public int cornerDp() { return PaneLook.DEFAULT.cornerDp(); }
            @Override public boolean titleBarAtBottom() { return bottom; }
            @Override public int glassOpacity() { return PaneLook.DEFAULT.glassOpacity(); }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return PaneLook.MAX_OPACITY; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
        };
    }

    @Test public void bottomTitleBarUpdatesExistingPanes() {
        TilingDesktop desktop = twoRows();
        desktop.toggleFrontFloat();
        idle();
        TilingDesktopView view = view(desktop);
        TilingDesktopView.PaneFrame tile = frame(desktop, 1);
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        int bar = Math.round(view.titleBarPx());
        assertEquals(bar, tile.getPaddingTop());
        assertEquals(bar, floating.mContent.getPaddingTop());

        view.setLook(titleBarLook(true));

        assertTrue(tile.mTabBar.atBottom());
        assertEquals("the tile's content inset swaps", 0, tile.getPaddingTop());
        assertEquals(bar, tile.getPaddingBottom());
        assertTrue("an existing Float's bar moves too", floating.mBar.atBottom());
        assertEquals(0, floating.mContent.getPaddingTop());
        assertEquals(bar, floating.mContent.getPaddingBottom());

        view.setLook(titleBarLook(false));

        assertFalse(tile.mTabBar.atBottom());
        assertEquals(bar, tile.getPaddingTop());
        assertEquals(0, tile.getPaddingBottom());
        assertFalse(floating.mBar.atBottom());
        assertEquals(bar, floating.mContent.getPaddingTop());
    }

    @Test public void aFloatsTitlebarShowsOnlyWhatRunsAndItsPin() {
        TilingDesktop desktop = twoRows();
        desktop.toggleFrontFloat();
        idle();
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        assertEquals("no Maximise on a Float", 3, floating.mBar.controlCount());
        assertTrue(floating.mBar.pinBox() == null);

        assertTrue(desktop.toggleFrontPin());
        idle();
        assertTrue("pinning updates the same bar", floatFrame(desktop, 2).mBar.pinBox() != null);
        assertTrue(desktop.toggleFrontPin());
        idle();
        assertTrue(floatFrame(desktop, 2).mBar.pinBox() == null);
    }

    @Test public void renamingAFloatUpdatesItsExistingTitlebar() {
        TilingDesktop desktop = twoRows();
        desktop.toggleFrontFloat();
        idle();
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        desktop.setNameAsker((current, named) -> named.accept("Build box"));

        desktop.renamePaneAsked(2);

        assertSame("the same Float, not a rebuilt one", floating, floatFrame(desktop, 2));
        assertEquals("Build box", floating.mBar.barName());
        assertEquals("Build box", String.valueOf(floating.getContentDescription()));

        assertTrue(desktop.toggleFrontPin());
        idle();
        desktop.setNameAsker((current, named) -> named.accept("Pinned box"));
        desktop.renamePaneAsked(2);
        assertEquals("Pinned box", floatFrame(desktop, 2).mBar.barName());
        assertEquals("Pinned box", String.valueOf(floatFrame(desktop, 2).getContentDescription()));
    }

    @Test public void unnamedFloatAnnouncesItsVisibleFolder() {
        TilingDesktop desktop = twoRows();
        desktop.toggleFrontFloat();
        idle();
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);

        // The pane's own name is a program title; the bar draws its folder, and so the Float says it.
        floating.relabel("zsh", new TilingTabStrip.Tab(2, com.termux.app.tiling.PaneKind.SHELL, "Documents",
            "/home/Documents", null));

        assertEquals("Documents", floating.mBar.barName());
        assertEquals("Documents", String.valueOf(floating.getContentDescription()));
    }

    @Test public void floatPillCarriesToNextWorkspace() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        desktop.onFloatBoxChanged(2, new com.termux.app.tiling.FloatGeometry.Box(20f, 40f, 300f, 300f));
        idle();
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        TitleBar.Box pill = floating.mBar.pillBox();
        float x = left(floating) + pill.centerX();
        float y = top(floating) + pill.centerY();
        long t0 = android.os.SystemClock.uptimeMillis();

        touch(android.view.MotionEvent.ACTION_DOWN, t0, t0, x, y);
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 16, x - 60f, y + 80f);
        assertTrue("the pill's drag began the desktop's carry", desktop.isNavigating());
        assertEquals((Long) 2L, (Long) fieldOf(view(desktop), "mCarried"));
        touch(android.view.MotionEvent.ACTION_MOVE, t0, t0 + 32, x - 80f, y + 100f);
        touch(android.view.MotionEvent.ACTION_UP, t0, t0 + 48, x - 80f, y + 100f);
        idle();

        assertFalse("the release ended the mode", desktop.isNavigating());
        assertTrue("still a Float", desktop.stack().pane(2).isFloat());
    }

    @Test public void bottomTitleBarRemainsReachableInKeyboardCover() {
        java.util.List<com.termux.app.tiling.KeyboardRoom.Pane> panes = java.util.Arrays.asList(
            new com.termux.app.tiling.KeyboardRoom.Pane(1, 0f, 0f, 1000f, 900f),
            new com.termux.app.tiling.KeyboardRoom.Pane(2, 0f, 1000f, 1000f, 1900f),
            new com.termux.app.tiling.KeyboardRoom.Pane(3, 0f, 2000f, 1000f, 2900f));
        java.util.List<com.termux.app.tiling.KeyboardRoom.Shown> shown =
            com.termux.app.tiling.KeyboardRoom.arrange(panes, 2, 0f, 1000f, 1500f, 20f, 1f, true);
        com.termux.app.tiling.KeyboardRoom.Shown above = shown.get(0);
        com.termux.app.tiling.KeyboardRoom.Shown below = shown.get(2);
        float strip = com.termux.app.tiling.KeyboardRoom.STRIP_DP;
        assertEquals("the strip is the frame's bottom edge", 900f - strip, above.clipTop, 0.01f);
        assertEquals(900f, above.clipBottom, 0.01f);
        assertEquals("standing at the top of the screen", 0f, above.top + above.dy + above.clipTop, 0.01f);
        assertEquals("the same edge below", 900f - strip, below.clipTop, 0.01f);
        assertEquals("standing at the bottom of the visible room", 1500f - strip,
            below.top + below.dy + below.clipTop, 0.01f);
    }

    @Test public void floatGlassCoversTitleBarOnBothSides() {
        TilingDesktop desktop = twoRows();
        desktop.toggleFrontFloat();
        idle();
        TilingDesktopView view = view(desktop);
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        int bar = Math.round(view.titleBarPx());
        for (boolean bottom : new boolean[] {false, true}) {
            view.setLook(titleBarLook(bottom));
            idle();
            android.widget.FrameLayout.LayoutParams content =
                (android.widget.FrameLayout.LayoutParams) floating.mContent.getLayoutParams();
            assertEquals("the content (and its glass) spans the whole Float", android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                content.height);
            assertEquals(0, content.topMargin);
            assertEquals(0, content.bottomMargin);
            assertEquals("the bar's band is the content's inset, glass under it", bottom ? 0 : bar,
                floating.mContent.getPaddingTop());
            assertEquals(bottom ? bar : 0, floating.mContent.getPaddingBottom());
        }
    }

    @Test public void floatPillHoldOpensControlsBeforeRelease() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.toggleFrontFloat();
        desktop.onFloatBoxChanged(2, new com.termux.app.tiling.FloatGeometry.Box(20f, 40f, 300f, 300f));
        idle();
        TilingDesktopView.FloatFrame floating = floatFrame(desktop, 2);
        TitleBar.Box pill = floating.mBar.pillBox();
        float x = left(floating) + pill.centerX();
        float y = top(floating) + pill.centerY();
        long now = android.os.SystemClock.uptimeMillis();

        touch(android.view.MotionEvent.ACTION_DOWN, now, now, x, y);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 100L));
        assertTrue("open at the timeout, finger still down", floating.mBar.buttonsShowing());
        floating.mBar.dismissButtons();
        touch(android.view.MotionEvent.ACTION_MOVE, now, android.os.SystemClock.uptimeMillis(), x - 80f, y + 80f);
        assertFalse("a move after it carries nothing", desktop.isNavigating());
        touch(android.view.MotionEvent.ACTION_UP, now, android.os.SystemClock.uptimeMillis(), x - 80f, y + 80f);
        idle();
        assertFalse("the release does not reopen them", floating.mBar.buttonsShowing());
    }

    @Test public void tilePillHoldOpensControlsBeforeRelease() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        TitleBar.Box pill = top.mTabBar.pillBox();
        int[] at = inRoot(top);
        float x = at[0] + pill.centerX();
        float y = at[1] + pill.centerY();
        long now = android.os.SystemClock.uptimeMillis();

        touch(android.view.MotionEvent.ACTION_DOWN, now, now, x, y);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 100L));
        assertTrue("open at the timeout, finger still down", top.mTabBar.buttonsShowing());
        touch(android.view.MotionEvent.ACTION_MOVE, now, android.os.SystemClock.uptimeMillis(), x - 80f, y + 80f);
        assertTrue("moving on picks the pane up", desktop.isNavigating());
        assertFalse("and the controls go", top.mTabBar.buttonsShowing());
        touch(android.view.MotionEvent.ACTION_CANCEL, now, android.os.SystemClock.uptimeMillis(), x - 80f, y + 80f);
        idle();
    }

    /**
     * Developer, 12-25: the pane pill of a lone unframed window was very hard to press. The desktop
     * took the top 8 dp of its title bar for the edge hold.
     */
    @Test public void aTapOnTheTopRowOfABareWindowsTitleBarOpensItsControls() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        int[] at = inRoot(window);
        float[] bar = new float[4];
        window.mTabBar.touchRects(window.getWidth(), bar, 0);
        float x = at[0] + window.mTabBar.pillBox().centerX();
        float y = at[1] + bar[1] + 1f;
        long now = android.os.SystemClock.uptimeMillis();
        touch(android.view.MotionEvent.ACTION_DOWN, now, now, x, y);
        touch(android.view.MotionEvent.ACTION_UP, now, now + 40, x, y);
        idle();
        assertTrue(window.mTabBar.buttonsShowing());
    }

    /** Unframed single windows, their title bar at the bottom, the panes meeting the keyboard as {@code mode} says. */
    @NonNull private static PaneLook.Source bareBottomBarLook(@NonNull com.termux.app.tiling.KeyboardFold.Mode mode) {
        return bareLook(new PaneLook.Source() {
            @Override public int gapDp() { return PaneLook.DEFAULT.gapDp(); }
            @Override public int cornerDp() { return PaneLook.DEFAULT.cornerDp(); }
            @Override public boolean titleBarAtBottom() { return true; }
            @Override public int glassOpacity() { return PaneLook.DEFAULT.glassOpacity(); }
            @Override public boolean rimOn() { return true; }
            @NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@NonNull String appId) { return PaneLook.MAX_OPACITY; }
            @NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @NonNull @Override public com.termux.app.tiling.KeyboardFold.Mode keyboardMode() { return mode; }
        });
    }

    /**
     * With the title bar on the Dock and the keyboard up, the window ended a margin above the Dock while
     * its bar was drawn down to it: the bar's lower half took no touch. Folding on or off, one pane stands alone.
     */
    @Test public void aTitleBarOnTheDockAnswersOverTheKeyboardToItsLastRow() {
        titleBarAnswersOverTheKeyboard(com.termux.app.tiling.KeyboardFold.Mode.SHORTEN);
    }

    @Test public void aTitleBarOnTheDockAnswersOverTheKeyboardToItsLastRowWithFoldingOn() {
        titleBarAnswersOverTheKeyboard(com.termux.app.tiling.KeyboardFold.Mode.FOLD);
    }

    private void titleBarAnswersOverTheKeyboard(@NonNull com.termux.app.tiling.KeyboardFold.Mode mode) {
        TilingDesktop desktop = start();
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        desktop.setPaneLook(bareBottomBarLook(mode));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        int line = desktop.titleLineHeightPx();
        android.graphics.Rect band = new android.graphics.Rect(0, 1200 - line, 1000, 1200);
        desktop.setTitleLineBand(band, 0f, true);
        keyboardUp(desktop, up);
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        assertTrue("its bar is the Dock's line", window.inLine());
        float x = inRoot(window)[0] + window.mTabBar.pillBox().centerX();
        for (float y : new float[] {band.top + 1f, band.bottom - 1f}) {
            long now = android.os.SystemClock.uptimeMillis();
            touch(android.view.MotionEvent.ACTION_DOWN, now, now, x, y);
            touch(android.view.MotionEvent.ACTION_UP, now, now + 40, x, y);
            idle();
            assertTrue("at row " + y, window.mTabBar.buttonsShowing());
            window.mTabBar.dismissButtons();
            idle();
        }
    }

    /** Home's Dock carries no title line: a window left over the keyboard keeps its size there and back. */
    @Test public void aTitleBarOnTheDockResizesNoShellOnATripHomeOverTheKeyboard() {
        TilingDesktop desktop = start();
        boolean[] up = {false};
        desktop.setKeyboardUp(() -> up[0]);
        desktop.setPaneLook(bareBottomBarLook(com.termux.app.tiling.KeyboardFold.Mode.SHORTEN));
        desktop.run(TilingInput.Command.DOWN);
        idle();
        int line = desktop.titleLineHeightPx();
        android.graphics.Rect band = new android.graphics.Rect(0, 1200 - line, 1000, 1200);
        desktop.setTitleLineBand(band, 0f, true);
        keyboardUp(desktop, up);
        List<Integer> heights = heightsOf(frame(desktop, 1));

        desktop.goTo(Place.home(0));
        up[0] = false;
        desktop.onRoomChanged();
        desktop.setTitleLineBand(null, 0f, true);
        idle();
        up[0] = true;
        desktop.goTo(Place.workspace(1));
        desktop.setTitleLineBand(band, 0f, true);
        idle();
        assertTrue("resized on the trip: " + heights, heights.isEmpty());
    }

    /**
     * A lone unframed window, and a full screen one, get every touch on them, to the last column and
     * row: the first window of the row and the last, whose sides lie outside the strip's own bounds.
     */
    @Test public void aWindowThatFillsTheScreenGetsTheTouchesOnItsEdges() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        assertEdgesReach("bare, first", find(frame(desktop, 1), com.termux.view.TerminalView.class));
        desktop.run(TilingInput.Command.TOGGLE_FULLSCREEN);
        idle();
        assertTrue(desktop.frontFullScreen());
        assertEdgesReach("full screen", find(frame(desktop, 1), com.termux.view.TerminalView.class));
        desktop.run(TilingInput.Command.TOGGLE_FULLSCREEN);
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        View last = find(frame(desktop, 2), com.termux.view.TerminalView.class);
        assertEquals("a window of its own", desktop.view().getWidth(), last.getWidth());
        assertEdgesReach("bare, last", last);
    }

    /** A mouse's wheel over the first bare window's left edge, outside the strip's bounds, scrolls that window. */
    @Test public void theWheelReachesABareWindowsEdge() {
        TilingDesktop desktop = start();
        desktop.setPaneLook(bareLook());
        desktop.run(TilingInput.Command.DOWN);
        idle();
        View content = find(frame(desktop, 1), com.termux.view.TerminalView.class);
        List<Float> wheel = new ArrayList<>();
        content.setOnGenericMotionListener((v, e) -> {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_SCROLL) wheel.add(e.getX());
            return true;
        });
        int[] at = inRoot(content);
        android.view.MotionEvent.PointerProperties finger = new android.view.MotionEvent.PointerProperties();
        finger.toolType = android.view.MotionEvent.TOOL_TYPE_MOUSE;
        android.view.MotionEvent.PointerCoords coords = new android.view.MotionEvent.PointerCoords();
        coords.x = at[0] + 1f;
        coords.y = at[1] + content.getHeight() / 2f;
        coords.setAxisValue(android.view.MotionEvent.AXIS_VSCROLL, 1f);
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent scroll = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_SCROLL, 1, new android.view.MotionEvent.PointerProperties[] {finger},
            new android.view.MotionEvent.PointerCoords[] {coords}, 0, 0, 1f, 1f, 0, 0,
            android.view.InputDevice.SOURCE_MOUSE, 0);
        root.dispatchGenericMotionEvent(scroll);
        scroll.recycle();
        assertEquals(java.util.Collections.singletonList(1f), wheel);
    }

    /** Presses the sides, the middle and the last row of {@code content}, through the window's own dispatch. */
    private void assertEdgesReach(@NonNull String which, @NonNull View content) {
        final int[] downs = {0};
        content.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) downs[0]++;
            return true;
        });
        int[] at = inRoot(content);
        float midX = at[0] + content.getWidth() / 2f;
        float midY = at[1] + content.getHeight() / 2f;
        float[][] presses = {{midX, midY}, {at[0] + 1f, midY}, {at[0] + content.getWidth() - 1f, midY},
            {midX, at[1] + content.getHeight() - 1f}};
        long now = android.os.SystemClock.uptimeMillis();
        for (float[] press : presses) {
            downs[0] = 0;
            touch(android.view.MotionEvent.ACTION_DOWN, now, now, press[0], press[1]);
            touch(android.view.MotionEvent.ACTION_UP, now, now + 40, press[0], press[1]);
            assertEquals(which + " at " + press[0] + "," + press[1], 1, downs[0]);
        }
        content.setOnTouchListener(null);
    }

    private static java.util.Set<String> actionLabels(@NonNull View view) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat a
            : androidx.core.view.accessibility.AccessibilityNodeInfoCompat.wrap(view.createAccessibilityNodeInfo())
                .getActionList()) {
            if (a.getLabel() != null) out.add(a.getLabel().toString());
        }
        return out;
    }

    @Test public void floatTitlebarActionsAreAccessible() {
        TilingDesktop desktop = twoRows();
        desktop.toggleFrontFloat();
        idle();
        android.content.res.Resources r = activity.getResources();
        java.util.Set<String> labels = actionLabels(floatFrame(desktop, 2));
        assertTrue(labels.contains(r.getString(com.termux.R.string.tiling_header_controls)));
        assertTrue(labels.contains(r.getString(com.termux.R.string.tiling_header_rename)));
        assertTrue(labels.contains(r.getString(com.termux.R.string.tiling_header_minimise)));
        assertTrue(labels.contains(r.getString(com.termux.R.string.tiling_header_close)));
        assertTrue("a Workspace Float goes back to tiles", labels.contains(r.getString(com.termux.R.string.tiling_header_tile)));

        // The actions reach the bar: Rename asks the listener, the controls action opens the popup.
        assertTrue(floatFrame(desktop, 2).performAccessibilityAction(0x01000480, null));
        assertTrue(floatFrame(desktop, 2).mBar.buttonsShowing());
    }

    @Test public void aHomeFloatsTitlebarActionsHaveNoBackToTiles() {
        host.homeLayer = new FrameLayout(activity);
        root.addView(host.homeLayer, new FrameLayout.LayoutParams(1000, 2000));
        host.homeIds = new ArrayList<>(Arrays.asList(11, 22));
        TilingDesktop desktop = start();
        long id = desktop.stack().openIn(Place.home(0), PaneSpec.shell(null), true);
        desktop.onRoomChanged();
        idle();
        android.content.res.Resources r = activity.getResources();
        java.util.Set<String> labels = actionLabels(floatFrame(desktop, id));
        assertTrue(labels.contains(r.getString(com.termux.R.string.tiling_header_controls)));
        assertTrue(labels.contains(r.getString(com.termux.R.string.tiling_header_rename)));
        assertTrue(labels.contains(r.getString(com.termux.R.string.tiling_header_close)));
        assertFalse(labels.contains(r.getString(com.termux.R.string.tiling_header_tile)));
    }

    @Test public void aPillWearsTheAccentWhileItsCardIsOpen() {
        TilingDesktop desktop = twoRows();
        TilingDesktopView.PaneFrame top = frame(desktop, 1);
        assertFalse(top.mTabBar.cardOpen());

        desktop.setPaneCardOpen(1, true);
        assertTrue("open: the pill wears the accent", top.mTabBar.cardOpen());
        assertFalse(frame(desktop, 2).mTabBar.cardOpen());

        desktop.setPaneCardOpen(2, true);
        assertFalse("another window's card took over", top.mTabBar.cardOpen());
        assertTrue(frame(desktop, 2).mTabBar.cardOpen());

        desktop.setPaneCardOpen(2, false);
        assertFalse(frame(desktop, 2).mTabBar.cardOpen());
    }

    @Test public void aSidewaysScrollOverTheChromePansTheColumns() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        TilingDesktopView view = view(desktop);
        WorkspaceTrackpad trackpad = trackpadOn(desktop);
        long focused = desktop.stack().focusedPaneId();
        TilingDesktopView.PaneFrame shown = frame(desktop, focused);
        TilingDesktopView.Page page = pageOf(shown);
        assertNotNull(page);
        // The focused pane's pill: chrome, as a gap or the air is.
        int[] at = inRoot(shown);
        trackpad.warpForTest(at[0] + shown.getWidth() / 2f, at[1] + 4f);
        assertEquals(CursorShape.GRAB, trackpad.shapeForTest());
        float before = page.mStrip.getTranslationX();

        long now = android.os.SystemClock.uptimeMillis();
        trackpad.scroll(0f, 60f, now);
        assertEquals("up and down does nothing there", before, page.mStrip.getTranslationX(), 0.01f);
        trackpad.scroll(0f, 0f, now + 16L);
        trackpad.scroll(-120f, 0f, now + 32L);
        trackpad.scroll(-120f, 0f, now + 48L);
        assertTrue("the strip slid toward the earlier columns", page.mStrip.getTranslationX() > before);
        assertTrue(view.pointerPanning());
        float slid = page.mStrip.getTranslationX();

        trackpad.scroll(0f, 0f, now + 64L);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1000L));

        assertFalse(view.pointerPanning());
        assertTrue("released, it settled on a window", page.mStrip.getTranslationX() != slid
            || desktop.stack().focusedPaneId() != focused);
        assertTrue("no carry, no navigation mode", !desktop.isNavigating());
    }

    // ---- the row swipe through the real touch path -------------------------------------------------

    /**
     * A sideways swipe on a tile terminal's text, dispatched from the root as a finger makes it
     * (about 200 dp over 250 ms), steps the row one window: the terminal hosted in the frame must not
     * keep the frame from claiming it.
     */
    @Test public void aSidewaysSwipeOnATerminalsTextStepsTheRowOneWindow() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1000));
        assertEquals("the fourth window, alone in the second bay, has focus", 4, desktop.frontFocusedPaneId());
        TerminalView terminal = host.panes.getViewForSession(host.live.get(desktop.handleOf(4)));
        assertNotNull(terminal);
        int[] at = inRoot(terminal);
        float x = at[0] + terminal.getWidth() * 0.3f;
        float y = at[1] + terminal.getHeight() / 2f;

        // The finger goes right: the window to the left comes in.
        drag(x, y, 400f, 0f, 15, () -> { });
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1000));

        long focused = desktop.frontFocusedPaneId();
        assertTrue("focus left the second bay, now on " + focused, focused != 4);
        assertTrue("it went to a window of the first bay", focused >= 1 && focused <= 3);
    }

    /** Start in = Workspace (ADR 0051 §6): a cold start opens on Workspace 1, a recreate keeps its place. */
    @Test public void startInWorkspaceOpensAColdStartOnWorkspaceOne() {
        TilingDesktop first = startIn(HomePlacePolicy.StartIn.WORKSPACE);
        assertEquals(Place.workspace(1), first.stack().current());
        assertEquals("its shell is there", 1, first.stack().workspace(1).panes().size());

        first.run(TilingInput.Command.UP);
        idle();
        first.onPause();
        restartActivity(first);
        TilingDesktop recreated = startIn(HomePlacePolicy.StartIn.WORKSPACE);
        assertEquals("a recreate keeps Home", Place.home(0), recreated.stack().current());
    }

    /**
     * A HOME launch Android delivers as a new activity in a live process: the activity answers it
     * with a return-from-app Home press right after installing the desktop. Workspace lands on
     * Workspace 1; Home keeps the place left.
     */
    @Test public void aFreshHomeLaunchInALiveProcessAnswersAsAHomeFromAnApp() {
        TilingDesktop first = startIn(HomePlacePolicy.StartIn.WORKSPACE);
        first.run(TilingInput.Command.UP);
        idle();
        first.onPause();
        restartActivity(first);
        TilingDesktop recreated = startIn(HomePlacePolicy.StartIn.WORKSPACE);
        assertEquals(Place.home(0), recreated.stack().current());
        recreated.homePress(true);
        idle();
        assertEquals(Place.workspace(1), recreated.stack().current());

        TilingDesktop home = startIn(HomePlacePolicy.StartIn.HOME);
        Place left = home.stack().current();
        home.homePress(true);
        idle();
        assertEquals("Start in = Home leaves the place", left, home.stack().current());
    }

    /** Start in = Home is today's way: a cold start opens where the desktop was left. */
    @Test public void startInHomeOpensAColdStartWhereItWasLeft() {
        TilingDesktop first = startIn(HomePlacePolicy.StartIn.HOME);
        assertEquals(Place.home(0), first.stack().current());
        first.run(TilingInput.Command.DOWN);
        idle();
        first.onPause();
        restartActivity(first);
        TilingDesktop.forgetProcessCopy();

        TilingDesktop fresh = startIn(HomePlacePolicy.StartIn.HOME);
        assertEquals(Place.workspace(1), fresh.stack().current());
    }

    /** Start in = Workspace: the Home button goes to Workspace 1 from Home and from an app, and stays there. */
    @Test public void startInWorkspaceSendsTheHomeButtonToWorkspaceOne() {
        TilingDesktop desktop = start();
        desktop.setStartIn(HomePlacePolicy.StartIn.WORKSPACE);
        assertEquals(Place.home(0), desktop.stack().current());

        desktop.homePress(false);
        idle();
        assertEquals("from the Home page", Place.workspace(1), desktop.stack().current());

        desktop.homePress(false);
        idle();
        assertEquals("pressed again it stays", Place.workspace(1), desktop.stack().current());

        desktop.run(TilingInput.Command.UP);
        idle();
        desktop.homePress(true);
        idle();
        assertEquals("from another app", Place.workspace(1), desktop.stack().current());

        desktop.setStartIn(HomePlacePolicy.StartIn.HOME);
        desktop.homePress(true);
        idle();
        assertEquals("Home's return from an app keeps the place left", Place.workspace(1),
            desktop.stack().current());
        desktop.homePress(false);
        idle();
        assertEquals(Place.home(0), desktop.stack().current());
    }

    /** A Home press that closed an overlay goes on to Workspace 1 under Start in = Workspace only. */
    @Test public void homeAfterAnOverlayClosesGoesToWorkspaceOneUnderStartInWorkspace() {
        TilingDesktop desktop = start();
        assertEquals(Place.home(0), desktop.stack().current());

        desktop.homeAfterClose();
        idle();
        assertEquals("Start in = Home: the place underneath stays", Place.home(0),
            desktop.stack().current());

        desktop.setStartIn(HomePlacePolicy.StartIn.WORKSPACE);
        desktop.homeAfterClose();
        idle();
        assertEquals("Start in = Workspace: on to Workspace 1 in the same press", Place.workspace(1),
            desktop.stack().current());

        desktop.homeAfterClose();
        idle();
        assertEquals("pressed there it stays", Place.workspace(1), desktop.stack().current());
    }

    /** Terminal only: Home inside the launcher goes to Workspace 1, from another app it returns to the place left. */
    @Test public void terminalOnlyHomeFromAnAppReturnsToThePlaceLeft() {
        TilingDesktop desktop = start();
        desktop.setHasHome(false);
        idle();
        desktop.stack().openIn(Place.workspace(2), PaneSpec.shell(null), false);
        for (HomePlacePolicy.StartIn startIn : HomePlacePolicy.StartIn.values()) {
            desktop.setStartIn(startIn);
            desktop.goTo(Place.workspace(2));
            idle();
            assertEquals(Place.workspace(2), desktop.stack().current());

            desktop.homePress(true);
            idle();
            assertEquals(startIn + ": from another app the place left stays", Place.workspace(2),
                desktop.stack().current());

            desktop.homeAfterClose();
            idle();
            assertEquals(startIn + ": closing an overlay keeps the place", Place.workspace(2),
                desktop.stack().current());

            desktop.homePress(false);
            idle();
            assertEquals(startIn + ": inside the launcher Home goes to Workspace 1", Place.workspace(1),
                desktop.stack().current());
        }
    }

    /** With the setup failed the pane says so and no pane is added; a retry that works fills it. */
    @Test
    public void aFailedSetupIsSaidInThePaneAndOpensNoOther() {
        host.setupFailed = true;
        paneHost = new SilentPaneHost();
        host.panes = new TerminalPaneController(paneHost, new FrameLayout(activity),
            LayoutInflater.from(activity));
        TilingDesktop desktop = new TilingDesktop(activity, host, store, true, Runnable::run);
        desktop.setFailedSetup(() -> host.setupFailed ? () -> host.explained++ : null);
        started.add(desktop);
        root.addView(desktop.view(), new FrameLayout.LayoutParams(1000, 2000));
        idle();
        desktop.showTerminal();
        idle();
        int panes = desktop.panes().size();
        assertNotNull(notReady(desktop.view()));

        desktop.newTerminalHere();
        desktop.newFloatHere();
        idle();
        assertEquals(panes, desktop.panes().size());
        assertEquals(2, host.explained);

        host.setupFailed = false;
        host.ready = true;
        desktop.onShellsReady();
        idle();
        assertNull(notReady(desktop.view()));
        assertEquals(1, host.created.size());
    }

    /** A shell the host refuses (a failsafe one is up, the setup still failed) leaves the notice, no blank pane. */
    @Test
    public void aRefusedShellLeavesTheNoticeInItsPane() {
        host.setupFailed = true;
        host.refuseShells = true;
        TilingDesktop desktop = start();
        desktop.setFailedSetup(() -> host.setupFailed ? () -> host.explained++ : null);
        desktop.showTerminal();
        idle();
        assertNotNull(notReady(desktop.view()));
        assertEquals(0, host.created.size());
    }

    /** The failsafe terminal opens after a setup that failed; the pane that waits for it keeps its notice. */
    @Test
    public void aFailsafeTerminalNeedsNoSetup() {
        host.setupFailed = true;
        paneHost = new SilentPaneHost();
        host.panes = new TerminalPaneController(paneHost, new FrameLayout(activity),
            LayoutInflater.from(activity));
        TilingDesktop desktop = new TilingDesktop(activity, host, store, true, Runnable::run);
        desktop.setFailedSetup(() -> host.setupFailed ? () -> host.explained++ : null);
        started.add(desktop);
        root.addView(desktop.view(), new FrameLayout.LayoutParams(1000, 2000));
        idle();
        desktop.showTerminal();
        idle();

        desktop.newFailsafeTerminalHere(host.failsafeShells);
        idle();
        assertEquals(1, host.created.size());
        assertEquals(host.created, host.failsafe);
        assertSame(host.failsafe.get(0), desktop.paneShell(desktop.stack().focusedPaneId()));
        assertNotNull(notReady(desktop.view()));
        assertEquals(0, host.explained);
    }

    /** Bash after a login shell that could not start takes that pane, not a new one beside it. */
    @Test
    public void anotherShellTakesThePaneOfOneThatCouldNotStart() {
        TilingDesktop desktop = start();
        desktop.newTerminalHere();
        desktop.newTerminalHere();
        idle();
        long pane = desktop.stack().focusedPaneId();
        TerminalSession broken = desktop.paneShell(pane);
        int panes = host.live.size();

        assertTrue(desktop.restartPane(broken, host.failsafeShells));
        idle();
        assertEquals(pane, desktop.stack().focusedPaneId());
        assertSame(host.failsafe.get(0), desktop.paneShell(pane));
        assertEquals("the broken one is gone", panes, host.live.size());
        assertFalse("no longer shown", desktop.restartPane(broken, host.failsafeShells));
    }

    /** A failsafe shell that could not start is its pane's when it can, whatever starts before it. */
    @Test
    public void onlyThePaneAskedForGetsTheFailsafeShell() {
        TilingDesktop desktop = start();
        host.refuseShells = true;
        desktop.newFailsafeTerminalHere(host.failsafeShells);
        idle();
        long asked = desktop.stack().focusedPaneId();
        assertNull(desktop.paneShell(asked));

        host.shellsLeft = 1;
        desktop.newTerminalHere();
        idle();
        assertTrue(host.failsafe.isEmpty());

        host.refuseShells = false;
        desktop.onShellsReady();
        idle();
        assertEquals(1, host.failsafe.size());
        assertSame(host.failsafe.get(0), desktop.paneShell(asked));
    }

    /** With room for one more shell, it is the new pane's; the one that waited keeps waiting. */
    @Test
    public void theOneShellAllowedGoesToThePaneJustOpened() {
        host.setupFailed = true;
        host.refuseShells = true;
        TilingDesktop desktop = start();
        desktop.showTerminal();
        idle();
        host.shellsLeft = 1;
        desktop.newTerminalHere();
        idle();
        assertEquals(1, host.created.size());
        assertSame(host.created.get(0), desktop.paneShell(desktop.stack().focusedPaneId()));
    }

    @Nullable private static View notReady(@NonNull View view) {
        if (view instanceof TerminalNotReady) return view;
        if (!(view instanceof android.view.ViewGroup)) return null;
        android.view.ViewGroup group = (android.view.ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = notReady(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    @NonNull private TilingDesktop startIn(@NonNull HomePlacePolicy.StartIn startIn) {
        paneHost = new SilentPaneHost();
        host.panes = new TerminalPaneController(paneHost, new FrameLayout(activity),
            LayoutInflater.from(activity));
        TilingDesktop desktop = new TilingDesktop(activity, host, store, true, startIn, Runnable::run);
        started.add(desktop);
        root.addView(desktop.view(), new FrameLayout.LayoutParams(1000, 2000));
        idle();
        host.ready = true;
        desktop.onServiceConnected();
        desktop.onShellsReady();
        idle();
        return desktop;
    }

    /** Two Workspaces with one pane each, the view on Workspace 1 and the stack Beside. */
    private TilingDesktop besideWithTwoWorkspaces() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.onTool("window.send.2"));
        idle();
        desktop.setStackAxis(com.termux.app.tiling.StackAxis.BESIDE);
        idle();
        assertEquals(Place.workspace(1), desktop.stack().current());
        assertEquals(1, desktop.stack().workspace(1).panes().size());
        assertEquals(1, desktop.stack().workspace(2).panes().size());
        return desktop;
    }

    @Test public void besideWorkspaceStepsStepPlacesAndTheOldSessionIdsStillDo() {
        TilingDesktop desktop = besideWithTwoWorkspaces();
        assertTrue(desktop.onTool("session.next"));
        idle();
        assertEquals(Place.workspace(2), desktop.stack().current());
        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_WORKSPACE_PREVIOUS));
        idle();
        assertEquals(Place.workspace(1), desktop.stack().current());
        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_WORKSPACE_PREVIOUS));
        idle();
        assertFalse("Home is the place before Workspace 1", desktop.isWorkspaceInFront());
        // From Home, Next goes on to Workspace 1 (the Terminal gesture's command).
        desktop.run(TilingInput.Command.WORKSPACE_DOWN);
        idle();
        assertEquals(Place.workspace(1), desktop.stack().current());
    }

    @Test public void besideEdgeStepFromLastFloat() {
        TilingDesktop desktop = besideWithTwoWorkspaces();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.onTool(com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FLOAT));
        idle();
        assertTrue("a place is there to step to", desktop.canStepPlace(1));
        // Workspace 2 stands below Workspace 1.
        desktop.run(TilingInput.Command.DOWN);
        idle();
        assertEquals("the step canStepPlace promised is taken from a Float", Place.workspace(2),
            desktop.stack().current());
    }

    @Test public void besideMovePaneKeysMoveDownBetweenWorkspaces() {
        TilingDesktop desktop = besideWithTwoWorkspaces();
        // A new full-screen window to the right: the focused pane is the strip's last (Workspace 1
        // keeps another, so it does not close up and renumber).
        desktop.run(TilingInput.Command.NEW_WINDOW);
        idle();
        assertEquals(2, desktop.stack().workspace(1).panes().size());
        desktop.run(TilingInput.Command.MOVE_RIGHT);
        idle();
        assertEquals("nothing right of the strip's end", 2, desktop.stack().workspace(1).panes().size());
        desktop.run(TilingInput.Command.MOVE_DOWN);
        idle();
        assertEquals("down the window goes to the Workspace below", 2,
            desktop.stack().workspace(2).panes().size());
        assertEquals(Place.workspace(2), desktop.stack().current());
    }

    @Test public void besideNavigationSettleFromWorkspaceOneLandsOnLastHomePage() {
        host.homeIds = new ArrayList<>(Arrays.asList(11, 22, 33));
        TilingDesktop desktop = besideWithTwoWorkspaces();
        assertEquals(Place.workspace(1), desktop.stack().current());
        // The activity's commit moves the wall to the page the front names.
        desktop.setCommitListener((front, fromHome) -> { if (front.isHome()) host.homePage = front.homePage(); });
        com.termux.app.tiling.navigation.NavigationSettle.Target home =
            com.termux.app.tiling.navigation.NavigationSettle.nearest(Arrays.asList(
                new com.termux.app.tiling.navigation.NavigationSettle.Candidate(0,
                    com.termux.app.tiling.navigation.NavigationSettle.NO_PANE, 0f, 0f, 1000f, 2000f)),
                500f, 1000f);
        desktop.onNavigationSettle(home);
        idle();
        assertEquals("the page bordering the strip", Place.home(2), desktop.stack().current());
        // Below keeps the remembered page.
        desktop.setStackAxis(com.termux.app.tiling.StackAxis.BELOW);
        desktop.goTo(Place.home(0));
        idle();
        desktop.run(TilingInput.Command.DOWN);
        idle();
        desktop.onNavigationSettle(home);
        idle();
        assertEquals(Place.home(0), desktop.stack().current());
    }

    @Test public void axisChangeDuringPanKeepsCommittedPlace() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.onTool("window.send.2"));
        idle();
        assertEquals(Place.workspace(1), desktop.stack().current());
        desktop.toggleNavigation();
        idle();
        long now = android.os.SystemClock.uptimeMillis();
        float[][] steps = {{500f, 1000f}, {500f, 900f}, {500f, 300f}};
        int[] actions = {android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE,
            android.view.MotionEvent.ACTION_MOVE};
        for (int i = 0; i < steps.length; i++) {
            android.view.MotionEvent e = android.view.MotionEvent.obtain(now, now + 16L * i, actions[i],
                steps[i][0], steps[i][1], 0);
            root.dispatchTouchEvent(e);
            e.recycle();
        }
        float shown = view(desktop).position();
        assertTrue("the pan is between places: " + shown, shown > 1.2f && shown < 1.9f);
        desktop.setStackAxis(com.termux.app.tiling.StackAxis.BESIDE);
        idle();
        int level = Math.round(view(desktop).position());
        assertEquals("the view rests on a place", level, view(desktop).position(), 0f);
        assertEquals("the stack selection is the place the view shows", Place.workspace(level),
            desktop.stack().current());
    }

    @Test public void axisChangeDuringTrackpadPanIgnoresRelease() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        TilingDesktopView view = view(desktop);
        WorkspaceTrackpad trackpad = trackpadOn(desktop);
        TilingDesktopView.PaneFrame shown = frame(desktop, desktop.stack().focusedPaneId());
        int[] at = inRoot(shown);
        trackpad.warpForTest(at[0] + shown.getWidth() / 2f, at[1] + 4f);
        long now = android.os.SystemClock.uptimeMillis();
        trackpad.scroll(0f, 0f, now);
        trackpad.scroll(-120f, 0f, now + 16L);
        trackpad.scroll(-120f, 0f, now + 32L);
        assertTrue(view.pointerPanning());
        long focused = desktop.stack().focusedPaneId();
        Place place = desktop.stack().current();

        desktop.setStackAxis(com.termux.app.tiling.StackAxis.BESIDE);
        assertFalse("the new axis is not panned from the old one's scroll", view.pointerPanning());
        float rest = view.position();
        trackpad.scroll(0f, 0f, now + 48L);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1000L));

        assertEquals(place, desktop.stack().current());
        assertEquals(focused, desktop.stack().focusedPaneId());
        assertEquals(rest, view.position(), 0f);
    }

    @Test public void moveWorkspaceDuringPanDoesNotReuseDestinationOffset() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.DOWN);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        assertTrue(desktop.onTool("window.send.2"));
        idle();
        desktop.toggleNavigation();
        idle();
        long now = android.os.SystemClock.uptimeMillis();
        float[][] steps = {{900f, 1000f}, {600f, 1000f}, {300f, 1000f}};
        int[] actions = {android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE,
            android.view.MotionEvent.ACTION_MOVE};
        for (int i = 0; i < steps.length; i++) {
            android.view.MotionEvent e = android.view.MotionEvent.obtain(now, now + 16L * i, actions[i],
                steps[i][0], steps[i][1], 0);
            root.dispatchTouchEvent(e);
            e.recycle();
        }
        TilingDesktopView view = view(desktop);
        float slid = view.panScroll(1);
        assertFalse("the first Workspace's bays were slid", Float.isNaN(slid));
        assertTrue(Float.isNaN(view.panScroll(2)));

        assertTrue(desktop.moveWorkspace(1, 2));

        assertEquals("the slide went with its Workspace", slid, view.panScroll(2), 0f);
        assertTrue("and left the number it stood at", Float.isNaN(view.panScroll(1)));
    }

    /** The corner mask over a surface's window: a whole slab at radius 0, so square corners put it away. */
    @Test public void aWindowsCornerMaskIsDrawnOnlyWhileItsCornersAreRound() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        int[] drawn = {0};
        window.setLayerCornerMask(new View(activity) {
            @Override protected void onDraw(@NonNull android.graphics.Canvas canvas) { drawn[0]++; }
        });
        idle();
        for (int cornerDp : new int[] {4, 0, 9}) {
            view(desktop).setLook((PaneLook.Source) java.lang.reflect.Proxy.newProxyInstance(
                PaneLook.Source.class.getClassLoader(), new Class<?>[] {PaneLook.Source.class},
                (proxy, method, args) -> method.getName().equals("cornerDp") ? cornerDp
                    : method.invoke(PaneLook.DEFAULT, args)));
            idle();
            drawn[0] = 0;
            window.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(
                window.getWidth(), window.getHeight(), android.graphics.Bitmap.Config.ARGB_8888)));
            assertEquals("corners of " + cornerDp, cornerDp > 0, drawn[0] > 0);
            assertEquals("the outline clips again", cornerDp == 0, window.getClipToOutline());
        }
    }

    /** A gap drag shows the window at a size of its own: its corner mask stands at that size's corners. */
    @Test public void aWindowsCornerMaskFollowsAGapDragsBox() {
        TilingDesktop desktop = start();
        desktop.run(TilingInput.Command.NEW_PANE);
        idle();
        TilingDesktopView.PaneFrame window = frame(desktop, 1);
        View mask = new View(activity);
        window.setLayerCornerMask(mask);
        idle();
        int width = window.getWidth();
        int height = window.getHeight();
        for (int grown : new int[] {60, -60}) {
            window.setDragBox(0f, 0f, width + grown, height);
            assertEquals(width + grown, mask.getWidth());
            assertEquals(height, mask.getHeight());
        }
        window.setContentShift(30f, 0f);
        assertEquals("the mask is the frame's, not its content", 0f, mask.getTranslationX(), 0f);
        window.setContentShift(0f, 0f);
        window.clearDragBox();
        assertEquals("back at the frame's own size", width, mask.getWidth());
    }
}
