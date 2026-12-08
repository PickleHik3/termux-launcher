package com.termux.app.terminal;

import android.app.Application;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;

/** A tap opens the row under it: rows are full width and stack upward from the first. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class,
    qualifiers = "w360dp-h640dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CommandPaletteTileTapTest {

    private final List<String> calls = new ArrayList<>();

    private final CommandPaletteView.Callbacks callbacks = new CommandPaletteView.Callbacks() {
        @Override public void onRowTapped(int index) { calls.add("row " + index); }
        @Override public void onRowActionTapped(int index) { calls.add("chip " + index); }
        @Override public void onRowLongPressed(int index) { calls.add("long " + index); }
        @Override public void onOutsideTapped() { calls.add("outside"); }
    };

    private CommandPaletteView palette(String query) {
        CommandPaletteView view = new CommandPaletteView(ApplicationProvider.getApplicationContext());
        float density = view.getResources().getDisplayMetrics().density;
        view.setCallbacks(callbacks);
        view.setQuery(query, "Search, or > for actions");
        view.setRows(Arrays.asList(
            CommandPaletteView.Row.entry("Terminal", null, "", true),
            CommandPaletteView.Row.entry("Assistant", null, "", true),
            CommandPaletteView.Row.entry("Firefox", null, "", true),
            CommandPaletteView.Row.entry("WhatsApp", null, "", true)), 0);
        int width = Math.round(360f * density);
        int height = Math.round(640f * density);
        view.setModalBounds(new RectF(0f, 0f, width, height));
        view.setFrame(new RectF(8f * density, 200f * density, width - 8f * density,
            560f * density), 26f, 1f, 1f);
        view.layout(0, 0, width, height);
        // Drawn once, as on screen, so the tiles are placed.
        view.draw(new android.graphics.Canvas(
            android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)));
        return view;
    }

    /** Taps down a vertical line at {@code share} of the frame's width; the first row it opens. */
    private String firstHitDownTheLine(CommandPaletteView view, float share) {
        float density = view.getResources().getDisplayMetrics().density;
        float left = 8f * density;
        float right = view.getWidth() - 8f * density;
        float x = left + (right - left) * share;
        long t = SystemClock.uptimeMillis();
        for (float y = 200f * density; y < 560f * density; y += 4f * density) {
            calls.clear();
            view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
            view.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0));
            for (String call : calls) if (call.startsWith("row ")) return call;
        }
        return "none";
    }

    /** The same line read to its end: the lowest row a tap opens. */
    private String lastHitDownTheLine(CommandPaletteView view, float share) {
        float density = view.getResources().getDisplayMetrics().density;
        float x = 8f * density + (view.getWidth() - 16f * density) * share;
        long t = SystemClock.uptimeMillis();
        String last = "none";
        for (float y = 200f * density; y < 560f * density; y += 4f * density) {
            calls.clear();
            view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
            view.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0));
            for (String call : calls) if (call.startsWith("row ")) last = call;
        }
        return last;
    }

    @Test public void aRowTakesTheWholeWidth() {
        CommandPaletteView view = palette("f");
        assertEquals(firstHitDownTheLine(view, 0.25f), firstHitDownTheLine(view, 0.75f));
    }

    @Test public void theLastRowStandsOnTopAndTheFirstOnTheBottomEdge() {
        CommandPaletteView view = palette("f");
        assertEquals("row 3", firstHitDownTheLine(view, 0.5f));
        assertEquals("row 0", lastHitDownTheLine(view, 0.5f));
    }
}
