package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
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
import com.termux.app.tiling.WindowKind;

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

    /** A Workspace's bar in one row, given {@code rows} (null: never told of a layout). */
    private ControlBarView bar(@Nullable DockButtonRows rows, boolean typing) {
        ControlBarView view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { heard.add("mark " + index); }
            @Override public void onTool(@NonNull ControlBarTool tool) { heard.add("tool " + tool); }
            @Override public void onPinnedApp(int index) { heard.add("app " + index); }
            @Override public void onBarHeld() { heard.add("bar held"); }
        });
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL), new ControlBarFront.Window(2, WindowKind.SHELL)), 1)));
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
        return DockButtonRows.of(DockButtonRowsTest.terminalWithKeys());
    }

    @Test
    public void theShippedLayoutIsTheDockAsItWas() {
        ControlBarView before = bar(null, false);
        ControlBarView shipped = bar(DockButtonRows.of(DockLayoutDefaults.terminal()), false);
        assertEquals(52, before.morphBoundsPx());
        assertEquals(before.morphBoundsPx(), shipped.morphBoundsPx());
        for (ControlBarRows.Zone zone : ControlBarRows.Zone.values()) {
            assertEquals(zone.toString(), before.zoneBounds(zone), shipped.zoneBounds(zone));
        }
        assertTrue(shipped.mButtonCells.isEmpty());
        assertEquals(52, bar(null, true).morphBoundsPx());
    }

    @Test
    public void aKeyRowMarkedKeyboardDownStandsUnderTheWorkspaceRow() {
        ControlBarView before = bar(null, false);
        ControlBarView view = bar(withKeys(), false);
        // The one height policy: the row and its padding, and the key row.
        assertEquals(52 + 44, view.morphBoundsPx());
        assertEquals(Math.round(ControlBarPlacement.thicknessDp(ControlBarForm.ONE_ROW,
            ControlBarPlacement.Place.WORKSPACE, false, true, 44f)), view.morphBoundsPx());
        // The Workspace row keeps its place and size at the top of the card.
        for (ControlBarRows.Zone zone : ControlBarRows.Zone.values()) {
            assertEquals(zone.toString(), before.zoneBounds(zone), view.zoneBounds(zone));
        }
        // Nine keys over ten cells between the card's sides, each its whole cell and the row's height.
        assertEquals(9, view.mButtonCells.size());
        float side = ControlBarView.SIDE_PAD_DP;
        float cell = (WIDTH - 2 * side) / 10f;
        float top = ControlBarPlacement.PAD_DP + ControlBarPlacement.ROW_DP;
        assertEquals(new RectF(side, top, side + cell, top + 44f), view.mButtonCells.get(0));
        assertEquals("left", view.mButtonItems.get(4).button().tap().value());
        assertEquals(side + 5 * cell, view.mButtonCells.get(4).left, 0.01f);
        assertEquals(WIDTH - side, view.mButtonCells.get(8).right, 0.01f);
        assertEquals(new RectF(side, top, WIDTH - side, top + 44f), view.mButtonsBelow);
        assertTrue(view.mButtonsAbove.isEmpty());
    }

    @Test
    public void typingShowsTheRowMarkedTyping() {
        ControlBarView view = bar(withKeys(), true);
        assertEquals(52 + 44, view.morphBoundsPx());
        assertEquals(3, view.mButtonCells.size());
        assertEquals("f1", view.mButtonItems.get(0).button().tap().value());
        // A layout whose only key row is marked keyboard down has none while typing.
        java.util.List<com.termux.app.controlbar.dock.DockRow> rows =
            new ArrayList<>(DockLayoutDefaults.terminal().rows());
        rows.add(DockButtonRowsTest.keyRow(com.termux.app.controlbar.dock.DockRow.Show.KEYBOARD_DOWN));
        DockButtonRows downOnly = DockButtonRows.of(com.termux.app.controlbar.dock.DockLayout.of(rows));
        ControlBarView typing = bar(downOnly, true);
        assertEquals(52, typing.morphBoundsPx());
        assertTrue(typing.mButtonCells.isEmpty());
    }

    @Test
    public void theKeyboardMorphsTheRoomThroughThePolicy() {
        java.util.List<com.termux.app.controlbar.dock.DockRow> rows =
            new ArrayList<>(DockLayoutDefaults.terminal().rows());
        rows.add(DockButtonRowsTest.keyRow(com.termux.app.controlbar.dock.DockRow.Show.KEYBOARD_DOWN));
        ControlBarView view = bar(DockButtonRows.of(com.termux.app.controlbar.dock.DockLayout.of(rows)), false);
        assertEquals(96, view.morphBoundsPx());
        view.setTyping(true);
        // Detached, the morph lands at once: the room the layout keeps for typing.
        assertEquals(52, view.morphBoundsPx());
        view.setButtonRows(DockButtonRows.NONE);
        view.setTyping(false);
        assertEquals(52, view.morphBoundsPx());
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

    @Test
    public void drawingRecordsTheRowsWithoutFailing() {
        ControlBarView view = bar(withKeys(), false);
        view.setModifierLook(0, DockButtonLook.State.ARMED);
        view.setModifierLook(1, DockButtonLook.State.LOCKED);
        view.setWindowInFront(false);
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(WIDTH, 96,
            android.graphics.Bitmap.Config.ARGB_8888);
        view.draw(new android.graphics.Canvas(bitmap));
        bitmap.recycle();
    }
}
