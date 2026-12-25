package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockTestHomes;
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

/**
 * The Dock shows and measures a layout's button rows (ADR 0051): a Terminal layout with a key row
 * marked keyboard down and one marked typing, under a Workspace's one row, at mdpi (1 px = 1 dp).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarButtonRowsViewTest {

    private static final int WIDTH = 388;
    private final List<String> heard = new ArrayList<>();
    private Activity activity;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
    }

    /** A Workspace's bar in one row, given {@code rows} (null: never told of a layout, so no Dock). */
    private ControlBarView bar(@Nullable DockButtonRows rows, boolean typing) {
        ControlBarView view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { heard.add("mark " + index); }
            @Override public void onTool(@NonNull ControlBarTool tool) { heard.add("tool " + tool); }
            @Override public void onPinnedApp(int index) { heard.add("app " + index); }
            @Override public void onDockAct(@NonNull com.termux.app.controlbar.dock.DockAct act, boolean hold) {
                heard.add(act.value());
            }
            @Override public void onPlaceSwiped() { heard.add("place swiped"); }
            @Override public boolean onThumbFlick(@NonNull JoystickSteps.Dir dir) { return heard.add("flick " + dir); }
        });
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.SHELL)), 1)));
        view.setForm(ControlBarForm.ONE_ROW);
        if (rows != null) view.setButtonRows(rows);
        view.setTyping(typing);
        int height = view.morphBoundsPx();
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, height);
        return view;
    }

    private static DockButtonRows withKeys() {
        return DockButtonRows.of(DockButtonRowsTest.terminalWithKeys(), ControlBarPlacement.Place.WORKSPACE);
    }

    /** The Workspace row's height on the grid: the app row holding Pinned apps (76 dp with the card's padding). */
    private static final float APPS_ROW = 68f;

    @Test
    public void theShippedLayoutStandsOnItsGridAndNoLayoutIsNoDock() {
        ControlBarView none = bar(null, false);
        ControlBarView shipped = bar(DockButtonRows.of(DockLayoutDefaults.terminal(),
            ControlBarPlacement.Place.WORKSPACE), false);
        assertEquals(0, none.morphBoundsPx());
        assertEquals(Math.round(2 * ControlBarPlacement.PAD_DP + APPS_ROW), shipped.morphBoundsPx());
        // Its tools are the tools' own cells; no button stands in it.
        assertTrue(shipped.mButtonCells.isEmpty());
        assertEquals(0, bar(null, true).morphBoundsPx());
    }

    @Test
    public void aKeyRowMarkedKeyboardDownStandsUnderTheWorkspaceRow() {
        ControlBarView view = bar(withKeys(), false);
        // The one height policy: the card's padding, the row and the key row.
        float room = 2 * ControlBarPlacement.PAD_DP + APPS_ROW + 44f;
        assertEquals(Math.round(room), view.morphBoundsPx());
        assertEquals(Math.round(ControlBarPlacement.thicknessDp(ControlBarForm.ONE_ROW,
            ControlBarPlacement.Place.WORKSPACE, false, true, room)), view.morphBoundsPx());
        // Nine keys over ten cells between the card's sides, each its whole cell and the row's height.
        assertEquals(9, view.mButtonCells.size());
        float side = ControlBarView.SIDE_PAD_DP;
        float cell = (WIDTH - 2 * side) / 10f;
        float top = ControlBarPlacement.PAD_DP + APPS_ROW;
        RectF first = view.mButtonCells.get(0);
        assertEquals(side, first.left, 0.01f);
        assertEquals(top, first.top, 0.01f);
        assertEquals(side + cell, first.right, 0.01f);
        assertEquals(top + 44f, first.bottom, 0.01f);
        assertEquals("left", view.mButtonItems.get(4).button().tap().value());
        assertEquals(side + 5 * cell, view.mButtonCells.get(4).left, 0.01f);
        assertEquals(WIDTH - side, view.mButtonCells.get(8).right, 0.01f);
        assertEquals(new RectF(side, ControlBarPlacement.PAD_DP, WIDTH - side, top + 44f), view.mButtonsBand);
    }

    @Test
    public void typingShowsTheRowMarkedTyping() {
        ControlBarView view = bar(withKeys(), true);
        assertEquals(Math.round(2 * ControlBarPlacement.PAD_DP + APPS_ROW + 44f), view.morphBoundsPx());
        assertEquals(3, view.mButtonCells.size());
        assertEquals("f1", view.mButtonItems.get(0).button().tap().value());
        // A layout whose only key row is marked keyboard down has none while typing.
        java.util.List<com.termux.app.controlbar.dock.DockRow> rows =
            new ArrayList<>(DockLayoutDefaults.terminal().rows());
        rows.add(DockButtonRowsTest.keyRow(com.termux.app.controlbar.dock.DockRow.Show.KEYBOARD_DOWN));
        DockButtonRows downOnly = DockButtonRows.of(com.termux.app.controlbar.dock.DockLayout.of(rows),
            ControlBarPlacement.Place.WORKSPACE);
        ControlBarView typing = bar(downOnly, true);
        assertEquals(Math.round(2 * ControlBarPlacement.PAD_DP + APPS_ROW), typing.morphBoundsPx());
        assertTrue(typing.mButtonCells.isEmpty());
    }

    @Test
    public void aTapOnAButtonRowDoesNothingElse() {
        ControlBarView view = bar(withKeys(), false);
        RectF esc = view.mButtonCells.get(0);
        long t = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, esc.centerX(), esc.centerY(), 0);
        MotionEvent up = MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, esc.centerX(), esc.centerY(), 0);
        assertTrue(view.dispatchTouchEvent(down));
        assertTrue(view.dispatchTouchEvent(up));
        down.recycle();
        up.recycle();
        assertTrue(heard.toString(), heard.isEmpty());
        // A hold there is not the bar's hold either.
        MotionEvent hold = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, esc.centerX(), esc.centerY(), 0);
        view.dispatchTouchEvent(hold);
        hold.recycle();
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2000, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertTrue(heard.toString(), heard.isEmpty());
    }

    /**
     * Review P1: Home kept its keyboard-down rows while its room was the typing rows'. With a
     * keyboard up (the launcher's folds Home's top row; the phone's stands Home on the same one
     * row, folded) the rows marked typing are placed, drawn and hit inside the room the layout
     * keeps, and the keyboard-down row is gone; on dismissal they swap back.
     */
    @Test
    public void homeSwapsRowsAtKeyboardRest() {
        java.util.List<com.termux.app.controlbar.dock.DockRow> rows = new ArrayList<>();
        // A typing row first, then Home's rows, then a key row with the keyboard down and an F-key
        // row while typing.
        rows.add(com.termux.app.controlbar.dock.DockRow.of(com.termux.app.controlbar.dock.DockRow.Show.TYPING,
            true, Arrays.asList(DockButtonRowsTest.key("pgup", 0), DockButtonRowsTest.key("pgdn", 1))));
        rows.addAll(DockTestHomes.home(true, false, false).rows());
        rows.add(DockButtonRowsTest.keyRow(com.termux.app.controlbar.dock.DockRow.Show.KEYBOARD_DOWN));
        rows.add(com.termux.app.controlbar.dock.DockRow.of(com.termux.app.controlbar.dock.DockRow.Show.TYPING,
            true, Arrays.asList(DockButtonRowsTest.key("f1", 0), DockButtonRowsTest.key("f2", 1),
                DockButtonRowsTest.key("f3", 2))));
        DockButtonRows buttons = DockButtonRows.of(com.termux.app.controlbar.dock.DockLayout.of(rows));

        ControlBarView view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { heard.add("mark " + index); }
            @Override public void onTool(@NonNull ControlBarTool tool) { heard.add("tool " + tool); }
            @Override public void onPinnedApp(int index) { heard.add("app " + index); }
        });
        view.setRows(ControlBarRows.of(ControlBarFront.home(1, 0)));
        view.setForm(ControlBarForm.TWO_ROWS);
        view.setButtonRows(buttons);
        view.setTyping(false);
        int down = Math.round(buttons.layoutDp(false));
        assertEquals(down, view.morphBoundsPx());
        lay(view, down);
        assertEquals(9, view.mButtonCells.size());
        assertEquals("esc", view.mButtonItems.get(0).button().tap().value());
        assertInside(view);

        // A keyboard comes up: the layout tells the typing state, then the one row; the fold lands.
        view.setTyping(true);
        view.setForm(ControlBarForm.ONE_ROW);
        view.setFold(1f);
        int typing = Math.round(buttons.layoutDp(true));
        assertEquals(Math.round(ControlBarPlacement.thicknessDp(ControlBarForm.ONE_ROW,
            ControlBarPlacement.Place.HOME, false, true, buttons.layoutDp(true))), typing);
        assertEquals(typing, view.morphBoundsPx());
        lay(view, typing);
        List<String> shown = new ArrayList<>();
        for (com.termux.app.controlbar.dock.DockItem item : view.mButtonItems) shown.add(item.button().tap().value());
        assertEquals(Arrays.asList("pgup", "pgdn", "f1", "f2", "f3"), shown);
        assertFalse(view.mButtonsBand.isEmpty());
        assertInside(view);

        // Dismissed: the keyboard-down rows come back in Home's two rows.
        view.setForm(ControlBarForm.TWO_ROWS);
        view.setTyping(false);
        view.setFold(0f);
        assertEquals(down, view.morphBoundsPx());
        lay(view, down);
        assertEquals(9, view.mButtonCells.size());
        assertInside(view);
    }

    private static void lay(@NonNull ControlBarView view, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, height);
    }

    /** Every placed cell and the hit band stand inside the view's room, in its coordinates. */
    private static void assertInside(@NonNull ControlBarView view) {
        float top = view.contentTopPx();
        for (RectF cell : view.mButtonCells) {
            assertTrue(cell + " at " + top, cell.top + top >= -0.01f && cell.bottom + top <= view.getHeight() + 0.01f);
        }
        RectF band = view.mButtonsBand;
        if (!band.isEmpty()) {
            assertTrue(band + " at " + top, band.top + top >= -0.01f && band.bottom + top <= view.getHeight() + 0.01f);
        }
    }

    /** Eight buttons down the side in the 90 px Android's keyboard leaves: three show, the rest are scrolled to. */
    private ControlBarView shortRail() {
        return shortRail(DockButtonRowsTest.eightButtons());
    }

    private ControlBarView shortRail(@NonNull com.termux.app.controlbar.dock.DockLayout layout) {
        return shortRail(layout, 90);
    }

    private ControlBarView shortRail(@NonNull com.termux.app.controlbar.dock.DockLayout layout, int height) {
        return shortRail(layout, height, 1f);
    }

    private ControlBarView shortRail(@NonNull com.termux.app.controlbar.dock.DockLayout layout, int height, float scale) {
        ControlBarView view = bar(DockButtonRows.of(layout, ControlBarPlacement.Place.WORKSPACE), true);
        view.setSwipeNavigates(true);
        view.setKeyTarget(true);
        view.setForm(ControlBarForm.RAIL);
        view.setRailScale(scale);
        // On screen, or no frame of a glide would run.
        activity.setContentView(view, new android.view.ViewGroup.LayoutParams(60, height));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals(height, view.getHeight());
        heard.clear();
        return view;
    }

    private static void touch(@NonNull ControlBarView view, int action, long down, long at, float y) {
        MotionEvent event = MotionEvent.obtain(down, at, action, 30f, y, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    /** One finger from {@code from} to {@code to} down the rail, let go after standing still. */
    private static void drag(@NonNull ControlBarView view, float from, float to) {
        long t = SystemClock.uptimeMillis();
        touch(view, MotionEvent.ACTION_DOWN, t, t, from);
        for (int i = 1; i <= 10; i++) touch(view, MotionEvent.ACTION_MOVE, t, t + 16 * i, from + (to - from) * i / 10f);
        for (int i = 11; i <= 30; i++) touch(view, MotionEvent.ACTION_MOVE, t, t + 16 * i, to);
        touch(view, MotionEvent.ACTION_UP, t, t + 500, to);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(3, java.util.concurrent.TimeUnit.SECONDS);
    }

    private static void tap(@NonNull ControlBarView view, float y) {
        long t = SystemClock.uptimeMillis();
        touch(view, MotionEvent.ACTION_DOWN, t, t, y);
        touch(view, MotionEvent.ACTION_UP, t, t + 30, y);
    }

    @Test
    public void aRailTooShortForItsButtonsScrollsToTheOthers() {
        ControlBarView view = shortRail();
        assertTrue(view.railScrolls());
        tap(view, 20f);
        assertEquals(Arrays.asList("esc"), heard);
        heard.clear();
        drag(view, 80f, 10f);
        assertEquals("a drag along it presses nothing and moves no screen", new ArrayList<>(), heard);
        RectF third = view.mButtonCells.get(2);
        float gone = -view.contentTopPx() / third.height();
        assertTrue("it went with the finger, " + gone, gone > 0.9f);
        assertEquals("and rests on whole buttons", Math.round(gone), gone, 0.02f);
        tap(view, third.centerY() + view.contentTopPx());
        assertEquals("a tap reaches what stands there now", Arrays.asList("left"), heard);
        for (int i = 0; i < 4; i++) drag(view, 80f, 10f);
        RectF last = view.mButtonCells.get(7);
        assertEquals("the end stops at the last button", 90f - ControlBarView.SIDE_PAD_DP,
            last.bottom + view.contentTopPx(), 1f);
        for (int i = 0; i < 5; i++) drag(view, 10f, 80f);
        assertEquals("and back at the first", 0f, view.contentTopPx(), 0f);
    }

    /**
     * The developer's phone, 12-25: with the phone sideways and the launcher's keyboard up, eight
     * buttons closed up to 20 dp each, hard to hit with a thumb. The shipped six fit there as they are.
     */
    @Test
    public void buttonsScrollBeforeTheyAreTooSmallForAThumb() {
        com.termux.app.controlbar.dock.DockLayout eight = DockButtonRowsTest.eightButtons();
        com.termux.app.controlbar.dock.DockLayout six = com.termux.app.controlbar.dock.DockLayout.of(
            java.util.Collections.singletonList(com.termux.app.controlbar.dock.DockRow.of(
                com.termux.app.controlbar.dock.DockRow.Show.ALWAYS, true, eight.rows().get(0).itemsOf(0).subList(0, 6))));
        int keyboardUp = 165 + 2 * Math.round(ControlBarView.SIDE_PAD_DP);
        assertTrue("eight scroll", shortRail(eight, keyboardUp).railScrolls());
        assertFalse("six fit", shortRail(six, keyboardUp).railScrolls());
        assertFalse("and in a bigger Dock", shortRail(six, keyboardUp, 1.3f).railScrolls());
        // A thumb is as big beside a smaller Dock.
        for (float scale : new float[] {1f, 0.6f}) {
            for (int height = 260; height >= 90; height -= 10) {
                for (RectF cell : shortRail(eight, height, scale).mButtonCells) {
                    assertTrue(cell + " in " + height + " at " + scale, cell.height() >= 23.9f);
                }
            }
        }
    }

    /** Office emulator, 12-25: flicking down the Dock brought the four-arrow button under the finger, and the next flick left the Workspace. */
    @Test
    public void theFourArrowButtonScrollsAShortRailAndStepsSideways() {
        List<com.termux.app.controlbar.dock.DockItem> items = new ArrayList<>(
            DockButtonRowsTest.eightButtons().rows().get(0).itemsOf(0));
        com.termux.app.controlbar.dock.DockItem first = items.get(0);
        items.set(0, com.termux.app.controlbar.dock.DockItem.button(com.termux.app.controlbar.dock.DockButton.of(
            com.termux.app.controlbar.dock.DockAct.action(ControlBarToolOrder.id(ControlBarTool.NAVIGATION))),
            first.first(), first.width()));
        ControlBarView view = shortRail(com.termux.app.controlbar.dock.DockLayout.of(java.util.Collections.singletonList(
            com.termux.app.controlbar.dock.DockRow.of(com.termux.app.controlbar.dock.DockRow.Show.ALWAYS, true, items))));
        long t = SystemClock.uptimeMillis();
        for (float x : new float[] {30f, 90f}) {
            int action = x == 30f ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_MOVE;
            view.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, action, x, 20f, 0));
        }
        view.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, 90f, 20f, 0));
        assertEquals(Arrays.asList("flick RIGHT"), heard);
        heard.clear();
        drag(view, 20f, -50f);
        assertEquals(new ArrayList<>(), heard);
        assertTrue("scrolled", view.contentTopPx() < -20f);
    }

    /** A held mark's card and the pane's menu open at the mark, where it is drawn now. */
    @Test
    public void aMarkIsWhereItIsDrawnOnAScrolledRail() {
        List<com.termux.app.controlbar.dock.DockItem> items = new ArrayList<>(
            DockButtonRowsTest.eightButtons().rows().get(0).itemsOf(0));
        com.termux.app.controlbar.dock.DockItem last = items.remove(items.size() - 1);
        items.add(com.termux.app.controlbar.dock.DockItem.block(com.termux.app.controlbar.dock.DockBlock.MARKS,
            last.first(), last.width()));
        ControlBarView view = shortRail(com.termux.app.controlbar.dock.DockLayout.of(java.util.Collections.singletonList(
            com.termux.app.controlbar.dock.DockRow.of(com.termux.app.controlbar.dock.DockRow.Show.ALWAYS, true, items))));
        for (int i = 0; i < 5; i++) drag(view, 80f, 10f);
        assertTrue("scrolled", view.contentTopPx() < -60f);
        android.graphics.Rect mark = view.markCell(0);
        assertTrue("in view, " + mark, mark.top >= 0 && mark.bottom <= 90 && mark.height() > 0);
        float at = view.contentTopPx();
        drag(view, mark.centerY(), mark.centerY() + 60f);
        assertEquals("a swipe from the marks goes to no other window", new ArrayList<>(), heard);
        assertTrue("it scrolls the Dock", view.contentTopPx() > at + 20f);
    }

    /** The finger lifts moving: the Dock glides on past it, and a finger that stops the glide presses nothing. */
    @Test
    public void aFlickCarriesTheRailOnAndAFingerStopsIt() {
        ControlBarView view = shortRail();
        // Frames come one at a time.
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        long t = SystemClock.uptimeMillis();
        touch(view, MotionEvent.ACTION_DOWN, t, t, 80f);
        for (int i = 1; i <= 5; i++) touch(view, MotionEvent.ACTION_MOVE, t, t + 10 * i, 80f - 12f * i);
        touch(view, MotionEvent.ACTION_UP, t, t + 55, 20f);
        float let = view.contentTopPx();
        for (int frame = 0; frame < 4; frame++) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
        float going = view.contentTopPx();
        assertTrue("on from " + let + ": " + going, going < let);
        tap(view, 45f);
        assertEquals("stopped at " + going, new ArrayList<>(), heard);
    }

    @Test
    public void aRailWithRoomForItsButtonsStandsStill() {
        ControlBarView view = shortRail();
        drag(view, 80f, 10f);
        view.measure(View.MeasureSpec.makeMeasureSpec(60, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 60, 200);
        assertFalse(view.railScrolls());
        assertEquals("nothing is left scrolled", 0f, view.contentTopPx(), 0f);
        assertInside(view);
    }
}
