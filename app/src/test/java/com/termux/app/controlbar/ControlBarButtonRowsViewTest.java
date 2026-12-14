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
            @Override public void onBarHeld() { heard.add("bar held"); }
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
    public void theKeyboardMorphsTheRoomThroughThePolicy() {
        java.util.List<com.termux.app.controlbar.dock.DockRow> rows =
            new ArrayList<>(DockLayoutDefaults.terminal().rows());
        rows.add(DockButtonRowsTest.keyRow(com.termux.app.controlbar.dock.DockRow.Show.KEYBOARD_DOWN));
        ControlBarView view = bar(DockButtonRows.of(com.termux.app.controlbar.dock.DockLayout.of(rows),
            ControlBarPlacement.Place.WORKSPACE), false);
        int down = Math.round(2 * ControlBarPlacement.PAD_DP + APPS_ROW + 44f);
        int up = Math.round(2 * ControlBarPlacement.PAD_DP + APPS_ROW);
        assertEquals(down, view.morphBoundsPx());
        view.setTyping(true);
        // Detached, the morph lands at once: the room the layout keeps for typing.
        assertEquals(up, view.morphBoundsPx());
        view.setTyping(false);
        assertEquals(down, view.morphBoundsPx());
        view.setButtonRows(DockButtonRows.NONE);
        assertEquals(0, view.morphBoundsPx());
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
            @Override public void onBarHeld() { heard.add("bar held"); }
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

    @Test
    public void drawingRecordsTheRowsWithoutFailing() {
        ControlBarView view = bar(withKeys(), false);
        view.setModifierLook(0, DockButtonLook.State.ARMED);
        view.setModifierLook(1, DockButtonLook.State.LOCKED);
        view.setKeyTarget(false);
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(WIDTH, 128,
            android.graphics.Bitmap.Config.ARGB_8888);
        view.draw(new android.graphics.Canvas(bitmap));
        bitmap.recycle();
    }
}
