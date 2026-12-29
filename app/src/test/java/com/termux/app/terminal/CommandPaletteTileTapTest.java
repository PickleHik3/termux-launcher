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

    /**
     * When the next swipe starts. The clock stands still here, and the simulated velocity tracker, shared
     * by every test, counts what earlier swipes left behind when a new one has the same times.
     */
    private static long sNextSwipe = 10_000;

    private final CommandPaletteView.Callbacks callbacks = new CommandPaletteView.Callbacks() {
        @Override public void onRowTapped(int index) { calls.add("row " + index); }
        @Override public void onRowActionTapped(int index) { calls.add("chip " + index); }
        @Override public void onRowLongPressed(int index) { calls.add("long " + index); }
        @Override public void onOutsideTapped() { calls.add("outside"); }
        @Override public void onSwipedDown() { calls.add("down"); }
    };

    private CommandPaletteView palette(String query) {
        return palette(query, Arrays.asList(
            CommandPaletteView.Row.entry("Terminal", null, "", true),
            CommandPaletteView.Row.entry("Assistant", null, "", true),
            CommandPaletteView.Row.entry("Firefox", null, "", true),
            CommandPaletteView.Row.entry("WhatsApp", null, "", true)));
    }

    private CommandPaletteView palette(String query, List<CommandPaletteView.Row> rows) {
        CommandPaletteView view = new CommandPaletteView(ApplicationProvider.getApplicationContext());
        float density = view.getResources().getDisplayMetrics().density;
        view.setCallbacks(callbacks);
        view.setQuery(query, "Search, or > for actions");
        view.setRows(rows, 0);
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
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, lineY(view, 1), 0));
        assertEquals(Arrays.asList(), calls);
    }

    /** What a finger straight from one point to the other in {@code ms}, held there, then let go, asks for. */
    private List<String> swipe(CommandPaletteView view, float x, float y, float toX, float toY, int ms, int heldMs) {
        calls.clear();
        long t = sNextSwipe;
        sNextSwipe += 10_000;
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        for (int at = 10; at <= ms + heldMs; at += 10) {
            float way = Math.min(1f, at / (float) ms);
            view.onTouchEvent(MotionEvent.obtain(t, t + at, MotionEvent.ACTION_MOVE,
                x + (toX - x) * way, y + (toY - y) * way, 0));
        }
        view.onTouchEvent(MotionEvent.obtain(t, t + ms + heldMs, MotionEvent.ACTION_UP, toX, toY, 0));
        return new ArrayList<>(calls);
    }

    /** Reported on Discord, 2026-12-29: the card closed only from above it or by the keyboard's handle. */
    @Test public void aSwipeDownAnywhereOnTheCardPutsItAway() {
        CommandPaletteView view = palette("f");
        float density = view.getResources().getDisplayMetrics().density;
        float x = 60f * density, far = 60f * density;
        for (float y : new float[] {lineY(view, 0), lineY(view, 1), view.filterBand().centerY(), 210f * density})
            assertEquals("from " + y, Arrays.asList("down"), swipe(view, x, y, x, y + far, 160, 0));
        // A flick is short and quick, and can be told with no move in between.
        float y = lineY(view, 0);
        assertEquals(Arrays.asList("down"), swipe(view, x, y, x, y + 20f * density, 30, 0));
        long t = SystemClock.uptimeMillis();
        calls.clear();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y + far, 0));
        assertEquals(Arrays.asList("down"), calls);
    }

    @Test public void aSwipeThatIsNotDownLeavesTheCard() {
        CommandPaletteView view = palette("f");
        float density = view.getResources().getDisplayMetrics().density;
        float x = 60f * density, y = lineY(view, 1);
        assertEquals("too short", Arrays.asList(), swipe(view, x, y, x, y + 20f * density, 300, 200));
        assertEquals("sideways", Arrays.asList(), swipe(view, x, y, x + 150f * density, y + 60f * density, 160, 0));
        assertEquals("up", Arrays.asList(), swipe(view, x, y, x, y - 60f * density, 160, 0));
    }

    /** A pull down brings in the results above first; from their end the next one closes. */
    @Test public void aLongListScrollsToItsEndBeforeASwipePutsTheCardAway() {
        List<CommandPaletteView.Row> rows = new ArrayList<>();
        for (int i = 0; i < 40; i++) rows.add(CommandPaletteView.Row.entry("App " + i, null, "", true));
        CommandPaletteView view = palette("a", rows);
        float density = view.getResources().getDisplayMetrics().density;
        float x = 60f * density, y = lineY(view, 4);
        assertEquals(Arrays.asList(), swipe(view, x, y, x, y + 100f * density, 200, 200));
        assertEquals(100f * density, view.scrollOffset(), 1f);
        assertEquals("the search line has nothing to scroll", Arrays.asList("down"),
            swipe(view, x, view.filterBand().centerY(), x, view.filterBand().centerY() + 60f * density, 160, 0));
        float end = view.scrollOffset();
        List<String> asked = swipe(view, x, y, x, y + 100f * density, 200, 200);
        while (view.scrollOffset() != end) {
            assertEquals("while it scrolls", Arrays.asList(), asked);
            end = view.scrollOffset();
            asked = swipe(view, x, y, x, y + 100f * density, 200, 200);
        }
        assertEquals(Arrays.asList("down"), asked);
        assertEquals("up scrolls back", Arrays.asList(), swipe(view, x, y, x, y - 100f * density, 200, 200));
        assertEquals(end - 100f * density, view.scrollOffset(), 1f);
    }

    /** At the list's end, a finger that dips down first still scrolls it as it goes up. */
    @Test public void aDipBeforeTheWayUpStillScrolls() {
        List<CommandPaletteView.Row> rows = new ArrayList<>();
        for (int i = 0; i < 40; i++) rows.add(CommandPaletteView.Row.entry("App " + i, null, "", true));
        CommandPaletteView view = palette("a", rows);
        float density = view.getResources().getDisplayMetrics().density;
        float x = 60f * density, y = lineY(view, 4);
        float end = -1f;
        while (view.scrollOffset() != end) {
            end = view.scrollOffset();
            swipe(view, x, y, x, y + 100f * density, 200, 200);
        }
        calls.clear();
        long t = sNextSwipe;
        sNextSwipe += 10_000;
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_MOVE, x, y + 20f * density, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 200, MotionEvent.ACTION_MOVE, x, y - 100f * density, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 400, MotionEvent.ACTION_UP, x, y - 100f * density, 0));
        assertEquals(Arrays.asList(), calls);
        assertEquals(end - 100f * density, view.scrollOffset(), 1f);
    }

    /** A swipe from above the card that ends on a tile puts the card away; it opened that tile. */
    @Test public void aSwipeFromAboveOntoATileDoesNotOpenIt() {
        CommandPaletteView view = palette("f");
        float density = view.getResources().getDisplayMetrics().density;
        float x = 60f * density;
        assertEquals(Arrays.asList("outside"), swipe(view, x, 120f * density, x, lineY(view, 1), 200, 100));
        assertEquals("a tap on it still does", Arrays.asList("row 2"),
            swipe(view, x, lineY(view, 1), x, lineY(view, 1), 40, 0));
    }

    @Test public void theTilesStandTwoToALineFromTheSearchLineUp() {
        CommandPaletteView view = palette("f");
        assertEquals(Arrays.asList("row 0", "row 1"), hitsAlong(view, 0));
        assertEquals(Arrays.asList("row 2", "row 3"), hitsAlong(view, 1));
    }
}
