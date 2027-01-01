package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Binder;
import android.os.Build;
import android.os.Looper;
import android.os.RemoteException;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.HostedFloatSlot;
import com.termux.app.terminal.HostedOwner;
import com.termux.app.terminal.TerminalFocus;
import com.termux.app.terminal.TerminalPaneController;
import com.termux.app.tiling.KeyboardFold;
import com.termux.app.tiling.PaneKind;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingDesktopStore;
import com.termux.app.tiling.TilingInput;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.navigation.NavigationDrop;
import com.termux.app.wayland.ILinuxWindows;
import com.termux.app.wayland.ILinuxWindowsCallback;
import com.termux.app.wayland.LinuxWindowIcons;
import com.termux.app.wayland.LinuxWindowsController;
import com.termux.app.wayland.LinuxWindowsService;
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
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.lang.reflect.Array;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The view only draws. Panes opened, moved, floated and closed, the keyboard, a turn, another look, in any order:
 * after each step a page made anew from the model shows what the one shows that lived through all of it, so the
 * view knows nothing the model does not, and laying out once more changes nothing. The Linux windows are the app's own
 * controller's, and Home holds Floats and a Terminal widget too: after each step the focused pane alone says which of them has
 * the keys, unless the widget was tapped on Home.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "xhdpi")
public class DesktopMixTest {

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private static final int RUNS = 8;
    private static final int STEPS = 25;

    private Activity mActivity;
    private FrameLayout mRoot;
    private final List<TilingDesktop> mStarted = new ArrayList<>();

    @Before public void setUp() {
        mActivity = Robolectric.buildActivity(Activity.class).setup().get();
        mRoot = new FrameLayout(mActivity);
        com.termux.app.chrome.LiveBlurSwitch.setRamForTest(12L * 1024L * 1024L * 1024L, false);
        mActivity.setContentView(mRoot);
    }

    @After public void tearDown() {
        for (TilingDesktop desktop : mStarted) desktop.onDestroy();
        TilingDesktop.forgetProcessCopy();
    }

    /**
     * The page has what it draws from its picture alone: a layout, a window or a gap in a field beside it is a
     * second memory, which one render sets and another reads.
     */
    @Test public void aPageKeepsNoLayoutBesideItsPicture() {
        Set<String> own = new TreeSet<>();
        own.add("mShownEdges"); // the gaps' handles where a ride has them now, on their way to the picture's
        own.add("mDropIndexLayout"); // which layout a carry's drop places were worked out for, to work them out once
        for (Class<?> keeper : new Class<?>[] {TilingDesktopView.class, TilingDesktopView.Page.class}) {
            for (java.lang.reflect.Field field : keeper.getDeclaredFields()) {
                String type = field.getGenericType().getTypeName();
                boolean layout = type.contains("tiling.Windows$") || type.contains("tiling.ShownLayout")
                    || type.contains("tiling.ScrollingLayoutPolicy$") || type.contains("tiling.KeyboardRoom$");
                assertTrue(keeper.getSimpleName() + "." + field.getName() + " is a " + type + ": read it from picture()",
                    !layout || own.contains(field.getName()));
            }
        }
    }

    @Test public void aPageMadeAnewShowsWhatTheOldOneShowed() throws Exception {
        List<String> red = new ArrayList<>();
        int onWidget = 0, drops = 0;
        for (int seed = 0; seed < RUNS; seed++) {
            Run run = new Run(seed);
            for (int i = 0; i < STEPS; i++) {
                run.step();
                run.settle();
                if (run.host.panes.focusedHomeFloat() == run.widget) onWidget++;
                // As the app does once a shell has a folder.
                run.desktop.refreshHeaders();
                run.apps.differ("seed " + seed, red);
                Shown lived = run.shown();
                run.desktop.onRoomChanged();
                run.settle();
                Shown again = run.shown();
                lived.differs(again, "seed " + seed + ", laid out once more", run.done, red);
                run.view().keepPages(Collections.<Integer>emptySet());
                run.view().setHomeFloats(null, Collections.<TilingDesktopView.FloatSpec>emptyList(), com.termux.app.tiling.FloatGeometry.Room.of(0f, 0f, 0f, 0f, 0f, 0f));
                run.desktop.onRoomChanged();
                run.settle();
                again.differs(run.shown(), "seed " + seed + ", made anew", run.done, red);
            }
            drops += run.drops;
            run.end();
        }
        assertEquals(Collections.emptyList(), red);
        assertTrue("the widget had the keys after " + onWidget + " steps, and " + drops + " drops landed", onWidget >= RUNS / 2 && drops >= RUNS / 2);
    }

