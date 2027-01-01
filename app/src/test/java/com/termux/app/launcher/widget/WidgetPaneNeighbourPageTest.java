package com.termux.app.launcher.widget;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;


import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** The Home pager draws the page the finger is bringing in beside the one it is carrying away. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetPaneNeighbourPageTest {
    private final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
    private LauncherWidgetRepository repository;
    private WidgetPaneView pane;
    private WidgetPaneController controller;

    private void setUp() {
        activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        repository = WidgetTestFixtures.repository();
        WidgetTestFixtures.Platform platform = new WidgetTestFixtures.Platform(activity);
        LauncherWidgetHostController widgets =
            new LauncherWidgetHostController(activity, repository, platform);
        assertEquals(1, repository.addPage());
        assertTrue(repository.putRecord(active(20, 0)));
        assertTrue(repository.putRecord(active(21, 1)));
        platform.info.put(20, WidgetTestFixtures.info(false));
        platform.info.put(21, WidgetTestFixtures.info(false));
        pane = new WidgetPaneView(activity);
        activity.setContentView(pane);
        controller = new WidgetPaneController(pane, widgets, new WidgetPaneController.Host() {
            @Override public boolean reducedMotion() { return false; }
            @Override public boolean isWidgetSurfaceShowing() { return true; }
            @Override public void captureWidgetSurfaceOrigin() { }
            @Override public void restoreWidgetSurfaceOrigin() { }
        });
        controller.setCurrentPage(0);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static LauncherWidgetRecord active(int id, int page) {
        return new LauncherWidgetRecord(id, WidgetTestFixtures.PROVIDER, 0,
            LauncherWidgetRecord.State.ACTIVE, new WidgetCellRect(0, 0, 2, 2), page,
            new Bundle(), null);
    }

    private void touch(int action, long time, float x, float y) {
        MotionEvent event = MotionEvent.obtain(1000L, time, action, x, y, 0);
        pane.dispatchTouchEvent(event);
        event.recycle();
    }

    @Test public void theNextPageTravelsInWithTheDragAndIsTheGridAfterTheCommit() {
        setUp();
        int w = pane.getWidth();
        assertTrue(w > 0);
        float y = pane.getHeight() / 2f;
        float x0 = w * 7f / 8f;
        touch(MotionEvent.ACTION_DOWN, 1000L, x0, y);
        float drag = 0f;
        for (int i = 1; i <= 6; i++) {
            drag = -w * i / 12f;
            touch(MotionEvent.ACTION_MOVE, 1000L + i * 16L, x0 + drag, y + 1);
        }
        WidgetGridView layer = pane.neighbourGrid();
        assertNotNull("a drag toward page 2 draws page 2 beside page 1", layer);
        assertEquals(1, pane.neighbourPage());
        assertNotNull(layer.cellForId(21));
        assertNull(layer.cellForId(20));
        assertEquals("the neighbour stands one width to the side of the page",
            drag + w, layer.getTranslationX(), 1f);
        assertEquals(drag, pane.grid().getTranslationX(), 1f);
        View host = layer.cellForId(21).getChildAt(0);
        assertNotNull(host);

        // Further on the translation keeps following.
        touch(MotionEvent.ACTION_MOVE, 1200L, x0 - w * 0.6f, y + 1);
        assertEquals(-w * 0.6f + w, layer.getTranslationX(), 1f);

        // Let go past the commit: page 2 is the grid, with the very views the layer held.
        touch(MotionEvent.ACTION_UP, 1210L, x0 - w * 0.6f, y + 1);
        assertEquals(1, controller.currentPage());
        assertNotNull(pane.grid().cellForId(21));
        assertSame("the live widget view is moved, not made again", host,
            pane.grid().cellForId(21).getChildAt(0));
        WidgetGridView leaving = pane.neighbourGrid();
        assertNotNull("the page that leaves travels on beside it", leaving);
        assertEquals(0, pane.neighbourPage());
        assertNotNull(leaving.cellForId(20));
        assertNull("the new page is not also drawn on the layer", leaving.cellForId(21));
        float shift = pane.contentShiftFraction() * w;
        assertEquals(shift - w, leaving.getTranslationX(), 1f);
        assertEquals(shift, pane.grid().getTranslationX(), 1f);
    }

    @Test public void slideKeepsTheGridTheFloatsAndTheNeighbourInLockstepFromTheFirstMove() {
        setUp();
        Pinned pinned = new Pinned(activity);
        pane.setPagePinnedLayer(pinned);
        shadowOf(Looper.getMainLooper()).idle();
        int w = pane.getWidth();
        float y = pane.getHeight() / 2f;
        float x0 = w * 0.9f;
        touch(MotionEvent.ACTION_DOWN, 1000L, x0, y);
        float[] shares = {0.1f, 0.3f, 0.6f};
        long time = 1000L;
        for (float share : shares) {
            float drag = -w * share;
            time += 16L;
            touch(MotionEvent.ACTION_MOVE, time, x0 + drag, y + 1);
            WidgetGridView layer = pane.neighbourGrid();
            assertNotNull("a neighbour at " + share, layer);
            assertEquals("grid at " + share, pane.contentShiftFraction() * w,
                pane.grid().getTranslationX(), 1f);
            assertEquals("floats at " + share, pane.grid().getTranslationX(),
                pinned.getTranslationX(), 1f);
            assertEquals("neighbour at " + share, pane.grid().getTranslationX() + w,
                layer.getTranslationX(), 1f);
            assertTrue("the drag has moved the page at " + share,
                pane.grid().getTranslationX() < -1f);
        }
    }

    private static final class Pinned extends android.widget.FrameLayout
            implements WidgetPaneView.PagePinnedLayer {
        Pinned(Activity activity) { super(activity); }
        @Override public void onHomePageShown() { }
        @Override public boolean holdsPoint(float x, float y) { return false; }
        @Override public boolean yieldsSidewaysSwipe(float x, float y) { return true; }
    }

    @Test public void aPullAgainstTheEndHasNoNeighbour() {
        setUp();
        controller.setCurrentPage(1);
        shadowOf(Looper.getMainLooper()).idle();
        float y = pane.getHeight() / 2f;
        float x0 = pane.getWidth() * 3f / 4f;
        touch(MotionEvent.ACTION_DOWN, 1000L, x0, y);
        // Page 2 is the last: a drag to the left only resists, with no page beside it.
        for (int i = 1; i <= 4; i++) touch(MotionEvent.ACTION_MOVE, 1000L + i * 16L, x0 - i * 40f, y + 1);
        assertNull(pane.neighbourGrid());
    }

    /** A page's names and widgets are read where that page rests, also while it is still coming in. */
    @Test public void whatStandsOnAPageIsReadWhereThatPageRests() {
        setUp();
        com.termux.app.wall.WidgetPaneFrame frame = new com.termux.app.wall.WidgetPaneFrame(activity);
        ((android.view.ViewGroup) pane.getParent()).removeView(pane);
        frame.addView(pane);
        activity.setContentView(frame);
        com.termux.app.chrome.LookGlassStyle look =
            new com.termux.app.chrome.LookGlassStyle(activity, null, null);
        org.robolectric.util.ReflectionHelpers.setField(frame, "mGrid", pane);
        org.robolectric.util.ReflectionHelpers.setField(frame, "mStyle", answering(
            com.termux.app.terminal.PaneSurfaceStyle.class, "lookGlass", args -> look));
        org.robolectric.util.ReflectionHelpers.setField(frame, "mHost", answering(
            com.termux.app.wall.WidgetPaneFrame.Host.class, "acrossPx", args -> (int) args[0] * 135));
        shadowOf(Looper.getMainLooper()).idle();
        int w = pane.getWidth();
        float y = pane.getHeight() / 2f;
        float x0 = w * 7f / 8f;
        assertEquals(0, acrossOf(pane.grid().cellForId(20)));
        // A widget that is made for a page takes its colours as it comes in.
        java.util.List<Integer> cameIn = new java.util.ArrayList<>();
        android.view.ViewGroup.OnHierarchyChangeListener cells = onAdded(cell -> cameIn.add(acrossOf(cell)));
        pane.setOnHierarchyChangeListener(onAdded(layer -> ((android.view.ViewGroup) layer).setOnHierarchyChangeListener(cells)));
        touch(MotionEvent.ACTION_DOWN, 1000L, x0, y);
        for (int i = 1; i <= 8; i++) touch(MotionEvent.ACTION_MOVE, 1000L + i * 16L, x0 - w * i / 12f, y + 1);
        assertEquals("the page coming in", 135, acrossOf(pane.neighbourGrid().cellForId(21)));
        assertEquals("as its widget was made", java.util.Collections.singletonList(135), cameIn);
        assertEquals("the page still in front", 0, acrossOf(pane.grid().cellForId(20)));
        assertEquals("the hint is the page in front's", 0, acrossOf(pane.grid()));
        touch(MotionEvent.ACTION_UP, 1210L, x0 - w * 8f / 12f, y + 1);
        assertEquals(1, controller.currentPage());
        assertEquals("landed", 135, acrossOf(pane.grid().cellForId(21)));
        assertEquals("the page that left", 0, acrossOf(pane.neighbourGrid().cellForId(20)));
        assertEquals(135, frame.acrossPx(pane));
        // A page turned to without a swipe is made in front.
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
        cameIn.clear();
        pane.grid().setOnHierarchyChangeListener(cells);
        controller.setCurrentPage(0);
        assertEquals(java.util.Collections.singletonList(0), cameIn);
    }

    private static android.view.ViewGroup.OnHierarchyChangeListener onAdded(java.util.function.Consumer<View> then) {
        return new android.view.ViewGroup.OnHierarchyChangeListener() {
            @Override public void onChildViewAdded(View parent, View child) { then.accept(child); }
            @Override public void onChildViewRemoved(View parent, View child) { }
        };
    }

    private static int acrossOf(View view) {
        return HomeLabelInk.sourceFor(view).acrossPx();
    }

    private interface Answer { Object to(Object[] args); }

    @SuppressWarnings("unchecked")
    private static <T> T answering(Class<T> type, String name, Answer answer) {
        return (T) java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
            (proxy, method, args) -> method.getName().equals(name) ? answer.to(args)
                : org.robolectric.util.ReflectionHelpers.defaultValueForType(method.getReturnType().getName()));
    }

    /** The same spot on the screen is another part of the picture on another page. */
    @Test public void aNameIsReadAgainOnceItsPageRestsElsewhere() {
        View name = new View(activity);
        activity.setContentView(name);
        shadowOf(Looper.getMainLooper()).idle();
        int[] across = {0};
        int[] reads = {0};
        com.termux.app.chrome.WidgetInkSource source = answering(com.termux.app.chrome.WidgetInkSource.class,
            "acrossPx", args -> across[0]);
        com.termux.app.chrome.WidgetInkSource counting = (com.termux.app.chrome.WidgetInkSource)
            java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {com.termux.app.chrome.WidgetInkSource.class}, (proxy, method, args) -> {
                    if (method.getName().equals("wallpaperSample")) return 0xFF000000 | ++reads[0];
                    return method.invoke(source, args);
                });
        HomeLabelInk ink = new HomeLabelInk();
        assertEquals(0xFF000001, ink.wallpaperUnder(name, counting));
        assertEquals("kept", 0xFF000001, ink.wallpaperUnder(name, counting));
        across[0] = 135;
        assertEquals(0xFF000002, ink.wallpaperUnder(name, counting));
    }

    /**
     * After a turn the page that leaves is held aside in the second layer, shown or hidden, until
     * the layer lets its cells go: what Home's glass tells the glass service as off screen.
     */
    @Test public void aSwipeTurnLeavesTheLeavingPageHeldAside() {
        setUp();
        int w = pane.getWidth();
        float y = pane.getHeight() / 2f;
        float x0 = w * 7f / 8f;
        View first = pane.grid().cellForId(20);
        assertNotNull(first);
        assertTrue("nothing is aside at rest", !pane.heldAside(first));
        touch(MotionEvent.ACTION_DOWN, 1000L, x0, y);
        for (int i = 1; i <= 8; i++) touch(MotionEvent.ACTION_MOVE, 1000L + i * 16L, x0 - w * i / 12f, y + 1);
        View second = pane.neighbourGrid().cellForId(21);
        assertTrue("the page coming in is aside until the turn", pane.heldAside(second));
        touch(MotionEvent.ACTION_UP, 1210L, x0 - w * 8f / 12f, y + 1);
        assertEquals(1, controller.currentPage());
        assertTrue("the page that left", pane.heldAside(first));
        assertTrue("the page in front", !pane.heldAside(second));
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
        // The settle landed: the layer is hidden and still holds the page that left.
        assertNull(pane.neighbourGrid());
        WidgetGridView kept = pane.keptLayer();
        assertNotNull(kept);
        View keptCell = kept.cellForId(20);
        assertNotNull("the page that left keeps its widget in the hidden layer", keptCell);
        assertTrue("still aside once hidden", pane.heldAside(keptCell));
        assertTrue(!pane.heldAside(pane.grid().cellForId(21)));
    }
}
