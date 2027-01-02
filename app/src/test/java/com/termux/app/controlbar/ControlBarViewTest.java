package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.tiling.PaneKind;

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

/** The bar's view reports a tap on a mark, a slide along the marks and a tool's tap (#424). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarViewTest {

    private final List<String> heard = new ArrayList<>();
    private List<PaneMenu.Row> markRows = new ArrayList<>();
    private List<com.termux.app.tiling.desktop.PaneMove> markMoves = new ArrayList<>();
    private boolean placeBelow = true;
    private List<ControlBarFront.Pane> order = Arrays.asList(
        new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.SHELL),
        new ControlBarFront.Pane(3, PaneKind.SHELL));
    private boolean azRaises = true;
    private boolean stepsOn = true;
    private ControlBarView view;
    private Activity activity;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { heard.add("mark " + index); }
            @Override public void onTool(@NonNull ControlBarTool tool) { heard.add("tool " + tool); }
            @Override public void onPinnedApp(int index) { heard.add("app " + index); }
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) {
                heard.add("held " + index + (cell.width() > 0 && cell.width() < 120 ? " cell" : ""));
            }
            @Override public void onReading(@androidx.annotation.Nullable ReadingKind glyph) {
                heard.add("reading" + (glyph == null ? "" : " " + glyph));
            }
            @Override public void onReadingHeld(@NonNull android.graphics.Rect cell,
                                                @androidx.annotation.Nullable ReadingKind glyph) {
                heard.add("reading held" + (cell.isEmpty() ? " empty" : ""));
            }
            @Override public void onFoldTab(long paneId) { heard.add("fold " + paneId); }
            @Override public void onPlaceHeld() { heard.add("place held"); }
            @Override public boolean onThumbFlick(@NonNull JoystickSteps.Dir dir) {
                heard.add("flick " + dir);
                return stepsOn;
            }
            @Override public void onOverviewAsked() { heard.add("overview"); }
            @Override public void onMarkHeld(int index, @NonNull android.graphics.Rect cell) {
                heard.add("mark held " + index + (cell.width() > 0 ? " cell" : ""));
            }
            @NonNull @Override public List<PaneMenu.Row> markActions(int index) { return markRows; }
            @NonNull @Override public List<com.termux.app.tiling.desktop.PaneMove> markMoves(int index) {
                return markMoves;
            }
            @Override public boolean onMarkMove(int index, @NonNull com.termux.app.tiling.desktop.PaneMove move) {
                heard.add("move " + index + " " + move.kind);
                return true;
            }
            @Override public boolean canStepPlace(int step) { return step < 0 || placeBelow; }
            @Override public String onStepPlace(int step) {
                heard.add("step place " + step);
                return "Workspace 1";
            }
            @Override public void onMarkAction(int index, @NonNull PaneMenu.Row row) {
                heard.add("action " + index + " " + row.action);
            }
            @Override public void onMarkDragStart(int index) { heard.add("carry " + index); }
            @Override public void onMarkReorder(int index, int onto) {
                heard.add("reorder " + index + " onto " + onto);
                // The controller moves the pane: the rows come back in the new order.
                List<ControlBarFront.Pane> panes = new ArrayList<>(order);
                ControlBarFront.Pane moved = panes.remove(index);
                panes.add(onto, moved);
                order = panes;
                DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, order, 1)));
            }
            @Override public boolean onAzRaise(float downRawX) { heard.add("az raise"); return azRaises; }
            @Override public void onAzTrack(float rawX, float rawY) { heard.add("az track"); }
            @Override public void onAzRelease(float rawX, float rawY) { heard.add("az release"); }
            @Override public void onAzCancel() { heard.add("az cancel"); }
            @Override public boolean onQuickReplyClaims(java.util.Set<String> dotted, String start) { return true; }
            @Override public boolean onQuickReplyOpen(java.util.Set<String> dotted, String start) { heard.add("reply"); return true; }
        });
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.SHELL),
            new ControlBarFront.Pane(3, PaneKind.SHELL)), 1)));
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(room(), View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, room());
    }

    /** The room the shipped layout in front gives the bar, px at mdpi: what the view is laid out in. */
    private int room() {
        return Math.max(1, view.morphBoundsPx());
    }

    /**
     * #485: on screen, Home's page in front changing in the same pill sets the accent thumb
     * travelling there; a pill that changed (the AI page's Assistant mark came) stands it there.
     */
    @Test public void homesThumbTravelsToThePageInFrontAndStandsOnANewPill() {
        activity.setContentView(view);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 120);
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        assertEquals(0, view.pillThumb().lit());
        org.junit.Assert.assertFalse(view.pillThumb().movingAt(now));

        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 1)));
        assertEquals(1, view.pillThumb().lit());
        assertTrue(view.pillThumb().movingAt(now));
        org.junit.Assert.assertFalse(view.pillThumb().movingAt(now + PillThumb.TRAVEL_MS));

        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 1, true, false)));
        assertEquals(2, view.pillThumb().lit());
        org.junit.Assert.assertFalse(view.pillThumb().movingAt(now));
    }

    /**
     * Pong 12-19: a home press the system animates cuts Home's page back to the first, and the
     * thumb glided after it for a fifth of a second. Told the page lands at once, the thumb lands
     * with it; a page change after the press travels again.
     */
    @Test public void aPageThatLandsAtOnceTakesTheThumbWithItAndOnlyThen() {
        activity.setContentView(view);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 1)));
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 120);
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();

        view.setThumbLandsAtOnce(true);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.setThumbLandsAtOnce(false);
        assertEquals(0, view.pillThumb().lit());
        org.junit.Assert.assertFalse("it stands on the page at once", view.pillThumb().movingAt(now));

        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 1)));
        assertTrue("the next page change travels", view.pillThumb().movingAt(now));
    }

    /**
     * #489: Home to a Workspace is one dock changing height, not a swap: the move starts on its
     * own clock, its rows ride the outline's top, it asks for no layout and it ends by itself.
     */
    @Config(sdk = Build.VERSION_CODES.Q)
    @Test public void homeToAWorkspaceIsOneMoveThatEnds() {
        activity.setContentView(view);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 1)));
        view.setForm(ControlBarForm.TWO_ROWS);
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 120);
        // The setup's Workspace to this Home was a move too: it is over once its time is up.
        org.robolectric.shadows.ShadowLooper.idleMainLooper(PlaceMorph.HEIGHT_MS,
            java.util.concurrent.TimeUnit.MILLISECONDS);
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        org.junit.Assert.assertFalse(view.placeMoving(now));

        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, order, 2)));
        view.setForm(ControlBarForm.ONE_ROW);
        assertTrue(view.placeMoving(now));
        org.junit.Assert.assertFalse(view.isLayoutRequested());
        // The rows stand from the outline's top, which starts at Home's.
        assertEquals(view.getHeight() - ControlBarPlacement.HOME_HEIGHT_DP, view.contentTopPx(), 1f);
        org.junit.Assert.assertFalse(view.placeMoving(now + PlaceMorph.HEIGHT_MS));
    }

    /**
     * Back to Home the dock grows out of the Workspace's row on the same clock. Its one row was
     * taken for Home's own on the keyboard, which rides the keys and lands at once: the glass
     * stood two rows tall a frame after the move began (pong, 12-24).
     */
    @Config(sdk = Build.VERSION_CODES.Q)
    @Test public void aWorkspaceToHomeGrowsFromTheOneRow() {
        activity.setContentView(view);
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, order, 2)));
        view.setButtonRows(DockButtonRows.of(com.termux.app.controlbar.dock.DockLayout.of(
            com.termux.app.controlbar.dock.DockLayoutDefaults.terminal().rows()),
            ControlBarPlacement.Place.WORKSPACE));
        view.setForm(ControlBarForm.ONE_ROW);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(PlaceMorph.HEIGHT_MS,
            java.util.concurrent.TimeUnit.MILLISECONDS);
        int oneRow = view.morphBoundsPx();

        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 1)));
        view.setForm(ControlBarForm.TWO_ROWS);

        assertTrue("Home's room from the start", view.morphBoundsPx() > oneRow);
        assertTrue(view.morphing());
        // The rows stand from the outline's top, which starts at the Workspace's.
        assertEquals(view.getHeight() - oneRow, view.contentTopPx(), 1f);
    }

    /** Mark {@code index}'s centre, where the view placed it. */
    private float markX(int index) {
        return view.markCell(index).exactCenterX();
    }

    /**
     * The Workspaces capsule (side 6, the plate 3 in), then on the plate the front's number between
     * its pads (7 each): the first pip starts there.
     */
    private float firstMarkLeft() {
        android.graphics.Paint text = new android.graphics.Paint();
        text.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT,
            android.graphics.Typeface.BOLD));
        text.setTextSize(15f);
        return 6f + PageSegments.TRACK_PAD_DP + PageSegments.PAD_DP + text.measureText("1") + PageSegments.PAD_DP;
    }

    /** On the front Workspace's number, on its plate before the pips. */
    private float frontNumberX() {
        return firstMarkLeft() - PageSegments.PAD_DP - 2f;
    }

    @Test public void aMarksOnlyStatusStillHasBounds() throws Exception {
        for (ControlBarRows rows : new ControlBarRows[] {
            ControlBarRows.of(ControlBarFront.home(3, 1)),
            ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, order, 1))}) {
            DockTestRows.setRows(view, rows);
            view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, 388, 120);
            java.lang.reflect.Field start = ControlBarView.class.getDeclaredField("mStripStart");
            java.lang.reflect.Field strip = ControlBarView.class.getDeclaredField("mStrip");
            java.lang.reflect.Field from = ControlBarView.class.getDeclaredField("mStripBandFrom");
            java.lang.reflect.Field to = ControlBarView.class.getDeclaredField("mStripBandTo");
            for (java.lang.reflect.Field f : new java.lang.reflect.Field[] {start, strip, from, to}) f.setAccessible(true);
            MarkStrip marks = (MarkStrip) strip.get(view);
            org.junit.Assume.assumeTrue("a strip is drawn", marks.count() > 0);
            float left = start.getFloat(view);
            float middle = (from.getFloat(view) + to.getFloat(view)) / 2f;
            // A Marks-only status: no badge beside the marks.
            java.lang.reflect.Field badge = ControlBarView.class.getDeclaredField("mBadge");
            badge.setAccessible(true);
            ((android.graphics.RectF) badge.get(view)).setEmpty();
            android.graphics.RectF box = new android.graphics.RectF();
            assertTrue("the status row is drawn", view.statusBounds(box));
            assertTrue("the marks (" + left + ".." + (left + marks.packedLength()) + " at " + middle
                + ") are part of " + box, box.contains(left + 1f, middle)
                && box.contains(left + marks.packedLength() - 1f, middle));
        }
    }

    @Test public void aTapOnAMarkGoesToIt() {
        tap(markX(2), 26f);
        assertEquals(Arrays.asList("mark 2"), heard);
    }

    @Test public void aSlideAlongTheMarksGoesToEachOne() {
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, markX(0), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, markX(1), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, markX(2), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, markX(2), 26f, 0));
        assertEquals(Arrays.asList("mark 1", "mark 2"), heard);
    }

    /** A slide up along the bar does not open the Switcher; the tool is not tapped either. */
    @Test public void aSlideUpFromAToolRaisesNothingAndTheToolIsNotTapped() {
        view.setOverviewTapEnabled(true);
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 26f, 70f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, 26f, 20f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, 26f, 20f, 0));
        assertEquals(Collections.emptyList(), heard);
    }

    /**
     * Developer decision, pong round 4: a sideways swipe on the marks' row goes one pane along
     * from the focused one (window 1 here), through the bar's real touch path, and a slide up from
     * it raises nothing (the Switcher lives on the four-arrow button). The windows' tabs take the
     * item's spare width, so the swipe is one that
     * stays inside a tab: it reaches no other window's, and still steps one along.
     */
    @Test public void aSidewaysSwipeOnTheMarksRowGoesOnePaneAlong() {
        android.graphics.Rect tab = view.markCell(2);
        float from = tab.left + 3f;
        float to = tab.right - 3f;
        assertTrue("a tab is wide enough to swipe inside", to - from > 24f);
        swipe(from, 26f, to, 28f);
        assertEquals("right: the next window", Arrays.asList("mark 1"), heard);
        heard.clear();
        swipe(to, 26f, from, 24f);
        assertEquals("left of the first: nothing", Collections.emptyList(), heard);
        view.setOverviewTapEnabled(true);
        swipe(from, 40f, from, -60f);
        assertEquals(Collections.emptyList(), heard);
    }

    /**
     * Developer, 12-11: with "Swipe on the Dock to move" on, the marks' empty room is the Dock's,
     * as every item's empty room is: a swipe there moves, following the finger by default
     * (2026-12-12: a swipe right brings the place on the left), and steps no pane.
     */
    @Test public void withDockSwipingTheMarksEmptyRoomMoves() {
        view.setSwipeNavigates(true);
        float free = markX(2) + 60f;
        swipe(free, 26f, free + 60f, 28f);
        assertEquals(Arrays.asList("flick LEFT"), heard);
        heard.clear();
        swipe(free, 26f, free, -60f);
        assertEquals(Arrays.asList("flick DOWN"), heard);
        heard.clear();
        // Directional: the swipe goes as the four-arrow button's flick.
        view.setSwipeFollows(false);
        swipe(free, 26f, free + 60f, 28f);
        assertEquals(Arrays.asList("flick RIGHT"), heard);
    }

    /**
     * The navigation glyph points where the user is heading, not where the finger goes: a swipe that
     * follows the finger points the other way from the first of it, and one with nowhere to go ends
     * with the glyph at rest.
     */
    @Test public void theNavigationGlyphPointsWhereASwipeIsHeading() {
        view.setSwipeNavigates(true);
        float free = markX(2) + 60f;
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, free, 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, free + 18f, 26f, 0));
        assertEquals("before it steps", JoystickSteps.Dir.LEFT, view.navHeading());
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_CANCEL, free + 18f, 26f, 0));
        assertEquals(JoystickSteps.Dir.NONE, view.navHeading());
        swipe(free, 26f, free, -60f);
        assertEquals(JoystickSteps.Dir.DOWN, view.navHeading());
        view.setSwipeFollows(false);
        swipe(free, 26f, free + 60f, 28f);
        assertEquals(JoystickSteps.Dir.RIGHT, view.navHeading());
        stepsOn = false;
        swipe(free, 26f, free - 60f, 28f);
        assertEquals("nowhere to go", JoystickSteps.Dir.NONE, view.navHeading());
    }

    /** A swipe from the last mark outward reaches no mark, and still goes one pane along. */
    @Test public void aSwipeFromTheLastMarkOutwardStillSteps() {
        swipe(markX(2), 26f, markX(2) + 50f, 26f);
        assertEquals(Arrays.asList("mark 1"), heard);
    }

    private void swipe(float x0, float y0, float x1, float y1) {
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x0, y0, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, (x0 * 2 + x1) / 3f,
            (y0 * 2 + y1) / 3f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x1, y1, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x1, y1, 0));
    }

    @Test public void aSlideUpFromSearchRaisesNoListWhenTheRailCannotRiseOnAWorkspace() {
        // Updated for the review of round 2: round 2 saw Search and a slide raise the Workspace list.
        view.setOverviewTapEnabled(true);
        view.setAzEnabled(true);
        azRaises = false;
        slideUpFromSearch();
        assertEquals(Arrays.asList("az raise"), heard);
    }

    /** A finger on Search (the bottom row's last tool) slides straight up and lets go. */
    private void slideUpFromSearch() {
        android.graphics.RectF search = view.zoneBounds(ControlBarRows.Zone.SEARCH);
        float x = search.centerX();
        float y = search.centerY();
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, x, y - 50f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x, y - 100f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x, y - 100f, 0));
    }

    /** The quick reply: a slide up opens it only from a pinned icon showing a dot. */
    private void dockWithOneDot() {
        view.setQuickReplyEnabled(true);
        view.setPinnedApps(Arrays.asList(new ControlBarView.PinnedApp(null, "Chat", "chat.pkg"),
            new ControlBarView.PinnedApp(null, "Phone", "phone.pkg")));
        view.setDotPackages(java.util.Collections.singleton("chat.pkg"));
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(room(), View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, room());
        heard.clear();
    }

    @Test public void aSlideUpFromAnIconShowingADotOpensTheQuickReplyOnce() {
        dockWithOneDot();
        float x = 6f + 20f;
        assertEquals(ControlBarView.APP_BASE, view.virtualViewAt(x, 70f));
        swipe(x, 70f, x, -40f);
        assertEquals(Arrays.asList("reply"), heard);
    }

    /** The centre of the first app cell, found by scanning the view; null when none is on it. */
    private float[] firstAppCell(int width, int height) {
        float sumX = 0f, sumY = 0f;
        int n = 0;
        for (float py = 1f; py < height; py += 2f) {
            for (float px = 1f; px < width; px += 2f) {
                if (view.virtualViewAt(px, py) == ControlBarView.APP_BASE) { sumX += px; sumY += py; n++; }
            }
        }
        return n == 0 ? null : new float[] {sumX / n, sumY / n};
    }

    /** The Terminal only set's Workspace Dock (no app deck), typing in a shell. */
    private void terminalOnlyDockTyping() {
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, order, 1)));
        view.setButtonRows(DockButtonRows.of(com.termux.app.controlbar.dock.DockLayoutDefaults.sets(true,
            StatusPlacement.TOP, false, false).of(com.termux.app.controlbar.dock.DockLayoutKind.TERMINAL),
            ControlBarPlacement.Place.WORKSPACE));
        view.setTyping(true);
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 120);
    }

    @Test public void aShellsDockWithNoDeckGivesItsRowToTheMatchesAndTakesItBack() {
        terminalOnlyDockTyping();
        assertFalse("not a shell's Dock: nowhere to show them", view.canShowSearchResults());
        view.setMatchesMayGiveWay(true);
        assertTrue(view.canShowSearchResults());
        float before = view.layoutDp(true);
        assertNull("no app cell before", firstAppCell(388, 120));
        int shown = view.setSearchResults(Arrays.asList(new ControlBarView.PinnedApp(null, "Chat", "chat.pkg"),
            new ControlBarView.PinnedApp(null, "Phone", "phone.pkg")), 0);
        assertEquals(2, shown);
        assertTrue(view.searchShown());
        assertNotNull("the matches stand in the row", firstAppCell(388, 120));
        assertEquals("the Dock keeps its height", before, view.layoutDp(true), 0.001f);
        view.setSearchResults(null, -1);
        assertFalse(view.searchShown());
        assertNull("the row's own items are back", firstAppCell(388, 120));
    }

    @Test public void aBadgedPinOpensQuickReplyInEachHomeForm() {
        // The one row Home's Dock takes with the keyboard up.
        dockWithOneDot();
        view.setForm(ControlBarForm.ONE_ROW);
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(52, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 52);
        heard.clear();
        float[] row = firstAppCell(388, 52);
        assertTrue("the one row holds the pins", row != null);
        swipe(row[0], row[1], row[0], row[1] - 120f);
        assertEquals(Arrays.asList("reply"), heard);

        // The rail.
        view.setForm(ControlBarForm.RAIL);
        view.measure(View.MeasureSpec.makeMeasureSpec(52, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 52, 388);
        heard.clear();
        float[] rail = firstAppCell(52, 388);
        assertTrue("the rail holds the pins", rail != null);
        swipe(rail[0], rail[1], rail[0], rail[1] - 120f);
        assertEquals(Arrays.asList("reply"), heard);
    }

    @Test public void ineligibleDownDoesNotArmAfterDockChanges() {
        dockWithOneDot();
        float x = 6f + 20f;
        float second = x;
        for (float px = x; px < 380f; px += 2f) {
            if (view.virtualViewAt(px, 70f) == ControlBarView.APP_BASE + 1) { second = px; break; }
        }
        // A dot that arrives while the finger rests on an icon that had none.
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, second, 70f, 0));
        view.setDotPackages(new java.util.HashSet<>(Arrays.asList("chat.pkg", "phone.pkg")));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, second, 30f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, second, -40f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, second, -40f, 0));
        assertFalse(heard.contains("reply"));

        // A search match under the finger that gives way to the dotted pin of the same app.
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.setSearchResults(Arrays.asList(new ControlBarView.PinnedApp(null, "Chat", "chat.pkg")), 0);
        heard.clear();
        t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, 70f, 0));
        view.setSearchResults(null, -1);
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, x, 30f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x, -40f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x, -40f, 0));
        assertFalse(heard.contains("reply"));
    }

    @Test public void aSlideUpFromAnIconWithoutADotOpensNoQuickReply() {
        dockWithOneDot();
        float x = 6f + 20f;
        // The second icon: the dotted one is first at x.
        float second = x;
        for (float px = x; px < 380f; px += 2f) {
            if (view.virtualViewAt(px, 70f) == ControlBarView.APP_BASE + 1) { second = px; break; }
        }
        assertEquals(ControlBarView.APP_BASE + 1, view.virtualViewAt(second, 70f));
        swipe(second, 70f, second, -40f);
        assertFalse(heard.contains("reply"));
    }

    @Test public void aSlideUpFromOffTheIconsOpensNoQuickReply() {
        dockWithOneDot();
        swipe(380f, 70f, 380f, -40f);
        assertFalse(heard.contains("reply"));
    }

    @Test public void aShortSlideUpOpensNoQuickReply() {
        dockWithOneDot();
        float travel = QuickReplyGesture.OPEN_DP * activity.getResources().getDisplayMetrics().density;
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 26f, 70f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, 26f, 70f - travel + 4f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, 26f, 70f - travel + 4f, 0));
        assertEquals(Collections.emptyList(), heard);
    }

    @Test public void theMarksSidewaysSlideStaysTheirsWithTheQuickReplyOn() {
        view.setQuickReplyEnabled(true);
        swipe(markX(0), 26f, markX(2), 24f);
        assertEquals(Arrays.asList("mark 1", "mark 2"), heard);
    }

    @Test public void aSlideUpOnTheFourArrowButtonIsItsFlickNotTheQuickReply() {
        view.setQuickReplyEnabled(true);
        android.graphics.RectF cell = view.zoneBounds(ControlBarRows.Zone.NAVIGATION);
        swipe(cell.centerX(), cell.centerY(), cell.centerX(), cell.centerY() - 60f);
        assertEquals(Arrays.asList("flick UP"), heard);
    }

    @Test public void aSlideUpDoesNothingWhileTheBarHasNoList() {
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 380f, 40f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, 380f, -40f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, 380f, -40f, 0));
        assertEquals(new ArrayList<String>(), heard);
    }

    @Test public void homesDotsAndPinnedAppsAreSpokenByName() {
        view.setPinnedApps(Arrays.asList(new ControlBarView.PinnedApp(null, "Camera"),
            new ControlBarView.PinnedApp(null, "Phone")));
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        assertEquals("Home page 2 of 3", view.labelOf(1).toString());
        assertEquals("Phone", view.labelOf(ControlBarView.APP_BASE + 1).toString());
        assertEquals(ControlBarView.APP_BASE, view.virtualViewAt(6f + 20f, 70f));
        assertTrue(view.clickVirtualView(ControlBarView.APP_BASE + 1));
        assertEquals(Arrays.asList("app 1"), heard);
    }

    // ---- the place badge reads its place (terl-integration-1) ----------------------------------

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void homesBadgeIsAPillReadingHomeInTwoRows() {
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(1, 0)));
        view.layout(0, 0, 388, room());
        assertEquals("Home", view.badgeLabel(ControlBarRows.of(ControlBarFront.home(1, 0))));
        float withLabel = view.zoneBounds(ControlBarRows.Zone.PLACE).width();
        assertTrue("the label widens the pill past its icon", withLabel > 8f + 17f + 10f + 20f);
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void homesBadgeDropsItsLabelWhenTheChipIsTooNarrowForIt() {
        ControlBarRows home = ControlBarRows.of(ControlBarFront.home(1, 0));
        float density = activity.getResources().getDisplayMetrics().density;
        float iconOnly = view.badgeIconOnlyWidth(home);
        assertEquals("the icon and its padding", (8f + ControlBarView.BADGE_ICON_DP + 10f) * density, iconOnly, 1f);
        float full = view.badgeWidthWithin(home, 10000f);
        assertTrue("Home reads wider than its icon", full > iconOnly);
        assertEquals("room one px short: the icon alone", iconOnly, view.badgeWidthWithin(home, full - 1f), 0.01f);
        assertEquals("less room than the icon: the badge stays within the room", 5f, view.badgeWidthWithin(home, 5f), 0.01f);
        assertEquals("no room: no badge", 0f, view.badgeWidthWithin(home, 0f), 0.01f);
        assertEquals("room enough: the label stays", full, view.badgeWidthWithin(home, full), 0.01f);
        assertEquals("a rounding shortfall keeps the label", full, view.badgeWidthWithin(home, full - 0.3f), 0.01f);
    }

    @Test public void aNamedWorkspacesBadgeReadsItsNameAndAnUnnamedOneItsNumberAlone() {
        ControlBarRows named = ControlBarRows.of(ControlBarFront.workspace(2, PaneKind.SHELL,
            Arrays.asList(new ControlBarFront.Pane(1, PaneKind.SHELL)), 1).named("Build"));
        ControlBarRows unnamed = ControlBarRows.of(ControlBarFront.workspace(2, PaneKind.SHELL,
            Arrays.asList(new ControlBarFront.Pane(1, PaneKind.SHELL)), 1).named("  "));
        assertEquals("Build", view.badgeLabel(named));
        assertEquals(null, view.badgeLabel(unnamed));
        view.setForm(ControlBarForm.ONE_ROW);
        assertEquals("one row has no room for it", null, view.badgeLabel(named));
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void aLongNameIsCutWithAnEllipsis() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL,
            Arrays.asList(new ControlBarFront.Pane(1, PaneKind.SHELL)), 1)
            .named("A very long Workspace name that runs on and on"));
        String label = view.badgeLabel(rows);
        assertTrue(label, label.endsWith("…"));
        assertTrue(label.length() < 40);
    }

    @Test public void aRowBarFloatsItsFoldedTabsAboveItAndARailKeepsThemInline() {
        ControlBarRows folded = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.SHELL)), 1)
            .withFoldTabs(Arrays.asList(new ControlBarFront.FoldTab(2, 2, PaneKind.SHELL, "~",
                com.termux.app.terminal.WindowStateMark.NONE))));
        view.setForm(ControlBarForm.ONE_ROW);
        DockTestRows.setRows(view, folded);
        assertTrue("a row floats them above", view.foldRowPx() > 0);
        assertEquals("the pills' row shows", android.view.View.VISIBLE, view.foldRow().getVisibility());
        view.setForm(ControlBarForm.RAIL);
        // Beside a rail the same pills stand in a column: its width and the gap, the one number
        // the Workspaces' room and the palette's clearance read (FoldTabRow#columnRoomPx).
        float density = view.getResources().getDisplayMetrics().density;
        assertEquals("a rail floats them beside it", Math.round(FoldTabRow.columnRoomPx(
            FoldTabRow.COLUMN_DP * density, FoldTabRow.GAP_DP * density)), view.foldRowPx());
        assertEquals("the column shows", android.view.View.VISIBLE, view.foldRow().getVisibility());
        assertEquals("the palette in the bar's glass has no lift beside a rail", 0, view.paletteClearPx());
        view.setForm(ControlBarForm.ONE_ROW);
        assertEquals("a row's room is the pills' height and the gap", Math.round(FoldTabRow.roomPx(
            FoldTabRow.heightPx(40f * density), FoldTabRow.GAP_DP * density)), view.foldRowPx());
    }

    /** Workspace 1 with two shells folded, the second in front, its title {@code title}. */
    @NonNull private static ControlBarRows foldedTwo(@NonNull String title) {
        return ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.SHELL)), 1)
            .withFoldTabs(Arrays.asList(
                new ControlBarFront.FoldTab(1, 1, PaneKind.SHELL, "~", com.termux.app.terminal.WindowStateMark.NONE),
                new ControlBarFront.FoldTab(2, 2, PaneKind.SHELL, title,
                    com.termux.app.terminal.WindowStateMark.NONE, true))));
    }

    /** Eight folded panes, the last focused: more than a narrow row holds. */
    @NonNull private static ControlBarRows foldedEightLastFocused() {
        java.util.List<ControlBarFront.Pane> panes = new java.util.ArrayList<>();
        java.util.List<ControlBarFront.FoldTab> tabs = new java.util.ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            panes.add(new ControlBarFront.Pane(i, PaneKind.SHELL));
            tabs.add(new ControlBarFront.FoldTab(i, i, PaneKind.SHELL, "~",
                com.termux.app.terminal.WindowStateMark.NONE, i == 8));
        }
        return ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, panes, 7).withFoldTabs(tabs));
    }

    /**
     * "+n" stands on the side its capsules are hidden on (the developer, 2026-12-16): the last pane
     * focused, the first pill is "+n" and the last is that pane's capsule.
     */
    @Test public void withTheLastPaneFocusedTheMorePillLeadsTheRow() {
        showWithTheRow();
        DockTestRows.setRows(view, foldedEightLastFocused());
        FoldTabRowView row = view.foldRow();
        float density = row.getResources().getDisplayMetrics().density;
        int width = Math.round(300f * density);
        int height = Math.round(28f * density);
        row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        row.layout(0, 0, width, height);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        row.layout(0, 0, width, height);
        assertTrue("some capsules hide", row.getChildCount() < 8);
        View first = row.getChildAt(0);
        View last = row.getChildAt(row.getChildCount() - 1);
        assertTrue("the first pill is +n: " + first.getContentDescription(),
            String.valueOf(first.getContentDescription()).contains("more"));
        assertFalse("the last is a capsule: " + last.getContentDescription(),
            String.valueOf(last.getContentDescription()).contains("more"));
        assertEquals("+n starts the row", 0, first.getLeft());
        assertTrue("the focused capsule ends the row with a width", last.getWidth() > 0);
        assertTrue("+n stands left of the capsules", first.getLeft() < row.getChildAt(1).getLeft());
    }

    /** As the phone turned, the old row's capsules showed in the column's place, across the rail (emulator, 12-26). */
    @Test public void aRowTurningIntoAColumnShowsNoCapsuleBeforeItIsPlaced() {
        showWithTheRow();
        DockTestRows.setRows(view, foldedTwo("~"));
        FoldTabRowView row = view.foldRow();
        float density = row.getResources().getDisplayMetrics().density;
        sized(row, Math.round(300f * density), Math.round(28f * density));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue("the row shows", textsDrawn(row) > 0);
        view.setForm(ControlBarForm.RAIL);
        sized(row, Math.round(FoldTabRow.COLUMN_DP * density), Math.round(280f * density));
        assertEquals("not placed yet", 0, textsDrawn(row));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue("the column shows", textsDrawn(row) > 0);
    }

    /** Emulator 01-02: a tab stood dark under dark letters in the light theme until its glass was cut. */
    @Test public void aTabWithoutItsGlassYetStandsInATintItsLettersReadOn() {
        showWithTheRow();
        DockTestRows.setRows(view, foldedTwo("~"));
        FoldTabRowView row = view.foldRow();
        float density = row.getResources().getDisplayMetrics().density;
        sized(row, Math.round(300f * density), Math.round(28f * density));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        android.graphics.drawable.GradientDrawable tint =
            (android.graphics.drawable.GradientDrawable) row.getChildAt(0).getBackground();
        for (int[] inkAndTint : new int[][] {{0xFF101010, 0x66FFFFFF}, {0xFFEEEEEE, 0x66000000}}) {
            view.setInk(inkAndTint[0]);
            textsDrawn(row);
            assertEquals(inkAndTint[1], tint.getColor().getDefaultColor());
        }
    }

    /** Laid out at this size now, and by its parent after. */
    private static void sized(@NonNull View row, int width, int height) {
        row.setLayoutParams(new android.widget.FrameLayout.LayoutParams(width, height));
        row.layout(0, 0, width, height);
    }

    private static int textsDrawn(@NonNull View row) {
        int[] texts = {0};
        row.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(10, 10,
            android.graphics.Bitmap.Config.ARGB_8888)) {
            @Override public void drawText(@NonNull String text, float x, float y, @NonNull android.graphics.Paint paint) {
                texts[0]++;
            }
        });
        return texts[0];
    }

    /** The bar and its capsules' row on screen, so the capsules' motion runs. */
    private void showWithTheRow() {
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        activity.setContentView(root);
        root.addView(view);
        root.addView(view.foldRow());
        view.setForm(ControlBarForm.ONE_ROW);
    }

    /**
     * Review of feat/fold-mode-capsules: a new title or state mark while the capsules arrive came in
     * as new rows, and each sync cut the arrival short. It runs on.
     */
    @Test public void aNewTitleWhileTheCapsulesArriveDoesNotCutTheirArrivalShort() {
        showWithTheRow();
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL,
            Arrays.asList(new ControlBarFront.Pane(1, PaneKind.SHELL)), 0)));
        DockTestRows.setRows(view, foldedTwo("~"));
        assertTrue("the first split's capsules arrive", view.foldRow().arriving());
        DockTestRows.setRows(view, foldedTwo("vim"));
        assertTrue("a new title lets them arrive", view.foldRow().arriving());
        view.setVisibility(View.VISIBLE);
        assertTrue("so does the bar's showing", view.foldRow().arriving());
    }

    /**
     * Review of feat/fold-mode-capsules: a trip Home made the capsules leave and arrive again. Home
     * hides them at once and the folded Workspace shows them at once: they arrive only with its own
     * first split.
     */
    @Test public void aTripHomeHidesTheCapsulesAtOnceAndBringsThemBackWithoutArriving() {
        showWithTheRow();
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        DockTestRows.setRows(view, foldedTwo("~"));
        assertFalse("from Home: shown at once", view.foldRow().arriving());
        assertEquals(View.VISIBLE, view.foldRow().getVisibility());
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        assertFalse("Home: no leave", view.foldRow().leaving());
        assertEquals("Home: gone at once", View.GONE, view.foldRow().getVisibility());
        DockTestRows.setRows(view, foldedTwo("~"));
        assertFalse("back: no second arrival", view.foldRow().arriving());
        assertEquals(View.VISIBLE, view.foldRow().getVisibility());
    }

    /**
     * Review of feat/fold-mode-capsules: the capsules' room came and went with the place in front,
     * resizing every pane on each trip Home. The reserve a folded Workspace keeps is the bar's form's.
     */
    @Test public void theCapsulesReserveFollowsTheBarsFormNotThePlaceInFront() {
        view.setForm(ControlBarForm.ONE_ROW);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        com.termux.app.tiling.KeyboardFold.Reserve home = view.foldReserve(false, false);
        DockTestRows.setRows(view, foldedTwo("~"));
        assertEquals("the same on Home and on a folded Workspace", home, view.foldReserve(false, false));
        float density = view.getResources().getDisplayMetrics().density;
        assertEquals("a row's: under the panes, the capsules' height and gap", Math.round(FoldTabRow.roomPx(
            FoldTabRow.heightPx(40f * density), FoldTabRow.GAP_DP * density)), home.bottom, 0f);
    }

    /** Turned upright, the Dock is as it was: the side Dock's size is only the side Dock's. */
    @Test public void theSideDocksSizeReachesItsCellsAndNoRow() {
        view.setPinnedApps(Collections.singletonList(
            new ControlBarView.PinnedApp(new android.graphics.drawable.ColorDrawable(0xFF336699), "App", "app")));
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(1, 0)));
        android.graphics.Rect full = new android.graphics.Rect();
        layAs(ControlBarForm.RAIL, Math.round(view.railDp(false)), 388);
        assertTrue(view.pinnedCell(0, full));
        int width = Math.round(view.railDp(false));

        view.setRailScale(0.6f);
        layAs(ControlBarForm.RAIL, Math.round(view.railDp(false)), 388);
        android.graphics.Rect small = new android.graphics.Rect();
        assertTrue(view.pinnedCell(0, small));
        assertEquals("its apps", full.width() * 0.6f, small.width(), 1f);
        assertTrue("its width", view.railDp(false) <= width * 0.6f + 0.5f);

        layAs(ControlBarForm.TWO_ROWS, 388, Math.round(view.layoutDp(false)));
        android.graphics.Rect row = new android.graphics.Rect();
        assertTrue(view.pinnedCell(0, row));
        view.setRailScale(1f);
        layAs(ControlBarForm.TWO_ROWS, 388, Math.round(view.layoutDp(false)));
        android.graphics.Rect untouched = new android.graphics.Rect();
        assertTrue(view.pinnedCell(0, untouched));
        assertEquals(untouched, row);
        assertEquals(1f, view.drawnScale(), 0f);
    }

    /** On a wide screen Home stands beside a rail and its Workspaces over a row, whose tabs' room is asked for ahead. */
    @Test public void theFoldedTabsRoomIsTheAskedFormsWhateverIsInFront() {
        view.setRailScale(0.6f);
        view.setForm(ControlBarForm.ONE_ROW);
        com.termux.app.tiling.KeyboardFold.Reserve row = view.foldReserve(false, false);
        com.termux.app.tiling.KeyboardFold.Reserve column = view.foldReserve(true, false);
        view.setForm(ControlBarForm.RAIL);
        assertEquals(row, view.foldReserve(false, false));
        assertEquals(column, view.foldReserve(true, false));
    }

    private void layAs(@NonNull ControlBarForm form, int width, int height) {
        view.setForm(form);
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
    }

    @Test public void aFoldedRailKeepsItsZonesAndSearchTakesItsTap() {
        ControlBarRows folded = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.SHELL)), 1)
            .withFoldTabs(Arrays.asList(new ControlBarFront.FoldTab(2, 2, PaneKind.SHELL, "~",
                com.termux.app.terminal.WindowStateMark.NONE))));
        view.setForm(ControlBarForm.RAIL);
        DockTestRows.setRows(view, folded);
        view.measure(View.MeasureSpec.makeMeasureSpec(52, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 52, 388);
        assertTrue("Search is placed on a folded rail", view.zoneBounds(ControlBarRows.Zone.SEARCH).height() > 0f);
    }

    @Test public void theOpenPaletteStandsAboveTheFoldedTabsPills() {
        ControlBarRows folded = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.SHELL)), 1)
            .withFoldTabs(Arrays.asList(new ControlBarFront.FoldTab(2, 2, PaneKind.SHELL, "~",
                com.termux.app.terminal.WindowStateMark.NONE))));
        view.setForm(ControlBarForm.ONE_ROW);
        DockTestRows.setRows(view, folded);
        assertTrue(view.foldRowPx() > 0);
        assertEquals("shut: nothing to clear", 0, view.paletteClearPx());
        view.setPaletteHeightPx(200f);
        assertEquals("open: the pills' room", view.foldRowPx(), view.paletteClearPx());
    }

    /**
     * An empty Dock layout while typing leaves the open palette's morph no room: the row the palette
     * stands on is still the morph's, so its top stays the outline's, not the cells' top above it.
     */
    @Test public void paletteTopMatchesOutlineWithEmptyTypingDock() {
        com.termux.app.controlbar.dock.DockLayout shipped =
            com.termux.app.controlbar.dock.DockLayoutDefaults.terminal();
        view.setForm(ControlBarForm.ONE_ROW);
        view.setButtonRows(DockButtonRows.of(shipped.withRows(
            java.util.Collections.<com.termux.app.controlbar.dock.DockRow>emptyList())));
        view.setPaletteHeightPx(200f);
        view.setTyping(true);
        int bounds = view.morphBoundsPx();
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(bounds, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, bounds);

        assertTrue("the palette is drawn", view.paletteDrawnPx() > 0f);
        assertEquals("its top is the outline's", 0f,
            view.paletteRowTopPx() - view.paletteDrawnPx(), 0.5f);
    }

    private ControlBarRows foldedRows(long... ids) {
        List<ControlBarFront.Pane> panes = new ArrayList<>();
        List<ControlBarFront.FoldTab> tabs = new ArrayList<>();
        panes.add(new ControlBarFront.Pane(1, PaneKind.SHELL));
        for (long id : ids) {
            panes.add(new ControlBarFront.Pane(id, PaneKind.SHELL));
            tabs.add(new ControlBarFront.FoldTab(id, (int) id, PaneKind.SHELL, "~",
                com.termux.app.terminal.WindowStateMark.NONE));
        }
        return ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, panes, 1).withFoldTabs(tabs));
    }

    @Test public void closingPaletteKeepsFoldClearanceWhileItsOutlineStands() {
        view.setForm(ControlBarForm.ONE_ROW);
        DockTestRows.setRows(view, foldedRows(2));
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(52, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 52);
        view.setPaletteHeightPx(200f);
        view.setPaletteHeightPx(0f);
        assertTrue("the outline still stands above the row", view.paletteDrawnPx() > 0f
            || view.paletteClearPx() == 0);
        if (view.paletteDrawnPx() > 0f) {
            assertEquals("still clear of the pills while drawn", view.foldRowPx(), view.paletteClearPx());
        }
    }

    @Test public void drawerOcclusionHidesThePillsButKeepsTheirRoom() {
        view.setForm(ControlBarForm.ONE_ROW);
        DockTestRows.setRows(view, foldedRows(2));
        int room = view.foldRowPx();
        assertTrue(room > 0);
        view.setVisibility(View.INVISIBLE);
        assertEquals("room unchanged", room, view.foldRowPx());
        assertEquals(View.INVISIBLE, view.foldRow().getVisibility());
        view.setVisibility(View.VISIBLE);
        assertEquals(room, view.foldRowPx());
        assertEquals(View.VISIBLE, view.foldRow().getVisibility());
    }

    @Test public void aPressedPillWhoseSlotWasReboundActivatesNothing() {
        view.setForm(ControlBarForm.ONE_ROW);
        DockTestRows.setRows(view, foldedRows(2, 3));
        FoldTabRowView mine = view.foldRow();
        heard.clear();
        List<ControlBarFront.FoldTab> a = new ArrayList<>(Arrays.asList(
            new ControlBarFront.FoldTab(2, 2, PaneKind.SHELL, "~", com.termux.app.terminal.WindowStateMark.NONE),
            new ControlBarFront.FoldTab(3, 3, PaneKind.SHELL, "~", com.termux.app.terminal.WindowStateMark.NONE)));
        mine.setTabs(a, 28f, 4f);
        mine.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(28, View.MeasureSpec.EXACTLY));
        mine.layout(0, 0, 388, 28);
        mine.rebuild();
        View first = mine.pills().get(0);
        long t = SystemClock.uptimeMillis();
        first.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 1f, 1f, 0));
        // Pane 2 closes between down and up: the slot now holds pane 3.
        mine.setTabs(Arrays.asList(a.get(1)), 28f, 4f);
        mine.rebuild();
        // The release's click (a detached view posts it, so it is performed here).
        first.performClick();
        assertTrue("nothing activated: " + heard, heard.isEmpty());
        first.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_DOWN, 1f, 1f, 0));
        first.performClick();
        assertEquals("a steady press still activates its window", Arrays.asList("fold 3"), heard);
    }

    @Test public void aCancelledTouchDoesNotRejectALaterAssistiveClick() {
        view.setForm(ControlBarForm.ONE_ROW);
        DockTestRows.setRows(view, foldedRows(2, 3));
        FoldTabRowView row = view.foldRow();
        row.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(28, View.MeasureSpec.EXACTLY));
        row.layout(0, 0, 388, 28);
        row.rebuild();
        View first = row.pills().get(0);
        heard.clear();
        long t = SystemClock.uptimeMillis();
        first.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 1f, 1f, 0));
        DockTestRows.setRows(view, foldedRows(3));
        row.rebuild();
        first.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_CANCEL, 1f, 1f, 0));
        first.performClick();
        assertEquals(Arrays.asList("fold 3"), heard);
    }

    @Test public void oneLayoutPassDressesEachChangedPillOnce() {
        ControlBarRows folded = ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.SHELL),
            new ControlBarFront.Pane(3, PaneKind.SHELL)), 1).withFoldTabs(Arrays.asList(
                new ControlBarFront.FoldTab(2, 2, PaneKind.SHELL, "~", com.termux.app.terminal.WindowStateMark.NONE),
                new ControlBarFront.FoldTab(3, 3, PaneKind.SHELL, "~", com.termux.app.terminal.WindowStateMark.NONE))));
        view.setForm(ControlBarForm.ONE_ROW);
        DockTestRows.setRows(view, folded);
        FoldTabRowView row = view.foldRow();
        row.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(28, View.MeasureSpec.EXACTLY));
        row.layout(0, 0, 388, 28);
        row.rebuild();
        row.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(28, View.MeasureSpec.EXACTLY));
        row.layout(0, 0, 388, 28);
        assertEquals(2, row.pills().size());
        final int[] cuts = {0};
        FoldTabRowView.Glass glass = (radius, pill) -> {
            cuts[0]++;
            return new android.graphics.drawable.ColorDrawable(0x33FFFFFF);
        };
        assertEquals(2, row.dressPills(glass, false));
        assertEquals("unchanged pills are not cut again", 0, row.dressPills(glass, false));
        assertEquals(2, cuts[0]);
    }

    /** A Workspace of two landscape windows (2:1), a pane each, the second focused, down a 52 x 400 rail. */
    private void railOfTwoLandscapeWindows() {
        java.util.List<com.termux.app.tiling.Windows.Shape> windows = Arrays.asList(
            new com.termux.app.tiling.Windows.Shape(new long[] {1}, new float[] {0f, 0f, 1f, 1f}, 2f),
            new com.termux.app.tiling.Windows.Shape(new long[] {2}, new float[] {0f, 0f, 1f, 1f}, 2f));
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.SHELL)), 2)
            .withWindows(windows)));
        view.setForm(ControlBarForm.RAIL);
        view.measure(View.MeasureSpec.makeMeasureSpec(52, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 52, 400);
    }

    @Test public void downTheRailATapASlideAndAHoldWorkTheMiniaturesAsOnTheRow() {
        railOfTwoLandscapeWindows();
        android.graphics.RectF first = view.zoneBounds(ControlBarRows.Zone.MARKS);
        android.graphics.Rect second = view.markCell(1);
        tap(26f, first.centerY());
        assertEquals(Arrays.asList("mark 0"), heard);
        heard.clear();
        // A slide down the miniatures goes to the window it reaches.
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 26f, first.centerY(), 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, 26f, second.exactCenterY(), 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, 26f, second.exactCenterY(), 0));
        assertTrue(heard.toString(), heard.contains("mark 1"));
        assertTrue("no quick reply from the strip's own slide", !heard.contains("reply"));
        heard.clear();
        // The hold's timer runs only in a pane.
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(52, 400));
        view.layout(0, 0, 52, 400);
        hold(26f, second.exactCenterY());
        assertEquals(Arrays.asList("mark held 1 cell"), heard);
    }

    /** The rail's picture with Home's page {@code front} of three in front. */
    private android.graphics.Bitmap homeRailPicture(int front) {
        view.setForm(ControlBarForm.RAIL);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, front)));
        int width = Math.round(view.railDp(false));
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, 400);
        android.graphics.Bitmap picture = android.graphics.Bitmap.createBitmap(width, 400,
            android.graphics.Bitmap.Config.ARGB_8888);
        view.draw(new android.graphics.Canvas(picture));
        return picture;
    }

    /** Turned sideways, the pages were drawn as a row across the Dock's icons, away from the cells that take the tap. */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void downTheRailHomesPagesAreDrawnInTheCellsThatTakeTheTap() {
        android.graphics.Bitmap first = homeRailPicture(0);
        android.graphics.Bitmap last = homeRailPicture(2);
        android.graphics.Rect one = view.markCell(0);
        android.graphics.Rect three = view.markCell(2);
        assertTrue("the pages run down the rail", three.top >= one.bottom && three.left == one.left);
        int inOne = 0;
        int inThree = 0;
        // Only the page in front differs: every pixel that changed is one of those two pages'.
        for (int y = 0; y < first.getHeight(); y++) {
            for (int x = 0; x < first.getWidth(); x++) {
                if (first.getPixel(x, y) == last.getPixel(x, y)) continue;
                if (one.contains(x, y)) inOne++;
                else if (three.contains(x, y)) inThree++;
                else org.junit.Assert.fail("page drawn at " + x + "," + y + ", outside " + one + " and " + three);
            }
        }
        assertTrue("page 1 is drawn in its cell", inOne > 0);
        assertTrue("page 3 is drawn in its cell", inThree > 0);
    }

    /** Home's twelve pages, page {@code front} in front, along a row or down the rail. */
    private void twelvePages(int front, boolean rail) {
        view.setForm(rail ? ControlBarForm.RAIL : ControlBarForm.TWO_ROWS);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(12, front)));
        int width = rail ? Math.round(view.railDp(false)) : 388;
        int height = rail ? 400 : room();
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
    }

    /** What shows of the pages: the marks-only part of the status box. */
    private android.graphics.RectF pagesShown() {
        android.graphics.RectF box = new android.graphics.RectF();
        assertTrue(view.statusBounds(box));
        // A cell is given in whole pixels, the box is not.
        box.inset(-1f, -1f);
        return box;
    }

    /** Pages that did not fit were pressed together until a number was wider than its button. */
    @Test public void morePagesThanFitKeepTheirSizeAndTheOneInFrontIsInView() {
        for (boolean rail : new boolean[] {false, true}) {
            for (int front : new int[] {0, 6, 11}) {
                twelvePages(front, rail);
                android.graphics.Rect cell = view.markCell(front);
                String at = "page " + (front + 1) + (rail ? " down the rail " : " along the row ") + cell;
                assertTrue(at, Math.min(cell.width(), cell.height()) >= PageSegments.MIN_WIDTH_DP - 1f);
                assertTrue(at + " in " + pagesShown(), pagesShown().contains(new android.graphics.RectF(cell)));
                tap(cell.exactCenterX(), cell.exactCenterY());
                assertEquals(at, Arrays.asList("mark " + front), heard);
                heard.clear();
            }
        }
    }

    @Test public void aSlideAlongMorePagesThanFitScrollsThemAndTurnsNone() {
        for (boolean rail : new boolean[] {false, true}) {
            twelvePages(0, rail);
            android.graphics.Rect third = view.markCell(2);
            float x = third.exactCenterX();
            float y = third.exactCenterY();
            int back = rail ? third.top : third.left;
            swipe(x, y, rail ? x : x - 60f, rail ? y - 60f : y);
            assertEquals("no page turned", java.util.Collections.emptyList(), heard);
            android.graphics.Rect now = view.markCell(2);
            assertTrue("the pages went with the finger", (rail ? now.top : now.left) < back - 30);
            // The page that stands there now takes the tap.
            int there = view.virtualViewAt(x, y);
            assertTrue("a later page stands under the finger", there > 2);
            // The flick's glide has to end first: a finger that catches it only stops it.
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(3));
            there = view.virtualViewAt(x, y);
            tap(x, y);
            assertEquals(Arrays.asList("mark " + there), heard);
            heard.clear();
        }
    }

    /** Left scrolled, no page showed as the one in front. */
    @Test public void pagesLeftScrolledAwayComeBackToTheOneInFront() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, room()));
        twelvePages(0, false);
        android.graphics.Rect first = view.markCell(0);
        android.graphics.Rect third = view.markCell(2);
        swipe(third.exactCenterX(), third.exactCenterY(), third.exactCenterX() - 60f, third.exactCenterY());
        org.robolectric.shadows.ShadowLooper.idleMainLooper(ControlBarView.PAGES_RETURN_MS / 2,
            java.util.concurrent.TimeUnit.MILLISECONDS);
        assertTrue("left where the finger put them", view.markCell(0).left < first.left);
        // A touch that came to nothing in the meantime does not leave them there for good.
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, third.exactCenterX(), third.exactCenterY(), 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_CANCEL, third.exactCenterX(), third.exactCenterY(), 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(ControlBarView.PAGES_RETURN_MS,
            java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(first, view.markCell(0));
    }

    @Test public void aPageNumberAScreenReaderReachesComesIntoViewAndGoesBackOnceItLeaves() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, room()));
        twelvePages(0, false);
        org.robolectric.shadows.ShadowAccessibilityManager reader = org.robolectric.Shadows.shadowOf(
            (android.view.accessibility.AccessibilityManager) activity.getSystemService(
                android.content.Context.ACCESSIBILITY_SERVICE));
        reader.setEnabled(true);
        reader.setTouchExplorationEnabled(true);
        android.graphics.Rect first = view.markCell(0);
        // Switched off on a number, the reader does not say that it left.
        for (boolean switchedOff : new boolean[] {false, true}) {
            view.getAccessibilityNodeProvider().performAction(9,
                android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            assertTrue("page 10 in view", pagesShown().contains(new android.graphics.RectF(view.markCell(9))));
            org.robolectric.shadows.ShadowLooper.idleMainLooper(ControlBarView.PAGES_RETURN_MS * 2,
                java.util.concurrent.TimeUnit.MILLISECONDS);
            assertTrue("while it is read", pagesShown().contains(new android.graphics.RectF(view.markCell(9))));
            reader.setEnabled(!switchedOff);
            view.getAccessibilityNodeProvider().performAction(9,
                android.view.accessibility.AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS, null);
            org.robolectric.shadows.ShadowLooper.idleMainLooper(ControlBarView.PAGES_RETURN_MS * 2,
                java.util.concurrent.TimeUnit.MILLISECONDS);
            assertEquals("switched off: " + switchedOff, first, view.markCell(0));
        }
    }

    @Test public void aSecondFingerLeftOnTheDockDoesNotTakeThePagesAlong() {
        twelvePages(0, false);
        android.graphics.Rect first = view.markCell(0);
        android.graphics.Rect third = view.markCell(2);
        float y = third.exactCenterY();
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, third.exactCenterX(), y, 0));
        view.onTouchEvent(fingers(t, t + 10, MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT,
            new int[] {0, 1}, new float[] {third.exactCenterX(), 380f}, y));
        view.onTouchEvent(fingers(t, t + 20, MotionEvent.ACTION_POINTER_UP,
            new int[] {0, 1}, new float[] {third.exactCenterX(), 380f}, y));
        view.onTouchEvent(fingers(t, t + 30, MotionEvent.ACTION_MOVE, new int[] {1}, new float[] {300f}, y));
        assertEquals(first, view.markCell(0));
        view.onTouchEvent(fingers(t, t + 40, MotionEvent.ACTION_CANCEL, new int[] {1}, new float[] {300f}, y));
    }

    /** An event of the fingers {@code ids}, each at its {@code xs}, all at {@code y}. */
    private static MotionEvent fingers(long down, long at, int action, int[] ids, float[] xs, float y) {
        MotionEvent.PointerProperties[] who = new MotionEvent.PointerProperties[ids.length];
        MotionEvent.PointerCoords[] where = new MotionEvent.PointerCoords[ids.length];
        for (int i = 0; i < ids.length; i++) {
            who[i] = new MotionEvent.PointerProperties();
            who[i].id = ids[i];
            where[i] = new MotionEvent.PointerCoords();
            where[i].x = xs[i];
            where[i].y = y;
        }
        return MotionEvent.obtain(down, at, action, ids.length, who, where, 0, 0, 1f, 1f, 0, 0, 0, 0);
    }

    @Test public void foldingBackToTwoRowsBringsTheMarksBack() {
        view.setForm(ControlBarForm.ONE_ROW);
        view.setForm(ControlBarForm.TWO_ROWS);
        tap(markX(2), 26f);
        assertEquals(Arrays.asList("mark 2"), heard);
    }

    @Test public void holdingAPinnedAppReportsTheHoldAndNotATap() {
        view.setPinnedApps(Arrays.asList(new ControlBarView.PinnedApp(null, "Camera", "cam.pkg")));
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        // Attached, so the hold's delayed callback runs on the main looper.
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, room()));
        view.layout(0, 0, 388, room());
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 26f, 70f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 700, MotionEvent.ACTION_UP, 26f, 70f, 0));
        assertEquals(Arrays.asList("held 0 cell"), heard);
    }

    @Test public void holdingTheWorkspaceBadgeAsksForItsMenuAndHomesDoesNot() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, room()));
        view.layout(0, 0, 388, room());
        android.graphics.RectF badge = view.zoneBounds(ControlBarRows.Zone.PLACE);
        assertTrue(!badge.isEmpty());
        // The front's number on its plate (its pips hold for their panes).
        hold(frontNumberX(), badge.centerY());
        assertEquals(Arrays.asList("place held"), heard);

        heard.clear();
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.layout(0, 0, 388, room());
        badge = view.zoneBounds(ControlBarRows.Zone.PLACE);
        hold(badge.centerX(), badge.centerY());
        assertTrue("Home's badge has no menu, so no hold", heard.isEmpty());
    }

    @Test public void aHeldMarkCarriedSidewaysReordersOnceForEachMarkItReaches() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, room()));
        view.layout(0, 0, 388, room());
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, markX(0), 26f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 600, MotionEvent.ACTION_MOVE, markX(1), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 610, MotionEvent.ACTION_MOVE, markX(1) + 2f, 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 620, MotionEvent.ACTION_MOVE, markX(2), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 630, MotionEvent.ACTION_UP, markX(2), 26f, 0));
        assertEquals(Arrays.asList("mark held 0 cell", "carry 0", "reorder 0 onto 1", "reorder 1 onto 2"),
            heard);
        assertEquals(1L, order.get(2).id);
    }

    /** Workspace navigation: no map takes a mark carried up; it holds its slot. */
    @Test public void aHeldMarkCarriedUpOffTheBarMovesNothing() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, room()));
        view.layout(0, 0, 388, room());
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, markX(2), 26f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 600, MotionEvent.ACTION_MOVE, markX(2), -40f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 610, MotionEvent.ACTION_MOVE, markX(0), -120f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 620, MotionEvent.ACTION_UP, markX(0), -120f, 0));
        assertEquals(Arrays.asList("mark held 2 cell", "carry 2"), heard);
        assertEquals("the order is unchanged", 3L, order.get(2).id);
    }

    @Test public void aHeldMarkLetGoWhereItStoodKeepsItsMenuAndTapsNothing() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, room()));
        view.layout(0, 0, 388, room());
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, markX(1), 26f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 600, MotionEvent.ACTION_MOVE, markX(1) + 1f, 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 610, MotionEvent.ACTION_UP, markX(1) + 1f, 26f, 0));
        assertEquals(Arrays.asList("mark held 1 cell"), heard);
    }

    @Test public void aSlideAlongTheMarksIsNoHold() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, room()));
        view.layout(0, 0, 388, room());
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, markX(0), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, markX(1), 26f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 700, MotionEvent.ACTION_UP, markX(1), 26f, 0));
        assertEquals(Arrays.asList("mark 1"), heard);
    }

    @Test public void aSlideAlongTheMarksPassesOverAMinimisedPanesMarkWithoutShowingIt() {
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL),
            new ControlBarFront.Pane(2, PaneKind.LINUX_APP, "App", true),
            new ControlBarFront.Pane(3, PaneKind.SHELL)), 1)));
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, markX(0), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, markX(1), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, markX(2), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_MOVE, markX(1), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, markX(1), 26f, 0));
        assertEquals(Arrays.asList("mark 2"), heard);
    }

    @Test public void aTapOnAMinimisedPanesMarkStillGoesToIt() {
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL),
            new ControlBarFront.Pane(2, PaneKind.LINUX_APP, "App", true)), 1)));
        tap(markX(1), 26f);
        assertEquals(Arrays.asList("mark 1"), heard);
    }

    @Test public void homesDotsHaveNoHold() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, room()));
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.layout(0, 0, 388, room());
        float dot = view.zoneBounds(ControlBarRows.Zone.MARKS).centerX();
        hold(dot, 26f);
        assertEquals(Arrays.asList("mark 0"), heard);
    }

    @Test public void aMarksPaneMenuRowsAreActionsTalkBackCanRun() {
        com.termux.app.tiling.TilingStack stack = com.termux.app.tiling.TilingStack.empty(1);
        stack.goTo(com.termux.app.tiling.Place.workspace(1));
        long shell = stack.open(com.termux.app.tiling.PaneSpec.shell(null));
        markRows = PaneMenu.subjectOf(stack, shell, false, false).flat();
        androidx.core.view.accessibility.AccessibilityNodeInfoCompat node =
            androidx.core.view.accessibility.AccessibilityNodeInfoCompat.obtain();
        view.populateMarkNodeForTest(1, node);
        List<CharSequence> labels = new ArrayList<>();
        for (androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat action
                : node.getActionList()) {
            if (action.getLabel() != null) labels.add(action.getLabel().toString());
        }
        assertTrue(labels.toString(), labels.containsAll(Arrays.asList("Window menu", "Rename", "Maximised",
            "Floating", "Full screen", "Split beside", "Minimise", "Pin to every Workspace", "Send to Home",
            "Close window")));
        assertTrue(view.performMarkActionForTest(1, ControlBarView.MARK_ACTION_BASE + 4));
        assertTrue(view.performMarkActionForTest(1,
            androidx.core.view.accessibility.AccessibilityNodeInfoCompat.ACTION_LONG_CLICK));
        assertEquals(Arrays.asList("action 1 SPLIT_BESIDE", "mark held 1 cell"), heard);
    }

    @Test public void aSlideFromTheFreeRoomIsNoHold() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, room()));
        view.layout(0, 0, 388, room());
        view.setOverviewTapEnabled(true);
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 6f + 20f, 70f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, 6f + 20f, 30f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 700, MotionEvent.ACTION_UP, 6f + 20f, 30f, 0));
        assertTrue(heard.isEmpty());
    }

    private void hold(float x, float y) {
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 700, MotionEvent.ACTION_UP, x, y, 0));
    }

    /** Home's badge has no menu: its tap asks for Overview, and so does its hold, once. */
    @Test public void homesBadgeOpensOverviewOnATapAndOnAHold() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, room()));
        view.setOverviewTapEnabled(true);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(2, 0)));
        view.layout(0, 0, 388, room());
        android.graphics.RectF badge = view.zoneBounds(ControlBarRows.Zone.PLACE);
        tap(badge.centerX(), badge.centerY());
        assertEquals(Arrays.asList("overview"), heard);
        heard.clear();
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, badge.centerX(), badge.centerY(), 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals("while the finger is still down", Arrays.asList("overview"), heard);
        view.onTouchEvent(MotionEvent.obtain(t, t + 700, MotionEvent.ACTION_UP, badge.centerX(), badge.centerY(), 0));
        assertEquals("and not again on the lift", Arrays.asList("overview"), heard);
    }

    /** TalkBack's click on the badge node is the tap: Overview. */
    @Test public void talkBacksClickOnTheBadgeOpensOverview() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, room()));
        view.setOverviewTapEnabled(true);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(2, 0)));
        view.layout(0, 0, 388, room());
        assertTrue(view.clickVirtualView(ControlBarView.BADGE_NODE));
        assertEquals(Arrays.asList("overview"), heard);
    }

    /** Grill 12-02: the steps through the places, on the badge. */
    @Test public void theBadgeStepsThroughThePlacesForAScreenReader() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, room()));
        view.setOverviewTapEnabled(true);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.workspace(2, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(5, PaneKind.SHELL)), 5)));
        view.layout(0, 0, 388, room());
        placeBelow = false;
        androidx.core.view.accessibility.AccessibilityNodeInfoCompat node =
            androidx.core.view.accessibility.AccessibilityNodeInfoCompat.obtain();
        view.populateMarkNodeForTest(ControlBarView.BADGE_NODE, node);
        List<Integer> ids = new ArrayList<>();
        for (androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat action
                : node.getActionList()) ids.add(action.getId());
        assertTrue(ids.contains(androidx.core.view.accessibility.AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD));
        assertFalse("no place below", ids.contains(
            androidx.core.view.accessibility.AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD));
        assertFalse(view.performNodeActionForTest(ControlBarView.BADGE_NODE,
            androidx.core.view.accessibility.AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD));
        assertTrue(view.performNodeActionForTest(ControlBarView.BADGE_NODE,
            androidx.core.view.accessibility.AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD));
        assertEquals(Arrays.asList("step place -1"), heard);
    }

    /** Grill 12-02: a mark's drag moves are actions of their own, and each says what it did. */
    @Test public void aMarksDragMovesAreActionsTalkBackCanRun() {
        markMoves = Arrays.asList(com.termux.app.tiling.desktop.PaneMove.of(
            com.termux.app.tiling.desktop.PaneMove.Kind.MOVE_LEFT), com.termux.app.tiling.desktop.PaneMove.of(
            com.termux.app.tiling.desktop.PaneMove.Kind.WIDER));
        androidx.core.view.accessibility.AccessibilityNodeInfoCompat node =
            androidx.core.view.accessibility.AccessibilityNodeInfoCompat.obtain();
        view.populateMarkNodeForTest(1, node);
        List<String> labels = new ArrayList<>();
        for (androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat action
                : node.getActionList()) {
            if (action.getLabel() != null) labels.add(action.getLabel().toString());
        }
        assertTrue(labels.toString(), labels.containsAll(Arrays.asList("Move left", "Make wider")));
        assertTrue(view.performMarkActionForTest(1, ControlBarView.MOVE_ACTION_BASE + 1));
        assertFalse("past the list", view.performMarkActionForTest(1, ControlBarView.MOVE_ACTION_BASE + 2));
        assertEquals(Arrays.asList("move 1 WIDER"), heard);
    }

    /** The four-arrow button's centre. */
    private android.graphics.PointF nav() {
        android.graphics.RectF cell = view.zoneBounds(ControlBarRows.Zone.NAVIGATION);
        return new android.graphics.PointF(cell.centerX(), cell.centerY());
    }

    /** A tap on the four-arrow button toggles navigation mode. */
    @Test public void aTapOnTheFourArrowButtonTogglesNavigation() {
        android.graphics.PointF nav = nav();
        tap(nav.x, nav.y);
        assertEquals(Arrays.asList("tool NAVIGATION"), heard);
    }

    /** A quick flick steps at once its way. */
    @Test public void aQuickFlickOnTheFourArrowButtonStepsItsWay() {
        android.graphics.PointF nav = nav();
        swipe(nav.x, nav.y, nav.x, nav.y - 40f);
        swipe(nav.x, nav.y, nav.x - 40f, nav.y + 3f);
        assertEquals(Arrays.asList("flick UP", "flick LEFT"), heard);
    }

    /** A half-made flick (past a tap, short of a flick) does nothing: no step, no navigation mode. */
    @Test public void aHalfMadeFlickDoesNothing() {
        android.graphics.PointF nav = nav();
        swipe(nav.x, nav.y, nav.x, nav.y - 15f);
        assertEquals(Collections.emptyList(), heard);
    }

    /** A finger that rests on the button and then slides is still a flick, never a hold. */
    @Test public void aFlickOnTheFourArrowButtonOpensNoOverview() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, room()));
        view.layout(0, 0, 388, room());
        android.graphics.PointF nav = nav();
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, nav.x, nav.y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_MOVE, nav.x, nav.y - 40f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 700, MotionEvent.ACTION_UP, nav.x, nav.y - 40f, 0));
        assertEquals(Arrays.asList("flick UP"), heard);
    }

    private void tap(float x, float y) {
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x, y, 0));
    }

    @Test public void aLineEndingInToolsKeepsTheSidePad() {
        float[] out = new float[1 + 4 * 64];
        int n = view.stateRects(out);
        float right = 0f;
        for (int i = 0; i < n; i++) right = Math.max(right, out[1 + i * 4 + 2]);
        assertEquals(388f - ControlBarView.SIDE_PAD_DP, right, 0.5f);
    }
}
