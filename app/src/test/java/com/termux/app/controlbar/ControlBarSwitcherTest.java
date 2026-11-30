package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingWindow;
import com.termux.app.tiling.desktop.TilingDesktop;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Switcher by touch (Terl spec B; it replaced the Workspace list, #429): a finger sliding up on
 * the real bar opens the real Switcher in the window, and each way in has its way out. Driven through
 * the bar's view with motion events, as a finger is.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarSwitcherTest {

    /** The bar's top and height in the window: the real two-row bar, at the screen's bottom. */
    private int BAR_TOP;
    private int BAR_HEIGHT;

    private final List<String> calls = new ArrayList<>();
    private final List<Place> went = new ArrayList<>();
    private final boolean frontTakesKeyboard = false;
    private List<TilingWindow> windows = Collections.emptyList();
    private long focused = -1;
    private final TilingStack stack = TilingStack.firstStart(1, "/home");
    private ControlBar bar;
    private FrameLayout root;
    private long downTime;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new FrameLayout(activity);
        activity.setContentView(root);
        bar = new ControlBar(activity, new FakeHost(), new FakeDesktop());
        float density = activity.getResources().getDisplayMetrics().density;
        int screen = activity.getResources().getDisplayMetrics().heightPixels;
        BAR_HEIGHT = Math.round(ControlBarPlacement.WORKSPACE_HEIGHT_DP * density);
        // On Android's navigation and the bar's own margin, as ControlBarPlacement stands it.
        BAR_TOP = screen - Math.round((24 + ControlBarPlacement.DEFAULT_MARGIN_DP) * density) - BAR_HEIGHT;
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, BAR_HEIGHT);
        params.topMargin = BAR_TOP;
        root.addView(bar.view(), params);
        bar.attachSwitcher(activity, new Switcher.Host() {
            @NonNull @Override public TilingStack stack() { return stack; }
            @Override public boolean goTo(@NonNull Place place) { went.add(place); return true; }
            @Override public boolean focusWindow(long windowId) { calls.add("focus " + windowId); return true; }
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 0f; }
            @Override public int ink() { return 0xFFFFFFFF; }
            @Override public int accent() { return 0xFF00FF00; }
            @Nullable @Override public Drawable appIcon(@NonNull String appId) { return null; }
        });
        bar.attachAzRail(activity, new com.termux.app.azrail.AzRail.Host() {
            @NonNull @Override public List<com.termux.app.launcher.model.LauncherAppEntry> catalogue() {
                List<com.termux.app.launcher.model.LauncherAppEntry> apps = new ArrayList<>();
                for (String name : new String[] {"Alarm", "Browser", "Camera", "Files", "Maps"}) {
                    apps.add(new com.termux.app.launcher.model.LauncherAppEntry(
                        new com.termux.app.launcher.model.AppRef("com.example." + name.toLowerCase(), "Main"),
                        name, null));
                }
                return apps;
            }
            @Override public void open(@NonNull com.termux.app.launcher.model.LauncherAppEntry entry) {
                opened.add(entry.label);
            }
            @Nullable @Override public Drawable icon(@NonNull com.termux.app.launcher.model.LauncherAppEntry entry) { return null; }
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 0f; }
            @Override public int ink() { return 0xFFFFFFFF; }
            @Override public int accent() { return 0xFF00FF00; }
            @Override public void closeSearch() { calls.add("close search"); }
        });
        bar.onFrontChanged();
        idle();
    }

    private final List<String> opened = new ArrayList<>();

    @Nullable
    private View railView() {
        ViewGroup content = (ViewGroup) root.getParent();
        for (int i = 0; i < content.getChildCount(); i++) {
            if (content.getChildAt(i).getClass().getSimpleName().equals("AzRailView")) return content.getChildAt(i);
        }
        return null;
    }

    @Test public void pressingSearchAndSlidingUpRaisesTheAzRailNotTheList() {
        android.graphics.RectF search = ((ControlBarView) bar.view()).zoneBounds(ControlBarRows.Zone.SEARCH);
        float x = search.centerX();
        float y = BAR_TOP + search.centerY();
        touch(MotionEvent.ACTION_DOWN, x, y);
        for (float at = y - 12f; at > y - 200f; at -= 24f) touch(MotionEvent.ACTION_MOVE, x, at);

        assertTrue("the rail is in the window", railView() != null && railView().isShown());
        assertFalse(bar.isSwitcherOpen());
        assertTrue("search is put away for it", calls.contains("close search"));
        touch(MotionEvent.ACTION_UP, x, y - 200f);
    }

    /** Round 2: on a phone (420dpi, the two-row bar at the screen's bottom) Search + slide up raised nothing. */
    @Test @Config(qualifiers = "w411dp-h914dp-420dpi")
    public void onAPhonesBarPressingSearchAndSlidingUpRaisesTheAzRail() {
        pressingSearchAndSlidingUpRaisesTheAzRailNotTheList();
    }

    /** As adb's swipe: the press rests past the long-press time on Search, then slides up. */
    @Test @Config(qualifiers = "w411dp-h914dp-420dpi")
    public void onAPhonesBarAPressThatRestsOnSearchThenSlidesUpRaisesTheAzRail() {
        android.graphics.RectF search = ((ControlBarView) bar.view()).zoneBounds(ControlBarRows.Zone.SEARCH);
        float x = search.centerX();
        float y = BAR_TOP + search.centerY();
        touch(MotionEvent.ACTION_DOWN, x, y);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(800));
        for (float at = y - 12f; at > y - 400f; at -= 24f) touch(MotionEvent.ACTION_MOVE, x, at);

        assertTrue("the rail is in the window", railView() != null && railView().isShown());
        assertFalse(bar.isSwitcherOpen());
        touch(MotionEvent.ACTION_UP, x, y - 400f);
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** A finger event at window point ({@code x}, {@code y}), sent through the window's views. */
    private void touch(int action, float x, float y) {
        if (action == MotionEvent.ACTION_DOWN) downTime = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0);
        // The window's content frame: it holds the bar's parent and the SHEETS layer the card joins.
        ViewGroup content = (ViewGroup) root.getParent();
        int[] at = new int[2];
        content.getLocationOnScreen(at);
        assertEquals("the window's views start at the screen's corner", 0, at[0] + at[1]);
        content.dispatchTouchEvent(event);
        event.recycle();
        idle();
    }

    /** Slides a finger from the bar's free room straight up to {@code toY}, in steps, as adb's swipe does. */
    private void slideUpTo(float toY) {
        float x = 200f;
        float y = BAR_TOP + 20f;
        touch(MotionEvent.ACTION_DOWN, x, y);
        for (float at = y - 12f; at > toY; at -= 24f) touch(MotionEvent.ACTION_MOVE, x, at);
        touch(MotionEvent.ACTION_MOVE, x, toY);
    }

    @Nullable
    private SwitcherView switcherView() {
        ViewGroup content = (ViewGroup) root.getParent();
        for (int i = 0; i < content.getChildCount(); i++) {
            if (content.getChildAt(i) instanceof SwitcherView) return (SwitcherView) content.getChildAt(i);
        }
        for (int i = 0; i < root.getChildCount(); i++) {
            if (root.getChildAt(i) instanceof SwitcherView) return (SwitcherView) root.getChildAt(i);
        }
        return null;
    }

    /** Developer decision 11-29: the bar-wide slide up no longer opens the Switcher. */
    @Test public void aSlideUpOnTheBarOpensNothing() {
        slideUpTo(BAR_TOP - 60f);
        assertFalse(bar.isSwitcherOpen());
        touch(MotionEvent.ACTION_UP, 200f, BAR_TOP - 60f);
        assertTrue(went.isEmpty());
    }

    /** The four-arrow button's centre in the window. */
    private float[] nav() {
        android.graphics.RectF cell = ((ControlBarView) bar.view()).zoneBounds(ControlBarRows.Zone.NAVIGATION);
        assertFalse("the bar shows the four-arrow button", cell.isEmpty());
        return new float[] {cell.centerX(), BAR_TOP + cell.centerY()};
    }

    private void holdNav(float[] at) {
        touch(MotionEvent.ACTION_DOWN, at[0], at[1]);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ThumbGesture.HOLD_MS + 20));
    }

    @Test public void holdingTheFourArrowButtonBringsUpThePillsAndLiftingWithoutAStepGoesNowhere() {
        float[] at = nav();
        holdNav(at);
        assertTrue(bar.isSwitcherOpen());
        assertTrue("the pills are on screen", switcherView() != null && switcherView().isShown());
        touch(MotionEvent.ACTION_UP, at[0], at[1]);

        assertFalse(bar.isSwitcherOpen());
        assertTrue(went.isEmpty());
        assertFalse(calls.toString(), calls.stream().anyMatch(c -> c.startsWith("focus ")));
    }

    /** Home is picked (the stack starts there); a nudge down picks Workspace 1, and lifting goes to its window. */
    @Test public void aNudgeDownThenLiftGoesToThePlaceBelow() {
        float[] at = nav();
        holdNav(at);
        touch(MotionEvent.ACTION_MOVE, at[0], at[1] + 30f);
        assertEquals("place 1 picked", 1, switcherView().pick()[0]);
        touch(MotionEvent.ACTION_UP, at[0], at[1] + 30f);

        assertFalse(bar.isSwitcherOpen());
        assertTrue(calls.toString(), calls.stream().anyMatch(c -> c.startsWith("focus ")));
    }

    @Test public void backCancelsWithNoChange() {
        float[] at = nav();
        holdNav(at);
        touch(MotionEvent.ACTION_MOVE, at[0], at[1] + 30f);
        assertTrue(bar.closeSwitcher());
        touch(MotionEvent.ACTION_UP, at[0], at[1] + 30f);

        assertFalse(bar.isSwitcherOpen());
        assertTrue(went.isEmpty());
        assertFalse(calls.toString(), calls.stream().anyMatch(c -> c.startsWith("focus ")));
    }

    @Test public void aCancelledFingerClosesIt() {
        float[] at = nav();
        holdNav(at);
        touch(MotionEvent.ACTION_CANCEL, at[0], at[1]);

        assertFalse(bar.isSwitcherOpen());
        assertTrue(went.isEmpty());
    }

    /** A quick flick down goes to the place below at once: no pills, only a passing hint. */
    @Test public void aQuickFlickDownGoesToThePlaceBelowAtOnce() {
        float[] at = nav();
        touch(MotionEvent.ACTION_DOWN, at[0], at[1]);
        touch(MotionEvent.ACTION_MOVE, at[0], at[1] + 20f);
        touch(MotionEvent.ACTION_UP, at[0], at[1] + 40f);

        assertFalse(bar.isSwitcherOpen());
        assertEquals(Collections.singletonList(Place.workspace(1)), went);
    }

    /** A flick up from Home, the top place, stops at the edge: nothing changes. */
    @Test public void aFlickPastTheTopChangesNothing() {
        float[] at = nav();
        touch(MotionEvent.ACTION_DOWN, at[0], at[1]);
        touch(MotionEvent.ACTION_UP, at[0], at[1] - 40f);

        assertTrue(went.isEmpty());
        assertFalse(bar.isSwitcherOpen());
    }

    /** The Workspace chip's centre in the window. */
    private float[] chip() {
        android.graphics.RectF badge = ((ControlBarView) bar.view()).zoneBounds(ControlBarRows.Zone.PLACE);
        return new float[] {badge.centerX(), BAR_TOP + badge.centerY()};
    }

    /** Round 3: a tap on the Workspace chip opens the Switcher, which stays for a tap; Back puts it away. */
    @Test public void aTapOnTheWorkspaceChipOpensItHeldAndBackClosesIt() {
        float[] at = chip();
        touch(MotionEvent.ACTION_DOWN, at[0], at[1]);
        touch(MotionEvent.ACTION_UP, at[0], at[1]);

        assertTrue(bar.isSwitcherOpen());
        assertTrue(went.isEmpty());
        assertTrue(bar.closeSwitcher());
        assertFalse(bar.isSwitcherOpen());
        assertFalse("nothing to close twice", bar.closeSwitcher());
    }

    /** A swipe up from the chip opens nothing now: only its tap opens the Switcher. */
    @Test public void aSwipeUpFromTheChipOpensNothing() {
        float[] at = chip();
        touch(MotionEvent.ACTION_DOWN, at[0], at[1]);
        touch(MotionEvent.ACTION_MOVE, at[0], at[1] - 30f);
        touch(MotionEvent.ACTION_MOVE, at[0], at[1] - 120f);
        touch(MotionEvent.ACTION_UP, at[0], at[1] - 120f);

        assertFalse(bar.isSwitcherOpen());
        assertTrue(went.isEmpty());
    }

    private final class FakeDesktop implements ControlBar.Desktop {
        @Override public void setFrontListener(@Nullable TilingDesktop.FrontListener listener) { }
        @NonNull @Override public Place front() { return Place.workspace(1); }
        @NonNull @Override public List<TilingWindow> frontWindows() { return windows; }
        @Nullable @Override public TilingWindow frontMainWindow() { return null; }
        @Override public long frontFocusedWindowId() { return focused; }
        @NonNull @Override public ControlBar.WindowActions windowActions() { return new FakeActions(); }
        @Override public boolean focusWindow(long windowId) { calls.add("focus " + windowId); return true; }
        @Override public void split() { calls.add("split"); }
        @Override public void newTerminal() { calls.add("new terminal"); }
        @Override public boolean toggleFrontKeyboard() { calls.add("desktop keyboard"); return frontTakesKeyboard; }
        @Override public boolean toggleFrontMouseMode() { calls.add("desktop mouse"); return true; }
        @Override public boolean frontFullScreen() { return false; }
        @Override public boolean setFrontFullScreen(boolean fullScreen) { return false; }

        @Override public void saveFront() { calls.add("save"); }
    }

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
        @Override public boolean joinTab(long windowId, long targetId) { calls.add("tab " + windowId + " " + targetId); return true; }
        @Override public boolean stack(long windowId, long targetId) { calls.add("stack " + windowId + " " + targetId); return true; }
        @Override public boolean separate(long windowId) { calls.add("separate " + windowId); return true; }
        @Override public void close(long windowId) { calls.add("close " + windowId); }
        @Override public void editLook(long windowId) { calls.add("editLook " + windowId); }
        @Override public boolean reorder(long windowId, long targetId) {
            calls.add("reorder " + windowId + " " + targetId);
            return true;
        }
    }

    private final class FakeHost implements ControlBar.Host {
        @Override public int homePageCount() { return 1; }
        @Override public int homePageInFront() { return 0; }
        @Override public void showHomePage(int page) { calls.add("home " + page); }
        @NonNull @Override public List<ControlBarView.PinnedApp> pinnedApps() { return Collections.emptyList(); }
        @Override public void openPinnedApp(int index) { calls.add("app " + index); }
        @Override public void holdPinnedApp(int index, @NonNull View anchor) { calls.add("hold " + index); }
        @Override public void toggleKeyboard() { calls.add("host keyboard"); }
        @Override public void openSearch() { calls.add("search"); }
        @Override public void openDrawer() { calls.add("drawer"); }
        @Override public boolean drawerToolShown() { return false; }
        @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
        @Override public float cornerRadiusPx() { return 0f; }
        @Override public int ink() { return 0xFFFFFFFF; }
        @Override public int accent() { return 0xFF00FF00; }
        @Override public void openOverview() { calls.add("overview"); }
    }
}
