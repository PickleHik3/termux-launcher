package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** The App deck with a Most-used apps page: its place after the pins, and what a tap or hold on it means. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarMostUsedPageTest {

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
        });
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.setListEnabled(true);
        t = SystemClock.uptimeMillis();
    }

    private void apps(int pins, int mostUsed) {
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < pins; i++) apps.add(new ControlBarView.PinnedApp(null, "Pin " + i, "pin" + i));
        for (int i = 0; i < mostUsed; i++) {
            apps.add(new ControlBarView.PinnedApp(null, "Used " + i, "used" + i, null, null, true));
        }
        view.setPinnedApps(apps);
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
    }

    private AppDeckLayout.Geometry deck() {
        return view.deckGeometry();
    }

    private void tap(float x, float y) {
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 50L, MotionEvent.ACTION_UP, x, y, 0));
    }

    @Test public void thePageComesAfterThePinsPagesAndGoneWithoutMostUsedApps() {
        apps(6, 0);
        int without = view.appPageCount();
        assertEquals(2, without);
        apps(6, 3);
        assertEquals(without + 1, view.appPageCount());
        assertEquals(3, deck().shownOn(2));
        apps(6, 0);
        assertEquals(without, view.appPageCount());
    }

    @Test public void aTapOnThePagesSlotOpensThatAppByItsIndexAfterThePins() {
        apps(6, 3);
        view.setAppPage(2, false);
        float x = deck().slotLeft(1) + deck().targetPx / 2f;
        tap(x, deck().iconCentreY);
        assertEquals("the second most-used app, index 6 + 1", java.util.Arrays.asList("app 7"), heard);
    }

    @Test public void thePinsStayCountedAloneForTheDragAndDropModel() {
        apps(6, 3);
        assertEquals(6, view.pinnedAppCount());
    }

    @Test public void aMostUsedAppIsNotLiftedAndALiftedPinHidesThePageUntilItEnds() {
        apps(6, 3);
        view.beginLift(7);
        assertFalse(view.deckHidden(7));
        assertEquals(3, view.appPageCount());
        view.beginLift(0);
        assertEquals("the carry counts pins alone", 2, view.appPageCount());
        view.endDeckCarry();
        assertEquals(3, view.appPageCount());
        assertTrue(view.deckShown());
    }

    @Test public void aCancelledCarryBringsThePageBackOnThePageTheUserWasOn() {
        apps(6, 3);
        view.setAppPage(2, false);
        assertEquals(3, view.appPageCount());
        // A drag from outside over the deck: the extra cell opens and the page steps aside.
        view.openDeckCell(true);
        assertEquals(2, view.appPageCount());
        view.endDeckCarry();
        assertEquals(3, view.appPageCount());
        assertEquals("still on the Most-used page", 2, view.appPage());
        view.beginLift(0);
        view.endDeckCarry();
        assertEquals(3, view.appPageCount());
        assertEquals(2, view.appPage());
    }

    @Test public void theRailHoldsThePinsAloneSoMostUsedAppsAreNeverPins() {
        apps(3, 8);
        view.setForm(ControlBarForm.RAIL);
        view.measure(View.MeasureSpec.makeMeasureSpec(80, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 80, 800);
        int cells = 0;
        android.graphics.Rect out = new android.graphics.Rect();
        for (int i = 0; i < 11; i++) if (view.pinnedCell(i, out)) cells++;
        assertEquals(3, cells);
    }

    @Test public void searchMatchesStandInThePinsPlaceAndThePageComesBack() {
        apps(6, 3);
        view.setAppPage(2, false);
        List<ControlBarView.PinnedApp> found = new ArrayList<>();
        for (int i = 0; i < 3; i++) found.add(new ControlBarView.PinnedApp(null, "Found " + i, "found" + i));
        view.setSearchResults(found, 0);
        assertTrue(view.searchShown());
        assertEquals("one page of matches", 1, view.appPageCount());
        assertEquals(3, view.pinnedAppCount());
        float x = deck().slotLeft(1) + deck().targetPx / 2f;
        view.setSearchResults(null, -1);
        assertFalse(view.searchShown());
        assertEquals(3, view.appPageCount());
        assertEquals("back on the page the user was on", 2, view.appPage());
        assertEquals(6, view.pinnedAppCount());
    }

    @Test public void aPinsRefreshDuringASearchWaitsForItsEnd() {
        apps(6, 0);
        List<ControlBarView.PinnedApp> found = new ArrayList<>();
        found.add(new ControlBarView.PinnedApp(null, "Found", "found"));
        view.setSearchResults(found, 0);
        apps(4, 0);
        assertEquals(1, view.pinnedAppCount());
        view.setSearchResults(null, -1);
        assertEquals(4, view.pinnedAppCount());
    }

    @Test public void aTapOnAMatchIsASearchTapNotAPinTap() {
        apps(6, 0);
        final List<Integer> taps = new ArrayList<>();
        ControlBarView searching = new ControlBarView(view.getContext(), new ControlBarView.Listener() {
            @Override public void onMark(int index) { }
            @Override public void onTool(@NonNull ControlBarTool tool) { }
            @Override public void onPinnedApp(int index) { heard.add("app " + index); }
            @Override public void onSearchResult(int index) { taps.add(index); }
        });
        searching.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        List<ControlBarView.PinnedApp> found = new ArrayList<>();
        for (int i = 0; i < 3; i++) found.add(new ControlBarView.PinnedApp(null, "Found " + i, "found" + i));
        searching.setPinnedApps(found);
        searching.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        searching.layout(0, 0, WIDTH, HEIGHT);
        searching.setSearchResults(found, 0);
        AppDeckLayout.Geometry g = searching.deckGeometry();
        float x = g.slotLeft(1) + g.targetPx / 2f;
        searching.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, g.iconCentreY, 0));
        searching.onTouchEvent(MotionEvent.obtain(t, t + 50L, MotionEvent.ACTION_UP, x, g.iconCentreY, 0));
        assertEquals(java.util.Arrays.asList(1), taps);
        assertTrue(heard.isEmpty());
    }

    private ControlBarRows workspace(long focused, ControlBarFront.Window... windows) {
        return ControlBarRows.of(ControlBarFront.workspace(1, com.termux.app.tiling.WindowKind.SHELL,
            java.util.Arrays.asList(windows), focused));
    }

    private List<ControlBarView.PinnedApp> found(int count) {
        List<ControlBarView.PinnedApp> found = new ArrayList<>();
        for (int i = 0; i < count; i++) found.add(new ControlBarView.PinnedApp(null, "Found " + i, "found" + i));
        return found;
    }

    private void laidOut() {
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
    }

    @Test public void aWorkspaceTerminalFrontSwapsItsToolsForMatchesAndGetsThemBack() {
        ControlBarRows rows = workspace(1, new ControlBarFront.Window(1, com.termux.app.tiling.WindowKind.SHELL));
        view.setRows(rows);
        laidOut();
        assertTrue(view.canShowSearchResults());
        view.setSearchResults(found(3), 0);
        assertTrue(view.searchShown());
        assertEquals(3, view.pinnedAppCount());
        assertFalse("tools are replaced while matches show",
            view.rows().tools.contains(ControlBarTool.NEW_TERMINAL));
        view.setSearchResults(null, -1);
        assertFalse(view.searchShown());
        assertEquals(rows, view.rows());
        assertEquals(0, view.pinnedAppCount());
    }

    @Test public void aFrontOrFocusChangeEndsAWorkspaceSearchAndTheNewRowsStand() {
        com.termux.app.tiling.WindowKind shell = com.termux.app.tiling.WindowKind.SHELL;
        ControlBarFront.Window a = new ControlBarFront.Window(1, shell);
        ControlBarFront.Window b = new ControlBarFront.Window(2, shell);
        view.setRows(workspace(1, a, b));
        laidOut();
        view.setSearchResults(found(2), 0);
        ControlBarRows next = workspace(2, a, b);
        // ControlBar ends the search before it hands the view the new rows.
        view.setSearchResults(null, -1);
        view.setRows(next);
        assertFalse(view.searchShown());
        assertEquals(next, view.rows());
        view.setSearchResults(found(2), 0);
        view.setSearchResults(null, -1);
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        assertFalse(view.searchShown());
    }

    @Test public void aWorkspaceRowHoldsOnlyWhatFitsAndNoMoreCell() {
        view.setForm(ControlBarForm.ONE_ROW);
        view.setRows(workspace(1, new ControlBarFront.Window(1, com.termux.app.tiling.WindowKind.SHELL)));
        laidOut();
        int capacity = view.searchCapacity();
        view.setSearchResults(found(30), 0);
        assertTrue(view.searchShown());
        int shown = view.pinnedAppCount();
        assertTrue("clipped to the row", shown < 30);
        android.graphics.Rect out = new android.graphics.Rect();
        int cells = 0;
        for (int i = 0; i < 30; i++) if (view.pinnedCell(i, out)) cells++;
        assertEquals(shown, cells);
        assertEquals("capacity now reads what the row fits", cells, view.searchCapacity());
        assertTrue(capacity > 0);
    }

    @Test public void aLinuxWindowFrontCannotShowMatches() {
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1,
            com.termux.app.tiling.WindowKind.SHELL, java.util.Collections.emptyList(), 0)));
        // A terminal front with no window still holds the New window tool: matches can stand in.
        assertTrue(view.canShowSearchResults());
        ControlBarRows linux = ControlBarRows.of(ControlBarFront.workspace(1,
            com.termux.app.tiling.WindowKind.LINUX_APP, java.util.Arrays.asList(
                new ControlBarFront.Window(1, com.termux.app.tiling.WindowKind.LINUX_APP)), 1));
        view.setRows(linux);
        assertTrue(linux.tools.contains(ControlBarTool.MOUSE_MODE));
        assertFalse(view.canShowSearchResults());
    }
}