    /**
     * Other Workspaces close and move: the one in front shows the wallpaper of its own window all the while, and
     * that window stays on the screen.
     */
    @Test public void aWorkspaceStaysAsItWasAsItsNumberChanges() throws Exception {
        List<String> red = new ArrayList<>();
        int renumbered = 0;
        for (int seed = 0; seed < RUNS; seed++) {
            Run run = new Run(seed);
            TilingStack stack = run.desktop.stack();
            List<Float> told = new ArrayList<>();
            run.desktop.setStackWatcher((position, step, first, last) -> {
                TilingStack now = run.desktop.stack();
                if (!now.current().isHome()) told.add(run.desktop.columnAt(now.current().workspaceNumber()));
            });
            run.threeWorkspaces();
            for (int i = 0; i < STEPS; i++) {
                stack = run.desktop.stack();
                int number = stack.current().workspaceNumber();
                long front = stack.current().isHome() ? 0L : stack.workspace(number).uid();
                float was = front == 0L ? 0f : run.desktop.columnAt(number);
                long pane = stack.focusedPaneId();
                View shown = front == 0L || stack.pane(pane) == null ? null : run.view().frameOf(pane);
                boolean floats = shown != null && stack.pane(pane).isFloat(), full = shown != null && stack.pane(pane).isFullScreen();
                int[] left = {0};
                View.OnAttachStateChangeListener leaves = new View.OnAttachStateChangeListener() {
                    @Override public void onViewAttachedToWindow(View v) { }
                    @Override public void onViewDetachedFromWindow(View v) { left[0]++; }
                };
                if (shown != null) shown.addOnAttachStateChangeListener(leaves);
                told.clear();
                if (run.random.nextInt(3) == 0) run.closeWorkspace(1 + run.random.nextInt(stack.workspaceCount()));
                else run.step();
                stack = run.desktop.stack();
                int now = stack.current().isHome() ? 0 : stack.current().workspaceNumber();
                List<Float> atOnce = new ArrayList<>(told);
                run.settle();
                if (shown != null) shown.removeOnAttachStateChangeListener(leaves);
                if (front == 0L || now == 0) continue;
                // The same Workspace, or the one that has its number now and the pane with it. A Float in full screen
                // has another frame than over the windows.
                if ((now == number || stack.numberOfUid(front) == now) && left[0] > 0 && stack.pane(pane) != null
                    && stack.focusedPaneId() == pane && stack.pane(pane).isFloat() == floats
                    && (!floats || stack.pane(pane).isFullScreen() == full))
                    red.add("\nseed " + seed + ": Workspace " + number + " is " + now + " and its window " + pane
                        + " left the screen after " + run.done);
                if (now == number || stack.numberOfUid(front) != now) continue;
                renumbered++;
                float rests = run.desktop.columnAt(now);
                for (float column : atOnce) if (column != was && column != rests)
                    red.add("\nseed " + seed + ": Workspace " + number + " is " + now + " and shows window " + column
                        + " between " + was + " and " + rests + " after " + run.done);
            }
            run.end();
        }
        assertEquals(Collections.emptyList(), red);
        assertTrue("numbers changed " + renumbered + " times", renumbered >= RUNS / 2);
    }

    /** Whatever has the focus, a sideways drag of the screen goes on to the window beside the one in view. */
    @Test public void theScreenDragsToEveryWindowBesideTheOneInView() throws Exception {
        List<String> red = new ArrayList<>();
        for (int seed = 0; seed < RUNS; seed++) {
            Run run = new Run(seed);
            for (int i = 0; i < STEPS; i++) {
                if (run.random.nextInt(4) == 0) run.run(TilingInput.Command.FLOAT);
                else run.step();
                run.settle();
                run.drags("seed " + seed, red);
            }
            run.end();
        }
        assertEquals(Collections.emptyList(), red);
    }

    /** What each Linux app is told of its window is what the window's pane is. */
    @Test public void aLinuxWindowIsToldWhatItsPaneIs() throws Exception {
        List<String> red = new ArrayList<>();
        for (int seed = 0; seed < RUNS; seed++) {
            Run run = new Run(seed);
            for (int i = 0; i < STEPS; i++) {
                run.linuxStep();
                run.settle();
                run.apps.differ("seed " + seed, red);
            }
            run.end();
        }
        assertEquals(Collections.emptyList(), red);
    }

    /** What the desktop shows: where every view of its pages stands, and what each page draws. */
    private static final class Shown {
        final TreeMap<String, String> views = new TreeMap<>();
        final TreeMap<Integer, int[]> drawn = new TreeMap<>();
        int width;

        void differs(@NonNull Shown now, @NonNull String when, @NonNull List<String> done, @NonNull List<String> red) {
            TreeSet<String> all = new TreeSet<>(views.keySet());
            all.addAll(now.views.keySet());
            for (String view : all) {
                String was = views.get(view), is = now.views.get(view);
                if (was == null || !was.equals(is)) red.add("\n" + when + ": " + view + " " + was + " -> " + is + " after " + done);
            }
            for (int page : drawn.keySet()) {
                int[] was = drawn.get(page), is = now.drawn.get(page);
                if (is == null || is.length != was.length) continue;
                int count = 0, left = width, top = Integer.MAX_VALUE, right = 0, bottom = 0;
                for (int i = 0; i < was.length; i++) {
                    if (was[i] == is[i]) continue;
                    count++;
                    left = Math.min(left, i % width);
                    right = Math.max(right, i % width);
                    top = Math.min(top, i / width);
                    bottom = i / width;
                }
                if (count > 0) red.add("\n" + when + ": page " + page + " draws " + count + " px another way, from " + left + "," + top
                    + " to " + right + "," + bottom + " after " + done);
            }
        }
    }

