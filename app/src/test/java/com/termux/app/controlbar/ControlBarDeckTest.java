package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

import com.termux.app.tiling.PaneKind;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Home's App deck: its pages, their swipe among the bar's gestures, and what TalkBack hears. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarDeckTest {

    private static final int WIDTH = 360;
    private static final int HEIGHT = 120;
    private final List<String> heard = new ArrayList<>();
    private ControlBarView view;
    private long t;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { heard.add("mark " + index); }
            @Override public void onTool(@NonNull ControlBarTool tool) { heard.add("tool " + tool); }
            @Override public void onPinnedApp(int index) { heard.add("app " + index); }
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) {
                heard.add("held " + index);
            }
            @Override public void onBarHeld() { heard.add("bar held"); }
            @Override public void onThumbFlick(@NonNull JoystickSteps.Dir dir, float centerRawX, float centerRawY) {
                heard.add("flick " + dir);
            }
        });
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < 12; i++) apps.add(new ControlBarView.PinnedApp(null, "App " + i, "app" + i));
        view.setPinnedApps(apps);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.setOverviewTapEnabled(true);
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
        t = SystemClock.uptimeMillis();
    }

    private AppDeckLayout.Geometry deck() {
        return view.deckGeometry();
    }

    private float iconX(int slot) {
        return deck().slotLeft(slot) + deck().targetPx / 2f;
    }

    private void touch(int action, float x, float y, long at) {
        view.onTouchEvent(MotionEvent.obtain(t, t + at, action, x, y, 0));
    }

    private void swipe(float fromX, float toX, float y) {
        touch(MotionEvent.ACTION_DOWN, fromX, y, 0);
        float step = (toX - fromX) / 6f;
        for (int i = 1; i <= 6; i++) touch(MotionEvent.ACTION_MOVE, fromX + step * i, y, 20L * i);
        touch(MotionEvent.ACTION_UP, toX, y, 140L);
    }

    private void tap(float x, float y) {
        touch(MotionEvent.ACTION_DOWN, x, y, 0);
        touch(MotionEvent.ACTION_UP, x, y, 50L);
    }

    @Test public void twelvePinnedAppsFlowOntoTwoPagesOfSixAtThreeSixtyDp() {
        assertTrue(view.deckShown());
        assertEquals(6, deck().perPage);
        assertEquals(2, view.appPageCount());
        assertEquals(0, view.appPage());
    }

    @Test public void aSidewaysSwipeOnTheDeckFlipsAppPagesAndATapLaunchesThatPagesApp() {
        float y = deck().iconCentreY;
        swipe(iconX(3), iconX(0), y);
        assertEquals(1, view.appPage());
        assertTrue("a swipe is no tap", heard.isEmpty());
        tap(iconX(0), y);
        assertEquals(Arrays.asList("app 6"), heard);
        swipe(iconX(0), iconX(3), y);
        assertEquals(0, view.appPage());
    }

    /**
     * Developer, 12-11: with "Swipe on the Dock to move" on, the empty room after the last pin
     * moves between places, but on a deck of pages a sideways flick there, however fast, is still
     * the deck's page flip; up from it moves.
     */
    @Test public void aFastSidewaysFlickInTheDecksEmptyRoomFlipsPages() {
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < 8; i++) apps.add(new ControlBarView.PinnedApp(null, "App " + i, "app" + i));
        view.setPinnedApps(apps);
        view.setSwipeNavigates(true);
        view.layout(0, 0, WIDTH, HEIGHT);
        float y = deck().iconCentreY;
        swipe(iconX(3), iconX(0), y);
        assertEquals(1, view.appPage());
        // Page two holds two apps: slot 4 is empty room.
        float room = iconX(4);
        // A fast flick: its first move is already past where a swipe between places fires.
        touch(MotionEvent.ACTION_DOWN, room, y, 0);
        touch(MotionEvent.ACTION_MOVE, room + 60f, y, 8L);
        touch(MotionEvent.ACTION_MOVE, room + 120f, y, 16L);
        touch(MotionEvent.ACTION_MOVE, room + 180f, y, 24L);
        touch(MotionEvent.ACTION_UP, room + 180f, y, 32L);
        assertEquals("flipped back, not moved", 0, view.appPage());
        assertTrue(heard.toString(), heard.isEmpty());
        swipe(iconX(3), iconX(0), y);
        touch(MotionEvent.ACTION_DOWN, room, y, 0);
        touch(MotionEvent.ACTION_MOVE, room, y - 160f, 16L);
        touch(MotionEvent.ACTION_UP, room, y - 160f, 32L);
        // A swipe up follows the finger: the place below comes.
        assertEquals(Arrays.asList("flick DOWN"), heard);
    }

    @Test public void aSwipeOffTheDeckLeavesTheAppPage() {
        // From the tools pill's Search across the deck: it began off the deck.
        android.graphics.RectF search = view.zoneBounds(ControlBarRows.Zone.SEARCH);
        swipe(search.centerX(), search.centerX() - 120f, search.centerY());
        assertEquals(0, view.appPage());
        assertTrue(heard.isEmpty());
    }

    /** Developer decision 11-29: a slide up raises nothing (the Switcher lives on the four-arrow button), nor flips pages. */
    @Test public void aSlideUpFromTheDeckRaisesNothing() {
        float y = deck().iconCentreY;
        touch(MotionEvent.ACTION_DOWN, iconX(1), y, 0);
        touch(MotionEvent.ACTION_MOVE, iconX(1), y - 40f, 40L);
        assertTrue(heard.isEmpty());
        assertEquals(0, view.appPage());
    }

    @Test public void aPressedIconSinksAndComesBack() {
        float y = deck().iconCentreY;
        touch(MotionEvent.ACTION_DOWN, iconX(2), y, 0);
        assertEquals(AppDeckLayout.PRESS_SCALE, view.pressScale(), 1e-3f);
        touch(MotionEvent.ACTION_UP, iconX(2), y, 50L);
        assertEquals(1f, view.pressScale(), 1e-3f);
        assertEquals(Arrays.asList("app 2"), heard);
    }

    @Test public void theDeckIsSpokenByItsPageAndScrolledByTalkBack() {
        assertEquals("App page 1 of 2", view.labelOf(ControlBarView.DECK_NODE).toString());
        AccessibilityNodeInfoCompat node = AccessibilityNodeInfoCompat.obtain();
        view.populateMarkNodeForTest(ControlBarView.DECK_NODE, node);
        assertTrue(node.isScrollable());
        assertFalse(node.isClickable());
        assertTrue(view.performMarkActionForTest(ControlBarView.DECK_NODE,
            AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD));
        assertEquals("App page 2 of 2", view.labelOf(ControlBarView.DECK_NODE).toString());
        assertEquals("App 6", view.labelOf(ControlBarView.APP_BASE).toString());
        assertTrue(view.performMarkActionForTest(ControlBarView.DECK_NODE,
            AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD));
        assertEquals(0, view.appPage());
        assertFalse("nothing before the first page", view.performMarkActionForTest(
            ControlBarView.DECK_NODE, AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD));
    }

    @Test public void aHomePressGoesBackToTheFirstAppPageAndAnyOtherReturnKeepsIt() {
        view.setAppPage(1, false);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL)), 1)));
        view.setButtonRows(DockButtonRows.of(com.termux.app.controlbar.dock.DockLayoutDefaults.terminalOnlyRow(),
            ControlBarPlacement.Place.WORKSPACE));
        assertFalse("a Workspace with no apps in its layout has no deck", view.deckShown());
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        assertEquals("back on Home, the page left", 1, view.appPage());
        view.resetAppPage();
        assertEquals(0, view.appPage());
    }

    @Test public void theKeyboardUpRowKeepsTheDeckAndTheRailHasNone() {
        // Calm bar, "Keyboard up": the top row folds away and the app row does not change.
        boolean reflections = view.reflectionsShown();
        view.setForm(ControlBarForm.ONE_ROW);
        assertTrue(view.deckShown());
        assertEquals(reflections, view.reflectionsShown());
        view.setForm(ControlBarForm.RAIL);
        assertFalse(view.deckShown());
    }

    @Test public void oneAppPageHasNoRailNodeAndNoPageSwipe() {
        view.setPinnedApps(Arrays.asList(new ControlBarView.PinnedApp(null, "Camera", "cam"),
            new ControlBarView.PinnedApp(null, "Phone", "phone")));
        assertEquals(1, view.appPageCount());
        assertNull(view.labelOf(ControlBarView.DECK_NODE));
        float y = deck().iconCentreY;
        swipe(iconX(1), iconX(0) - 30f, y);
        assertEquals(0, view.appPage());
        assertTrue(heard.isEmpty());
    }

    @Test public void fewerAppsKeepThePageAndTheyStayAtTheFirstPagesPlaces() {
        view.setAppPage(1, false);
        view.setPinnedApps(Arrays.asList(new ControlBarView.PinnedApp(null, "Camera", "cam")));
        assertEquals(0, view.appPage());
        tap(iconX(0), deck().iconCentreY);
        assertEquals(Arrays.asList("app 0"), heard);
    }

    /** The Most-used page moves while a swipe to it settles: the drawing, taps and TalkBack all land on it. */
    @Test public void mostUsedCapacityChangeDuringSettle() {
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < 7; i++) apps.add(new ControlBarView.PinnedApp(null, "Pin " + i, "pin" + i));
        for (int i = 0; i < 3; i++) apps.add(new ControlBarView.PinnedApp(null, "Used " + i, "used" + i, null, null, true));
        view.setPinnedApps(apps);
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
        int mostUsed = view.appPageCount() - 1;
        assertEquals("six a page: two pages of pins, then the Most-used page", 2, mostUsed);
        view.setAppPage(mostUsed, true);
        assertTrue("the page settles over time", view.pageSettling());
        // Mid-settle the deck holds fewer a page: the pins take four pages, the Most-used page is the fifth.
        view.setAppsPerPage(2);
        assertEquals(4, view.appPage());
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
        assertFalse(view.pageSettling());
        assertEquals("the drawing settles on the page in front", 4f, view.drawnAppPage(), 1e-3f);
        assertEquals("App page 5 of 5", view.labelOf(ControlBarView.DECK_NODE).toString());
        assertTrue(view.labelOf(ControlBarView.APP_BASE).toString().startsWith("Used 0"));
        tap(iconX(0), deck().iconCentreY);
        assertEquals("a tap opens the first Most-used app", Arrays.asList("app 7"), heard);
    }

    @Test public void followedPageIsAnnouncedAfterLayoutNotInIt() {
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < 7; i++) apps.add(new ControlBarView.PinnedApp(null, "Pin " + i, "pin" + i));
        for (int i = 0; i < 3; i++) apps.add(new ControlBarView.PinnedApp(null, "Used " + i, "used" + i, null, null, true));
        view.setPinnedApps(apps);
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        view.setAppPage(view.appPageCount() - 1, false);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse(view.followAnnouncePending());
        view.setAppsPerPage(2);
        assertTrue("the page followed: the announcement waits for after the pass", view.followAnnouncePending());
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse(view.followAnnouncePending());
        // Placed again with nothing moved: nothing to announce.
        view.layout(0, 0, WIDTH, HEIGHT);
        assertFalse(view.followAnnouncePending());
    }

    @Test public void theDecksCornerIsTheCardsLessTheInsideAirDockedOrNot() {
        view.setCornerRadiusPx(26f);
        assertEquals(22f, deck().radiusPx, 1e-3f);
        view.setFlush(ControlBarPlacement.FlushEdge.BOTTOM);
        assertEquals("Docked keeps the inner corner on all four corners", 22f, deck().radiusPx, 1e-3f);
        view.setFlush(ControlBarPlacement.FlushEdge.NONE);
        assertEquals(22f, deck().radiusPx, 1e-3f);
        view.setCornerRadiusPx(12f);
        assertEquals(8f, deck().radiusPx, 1e-3f);
    }
}
