package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Build;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.TerminalPaneController;
import com.termux.app.tiling.KeyboardFold;
import com.termux.app.tiling.PaneKind;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingDesktopStore;
import com.termux.app.tiling.TilingInput;
import com.termux.app.tiling.TilingPane;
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
 * view knows nothing the model does not, and laying out once more changes nothing.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "xhdpi")
public class DesktopMixTest {

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private static final int RUNS = 12;
    private static final int STEPS = 25;
    private static final boolean MOTION = true;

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
        for (int seed = 0; seed < RUNS; seed++) {
            Run run = new Run(seed);
            for (int i = 0; i < STEPS; i++) {
                run.step();
                run.settle();
                Shown lived = run.shown();
                run.desktop.onRoomChanged();
                run.settle();
                Shown again = run.shown();
                lived.differs(again, "seed " + seed + ", laid out once more", run.done, red);
                run.view().keepPages(Collections.<Integer>emptySet());
                run.desktop.onRoomChanged();
                run.settle();
                again.differs(run.shown(), "seed " + seed + ", made anew", run.done, red);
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
        long nextLinux = 70;
        final List<Long> linux = new ArrayList<>();
        boolean fold, bottom, off, single = true, alone;

        Run(int seed) throws Exception {
            this.seed = seed;
            random = new Random(seed);
            TilingDesktop.forgetProcessCopy();
            host = new Host();
            host.motion = MOTION;
            ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class, "setDurationScale",
                ReflectionHelpers.ClassParameter.from(float.class, host.motion ? 1f : 0f));
            android.provider.Settings.Global.putFloat(mActivity.getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, host.motion ? 1f : 0f);
            host.panes = new TerminalPaneController(new PaneHost(), new FrameLayout(mActivity), LayoutInflater.from(mActivity));
            desktop = new TilingDesktop(mActivity, host, new TilingDesktopStore(new File(folder.newFolder(), "tiling.json")), true, Runnable::run);
            mStarted.add(desktop);
            mRoot.addView(desktop.view(), new FrameLayout.LayoutParams(1000, 2000));
            settle();
            host.ready = true;
            desktop.setKeyboardUp(() -> up);
            desktop.onServiceConnected();
            desktop.onShellsReady();
            settle();
            look();
            if (random.nextInt(3) == 0) desktop.setStackAxis(com.termux.app.tiling.StackAxis.BESIDE);
            if (random.nextBoolean()) desktop.setTitleLineBand(new Rect(0, 60, 1000, 100), 0f, false);
            desktop.run(TilingInput.Command.DOWN);
            settle();
        }

        TilingDesktopView view() { return (TilingDesktopView) desktop.view(); }

        void end() {
            desktop.onDestroy();
            mStarted.remove(desktop);
            mRoot.removeView(desktop.view());
        }

        void settle() {
            for (int i = 0; i < 3; i++) Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700));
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
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            desktop.onRoomChanged();
        }

        List<Long> ids() {
            List<Long> ids = new ArrayList<>();
            for (int n = 1; n <= desktop.stack().workspaceCount(); n++) for (TilingPane p : desktop.stack().workspace(n).panes()) ids.add(p.id());
            return ids;
        }

        void step() {
            List<Long> ids = ids();
            long id = ids.isEmpty() ? -1 : ids.get(random.nextInt(ids.size()));
            long other = ids.isEmpty() ? -1 : ids.get(random.nextInt(ids.size()));
            int count = desktop.stack().workspaceCount();
            int pick = ids.size() < 2 ? 0 : random.nextInt(34);
            if (ids.size() > 8 && pick <= 3) pick = 5;
            switch (pick) {
                case 0: case 1: run(TilingInput.Command.NEW_PANE); break;
                case 2: run(TilingInput.Command.NEW_WINDOW); break;
                case 3:
                    if (random.nextBoolean()) { run(TilingInput.Command.SPLIT_OTHER); break; }
                    linux.add(nextLinux);
                    did("linux opens " + nextLinux);
                    desktop.linuxWindowOpened(nextLinux++, "firefox", "Firefox", false);
                    break;
                case 4: run(TilingInput.Command.FLOAT); break;
                case 5:
                    if (!linux.isEmpty() && random.nextBoolean()) {
                        long gone = linux.remove(random.nextInt(linux.size()));
                        did("linux gone " + gone);
                        desktop.linuxWindowGone(gone);
                    } else run(TilingInput.Command.CLOSE);
                    break;
                case 6: run(TilingInput.Command.PIN); break;
                case 7: case 8: run(TilingInput.Command.TOGGLE_FULLSCREEN); break;
                case 9: case 10: run(TilingInput.Command.MAXIMISE); break;
                case 11: did("minimise " + id); desktop.setPaneMinimised(id, true); break;
                case 12: did("show " + id); desktop.setPaneMinimised(id, false); break;
                case 13: case 14: did("focus " + id); desktop.focusPane(id); break;
                case 15: { int n = 1 + random.nextInt(count); did("send " + id + " to " + n); desktop.movePane(id, Place.workspace(n)); break; }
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
                default: {
                    TilingInput.Command[] all = TilingInput.Command.values();
                    TilingInput.Command c = all[random.nextInt(all.length)];
                    if (c == TilingInput.Command.CLOSE) c = TilingInput.Command.LEFT;
                    run(c);
                }
            }
        }

        void run(TilingInput.Command c) { did(c.name()); desktop.run(c); }
        void did(String what) { done.add(what); }

        // ---- what shows ----

        Shown shown() {
            Shown shown = new Shown();
            TilingDesktopView view = view();
            shown.width = view.getWidth();
            shown.views.put("front", desktop.stack().current() + " at " + view.position() + ", visible " + view.getVisibility());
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
            // Where the text stands in its pane is the pane controller's.
            if (view instanceof TerminalView) return;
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

    private static final class PaneHost implements TerminalPaneController.Host {
        @Override public void configurePaneView(TerminalView view) { }
        @Override public void onActivePaneChanged() { }
    }

    private final class Host implements TilingDesktop.Host {
        TerminalPaneController panes;
        boolean ready;
        boolean motion;
        final Map<String, TerminalSession> live = new HashMap<>();
        private final Content mLinux = new Content();
        private final Content mDisplay = new Content();

        @Nullable @Override public TerminalPaneController panes() { return panes; }
        @Override public boolean shellsReady() { return ready; }
        @Nullable @Override public TerminalSession liveShell(@NonNull String handle) { return live.get(handle); }
        @Nullable @Override public TerminalSession createShell(@Nullable String cwd, boolean welcome) {
            TerminalSession shell = new TerminalSession("/bin/sh", "/", new String[0], new String[0], 2000, null) {
                // A shell that never runs has a folder only once its pane is laid out; its title is not what is compared.
                @Override public String getCwd() { return "/"; }
            };
            shell.setSizeUpdateObserverForTests((columns, rows, cellWidth, cellHeight) -> true);
            live.put(shell.mHandle, shell);
            return shell;
        }
        @Override public void killShell(@NonNull TerminalSession shell) { live.remove(shell.mHandle); }
        @Override public void confirmClose(@NonNull TerminalSession shell, @Nullable Rect over, @NonNull Runnable close) { close.run(); }
        @Override public boolean reducedMotion() { return !motion; }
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
