package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.tiling.WindowKind;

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
    private List<WindowMenu.Row> markRows = new ArrayList<>();
    private List<com.termux.app.tiling.desktop.WindowMove> markMoves = new ArrayList<>();
    private boolean placeBelow = true;
    private List<ControlBarFront.Window> order = Arrays.asList(
        new ControlBarFront.Window(1, WindowKind.SHELL), new ControlBarFront.Window(2, WindowKind.SHELL),
        new ControlBarFront.Window(3, WindowKind.SHELL));
    private boolean azRaises = true;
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
            @Override public void onFoldTab(long windowId) { heard.add("fold " + windowId); }
            @Override public void onPlaceHeld() { heard.add("place held"); }
            @Override public void onBarHeld() { heard.add("bar held"); }
            @Override public void onThumbFlick(@NonNull JoystickSteps.Dir dir, float centerRawX, float centerRawY) {
                heard.add("flick " + dir);
            }
            @Override public boolean onJoystickOpen(float centerRawX, float centerRawY) { heard.add("joystick"); return true; }
            @Override public void onJoystickStep(@NonNull JoystickSteps.Dir dir) { heard.add("step " + dir); }
            @Override public void onJoystickRelease() { heard.add("joystick release"); }
            @Override public void onListHeldOpen() { heard.add("list open"); }
            @Override public void onMarkHeld(int index, @NonNull android.graphics.Rect cell) {
                heard.add("mark held " + index + (cell.width() > 0 ? " cell" : ""));
            }
            @NonNull @Override public List<WindowMenu.Row> markActions(int index) { return markRows; }
            @NonNull @Override public List<com.termux.app.tiling.desktop.WindowMove> markMoves(int index) {
                return markMoves;
            }
            @Override public boolean onMarkMove(int index, @NonNull com.termux.app.tiling.desktop.WindowMove move) {
                heard.add("move " + index + " " + move.kind);
                return true;
            }
            @Override public boolean canStepPlace(int step) { return step < 0 || placeBelow; }
            @Override public String onStepPlace(int step) {
                heard.add("step place " + step);
                return "Workspace 1";
            }
            @Override public void onMarkAction(int index, @NonNull WindowMenu.Row row) {
                heard.add("action " + index + " " + row.action);
            }
            @Override public void onMarkDragStart(int index) { heard.add("carry " + index); }
            @Override public void onMarkReorder(int index, int onto) {
                heard.add("reorder " + index + " onto " + onto);
                // The controller moves the window: the rows come back in the new order.
                List<ControlBarFront.Window> windows = new ArrayList<>(order);
                ControlBarFront.Window moved = windows.remove(index);
                windows.add(onto, moved);
                order = windows;
                view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, order, 1)));
            }
            @Override public void onMarkLifted(float rawX, float rawY) { heard.add("lifted"); }
            @Override public void onMarkDropped(int index, float rawX, float rawY) { heard.add("dropped " + index); }
            @Override public void onMarkDragCancelled() { heard.add("carry ended"); }
            @Override public boolean onAzRaise(float downRawX) { heard.add("az raise"); return azRaises; }
            @Override public void onAzTrack(float rawX, float rawY) { heard.add("az track"); }
            @Override public void onAzRelease(float rawX, float rawY) { heard.add("az release"); }
            @Override public void onAzCancel() { heard.add("az cancel"); }
            @Override public boolean onQuickReplyClaims(java.util.Set<String> dotted, String start) { return true; }
            @Override public boolean onQuickReplyOpen(java.util.Set<String> dotted, String start) { heard.add("reply"); return true; }
        });
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL), new ControlBarFront.Window(2, WindowKind.SHELL),
            new ControlBarFront.Window(3, WindowKind.SHELL)), 1)));
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(96, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 96);
    }

    /**
     * #485: on screen, Home's page in front changing in the same pill sets the accent thumb
     * travelling there; a pill that changed (the AI page's Assistant mark came) stands it there.
     */
    @Test public void homesThumbTravelsToThePageInFrontAndStandsOnANewPill() {
        activity.setContentView(view);
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 120);
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        assertEquals(0, view.pillThumb().lit());
        org.junit.Assert.assertFalse(view.pillThumb().movingAt(now));

        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 1)));
        assertEquals(1, view.pillThumb().lit());
        assertTrue(view.pillThumb().movingAt(now));
        org.junit.Assert.assertFalse(view.pillThumb().movingAt(now + PillThumb.TRAVEL_MS));

        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 1, true, false)));
        assertEquals(2, view.pillThumb().lit());
        org.junit.Assert.assertFalse(view.pillThumb().movingAt(now));
    }

    /**
     * #489: Home to a Workspace is one dock changing height, not a swap: the move starts on its
     * own clock, its rows ride the outline's top, it asks for no layout and it ends by itself.
     */
    @Config(sdk = Build.VERSION_CODES.Q)
    @Test public void homeToAWorkspaceIsOneMoveThatEnds() {
        activity.setContentView(view);
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 1)));
        view.setForm(ControlBarForm.TWO_ROWS);
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 120);
        // The setup's Workspace to this Home was a move too: it is over once its time is up.
        org.robolectric.shadows.ShadowLooper.idleMainLooper(PlaceMorph.HEIGHT_MS,
            java.util.concurrent.TimeUnit.MILLISECONDS);
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        org.junit.Assert.assertFalse(view.placeMoving(now));

        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, order, 2)));
        view.setForm(ControlBarForm.ONE_ROW);
        assertTrue(view.placeMoving(now));
        org.junit.Assert.assertFalse(view.isLayoutRequested());
        // The rows stand from the outline's top, which starts at Home's.
        assertEquals(view.getHeight() - ControlBarPlacement.HOME_HEIGHT_DP, view.contentTopPx(), 1f);
        org.junit.Assert.assertFalse(view.placeMoving(now + PlaceMorph.HEIGHT_MS));
    }

    /** Mark {@code index}'s centre at mdpi: window pips are 28dp cells 2dp apart after the badge. */
    private float markX(int index) {
        return firstMarkLeft() + index * 30f + 14f;
    }

    /**
     * The Workspaces capsule (side 6, the plate 3 in), then on the plate the front's number between
     * its pads (7 each): the first pip starts there (decision 6).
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
            ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, order, 1))}) {
            view.setRows(rows);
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
            // A Marks-only status: no badge and no reading beside the marks.
            for (String name : new String[] {"mBadge", "mReading"}) {
                java.lang.reflect.Field f = ControlBarView.class.getDeclaredField(name);
                f.setAccessible(true);
                ((android.graphics.RectF) f.get(view)).setEmpty();
            }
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

    /** Developer decision 11-29: the bar-wide slide up no longer opens the Switcher; the tool is not tapped either. */
    @Test public void aSlideUpFromAToolRaisesNothingAndTheToolIsNotTapped() {
        view.setListEnabled(true);
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 26f, 70f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, 26f, 20f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, 26f, 20f, 0));
        assertEquals(Collections.emptyList(), heard);
    }

    @Test public void aSidewaysSlideStillChangesWindowWithTheListOn() {
        view.setListEnabled(true);
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, markX(0), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, markX(1), 20f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, markX(2), -60f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, markX(2), -60f, 0));
        assertEquals(Arrays.asList("mark 1", "mark 2"), heard);
    }

    /**
     * Developer decision, pong round 4: a sideways swipe on the marks' row goes one window along
     * from the focused one (window 1 here), through the bar's real touch path; a tap there does
     * nothing, and a slide up from it raises nothing (the Switcher lives on the four-arrow button).
     */
    @Test public void aSidewaysSwipeOnTheMarksRowGoesOneWindowAlong() {
        float free = markX(2) + 60f;
        swipe(free, 26f, free + 60f, 28f);
        assertEquals("right: the next window", Arrays.asList("mark 1"), heard);
        heard.clear();
        swipe(free, 26f, free - 60f, 24f);
        assertEquals("left of the first: nothing", Collections.emptyList(), heard);
        tap(free, 26f);
        assertEquals("a tap there does nothing", Collections.emptyList(), heard);
        view.setListEnabled(true);
        swipe(free, 40f, free, -60f);
        assertEquals(Collections.emptyList(), heard);
    }

    /** A swipe from the last mark outward reaches no mark, and still goes one window along. */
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

    @Test public void aSlideUpFromSearchRaisesTheAzRailNotTheList() {
        view.setListEnabled(true);
        view.setAzEnabled(true);
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 362f, 70f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, 362f, 20f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, 340f, -30f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, 340f, -30f, 0));
        assertEquals(Arrays.asList("az raise", "az track", "az track", "az release"), heard);
    }

    @Test public void pressingSearchThenSlidingUpRaisesTheRailAndOpensNoOverview() {
        // A person presses, then slides: the finger rests on Search past the long press first.
        view.setListEnabled(true);
        view.setAzEnabled(true);
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 362f, 70f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 100, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 700, MotionEvent.ACTION_MOVE, 362f, 20f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 720, MotionEvent.ACTION_UP, 362f, 20f, 0));
        assertEquals(Arrays.asList("az raise", "az track", "az release"), heard);
    }

    @Test public void aStillHoldOnSearchSpendsItsTapAndOpensNothing() {
        view.setAzEnabled(true);
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        hold(362f, 70f);
        assertEquals(java.util.Collections.emptyList(), heard);
    }

    @Test public void aSlideUpFromSearchRaisesNoListWhenTheRailCannotRiseOnAWorkspace() {
        // Updated for the review of round 2: round 2 saw Search and a slide raise the Workspace list.
        view.setListEnabled(true);
        view.setAzEnabled(true);
        azRaises = false;
        slideUpFromSearch();
        assertEquals(Arrays.asList("az raise"), heard);
    }

    @Test public void aSlideUpFromSearchRaisesNoListWhenTheRailCannotRiseOnHome() {
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(96, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 96);
        view.setListEnabled(true);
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

    @Test public void aPlainTapOnSearchStillOpensSearchWithTheRailOn() {
        view.setListEnabled(true);
        view.setAzEnabled(true);
        tap(362f, 70f);
        assertEquals(Arrays.asList("tool SEARCH"), heard);
    }

    @Test public void aCancelledSlideFromSearchTellsTheRail() {
        view.setAzEnabled(true);
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 362f, 70f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, 362f, 20f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_CANCEL, 362f, 20f, 0));
        assertEquals(Arrays.asList("az raise", "az track", "az cancel"), heard);
    }

    /** The quick reply: a slide up opens it only from a pinned icon showing a dot. */
    private void dockWithOneDot() {
        view.setQuickReplyEnabled(true);
        view.setPinnedApps(Arrays.asList(new ControlBarView.PinnedApp(null, "Chat", "chat.pkg"),
            new ControlBarView.PinnedApp(null, "Phone", "phone.pkg")));
        view.setDotPackages(java.util.Collections.singleton("chat.pkg"));
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(96, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 96);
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
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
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
        swipe(readingX(), readingY(), readingX(), -40f);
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

    @Test public void aSlideUpFromSearchIsTheRailsEvenWhenItCannotRise() {
        view.setQuickReplyEnabled(true);
        view.setAzEnabled(true);
        azRaises = false;
        slideUpFromSearch();
        assertEquals(Arrays.asList("az raise"), heard);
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

    @Test public void theBottomRowsToolsAreNewWindowThenNavigationAndSearch() {
        // Tools are 40dp cells from 6dp, 6dp apart; search is the last cell at the right.
        tap(6f + 20f, 70f);
        tap(388f - 6f - 20f, 70f);
        tap(388f - 6f - 46f - 20f, 70f);
        assertEquals(Arrays.asList("tool NEW_TERMINAL", "tool SEARCH", "tool NAVIGATION"), heard);
    }

    @Test public void theBarKeepsEveryTouchThatLandsOnIt() {
        long t = SystemClock.uptimeMillis();
        assertTrue(view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 380f, 5f, 0)));
    }

    @Test public void theMarksToolsAndPinnedAppsAreNodesTalkBackCanTap() {
        assertEquals("Terminal, focused, window 1 of 3", view.labelOf(0).toString());
        assertEquals("Terminal, window 2 of 3", view.labelOf(1).toString());
        assertEquals(1, view.virtualViewAt(markX(1), 26f));
        assertEquals("New terminal", view.labelOf(ControlBarView.TOOL_BASE).toString());
        assertEquals("Search", view.labelOf(ControlBarView.TOOL_BASE + 2).toString());
        assertEquals(ControlBarView.TOOL_BASE + 2, view.virtualViewAt(388f - 6f - 20f, 70f));
        assertTrue(view.clickVirtualView(2));
        assertTrue(view.clickVirtualView(ControlBarView.TOOL_BASE + 1));
        assertEquals(Arrays.asList("mark 2", "tool NAVIGATION"), heard);
        assertEquals(null, view.labelOf(ControlBarView.TOOL_BASE + 3));
    }

    @Test public void homesDotsAndPinnedAppsAreSpokenByName() {
        view.setPinnedApps(Arrays.asList(new ControlBarView.PinnedApp(null, "Camera"),
            new ControlBarView.PinnedApp(null, "Phone")));
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        assertEquals("Home page 2 of 3", view.labelOf(1).toString());
        assertEquals("Phone", view.labelOf(ControlBarView.APP_BASE + 1).toString());
        assertEquals(ControlBarView.APP_BASE, view.virtualViewAt(6f + 20f, 70f));
        assertTrue(view.clickVirtualView(ControlBarView.APP_BASE + 1));
        assertEquals(Arrays.asList("app 1"), heard);
    }

    // ---- the place badge reads its place (terl-integration-1) ----------------------------------

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void homesBadgeIsAPillReadingHomeInTwoRows() {
        view.setRows(ControlBarRows.of(ControlBarFront.home(1, 0)));
        view.layout(0, 0, 388, 96);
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
        ControlBarRows named = ControlBarRows.of(ControlBarFront.workspace(2, WindowKind.SHELL,
            Arrays.asList(new ControlBarFront.Window(1, WindowKind.SHELL)), 1).named("Build"));
        ControlBarRows unnamed = ControlBarRows.of(ControlBarFront.workspace(2, WindowKind.SHELL,
            Arrays.asList(new ControlBarFront.Window(1, WindowKind.SHELL)), 1).named("  "));
        assertEquals("Build", view.badgeLabel(named));
        assertEquals(null, view.badgeLabel(unnamed));
        view.setForm(ControlBarForm.ONE_ROW);
        assertEquals("one row has no room for it", null, view.badgeLabel(named));
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void aLongNameIsCutWithAnEllipsis() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            Arrays.asList(new ControlBarFront.Window(1, WindowKind.SHELL)), 1)
            .named("A very long Workspace name that runs on and on"));
        String label = view.badgeLabel(rows);
        assertTrue(label, label.endsWith("…"));
        assertTrue(label.length() < 40);
    }

    @Test public void theWorkspacesCapsuleAndItsPlateAreRoundedConcentricWithAFloatingBar() {
        view.setForm(ControlBarForm.ONE_ROW);
        view.setCornerRadiusPx(26f);
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(52, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 52);
        float[] corners = view.capsuleCornersPx();
        assertTrue("the capsule is rounded: " + corners[0], corners[0] > 0f);
        assertTrue("the plate is rounded: " + corners[1], corners[1] > 0f);
        assertTrue("the plate nests in the capsule", corners[1] <= corners[0]);
    }

    @Test public void aRowBarFloatsItsFoldedTabsAboveItAndARailKeepsThemInline() {
        ControlBarRows folded = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL), new ControlBarFront.Window(2, WindowKind.SHELL)), 1)
            .withFoldTabs(Arrays.asList(new ControlBarFront.FoldTab(2, 2, WindowKind.SHELL, "~",
                com.termux.app.terminal.WindowStateMark.NONE))));
        view.setForm(ControlBarForm.ONE_ROW);
        view.setRows(folded);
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

    @Test public void aFoldedRailKeepsItsZonesAndSearchTakesItsTap() {
        ControlBarRows folded = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL), new ControlBarFront.Window(2, WindowKind.SHELL)), 1)
            .withFoldTabs(Arrays.asList(new ControlBarFront.FoldTab(2, 2, WindowKind.SHELL, "~",
                com.termux.app.terminal.WindowStateMark.NONE))));
        view.setForm(ControlBarForm.RAIL);
        view.setRows(folded);
        view.measure(View.MeasureSpec.makeMeasureSpec(52, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 52, 388);
        assertTrue("Search is placed on a folded rail", view.zoneBounds(ControlBarRows.Zone.SEARCH).height() > 0f);
    }

    @Test public void theOpenPaletteStandsAboveTheFoldedTabsPills() {
        ControlBarRows folded = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL), new ControlBarFront.Window(2, WindowKind.SHELL)), 1)
            .withFoldTabs(Arrays.asList(new ControlBarFront.FoldTab(2, 2, WindowKind.SHELL, "~",
                com.termux.app.terminal.WindowStateMark.NONE))));
        view.setForm(ControlBarForm.ONE_ROW);
        view.setRows(folded);
        assertTrue(view.foldRowPx() > 0);
        assertEquals("shut: nothing to clear", 0, view.paletteClearPx());
        view.setPaletteHeightPx(200f);
        assertEquals("open: the pills' room", view.foldRowPx(), view.paletteClearPx());
    }

    /**
     * Parity on Home: the palette's row top less its drawn part is the outline's top. The cells
     * stand in both rows' box there, a row above the palette's room; read as the row, it stood the
     * query line above the glass and left a band under the results (pong, 2026-12-04).
     */
    @Test public void onHomeThePalettesTopIsTheOutlinesTop() {
        view.setForm(ControlBarForm.TWO_ROWS);
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.setPaletteHeightPx(200f);
        // Not in a window, the morph lands at once: laid out at its bounds, the outline fills them.
        int bounds = view.morphBoundsPx();
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(bounds, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, bounds);

        assertEquals("the palette's part is what it asked for", 200f, view.paletteDrawnPx(), 0.5f);
        assertEquals("its top is the outline's", 0f,
            view.paletteRowTopPx() - view.paletteDrawnPx(), 0.5f);
        assertTrue("the cells' box stands higher than the palette's row on Home",
            view.contentTopPx() < view.paletteRowTopPx() - 1f);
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
            java.util.Collections.<com.termux.app.controlbar.dock.DockRow>emptyList()), shipped));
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
        List<ControlBarFront.Window> windows = new ArrayList<>();
        List<ControlBarFront.FoldTab> tabs = new ArrayList<>();
        windows.add(new ControlBarFront.Window(1, WindowKind.SHELL));
        for (long id : ids) {
            windows.add(new ControlBarFront.Window(id, WindowKind.SHELL));
            tabs.add(new ControlBarFront.FoldTab(id, (int) id, WindowKind.SHELL, "~",
                com.termux.app.terminal.WindowStateMark.NONE));
        }
        return ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, windows, 1).withFoldTabs(tabs));
    }

    @Test public void closingPaletteKeepsFoldClearanceWhileItsOutlineStands() {
        view.setForm(ControlBarForm.ONE_ROW);
        view.setRows(foldedRows(2));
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
        view.setRows(foldedRows(2));
        int room = view.foldRowPx();
        assertTrue(room > 0);
        view.setVisibility(View.INVISIBLE);
        assertEquals("room unchanged", room, view.foldRowPx());
        assertEquals(View.INVISIBLE, view.foldRow().getVisibility());
        view.setVisibility(View.VISIBLE);
        assertEquals(room, view.foldRowPx());
        assertEquals(View.VISIBLE, view.foldRow().getVisibility());
    }

    @Test public void reinkingInvalidatesTheFoldPills() {
        view.setForm(ControlBarForm.ONE_ROW);
        view.setRows(foldedRows(2));
        org.robolectric.shadows.ShadowView shadow = org.robolectric.Shadows.shadowOf(view.foldRow());
        shadow.clearWasInvalidated();
        view.setInks(0xFF123456, 0xFFABCDEF);
        assertTrue(shadow.wasInvalidated());
    }

    @Test public void aPressedPillWhoseSlotWasReboundActivatesNothing() {
        view.setForm(ControlBarForm.ONE_ROW);
        view.setRows(foldedRows(2, 3));
        FoldTabRowView mine = view.foldRow();
        heard.clear();
        List<ControlBarFront.FoldTab> a = new ArrayList<>(Arrays.asList(
            new ControlBarFront.FoldTab(2, 2, WindowKind.SHELL, "~", com.termux.app.terminal.WindowStateMark.NONE),
            new ControlBarFront.FoldTab(3, 3, WindowKind.SHELL, "~", com.termux.app.terminal.WindowStateMark.NONE)));
        mine.setTabs(a, 28f, 4f);
        mine.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(28, View.MeasureSpec.EXACTLY));
        mine.layout(0, 0, 388, 28);
        mine.rebuild();
        View first = mine.pills().get(0);
        long t = SystemClock.uptimeMillis();
        first.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 1f, 1f, 0));
        // Window 2 closes between down and up: the slot now holds window 3.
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
        view.setRows(foldedRows(2, 3));
        FoldTabRowView row = view.foldRow();
        row.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(28, View.MeasureSpec.EXACTLY));
        row.layout(0, 0, 388, 28);
        row.rebuild();
        View first = row.pills().get(0);
        heard.clear();
        long t = SystemClock.uptimeMillis();
        first.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 1f, 1f, 0));
        view.setRows(foldedRows(3));
        row.rebuild();
        first.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_CANCEL, 1f, 1f, 0));
        first.performClick();
        assertEquals(Arrays.asList("fold 3"), heard);
    }

    @Test public void ridingTheRowDrawsItsPillsAgain() {
        view.setForm(ControlBarForm.ONE_ROW);
        view.setRows(foldedRows(2));
        FoldTabRowView row = view.foldRow();
        row.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(28, View.MeasureSpec.EXACTLY));
        row.layout(0, 0, 388, 28);
        row.rebuild();
        org.robolectric.shadows.ShadowView shadow = org.robolectric.Shadows.shadowOf(row.pills().get(0));
        shadow.clearWasInvalidated();
        view.setTranslationY(-30f);
        assertTrue(shadow.wasInvalidated());
    }

    @Test public void oneLayoutPassDressesEachChangedPillOnce() {
        ControlBarRows folded = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL), new ControlBarFront.Window(2, WindowKind.SHELL),
            new ControlBarFront.Window(3, WindowKind.SHELL)), 1).withFoldTabs(Arrays.asList(
                new ControlBarFront.FoldTab(2, 2, WindowKind.SHELL, "~", com.termux.app.terminal.WindowStateMark.NONE),
                new ControlBarFront.FoldTab(3, 3, WindowKind.SHELL, "~", com.termux.app.terminal.WindowStateMark.NONE))));
        view.setForm(ControlBarForm.ONE_ROW);
        view.setRows(folded);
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

    @Test public void aWorkspacesOneRowHoldsTheCapsuleWithItsPipsTheToolsNavigationAndSearch() {
        view.setForm(ControlBarForm.ONE_ROW);
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(52, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 52);
        android.graphics.RectF badge = view.zoneBounds(ControlBarRows.Zone.PLACE);
        android.graphics.RectF marks = view.zoneBounds(ControlBarRows.Zone.MARKS);
        android.graphics.RectF tools = view.zoneBounds(ControlBarRows.Zone.TOOLS);
        // The pips stand on the front's plate inside the Workspaces capsule (decision 6).
        assertTrue("the pips are in the capsule", marks.left >= badge.left && marks.right <= badge.right);
        assertTrue("then the tools", tools.left >= badge.right);
        assertTrue("no readings on a Workspace", view.zoneBounds(ControlBarRows.Zone.READING).isEmpty());
        tap(388f - 6f - 20f, 26f);
        tap(388f - 6f - 46f - 20f, 26f);
        assertEquals(Arrays.asList("tool SEARCH", "tool NAVIGATION"), heard);
    }

    /** A Workspace of two landscape bays (2:1), a window each, the second focused, down a 52 x 400 rail. */
    private void railOfTwoLandscapeBays() {
        java.util.List<com.termux.app.tiling.Bays.Shape> bays = Arrays.asList(
            new com.termux.app.tiling.Bays.Shape(new long[] {1}, new float[] {0f, 0f, 1f, 1f}, 2f),
            new com.termux.app.tiling.Bays.Shape(new long[] {2}, new float[] {0f, 0f, 1f, 1f}, 2f));
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL), new ControlBarFront.Window(2, WindowKind.SHELL)), 2)
            .withBays(bays)));
        view.setForm(ControlBarForm.RAIL);
        view.measure(View.MeasureSpec.makeMeasureSpec(52, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 52, 400);
    }

    @Test public void aWorkspacesRailStacksThePipsInTheCapsuleAtTheToolsBreadth() {
        railOfTwoLandscapeBays();
        android.graphics.RectF badge = view.zoneBounds(ControlBarRows.Zone.PLACE);
        android.graphics.RectF first = view.zoneBounds(ControlBarRows.Zone.MARKS);
        android.graphics.RectF tools = view.zoneBounds(ControlBarRows.Zone.TOOLS);
        assertTrue("the pips are in the capsule", first.top >= badge.top && first.bottom <= badge.bottom);
        assertTrue("then the tools", tools.top >= badge.bottom);
        // Across the rail the capsule is the tools' 40 wide; the plate stands 3 in from it, and a
        // pip is as long as the pages' track.
        assertEquals(26f - 20f + PageSegments.TRACK_PAD_DP, first.left, 0.01f);
        assertEquals(26f + 20f - PageSegments.TRACK_PAD_DP, first.right, 0.01f);
        assertEquals(PageSegments.HEIGHT_DP, first.height(), 0.01f);
        android.graphics.Rect second = view.markCell(1);
        assertEquals("the same gap as on the row", Math.round(first.bottom + 2f), second.top);
        view.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(52, 400,
            android.graphics.Bitmap.Config.ARGB_8888)));
    }

    @Test public void downTheRailATapASlideAndAHoldWorkTheMiniaturesAsOnTheRow() {
        railOfTwoLandscapeBays();
        android.graphics.RectF first = view.zoneBounds(ControlBarRows.Zone.MARKS);
        android.graphics.Rect second = view.markCell(1);
        tap(26f, first.centerY());
        assertEquals(Arrays.asList("mark 0"), heard);
        heard.clear();
        // A slide down the miniatures goes to the bay it reaches.
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 26f, first.centerY(), 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, 26f, second.exactCenterY(), 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, 26f, second.exactCenterY(), 0));
        assertTrue(heard.toString(), heard.contains("mark 1"));
        assertTrue("no quick reply from the strip's own slide", !heard.contains("reply"));
        heard.clear();
        // The hold's timer runs only in a window.
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(52, 400));
        view.layout(0, 0, 52, 400);
        hold(26f, second.exactCenterY());
        assertEquals(Arrays.asList("mark held 1 cell"), heard);
    }

    @Test public void oneRowKeepsAFullScreenWindowsMenuWhenNotEveryToolFits() {
        // Full screen puts the window's menu first: the way out stays in reach on one row.
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.LINUX_APP, Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.LINUX_APP)), 1)).withToolFirst(ControlBarTool.WINDOW_MENU));
        view.setForm(ControlBarForm.ONE_ROW);
        view.measure(View.MeasureSpec.makeMeasureSpec(260, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(52, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 260, 52);
        android.graphics.Rect menu = view.toolCell(ControlBarTool.WINDOW_MENU);
        assertNotNull("the window's menu is on the one row", menu);
        tap(menu.exactCenterX(), menu.exactCenterY());
        assertEquals(Arrays.asList("tool WINDOW_MENU"), heard);
    }

    @Test public void theRailHoldsTheSameZonesTopToBottom() {
        view.setForm(ControlBarForm.RAIL);
        view.measure(View.MeasureSpec.makeMeasureSpec(52, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 52, 400);
        // Search at the bottom, navigation above it; the front's tools below the badge.
        tap(26f, 400f - 6f - 20f);
        tap(26f, 400f - 6f - 46f - 20f);
        assertEquals(Arrays.asList("tool SEARCH", "tool NAVIGATION"), heard);
        heard.clear();
        int newWindow = ControlBarView.TOOL_BASE;
        assertEquals("New terminal", view.labelOf(newWindow).toString());
        assertTrue(view.clickVirtualView(newWindow));
        assertEquals(Arrays.asList("tool NEW_TERMINAL"), heard);
        // A Workspace's rail holds its marks, as its one row does.
        assertTrue(view.labelOf(0) != null);
    }

    @Test public void foldingBackToTwoRowsBringsTheMarksBack() {
        view.setForm(ControlBarForm.ONE_ROW);
        view.setForm(ControlBarForm.TWO_ROWS);
        tap(markX(2), 26f);
        assertEquals(Arrays.asList("mark 2"), heard);
    }

    /** Every form draws its zones in the order the model gives them ({@link ControlBarRows#lines}). */
    @Test public void eachFormDrawsItsZonesInTheModelsOrder() {
        int[][] sizes = {{388, 96}, {388, 52}, {52, 400}};
        ControlBarForm[] forms = {ControlBarForm.TWO_ROWS, ControlBarForm.ONE_ROW, ControlBarForm.RAIL};
        for (int f = 0; f < forms.length; f++) {
            ControlBarForm form = forms[f];
            view.setForm(form);
            view.measure(View.MeasureSpec.makeMeasureSpec(sizes[f][0], View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(sizes[f][1], View.MeasureSpec.EXACTLY));
            view.layout(0, 0, sizes[f][0], sizes[f][1]);
            java.util.List<java.util.List<ControlBarRows.Zone>> lines = ControlBarRows.lines(form, true, false);
            float lastLine = -1f;
            for (java.util.List<ControlBarRows.Zone> line : lines) {
                float last = -1f;
                float lineCentre = -1f;
                for (ControlBarRows.Zone zone : line) {
                    android.graphics.RectF cell = view.zoneBounds(zone);
                    if (zone == ControlBarRows.Zone.MARKS && line.contains(ControlBarRows.Zone.PLACE)) {
                        // A Workspace's pips stand in its capsule (decision 6).
                        assertTrue(form + " stands the pips in the capsule",
                            view.zoneBounds(ControlBarRows.Zone.PLACE).contains(cell));
                        continue;
                    }
                    assertTrue(form + " draws " + zone, !cell.isEmpty());
                    float along = form.isRail() ? cell.centerY() : cell.centerX();
                    assertTrue(form + ": " + zone + " after the zone before it", along > last);
                    last = along;
                    lineCentre = form.isRail() ? cell.centerX() : cell.centerY();
                }
                assertTrue(form + ": each line below the one before", lineCentre > lastLine);
                lastLine = lineCentre;
            }
            // What the form leaves out is not drawn; a Workspace's pips stand inside its capsule.
            for (ControlBarRows.Zone zone : ControlBarRows.Zone.values()) {
                boolean held = false;
                for (java.util.List<ControlBarRows.Zone> line : lines) held |= line.contains(zone);
                if (!held && zone == ControlBarRows.Zone.MARKS && lines.get(0).contains(ControlBarRows.Zone.PLACE)
                        && !lines.get(0).contains(ControlBarRows.Zone.READING)) {
                    assertTrue(form + " stands the pips in the capsule",
                        view.zoneBounds(ControlBarRows.Zone.PLACE).contains(view.zoneBounds(zone)));
                    continue;
                }
                if (!held) assertTrue(form + " leaves out " + zone, view.zoneBounds(zone).isEmpty());
            }
        }
    }

    @Test public void holdingAPinnedAppReportsTheHoldAndNotATap() {
        view.setPinnedApps(Arrays.asList(new ControlBarView.PinnedApp(null, "Camera", "cam.pkg")));
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        // Attached, so the hold's delayed callback runs on the main looper.
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 26f, 70f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 700, MotionEvent.ACTION_UP, 26f, 70f, 0));
        assertEquals(Arrays.asList("held 0 cell"), heard);
    }

    @Test public void holdingTheWorkspaceBadgeAsksForItsMenuAndHomesDoesNot() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        android.graphics.RectF badge = view.zoneBounds(ControlBarRows.Zone.PLACE);
        assertTrue(!badge.isEmpty());
        // The front's number on its plate (its pips hold for their windows).
        hold(frontNumberX(), badge.centerY());
        assertEquals(Arrays.asList("place held"), heard);

        heard.clear();
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.layout(0, 0, 388, 96);
        badge = view.zoneBounds(ControlBarRows.Zone.PLACE);
        hold(badge.centerX(), badge.centerY());
        assertEquals("Home's badge has no menu: its hold is the bar's, Overview",
            Arrays.asList("bar held"), heard);
    }

    // ---- the hold for Overview (#430) ----------------------------------------------------------

    @Test public void holdingTheBarsFreeRoomOpensOverviewAndATapThereDoesNothing() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        float x = (markX(2) + 17f + view.zoneBounds(ControlBarRows.Zone.READING).left) / 2f;
        assertEquals("nothing else is there", androidx.customview.widget.ExploreByTouchHelper.INVALID_ID,
            view.virtualViewAt(x, 26f));

        tap(x, 26f);
        assertTrue(heard.isEmpty());
        hold(x, 26f);
        assertEquals(Arrays.asList("bar held"), heard);
    }

    @Test public void holdingAToolOpensOverviewAndSpendsItsTap() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        hold(6f + 20f, 70f);
        assertEquals(Arrays.asList("bar held"), heard);
    }

    @Test public void holdingAMarkIsNotOverviewsHold() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        hold(markX(1), 26f);
        assertEquals(Arrays.asList("mark held 1 cell"), heard);
    }

    @Test public void aHeldMarkCarriedSidewaysReordersOnceForEachMarkItReaches() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, markX(0), 26f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 600, MotionEvent.ACTION_MOVE, markX(1), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 610, MotionEvent.ACTION_MOVE, markX(1) + 2f, 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 620, MotionEvent.ACTION_MOVE, markX(2), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 630, MotionEvent.ACTION_UP, markX(2), 26f, 0));
        assertEquals(Arrays.asList("mark held 0 cell", "carry 0", "reorder 0 onto 1", "reorder 1 onto 2",
            "carry ended"), heard);
        assertEquals(1L, order.get(2).id);
    }

    @Test public void aHeldMarkCarriedUpOffTheBarIsDroppedWhereItIsLetGo() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, markX(2), 26f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 600, MotionEvent.ACTION_MOVE, markX(2), -40f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 610, MotionEvent.ACTION_MOVE, markX(0), -120f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 620, MotionEvent.ACTION_UP, markX(0), -120f, 0));
        assertEquals(Arrays.asList("mark held 2 cell", "carry 2", "lifted", "lifted", "dropped 2"), heard);
    }

    @Test public void aHeldMarkLetGoWhereItStoodKeepsItsMenuAndTapsNothing() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, markX(1), 26f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 600, MotionEvent.ACTION_MOVE, markX(1) + 1f, 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 610, MotionEvent.ACTION_UP, markX(1) + 1f, 26f, 0));
        assertEquals(Arrays.asList("mark held 1 cell"), heard);
    }

    @Test public void aSlideAlongTheMarksIsNoHold() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, markX(0), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, markX(1), 26f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 700, MotionEvent.ACTION_UP, markX(1), 26f, 0));
        assertEquals(Arrays.asList("mark 1"), heard);
    }

    @Test public void aSlideAlongTheMarksPassesOverAMinimisedWindowsMarkWithoutShowingIt() {
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL),
            new ControlBarFront.Window(2, WindowKind.LINUX_APP, "App", true),
            new ControlBarFront.Window(3, WindowKind.SHELL)), 1)));
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, markX(0), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, markX(1), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, markX(2), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_MOVE, markX(1), 26f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, markX(1), 26f, 0));
        assertEquals(Arrays.asList("mark 2"), heard);
    }

    @Test public void aTapOnAMinimisedWindowsMarkStillGoesToIt() {
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL),
            new ControlBarFront.Window(2, WindowKind.LINUX_APP, "App", true)), 1)));
        tap(markX(1), 26f);
        assertEquals(Arrays.asList("mark 1"), heard);
    }

    @Test public void homesDotsHaveNoHold() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.layout(0, 0, 388, 96);
        float dot = view.zoneBounds(ControlBarRows.Zone.MARKS).centerX();
        hold(dot, 26f);
        assertEquals(Arrays.asList("mark 0"), heard);
    }

    @Test public void aMarksWindowMenuRowsAreActionsTalkBackCanRun() {
        com.termux.app.tiling.TilingStack stack = com.termux.app.tiling.TilingStack.empty(1);
        stack.goTo(com.termux.app.tiling.Place.workspace(1));
        long shell = stack.open(com.termux.app.tiling.WindowSpec.shell(null));
        markRows = WindowMenu.subjectOf(stack, shell, false).flat();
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
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 6f + 20f, 70f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, 6f + 20f, 30f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 700, MotionEvent.ACTION_UP, 6f + 20f, 30f, 0));
        assertTrue(heard.isEmpty());
    }

    @Test public void talkBacksLongPressOnTheBarOpensOverview() {
        assertTrue(view.performLongClick());
        assertEquals(Arrays.asList("bar held"), heard);
    }

    private void hold(float x, float y) {
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 700, MotionEvent.ACTION_UP, x, y, 0));
    }

    /**
     * Pong 11-28: on Home 2's orange face the "Home" chip's name was the accent, faint pink on
     * orange. The badge's name, icon and number are in the bar's ink, the one chosen for the page
     * under it; only its tint stays the accent's.
     */
    @Test public void theBadgesNameIsInTheBarsInkNotTheAccent() {
        int ink = 0xFF101010;
        int accent = 0xFFFF8040;
        view.setInks(ink, accent);
        view.setRows(ControlBarRows.of(ControlBarFront.home(2, 1)));
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(96, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 96);
        List<Integer> homeColours = new ArrayList<>();
        view.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(388, 96,
                android.graphics.Bitmap.Config.ARGB_8888)) {
            @Override public void drawText(@NonNull String text, float x, float y,
                                           @NonNull android.graphics.Paint paint) {
                if (text.equals("Home")) homeColours.add(paint.getColor());
                super.drawText(text, x, y, paint);
            }
        });
        assertEquals(Arrays.asList(ink), homeColours);

        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, order, 1)));
        List<Integer> numberColours = new ArrayList<>();
        view.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(388, 96,
                android.graphics.Bitmap.Config.ARGB_8888)) {
            @Override public void drawText(@NonNull String text, float x, float y,
                                           @NonNull android.graphics.Paint paint) {
                if (text.equals("1")) numberColours.add(paint.getColor());
                super.drawText(text, x, y, paint);
            }
        });
        assertTrue("the Workspace's number is in the ink too", numberColours.contains(ink));
    }

    /** The tint correction layer is one fill over the glass, drawn before any part and only when it has alpha. */
    @Test public void theTintLayerIsOneFillUnderTheParts() {
        int tint = 0x401C1B1F;
        view.setTint(tint);
        assertEquals(tint, view.tint());
        view.setRows(ControlBarRows.of(ControlBarFront.home(2, 1)));
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(96, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 96);
        List<String> order = new ArrayList<>();
        android.graphics.Canvas recorder = new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(
                388, 96, android.graphics.Bitmap.Config.ARGB_8888)) {
            @Override public void drawRect(float l, float t, float r, float b,
                                           @NonNull android.graphics.Paint paint) {
                if (paint.getColor() == tint && l == 0f && t == 0f && r == 388f && b == 96f) {
                    order.add("layer");
                }
                super.drawRect(l, t, r, b, paint);
            }
            @Override public void drawText(@NonNull String text, float x, float y,
                                           @NonNull android.graphics.Paint paint) {
                if (!order.contains("text")) order.add("text");
                super.drawText(text, x, y, paint);
            }
        };
        view.draw(recorder);
        assertEquals("the layer once, before the first text", "layer", order.get(0));
        assertEquals(1, java.util.Collections.frequency(order, "layer"));

        view.setTint(0x001C1B1F);
        order.clear();
        view.draw(recorder);
        assertTrue("alpha 0 draws no layer", !order.contains("layer"));
    }

    @Test public void dotsOffOrNoNotificationsLeaveTheIconAlone() {
        view.setPinnedApps(Arrays.asList(new ControlBarView.PinnedApp(null, "Camera", "cam.pkg")));
        view.setDotPackages(java.util.Collections.singleton("cam.pkg"));
        view.setDotPackages(java.util.Collections.emptySet());
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(96, View.MeasureSpec.EXACTLY));
        view.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(388, 96,
            android.graphics.Bitmap.Config.ARGB_8888)));
    }

    private float readingX() {
        return view.zoneBounds(ControlBarRows.Zone.READING).centerX();
    }

    private float readingY() {
        return view.zoneBounds(ControlBarRows.Zone.READING).centerY();
    }

    @Test public void aTapOnTheReadingSlotAsksForTheNextReading() {
        tap(readingX(), readingY());
        assertEquals(Arrays.asList("reading"), heard);
    }

    /** #494: the status popover opens on the tab of the glyph tapped. */
    @Test public void aTapOnAGlyphOfTheStatusGroupNamesThatGlyph() {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(42, 60, 80, false, "21°");
        view.setReadingGlyphs(glyphs);
        view.setReading(true, ReadingFormat.percent(ReadingKind.CPU, 42));
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(96, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 96);
        view.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(388, 96,
            android.graphics.Bitmap.Config.ARGB_8888)));
        android.graphics.RectF zone = view.zoneBounds(ControlBarRows.Zone.READING);
        tap(zone.left + 1f, readingY());
        tap(zone.right - 1f, readingY());
        assertEquals(Arrays.asList("reading CPU", "reading WEATHER"), heard);
    }

    /**
     * Memory switched off and back on (round 1202b): the one glyphs object changes in place, and
     * Calm's pill is placed again at its whole length, inside the bar, not left at the length it had
     * without memory.
     */
    @Test public void calmPillIsPlacedAgainWhenAReadingIsSwitchedOffAndBackOn() {
        view.setStatusStyle(true);
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(42, 60, 100, false, "21°");
        glyphs.setShape(true, true, true, false);
        view.setReadingGlyphs(glyphs);
        view.setReading(true, ReadingFormat.percent(ReadingKind.CPU, 42));
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(96, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, 96);
        float whole = view.zoneBounds(ControlBarRows.Zone.READING).width();

        glyphs.setShape(true, false, true, false);
        view.setReadingGlyphs(glyphs);
        float without = view.zoneBounds(ControlBarRows.Zone.READING).width();
        assertTrue("memory off shortens the pill (" + without + " < " + whole + ")", without < whole);

        glyphs.setShape(true, true, true, false);
        view.setReadingGlyphs(glyphs);
        android.graphics.RectF back = view.zoneBounds(ControlBarRows.Zone.READING);
        assertEquals("memory back on restores the pill's length", whole, back.width(), 0.5f);
        assertTrue("the pill (" + back + ") stays inside the bar", back.left >= 0f && back.right <= 388f);
    }

    @Test public void holdingTheReadingSlotAsksForTheCardAndTheTapThatFollowsIsSpent() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, readingX(), readingY(), 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 700, MotionEvent.ACTION_UP, readingX(), readingY(), 0));
        assertEquals(Arrays.asList("reading held"), heard);
    }

    @Test public void theReadingSlotShowsItsIconAndNumberInEveryForm() {
        // Home's bar: a Workspace's one row and rail hold no readings (spec "The tiling wall").
        view.setRows(ControlBarRows.of(ControlBarFront.home(1, 0)));
        view.setReading(true, ReadingFormat.percent(ReadingKind.CPU, 42));
        int[][] sizes = {{388, 96}, {388, 52}, {52, 400}};
        ControlBarForm[] forms = {ControlBarForm.TWO_ROWS, ControlBarForm.ONE_ROW, ControlBarForm.RAIL};
        for (int f = 0; f < forms.length; f++) {
            view.setForm(forms[f]);
            view.measure(View.MeasureSpec.makeMeasureSpec(sizes[f][0], View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(sizes[f][1], View.MeasureSpec.EXACTLY));
            view.layout(0, 0, sizes[f][0], sizes[f][1]);
            assertTrue(forms[f] + " holds the slot", !view.zoneBounds(ControlBarRows.Zone.READING).isEmpty());
            view.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(sizes[f][0],
                sizes[f][1], android.graphics.Bitmap.Config.ARGB_8888)));
            assertEquals("42%", view.readingValue().full());
            assertEquals("42", view.readingValue().compact());
        }
    }

    @Test public void withTheSettingOffNoFormHoldsTheSlotAndATouchWhereItWasIsNotAReading() {
        float x = readingX();
        float y = readingY();
        view.setReading(false, null);
        assertTrue(view.zoneBounds(ControlBarRows.Zone.READING).isEmpty());
        tap(x, y);
        assertTrue(heard.isEmpty());
        view.setForm(ControlBarForm.ONE_ROW);
        assertTrue(view.zoneBounds(ControlBarRows.Zone.READING).isEmpty());
    }

    @Test public void theReadingSlotIsANodeWithATapAndALongPressAction() {
        view.setReading(true, ReadingFormat.percent(ReadingKind.BATTERY, 87));
        assertEquals(ControlBarView.READING_NODE, view.virtualViewAt(readingX(), readingY()));
        assertEquals("Battery 87%", view.labelOf(ControlBarView.READING_NODE).toString());
        assertTrue(view.clickVirtualView(ControlBarView.READING_NODE));
        assertEquals(Arrays.asList("reading"), heard);
    }

    @Test public void theBadgeAndTheReadingSlotHoldApartAndAreTwoNodes() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        android.graphics.RectF badge = view.zoneBounds(ControlBarRows.Zone.PLACE);
        hold(frontNumberX(), badge.centerY());
        hold(readingX(), readingY());
        assertEquals(Arrays.asList("place held", "reading held"), heard);
        assertEquals(ControlBarView.BADGE_NODE, view.virtualViewAt(frontNumberX(), badge.centerY()));
        assertEquals(ControlBarView.READING_NODE, view.virtualViewAt(readingX(), readingY()));
        assertTrue(ControlBarView.BADGE_NODE != ControlBarView.READING_NODE);
        assertTrue("the badge has no tap", !view.clickVirtualView(ControlBarView.BADGE_NODE));
    }

    /** Review of round 3: Home's badge took no tap; it opens the Workspace list, and its hold is Overview's. */
    @Test public void homesBadgeTapOpensTheListAndItsHoldOpensOverview() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.setListEnabled(true);
        view.setRows(ControlBarRows.of(ControlBarFront.home(2, 0)));
        view.layout(0, 0, 388, 96);
        android.graphics.RectF badge = view.zoneBounds(ControlBarRows.Zone.PLACE);
        tap(badge.centerX(), badge.centerY());
        hold(badge.centerX(), badge.centerY());
        assertEquals(Arrays.asList("list open", "bar held"), heard);
    }

    /** Review of round 3: the badge was read "Workspace menu" while its click opened the list. */
    @Test public void theBadgeIsReadAsItsPlaceAndItsClickOpensTheList() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.setListEnabled(true);
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(2, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(5, WindowKind.SHELL)), 5)));
        view.layout(0, 0, 388, 96);
        assertEquals("Workspace 2", view.labelOf(ControlBarView.BADGE_NODE).toString());
        assertTrue(view.clickVirtualView(ControlBarView.BADGE_NODE));
        assertEquals(Arrays.asList("list open"), heard);
    }

    /** Grill 12-02: the Switcher's steps through the places, without the joystick, on the badge. */
    @Test public void theBadgeStepsThroughThePlacesForAScreenReader() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.setListEnabled(true);
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(2, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(5, WindowKind.SHELL)), 5)));
        view.layout(0, 0, 388, 96);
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
        markMoves = Arrays.asList(com.termux.app.tiling.desktop.WindowMove.of(
            com.termux.app.tiling.desktop.WindowMove.Kind.MOVE_LEFT), com.termux.app.tiling.desktop.WindowMove.of(
            com.termux.app.tiling.desktop.WindowMove.Kind.WIDER));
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

    /** Developer decision 11-29: a tap on the four-arrow button still toggles navigation mode. */
    @Test public void aTapOnTheFourArrowButtonTogglesNavigation() {
        android.graphics.PointF nav = nav();
        tap(nav.x, nav.y);
        assertEquals(Arrays.asList("tool NAVIGATION"), heard);
    }

    /** A quick flick steps at once its way, and no joystick opens. */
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

    /** Held past the hold delay, the joystick opens; a finger already pushed steps at once; lifting goes. */
    @Test public void holdingTheFourArrowButtonOpensTheJoystick() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        android.graphics.PointF nav = nav();
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, nav.x, nav.y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_MOVE, nav.x, nav.y - 20f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            ThumbGesture.HOLD_MS + 10, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(Arrays.asList("joystick", "step UP"), heard);
        view.onTouchEvent(MotionEvent.obtain(t, t + 400, MotionEvent.ACTION_MOVE, nav.x + 20f, nav.y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 420, MotionEvent.ACTION_UP, nav.x + 20f, nav.y, 0));
        assertEquals(Arrays.asList("joystick", "step UP", "step RIGHT", "joystick release"), heard);
    }

    /** The four-arrow button's hold is the joystick's: it never opens Overview. */
    @Test public void holdingTheFourArrowButtonOpensNoOverview() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 96));
        view.layout(0, 0, 388, 96);
        android.graphics.PointF nav = nav();
        hold(nav.x, nav.y);
        assertEquals(Arrays.asList("joystick", "joystick release"), heard);
    }

    private void tap(float x, float y) {
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x, y, 0));
    }

    @Test public void inEditModeANodesClickOpensTheCardAndLaunchesNothing() {
        view.setPinnedApps(Arrays.asList(new ControlBarView.PinnedApp(null, "Camera", "cam.pkg")));
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        int[] taps = {0};
        view.setEditTap(() -> taps[0]++);
        assertTrue(view.clickVirtualView(ControlBarView.APP_BASE));
        assertTrue(view.clickVirtualView(1));
        assertEquals(2, taps[0]);
        assertTrue(heard.isEmpty());
    }

    @Test public void sixPinnedAppsNeverPushTheDrawerOutOfAPhonesRow() {
        view.setPinnedApps(Arrays.asList(
            new ControlBarView.PinnedApp(null, "A", "a"), new ControlBarView.PinnedApp(null, "B", "b"),
            new ControlBarView.PinnedApp(null, "C", "c"), new ControlBarView.PinnedApp(null, "D", "d"),
            new ControlBarView.PinnedApp(null, "E", "e"), new ControlBarView.PinnedApp(null, "F", "f")));
        // The pinned apps first, the Drawer after them.
        view.setRows(ControlBarRows.of(ControlBarFront.home(1, 0), true,
            new ControlBarRows.StoredTools("pinned_apps,drawer", null, null)));
        view.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(96, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 360, 96);
        // Drawer, navigation and search are all there; apps took what was left.
        assertEquals("Drawer", view.labelOf(ControlBarView.TOOL_BASE).toString());
        assertTrue(view.labelOf(ControlBarView.TOOL_BASE + 2) != null);
        assertEquals(null, view.labelOf(ControlBarView.TOOL_BASE + 3));
    }

    /**
     * Round 5 (a-fs-kb-tap, a-land), review P2-4: "100%" stands whole inside its pill in every
     * form: the pill holds the icon, the gap and the whole reading in a row, and down the rail the
     * whole reading fits its width at the scale it is drawn.
     */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void aFullBatteryReadsWholeInsideItsPillInEveryForm() {
        // Home's bar: a Workspace's one row and rail hold no readings (spec "The tiling wall").
        view.setRows(ControlBarRows.of(ControlBarFront.home(1, 0)));
        view.setReading(true, ReadingFormat.percent(ReadingKind.BATTERY, 100));
        for (ControlBarForm form : new ControlBarForm[] {ControlBarForm.TWO_ROWS, ControlBarForm.ONE_ROW}) {
            view.setForm(form);
            view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(96, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, 388, 96);
            assertEquals(form + " shows the reading whole", "100%", view.readingTextShown());
            float needed = ControlBarView.READING_ICON_DP + 3f + view.readingTextWidth("100%");
            assertTrue(form + ": the pill (" + view.readingCell().width() + ") holds " + needed,
                view.readingCell().width() >= needed);
        }
        view.setForm(ControlBarForm.RAIL);
        view.measure(View.MeasureSpec.makeMeasureSpec(52, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 52, 600);
        String text = view.readingTextShown();
        assertTrue("the rail shows the reading whole, or the number alone: " + text,
            text.equals("100%") || text.equals("100"));
        float drawn = view.readingTextWidth(text) * view.readingTextScale(text);
        assertTrue("the rail's text (" + drawn + ") fits its pill (" + view.readingCell().width() + ")",
            drawn <= view.readingCell().width());
    }

    // ---- the readings pill over the Home -> Workspace morph (round 15) -------------------------

    /**
     * Steps the Home to Workspace morph from 0 to 1 in the view's own coordinates: each state's
     * reading pill stands in that state's crossfade node at its rest place, and while the node shows
     * it never meets a tool, capsule, deck, badge or pinned app of the same node. It does not travel,
     * so it cannot jump either.
     */
    @Test public void theReadingPillClearsItsOwnRowsPartsAtEveryStepOfTheHomeToWorkspaceMorph() {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(42, 60, 80, false, "21°");
        view.setReadingGlyphs(glyphs);
        view.setReading(true, ReadingFormat.percent(ReadingKind.CPU, 42));
        ControlBarRows home = ControlBarRows.of(ControlBarFront.home(3, 0));
        ControlBarRows workspace = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, order, 1));
        view.setRows(workspace);
        int workspaceBounds = view.morphBoundsPx();
        view.setRows(home);
        // The morph lays the bar out once at the larger of its two ends and keeps it for its run.
        int height = Math.max(view.morphBoundsPx(), workspaceBounds);
        view.layout(0, 0, 388, height);
        float[] leaving = new float[1 + 4 * 64];
        int leavingCount = view.stateRects(leaving);
        view.setRows(workspace);
        view.layout(0, 0, 388, height);
        float[] arriving = new float[1 + 4 * 64];
        int arrivingCount = view.stateRects(arriving);
        assertTrue("Home shows the pill and its tools", leavingCount > 2);
        assertTrue("the Workspace shows the pill and its capsules", arrivingCount > 2);
        float leavingTop = ControlBarCrossfade.nodeTopPx(height, (int) leaving[0]);
        float arrivingTop = ControlBarCrossfade.nodeTopPx(height, (int) arriving[0]);
        for (int step = 0; step <= 20; step++) {
            float shown = ControlBarMorph.ease(step / 20f);
            if (ControlBarCrossfade.leavingAlpha(shown) > 0f) {
                assertPillClear("Home at " + shown, leaving, leavingCount, leavingTop);
            }
            if (ControlBarCrossfade.arrivingAlpha(shown) > 0f) {
                assertPillClear("Workspace at " + shown, arriving, arrivingCount, arrivingTop);
            }
            if (step == 10) {
                System.out.println("morph rects at shown=" + shown + " (view px, height " + height + ")");
                dumpRects("leaving alpha " + ControlBarCrossfade.leavingAlpha(shown), leaving, leavingCount, leavingTop);
                dumpRects("arriving alpha " + ControlBarCrossfade.arrivingAlpha(shown), arriving, arrivingCount, arrivingTop);
            }
        }
    }

    /** The pill (rect 0) of one node, moved down {@code top}, meets none of its other rects. */
    private static void assertPillClear(String label, float[] r, int count, float top) {
        float l = r[1];
        float t = r[2] + top;
        float rr = r[3];
        float b = r[4] + top;
        for (int i = 1; i < count; i++) {
            int o = 1 + i * 4;
            boolean meets = l < r[o + 2] && rr > r[o] && t < r[o + 3] + top && b > r[o + 1] + top;
            assertTrue(label + ": pill [" + l + "," + t + "," + rr + "," + b + "] meets part " + i + " ["
                + r[o] + "," + (r[o + 1] + top) + "," + r[o + 2] + "," + (r[o + 3] + top) + "]", !meets);
        }
    }

    private static void dumpRects(String label, float[] r, int count, float top) {
        StringBuilder out = new StringBuilder(label).append(" room ").append(r[0]).append(" top ").append(top);
        for (int i = 0; i < count; i++) {
            int o = 1 + i * 4;
            out.append(i == 0 ? "\n  pill " : "\n  part ").append(r[o]).append(',').append(r[o + 1] + top)
                .append(',').append(r[o + 2]).append(',').append(r[o + 3] + top);
        }
        System.out.println(out);
    }

    @Test public void theWorkspacesCapsuleStandsAsFarFromTheSideAsFromTheTop() {
        // The place zone is the Workspaces capsule here: one gap to both edges of its corner.
        android.graphics.RectF badge = view.zoneBounds(ControlBarRows.Zone.PLACE);
        assertTrue(badge.top > 0f);
        assertEquals(badge.top, badge.left, 0.5f);
    }

    @Test public void aLineEndingInToolsKeepsTheSidePad() {
        float[] out = new float[1 + 4 * 64];
        int n = view.stateRects(out);
        float right = 0f;
        for (int i = 0; i < n; i++) right = Math.max(right, out[1 + i * 4 + 2]);
        assertEquals(388f - ControlBarView.SIDE_PAD_DP, right, 0.5f);
    }
}
