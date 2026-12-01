package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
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
import com.termux.app.tiling.WindowSpec;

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
 * The navigator as a map of the launcher (#495): Home's row reads Assistant, Home, 2; the
 * Assistant is a page of Home, not a place above it; the current Workspace's row shows its windows
 * with the showing one lit; taps, flicks and holds go where the map says; dismissing changes
 * nothing.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class SwitcherNavigatorTest {

    private final List<String> calls = new ArrayList<>();
    private final TilingStack stack = TilingStack.empty(2);
    private Switcher switcher;
    private Activity activity;
    private View bar;
    private boolean aiOn = true;
    private boolean aiFront;
    private long first;
    private long second;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        bar = new View(activity);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 60);
        params.topMargin = 700;
        root.addView(bar, params);
        first = stack.openIn(Place.workspace(1), WindowSpec.shell("/a"), false);
        second = stack.openIn(Place.workspace(1), WindowSpec.shell("/b"), false);
        stack.openIn(Place.workspace(2), WindowSpec.shell("/c"), false);
        switcher = new Switcher(activity, new Switcher.Host() {
            @NonNull @Override public TilingStack stack() { return stack; }
            @Override public boolean goTo(@NonNull Place place) { calls.add("go " + place); return true; }
            @Override public boolean focusWindow(long windowId) { calls.add("focus " + windowId); return true; }
            @Override public int accent() { return 0xFF00FF00; }
            @Nullable @Override public Drawable appIcon(@NonNull String appId) { return null; }
            @Override public boolean aiPageOn() { return aiOn; }
            @Override public boolean aiPageFront() { return aiFront; }
            @Override public boolean goToAiPage() { calls.add("ai"); return true; }
        });
        idle();
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Nullable
    private SwitcherView view() {
        ViewGroup content = activity.findViewById(android.R.id.content);
        for (int i = 0; i < content.getChildCount(); i++) {
            if (content.getChildAt(i) instanceof SwitcherView) return (SwitcherView) content.getChildAt(i);
        }
        return null;
    }

    private SwitcherMap.Layout openHeld() {
        switcher.openHeld(bar, false);
        idle();
        SwitcherView view = view();
        assertNotNull("the map is on screen", view);
        assertNotNull(view.layout());
        return view.layout();
    }

    private void tap(float x, float y) {
        SwitcherView view = view();
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent up = MotionEvent.obtain(now, now + 50, MotionEvent.ACTION_UP, x, y, 0);
        view.dispatchTouchEvent(down);
        view.dispatchTouchEvent(up);
        down.recycle();
        up.recycle();
        idle();
    }

    @Test public void homesRowReadsAssistantHomeThen2AndTheAssistantIsNoPlace() {
        SwitcherMap.Layout layout = openHeld();
        assertEquals("Home, Workspaces 1 and 2, New: no place for the Assistant", 4,
            layout.firstPlace + layout.places.length);
        SwitcherMap.Box home = layout.pill(0);
        SwitcherMap.Tile ai = layout.tile(0, 0);
        SwitcherMap.Tile two = layout.tile(0, 2);
        assertNotNull(ai);
        assertNotNull(two);
        assertTrue("the Assistant left of Home", ai.box.right < home.left);
        assertTrue("Home 2 right of Home", two.box.left > home.right);
    }

    @Test public void theCurrentWorkspacesRowShowsItsWindowsWithThePickOnTheShowingOne() {
        stack.goTo(Place.workspace(1));
        stack.focusWindow(second);
        SwitcherMap.Layout layout = openHeld();
        assertEquals("Workspace 1 is picked", 1, view().pick()[0]);
        assertEquals("on its showing window", 1, view().pick()[1]);
        assertNotNull(layout.tile(1, 0));
        assertNotNull(layout.tile(1, 1));
        for (SwitcherMap.Tile tile : layout.tiles) assertTrue("no other Workspace's windows", tile.place <= 1);
    }

    @Test public void aTapOnTheAssistantGoesToTheAiPage() {
        SwitcherMap.Tile ai = openHeld().tile(0, 0);
        tap(ai.box.centerX(), ai.box.centerY());
        assertEquals(Collections.singletonList("ai"), calls);
        assertFalse(switcher.isOpen());
    }

    @Test public void aTapOnHome2GoesToThatPageAndOnHomeToHome1() {
        SwitcherMap.Tile two = openHeld().tile(0, 2);
        tap(two.box.centerX(), two.box.centerY());
        SwitcherMap.Box home = openHeld().pill(0);
        tap(home.centerX(), home.centerY());
        assertEquals(java.util.Arrays.asList("go " + Place.home(1), "go " + Place.home(0)), calls);
    }

    @Test public void aTapOnAWindowTileFocusesIt() {
        stack.goTo(Place.workspace(1));
        SwitcherMap.Tile tile = openHeld().tile(1, 0);
        tap(tile.box.centerX(), tile.box.centerY());
        assertEquals(Collections.singletonList("focus " + first), calls);
    }

    @Test public void dismissingChangesNothingAndEndsNoSession() {
        int workspaces = stack.workspaceCount();
        openHeld();
        tap(2f, 2f);
        assertFalse(switcher.isOpen());
        openHeld();
        assertTrue(switcher.onBack());
        assertFalse(switcher.isOpen());
        assertTrue(calls.toString(), calls.isEmpty());
        assertNotNull("every window is still there", stack.window(first));
        assertNotNull(stack.window(second));
        assertEquals(workspaces, stack.workspaceCount());
    }

    @Test public void theJoystickStepsLeftFromHome1ToTheAssistant() {
        switcher.raiseJoystick(bar, false, 300f, 730f);
        switcher.joystick(JoystickSteps.Dir.LEFT);
        assertEquals("the Assistant stop of Home's row", 0, view().pick()[1]);
        switcher.release();
        assertEquals(Collections.singletonList("ai"), calls);
    }

    @Test public void upFromHomeIsTheTopEdgeEvenWithTheAssistantOn() {
        switcher.raiseJoystick(bar, false, 300f, 730f);
        switcher.joystick(JoystickSteps.Dir.UP);
        assertEquals(0, view().pick()[0]);
        switcher.release();
        assertTrue(calls.toString(), calls.isEmpty());
    }

    @Test public void fromTheAiPageTheMapOpensOnHomeWithTheAssistantPicked() {
        aiFront = true;
        switcher.raiseJoystick(bar, false, 300f, 730f);
        assertEquals(0, view().pick()[0]);
        assertEquals(0, view().pick()[1]);
        switcher.joystick(JoystickSteps.Dir.RIGHT);
        switcher.release();
        assertEquals(Collections.singletonList("go " + Place.home(0)), calls);
    }

    @Test public void aFlickUpFromHomeChangesNothingAndLeftGoesToTheAssistant() {
        switcher.flick(bar, false, JoystickSteps.Dir.UP, 300f, 730f);
        assertTrue(calls.toString(), calls.isEmpty());
        switcher.flick(bar, false, JoystickSteps.Dir.LEFT, 300f, 730f);
        assertEquals(Collections.singletonList("ai"), calls);
    }

    @Test public void aFlickRightOnHomeGoesToHome2() {
        switcher.flick(bar, false, JoystickSteps.Dir.RIGHT, 300f, 730f);
        assertEquals(Collections.singletonList("go " + Place.home(1)), calls);
    }

    @Test public void aCarriedWindowLetGoOnHome2FloatsThere() {
        stack.goTo(Place.workspace(1));
        switcher.raiseToCarry(bar, false, 200f, 690f, first);
        switcher.track(200f, 690f - SwitcherGesture.STEP_DP * 1.2f);
        assertEquals("Home picked", 0, view().pick()[0]);
        switcher.track(200f + SwitcherGesture.STEP_DP * 1.2f, 690f - SwitcherGesture.STEP_DP * 1.2f);
        Switcher.Drop drop = switcher.drop(200f, 400f);
        assertNotNull(drop);
        assertEquals(Place.home(1), drop.place);
        assertEquals(TilingStack.NO_WINDOW, drop.before);
    }

    @Test public void aCarriedWindowLetGoOnTheAssistantGoesNowhere() {
        stack.goTo(Place.workspace(1));
        switcher.raiseToCarry(bar, false, 200f, 690f, first);
        switcher.track(200f, 690f - SwitcherGesture.STEP_DP * 1.2f);
        switcher.track(200f - SwitcherGesture.STEP_DP * 1.2f, 690f - SwitcherGesture.STEP_DP * 1.2f);
        assertEquals(0, view().pick()[1]);
        assertNull(switcher.drop(200f, 400f));
    }
}