    private final class Run {
        final int seed;
        final Random random;
        final List<String> done = new ArrayList<>();
        final Host host;
        final TilingDesktop desktop;
        boolean up;
        boolean turned;
        int search;
        /** How many carried panes landed somewhere. */
        int drops;
        final Apps apps = new Apps(this);
        boolean fold, bottom, off, single = true, alone;
        /** The Terminal widget on Home, which the stack does not know. */
        final TerminalPaneController.Window widget;

        Run(int seed) throws Exception {
            this.seed = seed;
            random = new Random(seed);
            TilingDesktop.forgetProcessCopy();
            host = new Host(apps);
            host.motion = seed % 2 == 1;
            ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class, "setDurationScale",
                ReflectionHelpers.ClassParameter.from(float.class, host.motion ? 1f : 0f));
            android.provider.Settings.Global.putFloat(mActivity.getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, host.motion ? 1f : 0f);
            host.panes = new TerminalPaneController(new PaneHost(), new FrameLayout(mActivity), LayoutInflater.from(mActivity));
            desktop = new TilingDesktop(mActivity, host, new TilingDesktopStore(new File(folder.newFolder(), "tiling.json")), true, Runnable::run);
            mStarted.add(desktop);
            mRoot.addView(host.home, new FrameLayout.LayoutParams(1000, 2000));
            mRoot.addView(desktop.view(), new FrameLayout.LayoutParams(1000, 2000));
            settle();
            host.ready = true;
            desktop.setKeyboardUp(() -> up);
            desktop.setBareGroundSink((ground, bare) -> { });
            desktop.onServiceConnected();
            desktop.onShellsReady();
            settle();
            apps.start();
            settle();
            FrameLayout cell = new FrameLayout(mActivity);
            host.home.addView(cell, 0, new FrameLayout.LayoutParams(600, 400));
            widget = host.panes.openHostedFloat(host.createShell(null, false), HostedOwner.terminalWidget(-1));
            host.panes.attachHostedFloat(widget, new HostedFloatSlot() {
                @NonNull @Override public FrameLayout paneFrame() { return cell; }
                @NonNull @Override public View liftTarget() { return cell; }
                @Override public float cornerRadiusPx() { return 24f; }
                @Override public int groundAlpha() { return 255; }
            });
            look();
            if (random.nextInt(3) == 0) desktop.setStackAxis(com.termux.app.tiling.StackAxis.BESIDE);
            if (random.nextBoolean()) desktop.setTitleLineBand(new Rect(0, 60, 1000, 100), 0f, false);
            desktop.run(TilingInput.Command.DOWN);
            settle();
        }

        TilingDesktopView view() { return (TilingDesktopView) desktop.view(); }

        void end() {
            apps.controller.stop();
            desktop.onDestroy();
            mStarted.remove(desktop);
            mRoot.removeView(desktop.view());
            mRoot.removeView(host.home);
        }

