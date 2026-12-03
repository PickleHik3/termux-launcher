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

import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockRow;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The readings block of the Dock grid shows what fits its span, in both styles, and refits as the weather arrives. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarReadingFitTest {

    private static final int WIDTH = 388;
    private static final float CELL = (WIDTH - 2 * ControlBarView.SIDE_PAD_DP) / DockLayout.DEFAULT_CELLS;

    private final List<String> heard = new ArrayList<>();
    private ControlBarView view;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) {}
            @Override public void onTool(@NonNull ControlBarTool tool) {}
            @Override public void onPinnedApp(int index) {}
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) {}
            @Override public void onBarHeld() {}
            @Override public boolean onAzRaise(float downRawX) { return true; }
            @Override public void onAzTrack(float rawX, float rawY) {}
            @Override public void onAzRelease(float rawX, float rawY) {}
            @Override public void onReading(@androidx.annotation.Nullable ReadingKind kind) { heard.add(kind == null ? "next" : kind.name()); }
        });
    }

    private static float cellFrom(int cell) {
        return ControlBarView.SIDE_PAD_DP + cell * CELL;
    }

    private void show(int first, int cells, ReadingGlyphs glyphs) {
        view.setReadingGlyphs(glyphs);
        view.setReading(true, ReadingFormat.percent(ReadingKind.CPU, 42));
        List<DockRow> rows = new ArrayList<>();
        rows.add(DockRow.of(DockRow.Show.KEYBOARD_DOWN, true,
            Arrays.asList(DockItem.block(DockBlock.READINGS, first, cells))));
        rows.add(DockLayoutDefaults.home(true, false, false).rows().get(1));
        view.setButtonRows(DockButtonRows.of(DockLayout.of(rows), DockLayoutDefaults.home(true, false, false)));
        view.setRows(ControlBarRows.of(ControlBarFront.home(1, 0)));
        lay();
    }

    private void lay() {
        float dp = view.layoutDp(false);
        int height = Float.isNaN(dp) ? 120 : Math.round(dp);
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, height);
        view.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(WIDTH, height,
            android.graphics.Bitmap.Config.ARGB_8888)));
    }

    private void tap(float x, float y) {
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x, y, 0));
    }

    /** Calm in a span too narrow for its whole line keeps the readings that fit, inside the span. */
    @Test public void narrowCalmSpan() {
        view.setStatusStyle(true);
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(42, 60, 80, false, "21°");
        glyphs.setShape(true, true, true, false);
        show(7, 3, glyphs);

        RectF pill = view.zoneBounds(ControlBarRows.Zone.READING);
        assertFalse(pill.isEmpty());
        assertTrue("the pill " + pill + " stays in its span", pill.left >= cellFrom(7) - 0.5f
            && pill.right <= cellFrom(10) + 0.5f);
        // Every point across the span: the dropped readings (the weather first) are no target.
        float y = pill.centerY();
        for (float x = pill.left; x <= pill.right; x += 2f) tap(x, y);
        assertFalse(heard.toString(), heard.contains(ReadingKind.WEATHER.name()));
    }

    /** Memory switched off leaves room: the battery a narrow span had dropped is a target again. */
    @Test public void disablingRamRestoresBattery() {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(42, 60, 80, false, "");
        glyphs.setShape(true, true, true, false);
        show(0, 4, glyphs);
        RectF pill = view.zoneBounds(ControlBarRows.Zone.READING);
        heard.clear();
        tap(pill.right - 1f, pill.centerY());
        String before = heard.toString();

        glyphs.setShape(true, false, true, false);
        view.setReadingGlyphs(glyphs);
        lay();
        pill = view.zoneBounds(ControlBarRows.Zone.READING);
        assertTrue("the pill stays in its span", pill.right <= cellFrom(4) + 0.5f);
        heard.clear();
        tap(pill.right - 1f, pill.centerY());
        assertTrue("the battery is a target with memory off (was " + before + "): " + heard,
            heard.contains(ReadingKind.BATTERY.name()));
    }

    /** The first temperature after the grid was placed refits it: the weather shows where it fits. */
    @Test public void weatherArrivesAfterPlacement() {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(42, 60, 80, false, "");
        glyphs.setShape(true, true, true, false);
        show(0, 10, glyphs);
        float without = view.zoneBounds(ControlBarRows.Zone.READING).width();

        glyphs.update(42, 60, 80, false, "21°");
        view.setReadingGlyphs(glyphs);
        float with = view.zoneBounds(ControlBarRows.Zone.READING).width();
        assertTrue("the weather widens the pill (" + without + " < " + with + ")", with > without);
        assertEquals(true, with <= cellFrom(10) + 0.5f);
    }
}
