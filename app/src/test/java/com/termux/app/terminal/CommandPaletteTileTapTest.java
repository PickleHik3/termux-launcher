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

/** A tap opens the tile under it: the best match stands beside the search line, the rest above. */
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

    /** The middle of the {@code line}th line, counted up from the search line. */
    private static float lineY(CommandPaletteView view, int line) {
        float density = view.getResources().getDisplayMetrics().density;
        return view.filterBand().top - (CommandPaletteTiles.VERTICAL_PAD_DP + CommandPaletteTiles.TILE_H_DP / 2f
            + line * (CommandPaletteTiles.TILE_H_DP + CommandPaletteTiles.TILE_GAP_DP)) * density;
    }

    /** Taps along a line's middle from the frame's start to its end: the tiles it opens, in order. */
    private List<String> hitsAlong(CommandPaletteView view, int line) {
        float density = view.getResources().getDisplayMetrics().density;
        float y = lineY(view, line);
        long t = SystemClock.uptimeMillis();
        List<String> hits = new ArrayList<>();
        for (float x = 8f * density; x < view.getWidth() - 8f * density; x += 4f * density) {
            calls.clear();
            view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
            view.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0));
            for (String call : calls)
                if (call.startsWith("row ") && (hits.isEmpty() || !hits.get(hits.size() - 1).equals(call)))
                    hits.add(call);
        }
        return hits;
    }

    /** A drag that has nothing to scroll opens nothing, whichever way it goes (review P2). */
    @Test public void aDragOverATileOpensNothing() {
        CommandPaletteView view = palette("f");
        float density = view.getResources().getDisplayMetrics().density;
        float x = 8f * density + 30f * density;
        float y = lineY(view, 0);
        long t = SystemClock.uptimeMillis();
        calls.clear();
        float far = 20f * density;
        for (float[] by : new float[][] {{0f, -far}, {far, 0f}}) {
            view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
            view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x + by[0], y + by[1], 0));
            view.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x + 2f, y, 0));
        }
        // A quick flick, with no move told between the press and the release.
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, lineY(view, 1), 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0));
        assertEquals(Arrays.asList(), calls);
    }

    @Test public void theTilesStandTwoToALineFromTheSearchLineUp() {
        CommandPaletteView view = palette("f");
        assertEquals(Arrays.asList("row 0", "row 1"), hitsAlong(view, 0));
        assertEquals(Arrays.asList("row 2", "row 3"), hitsAlong(view, 1));
    }
}
