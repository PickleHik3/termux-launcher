package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingWindow;
import com.termux.app.tiling.desktop.TilingDesktop;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Where the bar's tools go (#424): the window in front's own content first, never v1's pages. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ControlBarTest {

    private final List<String> calls = new ArrayList<>();
    private boolean frontTakesKeyboard;
    private List<ControlBarView.PinnedApp> resolvablePins = Collections.emptyList();
    private ControlBar bar;
    private List<TilingWindow> windows = Collections.emptyList();
    private long focused = -1;
    private boolean fullScreen;
    private final com.termux.app.tiling.TilingStack stack = com.termux.app.tiling.TilingStack.empty(1);

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        bar = new ControlBar(activity, new FakeHost(), new FakeDesktop());
    }

    /**
     * Pong 11-28: Home's bar showed no pinned apps until the drawer loaded the catalogue, since a
     * pin resolves only against a loaded one. The bar reads them again once it has loaded.
     */
    @Test public void pinnedAppsAreReadAgainOnceTheCatalogueHasLoaded() {
        List<Runnable> loads = new ArrayList<>();
        bar.refreshPinnedAppsWhenLoaded(true, loads::add);
        ControlBarView view = (ControlBarView) bar.view();
        assertEquals("nothing resolves before the catalogue", 0, view.pinnedAppCount());

        resolvablePins = Arrays.asList(new ControlBarView.PinnedApp(null, "Phone", "phone.pkg"),
            new ControlBarView.PinnedApp(null, "Maps", "maps.pkg"));
        assertEquals(1, loads.size());
        loads.get(0).run();
        assertEquals(2, view.pinnedAppCount());
    }

    /** Review P3, 11-28: with no pin waiting for it, the catalogue keeps loading lazily. */
    @Test public void withNoPinWaitingTheCatalogueIsNotLoadedForTheBar() {
        List<Runnable> loads = new ArrayList<>();
        bar.refreshPinnedAppsWhenLoaded(false, loads::add);
        assertEquals("no scan started for the bar", 0, loads.size());
    }

    private static void tapRoot(@NonNull android.view.ViewGroup root, float x, float y) {
        long t = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(t, t + 40, android.view.MotionEvent.ACTION_UP, x, y, 0);
        root.dispatchTouchEvent(down);
        root.dispatchTouchEvent(up);
        down.recycle();
        up.recycle();
    }

    @Test public void mouseModeIsOnlyTheWindowInFronts() {
        bar.onTool(ControlBarTool.MOUSE_MODE);
        assertEquals(Collections.singletonList("desktop mouse"), calls);
    }

    @Test public void splitNewTerminalAndSearchGoWhereTheyBelong() {
        bar.onTool(ControlBarTool.SPLIT);
        bar.onTool(ControlBarTool.NEW_TERMINAL);
        bar.onTool(ControlBarTool.SEARCH);
        bar.onTool(ControlBarTool.WINDOW_MENU);
        bar.onTool(ControlBarTool.NAVIGATION);
        assertEquals(Arrays.asList("split", "new terminal", "search"), calls);
    }

    @Test public void theKeyboardGoesToTheWindowInFrontFirstThenTheKeyboardKey() {
        bar.setKeyboardToggle(() -> calls.add("keyboard key"));
        // A shell: the window does not take it, the keyboard key's toggle runs.
        bar.onTool(ControlBarTool.KEYBOARD);
        assertEquals(Arrays.asList("desktop keyboard", "keyboard key"), calls);
        // A Linux app, the Display or the Assistant takes it as its own: nothing else runs.
        calls.clear();
        frontTakesKeyboard = true;
        bar.onTool(ControlBarTool.KEYBOARD);
        assertEquals(Collections.singletonList("desktop keyboard"), calls);
    }

    @Test public void theWorkspaceMenusSaveRowAsksTheDesktopToSave() {
        bar.onSaveChosen();
        assertEquals(Collections.singletonList("save"), calls);
    }

    @Test public void aHoldOnHomesBadgeOpensNoMenu() {
        front = Place.home(0);
        bar.onPlaceHeld();
        assertEquals(Collections.emptyList(), calls);
    }

    /** #485: the Assistant mark before Home 1 goes to the AI page; the numbers to their pages. */
    @Test public void theAssistantMarkGoesToTheAiPage() {
        front = Place.home(0);
        bar.setAiPage(new com.termux.app.page.AiPageReach() {
            @Override public boolean shows() { return true; }
            @Override public boolean inFront() { return false; }
            @Override public boolean show() { calls.add("ai"); return true; }
        });
        bar.onFrontChanged();
        bar.onMark(0);
        bar.onMark(1);
        assertEquals(Arrays.asList("ai", "home 0"), calls);
    }

    @Test public void holdingTheBarOpensOverview() {
        bar.onBarHeld();
        assertEquals(Collections.singletonList("overview"), calls);
    }

    @NonNull private Place front = Place.workspace(1);

    private final class FakeDesktop implements ControlBar.Desktop {
        @Override public void setFrontListener(@Nullable TilingDesktop.FrontListener listener) { }
        @NonNull @Override public Place front() { return front; }
        @NonNull @Override public List<TilingWindow> frontWindows() { return windows; }
        @Nullable @Override public TilingWindow frontMainWindow() { return null; }
        @Override public long frontFocusedWindowId() { return focused; }
        @NonNull @Override public ControlBar.WindowActions windowActions() { return new FakeActions(); }
        @Override public boolean focusWindow(long windowId) { calls.add("focus " + windowId); return true; }
        @Override public void split() { calls.add("split"); }
        @Override public void newTerminal() { calls.add("new terminal"); }
        @Override public boolean toggleFrontKeyboard() { calls.add("desktop keyboard"); return frontTakesKeyboard; }
        @Override public boolean toggleFrontMouseMode() { calls.add("desktop mouse"); return true; }
        @Override public boolean frontFullScreen() { return fullScreen; }
        @Override public boolean setFrontFullScreen(boolean fullScreen) { return false; }

        @Override public void saveFront() { calls.add("save"); }
        @NonNull @Override public List<com.termux.app.tiling.Bays.Shape> frontBays() { return bays; }
        @Override public boolean renameFrontBay(long pane, @Nullable String name) { calls.add("name window " + pane + " " + name); return true; }
        @Override public boolean closeFrontBay(long pane) { calls.add("close window " + pane); return true; }
    }

    /** The front's windows (the code's bays); none unless a test sets them. */
    @NonNull private List<com.termux.app.tiling.Bays.Shape> bays = Collections.emptyList();

    private final class FakeActions implements ControlBar.WindowActions {
        @Nullable @Override public WindowMenu.Subject menuOf(long windowId) {
            return WindowMenu.subjectOf(stack, windowId, true);
        }
        @Override public boolean toggleFloat(long windowId) { calls.add("float " + windowId); return true; }
        @Override public boolean togglePin(long windowId) { calls.add("pin " + windowId); return true; }
        @Override public boolean setFullScreen(long windowId, boolean fullScreen) {
            calls.add((fullScreen ? "full screen " : "leave full screen ") + windowId);
            return true;
        }
        @Override public boolean setMinimised(long windowId, boolean minimised) {
            calls.add((minimised ? "minimise " : "restore ") + windowId);
            return true;
        }
        @Override public boolean toggleMaximised(long windowId) { calls.add("maximise " + windowId); return true; }
        @Override public boolean showScale(long windowId) { calls.add("scale " + windowId); return true; }
        @Override public boolean moveTo(long windowId, @NonNull Place place) {
            calls.add("move " + windowId + " " + place);
            return true;
        }
        @Override public void close(long windowId) { calls.add("close " + windowId); }
        @Override public boolean split(long windowId, boolean beside) {
            calls.add("split " + windowId + (beside ? " beside" : " stacked"));
            return true;
        }
        @Override public void rename(long windowId) { calls.add("rename " + windowId); }
        @Override public void cardShown(long windowId, boolean open) {
            calls.add((open ? "card open " : "card closed ") + windowId);
        }
        @Override public boolean reorder(long windowId, long targetId) {
            calls.add("reorder " + windowId + " " + targetId);
            return true;
        }
    }

    /** Workspace 1 with a shell and a Linux app, the bar's rows read from it. */
    private long[] twoWindows() {
        stack.goTo(Place.workspace(1));
        long shell = stack.open(com.termux.app.tiling.WindowSpec.shell(null));
        long app = stack.open(com.termux.app.tiling.WindowSpec.linuxApp("org.example", "App"));
        windows = stack.workspace(1).windows();
        focused = app;
        bar.onFrontChanged();
        return new long[] {shell, app};
    }

    @Test public void eachCardPartGoesToItsWindowsAction() {
        long[] w = twoWindows();
        WindowMenu.Subject menu = WindowMenu.subjectOf(stack, w[1], true);
        for (WindowMenu.Row row : menu.flat()) bar.onWindowMenuRow(w[1], row);
        // The fake stack does not change under the calls: each state tile steps from Tiled.
        assertEquals(Arrays.asList("rename 2", "maximise 2", "float 2", "full screen 2",
            "split 2 beside", "split 2 stacked", "minimise 2", "float 2", "pin 2", "scale 2",
            "move 2 Home page 1", "move 2 Workspace 2", "close 2"), calls);
    }

    @Test public void aStateTileTakesTheStepsFromWhereTheWindowStands() {
        long[] w = twoWindows();
        stack.setFloat(w[1], true);
        bar.onWindowMenuRow(w[1], WindowMenu.subjectOf(stack, w[1], true).states.get(1));
        assertEquals("a Float tiles, then maximises", Arrays.asList("float 2", "maximise 2"), calls);
    }

    @Test public void theLitTileDoesNothing() {
        long[] w = twoWindows();
        bar.onWindowMenuRow(w[1], WindowMenu.subjectOf(stack, w[1], true).states.get(0));
        assertEquals(Collections.emptyList(), calls);
    }

    /** A window's mark (the code's bay): its hold opens its card and focuses nothing; it is not carried. */
    @Test public void aWindowsMarkIsHeldForItsCardAndOffersRenameAndClose() {
        long[] w = twoWindows();
        bays = Collections.singletonList(new com.termux.app.tiling.Bays.Shape(new long[] {w[0], w[1]},
            new float[] {0f, 0f, 1f, 0.5f, 0f, 0.5f, 1f, 1f}, 0.5f, w[1]));
        bar.onFrontChanged();
        calls.clear();
        assertFalse("no carry from a window's mark", bar.markCarries(0));
        bar.onMarkHeld(0, new android.graphics.Rect(0, 0, 10, 10));
        assertEquals("the hold focuses nothing", Collections.emptyList(), calls);
        List<WindowMenu.Row> actions = bar.markActions(0);
        assertEquals(Arrays.asList(WindowMenu.Action.RENAME, WindowMenu.Action.CLOSE),
            Arrays.asList(actions.get(0).action, actions.get(1).action));
        bar.onMarkAction(0, actions.get(1));
        assertEquals("by its lead pane, not its place in the row", Collections.singletonList("close window " + w[1]), calls);
    }

    @Test public void aHeldMarkFocusesItsWindowFirst() {
        long[] w = twoWindows();
        bar.onMarkHeld(0, new android.graphics.Rect(0, 0, 10, 10));
        assertEquals("focus " + w[0], calls.get(0));
    }

    @Test public void aHeldMinimisedMarkStaysMinimised() {
        long[] w = twoWindows();
        stack.setMinimised(w[1], true);
        windows = stack.workspace(1).windows();
        bar.onFrontChanged();
        bar.onMarkHeld(1, new android.graphics.Rect(0, 0, 10, 10));
        assertEquals(Collections.emptyList(), calls);
    }

    @Test public void aScreenReadersMarkActionsAreTheMenusFlatRows() {
        twoWindows();
        assertEquals(WindowMenu.subjectOf(stack, 1, true).flat().size(), bar.markActions(0).size());
        bar.onMarkAction(0, bar.markActions(0).get(0));
        assertEquals(Collections.singletonList("rename 1"), calls);
    }

    @Test public void aCarriedMarkReordersOntoAnotherMarksWindow() {
        long[] w = twoWindows();
        bar.onMarkReorder(1, 0);
        bar.onMarkReorder(1, 1);
        assertEquals(Collections.singletonList("reorder " + w[1] + " " + w[0]), calls);
    }

    @Test public void restoreFromTheMenuGoesToTheWindowAsATapDoes() {
        long[] w = twoWindows();
        stack.setMinimised(w[1], true);
        bar.onWindowMenuRow(w[1], WindowMenu.subjectOf(stack, w[1], true).actions.get(2));
        assertEquals(Collections.singletonList("focus " + w[1]), calls);
    }

    @Test public void aMenuRowFromStaleRowsIsSpentAndTheRowsAreReadAgain() {
        long[] w = twoWindows();
        WindowMenu.Subject shown = WindowMenu.subjectOf(stack, w[1], true);
        WindowMenu.Row move = shown.sendTo.get(1);
        // A Workspace comes under the card's numbers before the tap.
        stack.moveWindow(w[0], Place.workspace(2));
        windows = stack.workspace(1).windows();

        assertEquals(false, bar.chooseFromMenu(w[1], shown, move));
        assertEquals(Collections.emptyList(), calls);
        assertEquals(true, bar.chooseFromMenu(w[1], WindowMenu.subjectOf(stack, w[1], true),
            WindowMenu.subjectOf(stack, w[1], true).actions.get(0)));
    }

    @Test public void withoutTheListALiftedMarkMovesNothing() {
        twoWindows();
        bar.onMarkLifted(5f, 50f);
        bar.onMarkDropped(1, 5f, 50f);
        bar.onMarkDragCancelled();
        assertEquals(Collections.emptyList(), calls);
    }

    private final class FakeHost implements ControlBar.Host {
        @Override public int homePageCount() { return 1; }
        @Override public int homePageInFront() { return 0; }
        @Override public void showHomePage(int page) { calls.add("home " + page); }
        @NonNull @Override public List<ControlBarView.PinnedApp> pinnedApps() { return resolvablePins; }
        @Override public void openPinnedApp(int index) { calls.add("app " + index); }
        @Override public void holdPinnedApp(int index, @NonNull View anchor) { calls.add("hold " + index); }
        @Override public void openSearch() { calls.add("search"); }
        @Override public void openDrawer() { calls.add("drawer"); }
        @Override public boolean drawerToolShown() { return false; }
        @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
        @Override public float cornerRadiusPx() { return 0f; }
        @Override public int ink() { return 0xFFFFFFFF; }
        @Override public int accent() { return 0xFF00FF00; }
        @Override public void openOverview() { calls.add("overview"); }
    }

    /** A Dock of one row holding the processor's reading {@code tenths} of the line wide, {@code lines} tall, beside the pins. */
    private static com.termux.app.controlbar.dock.DockLayouts readingDock(int tenths, int lines) {
        int unit = com.termux.app.controlbar.dock.DockLayout.UNITS / 10;
        List<com.termux.app.controlbar.dock.DockItem> items = new ArrayList<>();
        items.add(com.termux.app.controlbar.dock.DockItem.block(com.termux.app.controlbar.dock.DockBlock.CPU, 0,
            tenths * unit).withHeight(lines));
        List<com.termux.app.controlbar.dock.DockRow> rows = new ArrayList<>();
        rows.add(new com.termux.app.controlbar.dock.DockRow(Collections.singletonList(items),
            com.termux.app.controlbar.dock.DockRow.Show.KEYBOARD_DOWN, true, lines));
        return com.termux.app.controlbar.dock.DockLayouts.linked(com.termux.app.controlbar.dock.DockLayout.of(rows),
            com.termux.app.controlbar.dock.DockLayoutDefaults.terminal());
    }

    /**
     * An item's form follows its width in dp, so the same item reads more on a wider screen: a
     * rotation or a fold that leaves the bar a row re-reads which sources the forms need.
     */
    @Test public void aWiderScreenReReadsTheSourcesItsFormsNeed() {
        ControlBarView view = (ControlBarView) bar.view();
        android.content.res.Configuration config = new android.content.res.Configuration(
            view.getResources().getConfiguration());
        config.screenWidthDp = 360;
        view.getResources().updateConfiguration(config, view.getResources().getDisplayMetrics());
        bar.setDockLayouts(readingDock(3, 1));
        org.junit.Assert.assertFalse("108 dp: the Meter size reads no history", bar.wantsHistoryForTest());
        config.screenWidthDp = 800;
        view.getResources().updateConfiguration(config, view.getResources().getDisplayMetrics());
        view.dispatchConfigurationChanged(config);
        org.junit.Assert.assertTrue("240 dp: the History size does", bar.wantsHistoryForTest());
    }

    /**
     * Down the rail an item is as wide as its column is thick, whatever its share of the line: the
     * bar starts the sources of the form the rail draws, and reads them again when the rail turns.
     */
    @Test public void railFormsAgreeWithTheSourcesStarted() {
        ControlBarView view = (ControlBarView) bar.view();
        android.content.res.Configuration config = new android.content.res.Configuration(
            view.getResources().getConfiguration());
        config.screenWidthDp = 800;
        view.getResources().updateConfiguration(config, view.getResources().getDisplayMetrics());
        bar.setDockLayouts(readingDock(5, 1));
        org.junit.Assert.assertTrue("a row: 400 dp wide, the History size", bar.wantsHistoryForTest());
        bar.setForm(ControlBarForm.RAIL);
        float column = DockBands.bandDp(readingDock(5, 1).of(com.termux.app.controlbar.dock.DockLayoutKind.HOME).rows().get(0),
            readingDock(5, 1).of(com.termux.app.controlbar.dock.DockLayoutKind.HOME), ControlBarPlacement.Place.of(true));
        org.junit.Assert.assertEquals("the rail draws the form of its column's thickness, and the bar starts that form's sources",
            DockItemForm.readsHistory(com.termux.app.controlbar.dock.DockBlock.CPU, column, 1, false),
            bar.wantsHistoryForTest());
        org.junit.Assert.assertFalse("a one-line column is no History", bar.wantsHistoryForTest());
        bar.setForm(ControlBarForm.TWO_ROWS);
        org.junit.Assert.assertTrue("back on a row", bar.wantsHistoryForTest());
    }
}