        void settle() {
            for (int i = 0; i < 3; i++) {
                leaveWidget();
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700));
            }
        }

        /** Drags the screen to the window at each side of the one in view, and adds a drag that ends elsewhere. */
        void drags(@NonNull String when, @NonNull List<String> red) {
            Place front = desktop.stack().current();
            if (front.isHome() || !view().hasPage(front.workspaceNumber())) return;
            TilingDesktopView.Page page = view().pageAt(front.workspaceNumber());
            float seen = page.windowInView();
            // On its side two windows are in view, and the one beside the first may be the one in front already.
            if (Float.isNaN(seen) || view().getWidth() > view().getHeight()) return;
            for (int step = -1; step <= 1; step += 2) {
                float beside = seen + step;
                if (beside < 0f || beside > page.picture().stops().length - 1) continue;
                com.termux.app.touch.ScreenDrag screen = desktop.screenDrag();
                screen.begin(true, step);
                float commit = screen.commitPx();
                screen.follow(-2f * step * commit, commit);
                screen.end(-2f * step * commit, 0f, commit);
                settle();
                did("drag " + step);
                float now = desktop.columnAt(front.workspaceNumber());
                if (now != beside) {
                    red.add("\n" + when + ": a drag from window " + seen + " to " + beside + " ends at " + now + " after " + done);
                    return;
                }
                // A maximised pane there has the room to itself: no row to drag on.
                if (Float.isNaN(page.windowInView())) return;
                seen = now;
            }
        }

        void look() {
            final boolean fold = this.fold, bottom = this.bottom, off = this.off, single = this.single, alone = this.alone;
            desktop.setPaneLook(new PaneLook.Source() {
                @Override public int gapDp() { return 4; }
                @Override public int cornerDp() { return 4; }
                @Override public int glassOpacity() { return 100; }
                @Override public boolean rimOn() { return true; }
                @NonNull @Override public String rimColour() { return "accent"; }
                @Override public int unfocusedDimPercent() { return 0; }
                @Override public int linuxOpacity(@NonNull String appId) { return 100; }
                @NonNull @Override public String appIdOf(long linuxId) { return ""; }
                @Override public boolean titleBarAtBottom() { return bottom; }
                @Override public boolean titleBarOff() { return off; }
                @Override public boolean frameSinglePane() { return single; }
                @Override public boolean linuxAppsAlone() { return alone; }
                @NonNull @Override public KeyboardFold.Mode keyboardMode() {
                    return fold ? KeyboardFold.Mode.FOLD : KeyboardFold.Mode.SHORTEN;
                }
            });
        }

        void room() {
            int width = turned ? 2000 : 1000, height = turned ? 1000 : 2000;
            desktop.view().setLayoutParams(new FrameLayout.LayoutParams(width, up ? height * 6 / 10 : height));
            host.home.setLayoutParams(new FrameLayout.LayoutParams(width, height));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            desktop.onRoomChanged();
        }

        List<Long> ids() {
            List<Long> ids = new ArrayList<>();
            for (int n = 1; n <= desktop.stack().workspaceCount(); n++) for (TilingPane p : desktop.stack().workspace(n).panes()) ids.add(p.id());
            for (TilingPane p : desktop.stack().homeFloats(0)) ids.add(p.id());
            return ids;
        }

        void step() throws RemoteException {
            List<Long> ids = ids();
            long id = ids.isEmpty() ? -1 : ids.get(random.nextInt(ids.size()));
            long other = ids.isEmpty() ? -1 : ids.get(random.nextInt(ids.size()));
            int count = desktop.stack().workspaceCount();
            int pick = ids.size() < 2 ? 0 : random.nextInt(42);
            if (ids.size() > 8 && pick <= 3) pick = 5;
            switch (pick) {
                case 0: case 1: run(TilingInput.Command.NEW_PANE); break;
                case 2: run(TilingInput.Command.NEW_WINDOW); break;
                case 3:
                    if (random.nextBoolean()) { run(TilingInput.Command.SPLIT_OTHER); break; }
                    apps.open(0L);
                    break;
                case 4: run(TilingInput.Command.FLOAT); break;
                case 5:
                    if (!apps.windows.isEmpty() && random.nextBoolean()) apps.close(apps.any());
                    else run(TilingInput.Command.CLOSE);
                    break;
                case 6: run(TilingInput.Command.PIN); break;
                case 7: case 8: run(TilingInput.Command.TOGGLE_FULLSCREEN); break;
                case 9: case 10: run(TilingInput.Command.MAXIMISE); break;
                case 11: did("minimise " + id); desktop.setPaneMinimised(id, true); break;
                case 12: did("show " + id); desktop.setPaneMinimised(id, false); break;
                case 13: case 14: did("focus " + id); desktop.focusPane(id); break;
                case 15: { int n = random.nextInt(count + 1); did("send " + id + " to " + n); desktop.movePane(id, n == 0 ? Place.home(0) : Place.workspace(n)); break; }
                case 16: { int a = 1 + random.nextInt(count), b = 1 + random.nextInt(count); did("workspace " + a + " to " + b); desktop.moveWorkspace(a, b); break; }
                case 17: did("tab " + id + " on " + other); if (id != other) desktop.joinTab(id, other); break;
                case 18: { int n = random.nextInt(count + 1); did("go " + n); desktop.goTo(n == 0 ? Place.home(0) : Place.workspace(n)); break; }
                case 19: case 20: case 21: up = !up; did("keyboard " + up); room(); break;
                case 22: turned = !turned; did("turn " + turned); room(); break;
                case 23: fold = !fold; did("fold " + fold); look(); break;
                case 24: single = !single; did("frame single " + single); look(); break;
                case 25: if (random.nextBoolean()) off = !off; else bottom = !bottom; did("bar off " + off + " bottom " + bottom); look(); break;
                case 26: search = search == 0 ? 180 : 0; did("search " + search); desktop.setSearchGrowthPx(search, false); break;
                case 27: did("float box"); { TilingPane p = desktop.stack().pane(id); if (p != null && p.isFloat()) desktop.onFloatBoxChanged(id, new com.termux.app.tiling.FloatGeometry.Box(20f + random.nextInt(100), 40f, 400f, 400f)); } break;
                case 28: { int n = desktop.displayPlaceNumber(); did(n > 0 ? "display place goes" : "display place"); if (n > 0) desktop.removeDisplayPlace(); else desktop.addDisplayPlace(1 + random.nextInt(count)); break; }
                case 29: did("navigation on and off"); desktop.toggleNavigation(); settle(); desktop.toggleNavigation(); break;
                case 30: alone = !alone; did("linux alone " + alone); look(); break;
                case 31: case 32: case 33: drop(id); break;
                case 34: case 35: case 36: tapWidget(); break;
                case 37: tapBesideFloats(); break;
                default: {
                    TilingInput.Command[] all = TilingInput.Command.values();
                    TilingInput.Command c = all[random.nextInt(all.length)];
                    if (c == TilingInput.Command.CLOSE) c = TilingInput.Command.LEFT;
                    run(c);
                }
            }
        }

        /** Pane {@code id} carried to a point of a pane in sight and let go, in Navigation or by its header. */
        private void drop(long id) {
            if (desktop.stack().current().isHome()) { did("go to 1"); desktop.goTo(Place.workspace(1)); settle(); }
            Place front = desktop.stack().current();
            if (front.isHome() || !view().hasPage(front.workspaceNumber())) return;
            TreeMap<Float, Integer> columns = new TreeMap<>();
            List<View> frames = new ArrayList<>();
            List<Long> panes = new ArrayList<>();
            for (TilingPane pane : desktop.stack().workspace(front.workspaceNumber()).panes()) {
                View frame = pane.isFloat() ? null : view().frameOf(pane.id());
                if (frame == null || !frame.isShown()) continue;
                frames.add(frame);
                panes.add(pane.id());
                columns.put((float) frame.getLeft(), 0);
            }
            int column = 0;
            for (Map.Entry<Float, Integer> entry : columns.entrySet()) entry.setValue(column++);
            List<NavigationDrop.Tile> tiles = new ArrayList<>();
            for (int i = 0; i < frames.size(); i++) {
                View frame = frames.get(i);
                tiles.add(new NavigationDrop.Tile(panes.get(i), columns.get((float) frame.getLeft()), frame.getLeft(), frame.getTop(),
                    frame.getRight(), frame.getBottom()));
            }
            if (tiles.isEmpty()) return;
            NavigationDrop.Tile over = tiles.get(random.nextInt(tiles.size()));
            NavigationDrop.Drop drop = NavigationDrop.at(tiles, id, over.left + random.nextFloat() * (over.right - over.left),
                over.top + random.nextFloat() * (over.bottom - over.top), 56f, new float[] {over.left, 0f, over.left + view().getWidth(), view().getHeight()});
            if (drop.type != NavigationDrop.Type.NONE) drops++;
            boolean header = random.nextBoolean(), whole = random.nextBoolean();
            did("drop " + id + (header ? whole ? " by its header" : " by its tab" : "") + ", " + drop.type + " " + drop.targetId + " " + drop.side);
            if (header) desktop.onHeaderDrop(id, whole, front.workspaceNumber(), drop, -1);
            else desktop.onNavigationDrop(id, front.workspaceNumber(), drop);
        }

        /** Home gone to and its Terminal widget tapped: beside every Float, as their layer hears it, then on the widget. */
        private void tapWidget() {
            if (!desktop.stack().current().isHome()) { did("go home"); desktop.goTo(Place.home(0)); settle(); }
            tapBesideFloats();
            did("tap the widget");
            host.panes.focusHomeFloat(widget, TerminalFocus.Cause.TAP);
        }

        private void tapBesideFloats() {
            if (!desktop.stack().current().isHome()) return;
            did("tap beside");
            host.panes.releaseHomeFloatFocus(TerminalFocus.Cause.TAPPED_BESIDE);
            desktop.onTapBesideHomeFloats();
            assertEquals("a Float on Home kept the focus after " + done, TilingStack.NO_PANE, desktop.stack().focusedPaneId());
        }

        /** Home left behind takes the keys from its widget, as {@link com.termux.app.launcher.home.HomePage#offFront} does. */
        private void leaveWidget() {
            if (!desktop.stack().current().isHome() && host.panes.focusedHomeFloat() == widget)
                host.panes.releaseHomeFloatFocus(TerminalFocus.Cause.HOME_LEFT);
        }

        /** Three Workspaces with one to three windows more than they had, the last in front. */
        void threeWorkspaces() {
            desktop.goTo(Place.workspace(1));
            for (int w = 1; w <= 3; w++) {
                for (int k = random.nextInt(3); k >= 0; k--) run(TilingInput.Command.NEW_WINDOW);
                settle();
                if (w == 3) return;
                run(TilingInput.Command.NEW_WINDOW);
                settle();
                long pane = desktop.stack().focusedPaneId();
                did("send " + pane + " to " + (w + 1));
                desktop.movePane(pane, Place.workspace(w + 1));
                desktop.goTo(Place.workspace(w + 1));
                settle();
            }
        }

        /** All that runs on Workspace {@code number} ends. */
        void closeWorkspace(int number) throws RemoteException {
            did("workspace " + number + " ends");
            for (TilingPane pane : new ArrayList<>(desktop.stack().workspace(number).panes())) {
                if (pane.kind() != PaneKind.LINUX_APP) { desktop.closeShellPaneNow(pane.id()); continue; }
                for (long id : new ArrayList<>(apps.windows.keySet())) if (desktop.paneOfLinux(id) == pane.id()) apps.close(id);
            }
        }

        void linuxStep() throws RemoteException {
            int pick = random.nextInt(12);
            if (apps.windows.isEmpty() || pick == 0 && apps.windows.size() < 6) apps.open(0L);
            else if (pick == 1) { long over = apps.any(); if (apps.windows.get(over) == 0L) apps.open(over); else apps.close(over); }
            else if (pick == 2) apps.close(apps.any());
            else if (pick <= 4) apps.askFull(random.nextBoolean() && apps.focused != 0L ? apps.focused : apps.any(), random.nextInt(3) > 0);
            else if (pick == 5) apps.askFront(apps.any());
            else if (pick == 6) run(TilingInput.Command.FLOAT);
            else if (pick == 7) { List<Long> ids = ids(); long id = ids.get(random.nextInt(ids.size())); did("focus " + id); desktop.focusPane(id); }
            else step();
        }

        void run(TilingInput.Command c) { did(c.name()); desktop.run(c); }
        void did(String what) { done.add(what); }

        // ---- what shows ----

        Shown shown() {
            Shown shown = new Shown();
            TilingDesktopView view = view();
            shown.width = view.getWidth();
            shown.views.put("front", desktop.stack().current() + " at " + view.position() + ", visible " + view.getVisibility());
            stands(shown, "Home", host.home);
            for (int level = 1; level <= desktop.stack().workspaceCount(); level++) {
                if (!view.hasPage(level)) continue;
                TilingDesktopView.Page page = view.pageAt(level);
                stands(shown, "page " + level, page);
                int width = page.getWidth(), height = page.getHeight();
                if (width == 0 || height == 0) continue;
                Bitmap picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                page.draw(new Canvas(picture));
                int[] pixels = new int[width * height];
                picture.getPixels(pixels, 0, width, 0, 0, width, height);
                picture.recycle();
                shown.drawn.put(level, pixels);
            }
            return shown;
        }

        private void stands(@NonNull Shown shown, @NonNull String at, @NonNull View view) {
            FrameLayout.LayoutParams laid = view.getLayoutParams() instanceof FrameLayout.LayoutParams
                ? (FrameLayout.LayoutParams) view.getLayoutParams() : null;
            Rect clip = view.getClipBounds();
            shown.views.put(at, view.getLeft() + "," + view.getTop() + "," + view.getRight() + "," + view.getBottom()
                + (laid == null ? "" : " laid " + laid.leftMargin + "," + laid.topMargin + "," + laid.width + "," + laid.height)
                + " moved " + (view.getTranslationX() + 0f) + "," + (view.getTranslationY() + 0f) + " alpha " + view.getAlpha()
                + " visible " + view.getVisibility() + (clip == null ? "" : " cut " + clip.toShortString())
                + (view.getImportantForAccessibility() == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS ? " unread" : ""));
            if (!(view instanceof ViewGroup)) return;
            ViewGroup group = (ViewGroup) view;
            Map<String, Integer> alike = new HashMap<>();
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child.getVisibility() == View.GONE) continue;
                String name = nameOf(child);
                int before = alike.merge(name, 1, Integer::sum);
                stands(shown, at + " / " + name + (before == 1 ? "" : " " + before), child);
            }
        }

        private String nameOf(@NonNull View view) {
            if (view instanceof TilingDesktopView.PaneFrame) return "pane " + ((TilingDesktopView.PaneFrame) view).mPaneId;
            if (view instanceof TilingDesktopView.FloatFrame) return "Float " + ((TilingDesktopView.FloatFrame) view).mPaneId;
            return view.getClass().getSimpleName().isEmpty() ? "view" : view.getClass().getSimpleName();
        }
    }

    /**
     * The Linux apps: their windows come and go through the app's own controller, the tiles lend them as the
     * activity does, and what the host is told of each is kept.
     */
    private final class Apps implements LinuxAppContent.Host {
        final Run run;
        final LinuxWindowsController controller;
        private ILinuxWindowsCallback mCallback;
        /** Each open window's parent, 0 for a window of its own. */
        final TreeMap<Long, Long> windows = new TreeMap<>();
        long next = 70;
        long focused;
        final Set<Long> full = new TreeSet<>();
        final Set<Long> drawn = new TreeSet<>();
        private boolean mWidgetHadKeys;
        /** What the desktop said wrong as a window was told of the keys. */
        final List<String> early = new ArrayList<>();

        Apps(@NonNull Run run) {
            this.run = run;
            Application app = mActivity.getApplication();
            Binder binder = new Binder();
            ILinuxWindows service = (ILinuxWindows) Proxy.newProxyInstance(ILinuxWindows.class.getClassLoader(),
                new Class<?>[] {ILinuxWindows.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "addCallback": mCallback = (ILinuxWindowsCallback) args[0]; break;
                        case "asBinder": return binder;
                        case "setFocus": focused = windows.containsKey((long) args[0]) ? (long) args[0] : 0L; break;
                        case "setFullscreen": told(full, args); break;
                        case "setVisible": told(drawn, args); break;
                        case "close": gone((long) args[0]); break;
                        default:
                    }
                    Class<?> type = method.getReturnType();
                    return type.isPrimitive() && type != void.class ? Array.get(Array.newInstance(type, 1), 0) : null;
                });
            binder.attachInterface(service, ILinuxWindows.DESCRIPTOR);
            Shadows.shadowOf(app).setComponentNameAndServiceForBindService(new ComponentName(app, LinuxWindowsService.class), binder);
            controller = new LinuxWindowsController(app, new LinuxWindowsController.Host() {
                @Override public void addWindow(long id, boolean goTo, @Nullable String appId, @Nullable String name) {
                    run.desktop.linuxWindowOpened(id, appId, name, !goTo);
                }
                @Override public void addWindowAside(long id, @Nullable String appId, @Nullable String name, @NonNull Runnable outOfSight) {
                    run.desktop.linuxWindowOpenedAside(id, appId, name, outOfSight);
                }
                @Override public int moves() { return run.desktop.moves(); }
                @Override public void removeWindow(long id) { run.desktop.linuxWindowGone(id); }
                @Override public void removeAllWindows() { run.desktop.linuxWindowsGone(); }
                @Override public void goToWindow(long id) { run.desktop.showLinuxWindow(id); }
                @Override public LinuxFullScreen fullScreen() { return run.desktop; }
                @Override public void notice(@NonNull String text) { }
                @Override public void windowsChanged() { }
                @Nullable @Override public String appName(@NonNull String appId) { return "Firefox"; }
                @NonNull @Override public LinuxWindowIcons.Lookup iconLookup() { return LinuxWindowIcons.Lookup.NONE; }
            });
        }

        private void told(@NonNull Set<Long> those, @NonNull Object[] args) {
            if ((boolean) args[1]) those.add((long) args[0]); else those.remove((long) args[0]);
        }

        void start() { controller.start(); }

        long any() { return new ArrayList<>(windows.keySet()).get(run.random.nextInt(windows.size())); }

        void open(long parent) throws RemoteException {
            long id = next++;
            run.did(parent == 0L ? "linux opens " + id : "dialog " + id + " over " + parent);
            windows.put(id, parent);
            drawn.add(id);
            mCallback.onWindowCreated(id, "Firefox", "firefox", 1234,
                parent == 0L ? 0 : ILinuxWindows.WINDOW_CLASS_DIALOG << ILinuxWindows.WINDOW_CLASS_SHIFT, parent);
        }

        void close(long id) throws RemoteException {
            run.did("linux gone " + id);
            gone(id);
        }

        /** An app's window goes, its dialogs before it. */
        private void gone(long id) throws RemoteException {
            for (long over : new ArrayList<>(windows.keySet())) if (Long.valueOf(id).equals(windows.get(over))) gone(over);
            if (windows.remove(id) == null) return;
            full.remove(id);
            drawn.remove(id);
            if (focused == id) focused = 0L;
            mCallback.onWindowDestroyed(id);
        }

        void askFull(long id, boolean on) throws RemoteException {
            run.did(id + (on ? " asks for the screen" : " gives the screen back"));
            mCallback.onFullscreenRequest(id, on);
        }

        void askFront(long id) throws RemoteException {
            run.did(id + " asks for the front");
            mCallback.onActivationRequest(id);
        }

        /** Adds what an app was told that its pane says otherwise. */
        void differ(@NonNull String when, @NonNull List<String> red) {
            TilingPane front = run.desktop.stack().pane(run.desktop.stack().focusedPaneId());
            long keys = 0L;
            for (long id : windows.keySet()) {
                if (windows.get(id) != 0L) continue;
                TilingPane pane = run.desktop.stack().pane(run.desktop.paneOfLinux(id));
                if (pane == null) { red.add("\n" + when + ": " + id + " has no pane after " + run.done); continue; }
                if (pane == front) keys = id;
                if (full.contains(id) && !pane.isFullScreen())
                    red.add("\n" + when + ": " + id + " is told it has the screen after " + run.done);
                View frame = controller.paneFrame(id);
                boolean seen = frame != null && frame.isShown();
                if (seen != drawn.contains(id))
                    red.add("\n" + when + ": " + id + (seen ? " shows and is told not to draw" : " draws out of sight") + " after " + run.done);
            }
            long owner = focused == 0L ? 0L : windows.getOrDefault(focused, 0L) == 0L ? focused : windows.get(focused);
            if (run.desktop.focusedLinuxWindow() != keys)
                red.add("\n" + when + ": the desktop types into " + run.desktop.focusedLinuxWindow() + ", the focused pane's window is " + keys + " after " + run.done);
            for (String what : early) red.add("\n" + when + ": " + what + " after " + run.done);
            early.clear();
            TerminalPaneController.Window typed = run.host.panes.focusedHomeFloat();
            TerminalPaneController.Window shell = front == null || front.kind() != PaneKind.SHELL || run.view().frameOf(front.id()) == null
                ? null : run.host.panes.hostedFloatFor(HostedOwner.workspacePane(front.id()));
            boolean onWidget = typed == run.widget;
            if (onWidget && (!run.desktop.stack().current().isHome() || front != null))
                red.add("\n" + when + ": the widget has the keys beside pane " + (front == null ? "none" : front.id()) + " on "
                    + run.desktop.stack().current() + " after " + run.done);
            // Only a tap or a pane that takes the focus moves the keys from the widget.
            String last = run.done.isEmpty() ? "" : run.done.get(run.done.size() - 1);
            if (mWidgetHadKeys && !onWidget && front == null && run.desktop.stack().current().isHome() && !last.equals("tap beside"))
                red.add("\n" + when + ": the widget lost the keys after " + run.done);
            if (last.equals("tap the widget") && !onWidget) red.add("\n" + when + ": the widget was tapped and has no keys after " + run.done);
            mWidgetHadKeys = onWidget;
            if (!onWidget && typed != shell) red.add("\n" + when + ": the terminal with the keys is not the focused pane " + (front == null ? "none" : front.id() + " " + front.kind()) + " after " + run.done);
            if (owner != keys) red.add("\n" + when + ": the keys are with " + focused + ", the focused pane's window is " + keys + " after " + run.done);
        }

        @Nullable @Override public View take(long id) { return controller.takeIntoPane(id); }
        @Override public void release(long id) { controller.releasePane(id); }
        @Override public void focus(long id, boolean on) {
            // The keyboard is settled from in here: it must read the new owner already.
            if ((run.desktop.focusedLinuxWindow() == id) != on) early.add(id + (on ? " takes" : " gives up") + " the keys and the desktop says " + run.desktop.focusedLinuxWindow());
            controller.setPaneFocus(on ? id : 0L);
        }
        @Override public void askClose(long id) { controller.askClose(id); }
        @Override public boolean toggleKeyboard(long id) { return false; }
        @Override public void panesLaidOut() { controller.onTilesLaidOut(); }
    }

    private static final class PaneHost implements TerminalPaneController.Host {
        @Override public void configurePaneView(TerminalView view) { }
        @Override public void onActivePaneChanged() { }
    }

    private final class Host implements TilingDesktop.Host, HomeRow {
        final FrameLayout home = new FrameLayout(mActivity);
        TerminalPaneController panes;
        boolean ready;
        boolean motion;
        final Map<String, TerminalSession> live = new HashMap<>();
        private final LinuxAppContent mLinux;
        private final Content mDisplay = new Content();

        Host(@NonNull Apps apps) { mLinux = new LinuxAppContent(apps); }

        @Nullable @Override public TerminalPaneController panes() { return panes; }
        @Override public boolean shellsReady() { return ready; }
        @Nullable @Override public TerminalSession liveShell(@NonNull String handle) { return live.get(handle); }
        @Nullable @Override public TerminalSession createShell(@Nullable String cwd, boolean welcome) {
            TerminalSession shell = new TerminalSession("/bin/sh", "/", new String[0], new String[0], 2000, null);
            shell.setSizeUpdateObserverForTests((columns, rows, cellWidth, cellHeight) -> true);
            live.put(shell.mHandle, shell);
            return shell;
        }
        @Override public void killShell(@NonNull TerminalSession shell) { live.remove(shell.mHandle); }
        @Override public void confirmClose(@NonNull TerminalSession shell, @Nullable Rect over, @NonNull Runnable close) { close.run(); }
        @Override public boolean reducedMotion() { return !motion; }
        @NonNull @Override public HomeRow homeRow() { return this; }
        @Override public ViewGroup homeFloatLayer() { return home; }
        @NonNull @Override public List<Integer> homePageIds() { return java.util.Arrays.asList(0, 1); }
        @Nullable @Override public TilingPaneContent content(@NonNull PaneKind kind) {
            return kind == PaneKind.LINUX_APP ? mLinux : kind == PaneKind.DISPLAY ? mDisplay : null;
        }
    }

    private final class Content implements TilingPaneContent {
        private final Map<Long, View> mViews = new HashMap<>();

        @Override public boolean attach(long paneId, long contentId, @NonNull ViewGroup frame) {
            View view = mViews.computeIfAbsent(contentId, id -> new View(mActivity));
            TilingPaneContent.place(view, frame);
            return true;
        }
        @Override public void park(long paneId, long contentId) { TilingPaneContent.unplace(mViews.get(contentId)); }
        @Override public void focus(long paneId, long contentId, boolean on) { }
        @Override public boolean close(long paneId, long contentId) { return contentId == 0L; }
    }
}
