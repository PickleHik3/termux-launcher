package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Where the bar's tools go (#424): the pane in front's own content first. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ControlBarTest {

    private final List<String> calls = new ArrayList<>();
    private boolean frontTakesKeyboard;
    private List<ControlBarView.PinnedApp> resolvablePins = Collections.emptyList();
    private ControlBar bar;
    private List<TilingPane> panes = Collections.emptyList();
    private long focused = -1;
    private boolean fullScreen;
    private boolean carrying;
    private final com.termux.app.tiling.TilingStack stack = com.termux.app.tiling.TilingStack.empty(1);

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        bar = new ControlBar(activity, new FakeHost(), new FakeDesktop());
    }

    /** ADR 0092 §5: who reads on in the chat has the Dock's rows out of the way, and gets them back as they were. */
    @Test public void theRowsUnderAPagesFieldFoldAndComeBack() {
        front = Place.home(0);
        bar.setAiPage(new com.termux.app.page.AiPageReach() {
            @Override public boolean shows() { return true; }
            @Override public boolean inFront() { return true; }
            @Override public boolean behind() { return true; }
            @Override public boolean show() { return true; }
        });
        // One with apps in it: with buttons alone the field stands free and carries them (FreeField).
        com.termux.app.controlbar.dock.DockLayouts shipped = com.termux.app.controlbar.dock.DockLayoutDefaults.shipped(false, true, false);
        bar.setDockLayouts(shipped.with(com.termux.app.controlbar.dock.DockLayoutKind.ASSISTANT,
            shipped.of(com.termux.app.controlbar.dock.DockLayoutKind.HOME)));
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        DockFieldHolder field = new DockFieldHolder(activity, bar.barView(), bar::fieldSized);
        field.addView(new android.view.View(activity));
        java.util.List<Boolean> alone = new java.util.ArrayList<>();
        bar.setField(field, () -> { }, alone::add);
        bar.onFrontChanged();
        field.layout(0, 0, 400, 48);
        bar.fieldSized();
        DockButtonRows whole = bar.barView().buttonRows();
        assertEquals(com.termux.app.controlbar.dock.DockLayoutKind.ASSISTANT, bar.dockKind());
        assertFalse(whole.gridRows(false).isEmpty());
        bar.foldField(true);
        assertTrue(bar.barView().buttonRows().gridRows(false).isEmpty());
        assertEquals("the field stays", whole.fieldDp(false), bar.barView().buttonRows().fieldDp(false), 0f);
        assertEquals("and does not take over what the rows say", java.util.Collections.singletonList(false), alone);
        bar.foldField(false);
        assertEquals(whole, bar.barView().buttonRows());
    }

    /**
     * The HTC, 1 January: the Assistant's page is laid out from the place it slides in from. With a row of buttons counted
     * that its free field takes the place of, its chat stood a row too high on the way in and dropped as it landed.
     */
    @Test public void theAssistantsDockIsAsTallFromAnotherPlaceAsInFront() {
        com.termux.app.controlbar.dock.DockLayoutKind assistant = com.termux.app.controlbar.dock.DockLayoutKind.ASSISTANT;
        boolean[] onPage = {false};
        bar.setAiPage(new com.termux.app.page.AiPageReach() {
            @Override public boolean shows() { return true; }
            @Override public boolean inFront() { return onPage[0]; }
            @Override public boolean behind() { return onPage[0]; }
            @Override public boolean show() { return true; }
        });
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        DockFieldHolder field = new DockFieldHolder(activity, bar.barView(), bar::fieldSized);
        field.addView(new android.view.View(activity));
        bar.setField(field, () -> { }, alone -> { });
        field.layout(0, 0, 400, 96);
        com.termux.app.controlbar.dock.DockLayouts shipped = com.termux.app.controlbar.dock.DockLayoutDefaults.shipped(false, true, false);
        for (boolean apps : new boolean[] {false, true}) {
            bar.setDockLayouts(!apps ? shipped : shipped.with(assistant, shipped.of(com.termux.app.controlbar.dock.DockLayoutKind.HOME)));
            bar.fieldSized();
            for (boolean reads : new boolean[] {false, true}) {
                bar.foldField(reads);
                for (boolean typing : new boolean[] {false, true}) {
                    String what = (apps ? "with apps" : "buttons alone") + (reads ? ", reading on" : "") + (typing ? ", typing" : "");
                    front = Place.home(0);
                    bar.setTyping(typing);
                    onPage[0] = true;
                    bar.onFrontChanged();
                    assertEquals(assistant, bar.dockKind());
                    float drawn = bar.barView().buttonRows().layoutDp(typing);
                    assertTrue(what, drawn >= 96f);
                    onPage[0] = false;
                    bar.onFrontChanged();
                    assertEquals("from Home, " + what, drawn, bar.restDp(assistant, false, typing), 0f);
                    front = Place.workspace(1);
                    bar.onFrontChanged();
                    assertEquals("from a Workspace, " + what, drawn, bar.restDp(assistant, false, typing), 0f);
                }
                bar.setTyping(false);
            }
            bar.foldField(false);
        }
    }

    /** What the Assistant does stands over the rows of a Workspace's Dock and of Home's, and never on its own page's. */
    @Test public void theLineOfTheAssistantsWorkTakesItsRoomInEveryPlaceButItsPage() {
        boolean[] onPage = {false};
        bar.setAiPage(new com.termux.app.page.AiPageReach() {
            @Override public boolean shows() { return true; }
            @Override public boolean inFront() { return onPage[0]; }
            @Override public boolean behind() { return onPage[0]; }
            @Override public boolean show() { return true; }
        });
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayoutDefaults.shipped(false, true, false));
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        DockFieldHolder line = new DockFieldHolder(activity, bar.barView(), bar::fieldSized);
        bar.setPlaceLine(line, () -> { });
        front = Place.workspace(1);
        bar.onFrontChanged();
        DockButtonRows rest = bar.barView().buttonRows();
        assertEquals("with nothing to say the Dock is as the user left it", 0f, rest.fieldDp(false), 0f);
        float down = bar.workspaceLayoutDp(false), typing = bar.workspaceLayoutDp(true);

        line.addView(new android.view.View(activity));
        line.layout(0, 0, 400, 46);
        bar.fieldSized();
        assertEquals(46f, bar.barView().buttonRows().fieldDp(false), 0f);
        assertEquals("the rows stay", rest.gridRows(false), bar.barView().buttonRows().gridRows(false));
        assertTrue("the Workspace gets what is left", bar.workspaceLayoutDp(false) >= down + 46f);
        assertTrue("also while typing", bar.workspaceLayoutDp(true) >= typing + 46f);
        assertTrue(line.shown() > 0f);

        front = Place.home(0);
        bar.onFrontChanged();
        assertEquals(46f, bar.barView().buttonRows().fieldDp(false), 0f);

        Runnable back = bar.standLineAside();
        assertEquals("a picture of Home shows its Dock, not who asks for it", 0f, bar.barView().buttonRows().fieldDp(false), 0f);
        assertEquals(0f, line.shown(), 0f);
        back.run();
        assertEquals(46f, bar.barView().buttonRows().fieldDp(false), 0f);
        assertTrue(line.shown() > 0f);

        onPage[0] = true;
        bar.onFrontChanged();
        assertEquals("its page has its own field", 0f, bar.barView().buttonRows().fieldDp(false), 0f);

        onPage[0] = false;
        line.removeAllViews();
        front = Place.workspace(1);
        bar.fieldSized();
        bar.onFrontChanged();
        assertEquals(rest, bar.barView().buttonRows());
    }

    /** Home's widgets made room for the line: they stay where they are as that opens into the chat, and as a chat opens out of nothing. */
    @Test public void homeStandsStillAsTheChatOpensOverIt() {
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayoutDefaults.shipped(false, true, false));
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        DockFieldHolder line = new DockFieldHolder(activity, bar.barView(), bar::fieldSized);
        bar.setPlaceLine(line, () -> { });
        front = Place.home(0);
        bar.onFrontChanged();
        com.termux.app.controlbar.dock.DockLayoutKind home = com.termux.app.controlbar.dock.DockLayoutKind.HOME;
        float rest = bar.restDp(home, false, false);
        for (boolean says : new boolean[] {true, false}) {
            line.removeAllViews();
            bar.fieldSized();
            if (says) {
                line.addView(new android.view.View(activity));
                line.layout(0, 0, 400, 46);
                bar.fieldSized();
            }
            float before = bar.restDp(home, false, false);
            assertEquals(says, before > rest);
            // The chat takes the line's place.
            bar.lineTakesRows(true);
            line.removeAllViews();
            line.addView(new android.view.View(activity));
            line.layout(0, 0, 400, 300);
            bar.fieldSized();
            assertTrue(bar.isOver(home));
            assertEquals(before, bar.restDp(home, false, false), 0f);
            Runnable back = bar.standLineAside();
            assertEquals("and for a picture of it, it is as with no chat", rest, bar.restDp(home, false, false), 0f);
            assertFalse(bar.isOver(home));
            back.run();
            assertTrue(bar.isOver(home));
            bar.lineTakesRows(false);
        }
        line.removeAllViews();
        bar.fieldSized();
        assertEquals("closed, with nothing left to say", rest, bar.restDp(home, false, false), 0f);
    }

    /** A widget with room for words says itself what the line would: the Dock does not grow for it, but where its row is hidden. */
    @Test public void aWidgetWithRoomForWordsTakesTheLinesPlace() {
        com.termux.app.controlbar.dock.DockLayouts wide = layoutsWith("assistant:status*60% search*20% keyboard*20%", "always, every page");
        com.termux.app.controlbar.dock.DockLayouts small = layoutsWith("assistant:status*12% search*20% .*68%", "always, every page");
        com.termux.app.controlbar.dock.DockLayouts hidden = layoutsWith("assistant:status*60% search*20% keyboard*20%", "keyboard down, every page");
        com.termux.app.controlbar.dock.DockLayouts full = layoutsWith("assistant:status*100%", "always, every page");
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        DockFieldHolder line = new DockFieldHolder(activity, bar.barView(), bar::fieldSized);
        line.addView(new android.view.View(activity));
        bar.setPlaceLine(line, () -> { });
        line.layout(0, 0, 400, 46);
        bar.barView().layout(0, 0, 411, 300);
        front = Place.workspace(1);
        bar.onFrontChanged();
        bar.setAssistant(new DockAssistant(DockAssistant.State.WORKS, false).at("Running tests", false, "", "4 of 5"));

        assertRoom("one cell has no room for the step", 46f, 46f, small);
        assertRoom("the widget says it", 0f, 0f, wide);
        assertRoom("its row goes while they type, and the line stands in for it", 0f, 46f, hidden);

        DockAssistant asks = new DockAssistant(DockAssistant.State.ASKS, false).asking(new DockAssistant.Ask(30L, 1, "ls", true, "", false, "No", "Run", "Always", false, true));
        bar.setAssistant(asks);
        assertRoom("a question opens over the rows", 46f, 46f, wide);
        assertRoom("also over one as wide as the Dock, a line tall", 46f, 46f, full);
        com.termux.app.controlbar.dock.DockLayouts large = layoutsWith("assistant:status*100%x2", "always, every page");
        assertRoom("the large one asks it itself", 0f, 0f, large);
        bar.setAssistant(asks.asking(new DockAssistant.Ask(30L, 1, "ls", true, "", false, "No", "Run", "Always", true, true)));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertRoom("but not one with more to read or choose", 46f, 46f, large);
    }

    private void assertRoom(String why, float down, float typing, com.termux.app.controlbar.dock.DockLayouts layouts) {
        bar.setDockLayouts(layouts);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals(why, down, bar.barView().buttonRows().fieldDp(false), 0f);
        assertEquals(why + " (typing)", typing, bar.barView().buttonRows().fieldDp(true), 0f);
    }

    private static com.termux.app.controlbar.dock.DockLayouts layoutsWith(String row, String show) {
        com.termux.app.controlbar.dock.DockLayouts shipped = com.termux.app.controlbar.dock.DockLayoutDefaults.shipped(false, true, false);
        java.util.Map<String, String> text = new java.util.LinkedHashMap<>();
        text.put("bar.terminal.row.1", row);
        text.put("bar.terminal.row.1.show", show);
        if (row.contains("x2")) text.put("bar.terminal.row.1.line.2", ".*100%");
        com.termux.app.controlbar.dock.DockLayoutText.Result read = com.termux.app.controlbar.dock.DockLayoutText.parse(text, shipped, null);
        assertTrue(String.valueOf(read.problems()), read.problems().isEmpty());
        return read.layouts();
    }

    /** Navigation's cue teaches its button: a pane carried by its tab, which turns the mode on, leaves it unplayed. */
    /** Without notification access nothing can show as playing: the tap goes where access is given. */
    @Test public void nowPlayingWithoutAccessOpensTheSettingThatGrantsIt() {
        java.util.List<String> opened = new java.util.ArrayList<>();
        bar.setNotificationsOpener(key -> opened.add("notifications " + key));
        bar.onReading(ReadingKind.CPU);
        bar.onReading(ReadingKind.MEDIA);
        assertEquals(java.util.Collections.singletonList("notifications null"), opened);
    }

    @Test public void aCarriedPaneLeavesNavigationsCueForItsButton() {
        String[] kept = {null};
        bar.setCueStore(new DockCue.Store() {
            @Nullable @Override public String read() { return kept[0]; }
            @Override public void write(@NonNull String shown) { kept[0] = shown; }
        });
        carrying = true;
        assertFalse(bar.onCue(DockCue.NAVIGATION));
        carrying = false;
        assertTrue(bar.onCue(DockCue.NAVIGATION));
        assertFalse("once", bar.onCue(DockCue.NAVIGATION));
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

    @Test public void theKeyboardGoesToThePaneInFrontFirstThenTheKeyboardKey() {
        bar.setKeyboardToggle(() -> calls.add("keyboard key"));
        // A shell: the pane does not take it, the keyboard key's toggle runs.
        bar.onTool(ControlBarTool.KEYBOARD);
        assertEquals(Arrays.asList("desktop keyboard", "keyboard key"), calls);
        // A Linux app, the Display or the Assistant takes it as its own: nothing else runs.
        calls.clear();
        frontTakesKeyboard = true;
        bar.onTool(ControlBarTool.KEYBOARD);
        assertEquals(Collections.singletonList("desktop keyboard"), calls);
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
            @Override public boolean behind() { return false; }
            @Override public boolean show() { calls.add("ai"); return true; }
        });
        bar.onFrontChanged();
        bar.onMark(0);
        bar.onMark(1);
        assertEquals(Arrays.asList("ai", "home 0"), calls);
    }

    /** In a Workspace the same mark stands before the windows while there is an Assistant page, and opens it. */
    @Test public void theAssistantMarkBeforeTheWindowsFollowsThePageAndOpensIt() {
        boolean[] on = {true};
        bar.setAiPage(new com.termux.app.page.AiPageReach() {
            @Override public boolean shows() { return on[0]; }
            @Override public boolean inFront() { return false; }
            @Override public boolean behind() { return false; }
            @Override public boolean show() { calls.add("ai"); return true; }
        });
        bar.onFrontChanged();
        assertTrue(((ControlBarView) bar.view()).rows().assistantFirst);
        bar.onAssistantMark();
        assertEquals(Collections.singletonList("ai"), calls);
        on[0] = false;
        bar.onFrontChanged();
        assertFalse(((ControlBarView) bar.view()).rows().assistantFirst);
    }

    @NonNull private Place front = Place.workspace(1);

    private final class FakeDesktop implements ControlBar.Desktop {
        @Override public void setFrontListener(@Nullable TilingDesktop.FrontListener listener) { }
        @NonNull @Override public Place front() { return front; }
        @NonNull @Override public List<TilingPane> frontPanes() { return panes; }
        @Nullable @Override public TilingPane frontMainPane() { return null; }
        @Override public long frontFocusedPaneId() { return focused; }
        @NonNull @Override public ControlBar.PaneActions paneActions() { return new FakeActions(); }
        @Override public boolean focusPane(long paneId) { calls.add("focus " + paneId); return true; }
        @Override public void split() { calls.add("split"); }
        @Override public void newTerminal() { calls.add("new terminal"); }
        @Override public boolean toggleFrontKeyboard() { calls.add("desktop keyboard"); return frontTakesKeyboard; }
        @Override public boolean toggleFrontMouseMode() { calls.add("desktop mouse"); return true; }
        @Override public boolean frontFullScreen() { return fullScreen; }
        @Override public boolean isNavigatingToCarry() { return carrying; }
        @Override public boolean setFrontFullScreen(boolean fullScreen) { return false; }

        @Override public void saveFront() { calls.add("save"); }
        @NonNull @Override public List<com.termux.app.tiling.Windows.Shape> frontWindows() { return windows; }
        @Override public boolean renameFrontWindow(long pane, @Nullable String name) { calls.add("name window " + pane + " " + name); return true; }
        @Override public boolean closeFrontWindow(long pane) { calls.add("close window " + pane); return true; }
    }

    /** The front's windows; none unless a test sets them. */
    @NonNull private List<com.termux.app.tiling.Windows.Shape> windows = Collections.emptyList();

    private final class FakeActions implements ControlBar.PaneActions {
        @Nullable @Override public PaneMenu.Subject menuOf(long paneId) {
            return PaneMenu.subjectOf(stack, paneId, true, false);
        }
        @Override public boolean toggleFloat(long paneId) { calls.add("float " + paneId); return true; }
        @Override public boolean togglePin(long paneId) { calls.add("pin " + paneId); return true; }
        @Override public void setSwipesToProgram(long paneId, boolean toProgram) {
            calls.add((toProgram ? "swipes to program " : "swipes to windows ") + paneId);
        }
        @Override public boolean setFullScreen(long paneId, boolean fullScreen) {
            calls.add((fullScreen ? "full screen " : "leave full screen ") + paneId);
            return true;
        }
        @Override public boolean setMinimised(long paneId, boolean minimised) {
            calls.add((minimised ? "minimise " : "restore ") + paneId);
            return true;
        }
        @Override public boolean toggleMaximised(long paneId) { calls.add("maximise " + paneId); return true; }
        @Override public boolean showScale(long paneId) { calls.add("scale " + paneId); return true; }
        @Override public boolean moveTo(long paneId, @NonNull Place place) {
            calls.add("move " + paneId + " " + place);
            return true;
        }
        @Override public void close(long paneId) { calls.add("close " + paneId); }
        @Override public boolean split(long paneId, boolean beside) {
            calls.add("split " + paneId + (beside ? " beside" : " stacked"));
            return true;
        }
        @Override public void rename(long paneId) { calls.add("rename " + paneId); }
        @Override public void cardShown(long paneId, boolean open) {
            calls.add((open ? "card open " : "card closed ") + paneId);
        }
        @Override public boolean reorder(long paneId, long targetId) {
            calls.add("reorder " + paneId + " " + targetId);
            return true;
        }
    }

    /** Workspace 1 with a shell and a Linux app, the bar's rows read from it. */
    private long[] twoPanes() {
        stack.goTo(Place.workspace(1));
        long shell = stack.open(com.termux.app.tiling.PaneSpec.shell(null));
        long app = stack.open(com.termux.app.tiling.PaneSpec.linuxApp("org.example", "App"));
        panes = stack.workspace(1).panes();
        focused = app;
        bar.onFrontChanged();
        return new long[] {shell, app};
    }

    @Test public void eachCardPartGoesToItsPanesAction() {
        long[] w = twoPanes();
        PaneMenu.Subject menu = PaneMenu.subjectOf(stack, w[1], true, false);
        for (PaneMenu.Row row : menu.flat()) bar.onPaneMenuRow(w[1], row);
        // The fake stack does not change under the calls: each state tile steps from Tiled.
        assertEquals(Arrays.asList("rename 2", "maximise 2", "float 2", "full screen 2",
            "split 2 beside", "split 2 stacked", "minimise 2", "float 2", "pin 2", "scale 2",
            "move 2 Home page 1", "move 2 Workspace 2", "close 2"), calls);
    }

    @Test public void aStateTileTakesTheStepsFromWhereThePaneStands() {
        long[] w = twoPanes();
        stack.setFloat(w[1], true);
        bar.onPaneMenuRow(w[1], PaneMenu.subjectOf(stack, w[1], true, false).states.get(1));
        assertEquals("a Float tiles, then maximises", Arrays.asList("float 2", "maximise 2"), calls);
    }

    @Test public void theLitTileDoesNothing() {
        long[] w = twoPanes();
        bar.onPaneMenuRow(w[1], PaneMenu.subjectOf(stack, w[1], true, false).states.get(0));
        assertEquals(Collections.emptyList(), calls);
    }

    /** A window's mark: its hold opens its card and focuses nothing; it is not carried. */
    @Test public void aWindowsMarkIsHeldForItsCardAndOffersRenameAndClose() {
        long[] w = twoPanes();
        windows = Collections.singletonList(new com.termux.app.tiling.Windows.Shape(new long[] {w[0], w[1]},
            new float[] {0f, 0f, 1f, 0.5f, 0f, 0.5f, 1f, 1f}, 0.5f, w[1]));
        bar.onFrontChanged();
        calls.clear();
        assertFalse("no carry from a window's mark", bar.markCarries(0));
        bar.onMarkHeld(0, new android.graphics.Rect(0, 0, 10, 10));
        assertEquals("the hold focuses nothing", Collections.emptyList(), calls);
        List<PaneMenu.Row> actions = bar.markActions(0);
        assertEquals(Arrays.asList(PaneMenu.Action.RENAME, PaneMenu.Action.CLOSE),
            Arrays.asList(actions.get(0).action, actions.get(1).action));
        bar.onMarkAction(0, actions.get(1));
        assertEquals("by its lead pane, not its place in the row", Collections.singletonList("close window " + w[1]), calls);
    }

    @Test public void aHeldMarkFocusesItsPaneFirst() {
        long[] w = twoPanes();
        bar.onMarkHeld(0, new android.graphics.Rect(0, 0, 10, 10));
        assertEquals("focus " + w[0], calls.get(0));
    }

    @Test public void aHeldMinimisedMarkStaysMinimised() {
        long[] w = twoPanes();
        stack.setMinimised(w[1], true);
        panes = stack.workspace(1).panes();
        bar.onFrontChanged();
        bar.onMarkHeld(1, new android.graphics.Rect(0, 0, 10, 10));
        assertEquals(Collections.emptyList(), calls);
    }

    @Test public void aScreenReadersMarkActionsAreTheMenusFlatRows() {
        twoPanes();
        assertEquals(PaneMenu.subjectOf(stack, 1, true, false).flat().size(), bar.markActions(0).size());
        bar.onMarkAction(0, bar.markActions(0).get(0));
        assertEquals(Collections.singletonList("rename 1"), calls);
    }

    @Test public void aCarriedMarkReordersOntoAnotherMarksPane() {
        long[] w = twoPanes();
        bar.onMarkReorder(1, 0);
        bar.onMarkReorder(1, 1);
        assertEquals(Collections.singletonList("reorder " + w[1] + " " + w[0]), calls);
    }

    @Test public void restoreFromTheMenuGoesToThePaneAsATapDoes() {
        long[] w = twoPanes();
        stack.setMinimised(w[1], true);
        bar.onPaneMenuRow(w[1], PaneMenu.subjectOf(stack, w[1], true, false).actions.get(2));
        assertEquals(Collections.singletonList("focus " + w[1]), calls);
    }

    @Test public void sendSwipesToProgramTurnsOnAndOffFromTheMenu() {
        long[] w = twoPanes();
        bar.onPaneMenuRow(w[0], PaneMenu.subjectOf(stack, w[0], true, true).actions.get(4));
        stack.setSwipesToProgram(w[0], true);
        bar.onPaneMenuRow(w[0], PaneMenu.subjectOf(stack, w[0], true, true).actions.get(4));
        assertEquals(java.util.Arrays.asList("swipes to program " + w[0], "swipes to windows " + w[0]), calls);
    }

    @Test public void aMenuRowFromStaleRowsIsSpentAndTheRowsAreReadAgain() {
        long[] w = twoPanes();
        PaneMenu.Subject shown = PaneMenu.subjectOf(stack, w[1], true, false);
        PaneMenu.Row move = shown.sendTo.get(1);
        // A Workspace comes under the card's numbers before the tap.
        stack.movePane(w[0], Place.workspace(2));
        panes = stack.workspace(1).panes();

        assertEquals(false, bar.chooseFromMenu(w[1], shown, move));
        assertEquals(Collections.emptyList(), calls);
        assertEquals(true, bar.chooseFromMenu(w[1], PaneMenu.subjectOf(stack, w[1], true, false),
            PaneMenu.subjectOf(stack, w[1], true, false).actions.get(0)));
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
            DockItemForm.readsHistory(com.termux.app.controlbar.dock.DockBlock.CPU, column, 1),
            bar.wantsHistoryForTest());
        org.junit.Assert.assertFalse("a one-line column is no History", bar.wantsHistoryForTest());
        bar.setForm(ControlBarForm.TWO_ROWS);
        org.junit.Assert.assertTrue("back on a row", bar.wantsHistoryForTest());
    }

    /**
     * Review P1, 12-13: the drawer's pull hides the bar from its first frame without a layout, and
     * the sheet behind the keyboard has to go with it on that frame, or the keyboard stands bare
     * under the drawer's sheet. The bar tells its layout as it shows or hides; the keyboard hears
     * the sheet come and go once each.
     */
    @Test public void theBarHidingUnderTheDrawerTellsTheSheetOnThatFrame() {
        int[] shown = {0};
        bar.setOnShownChanged(() -> shown[0]++);
        bar.setUnderSheet(true);
        assertEquals("hidden under the drawer's sheet", 1, shown[0]);
        bar.setUnderSheet(false);
        assertEquals("back", 2, shown[0]);

        bar.setOnSheetBehindKeyboardChanged(() -> calls.add("sheet " + bar.sheetBehindKeyboard()));
        bar.setSheetBehindKeyboard(true);
        bar.setSheetBehindKeyboard(true);
        bar.setSheetBehindKeyboard(false);
        assertEquals(Arrays.asList("sheet true", "sheet false"), calls);
    }
}
