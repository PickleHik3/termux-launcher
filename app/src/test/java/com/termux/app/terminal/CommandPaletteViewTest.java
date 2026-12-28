package com.termux.app.terminal;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.provider.Settings;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Robolectric 4.13 runs LEGACY graphics, so Canvas and Path are shadow no-ops: no test here can
 * prove the palette's corners are actually clipped — that is on-device work. What these do cover is
 * that every drawing mode still completes, which is what guards the cached frame path against
 * rewind and null bugs, plus the pure height arithmetic. Cases opt in to native
 * graphics, since their widths come from real text metrics.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class CommandPaletteViewTest {

    private static final RectF FRAME = new RectF(20f, 40f, 400f, 460f);

    @Test
    public void draw_completesInListModeWithAndWithoutOverflow() {
        CommandPaletteView view = palette();

        view.setRows(shortList(), 1);
        view.draw(new Canvas());

        // Overflowing scrolls the lines under the frame's clip.
        view.setRows(overflowingList(), 40);
        view.draw(new Canvas());
    }

    @Test
    public void draw_completesInArgumentMode() {
        CommandPaletteView view = palette();
        view.setRows(Collections.singletonList(
            CommandPaletteView.Row.notice("type a name")), -1);
        view.setArgumentMode(true, "name", "wo");

        view.draw(new Canvas());
    }

    @Test
    public void draw_survivesAFrameThatMovesBetweenPasses() {
        // The frame path is cached, so a moved or resized frame that failed to mark it dirty would
        // keep clipping to the old rectangle.
        CommandPaletteView view = palette();
        view.setRows(overflowingList(), 3);
        view.draw(new Canvas());

        view.setFrame(new RectF(0f, 0f, 200f, 120f), 8f, 1f, 1f);
        view.draw(new Canvas());

        view.setFrame(new RectF(), 0f, 1f, 1f);
        view.draw(new Canvas());
    }

    /**
     * The blink runs only while the palette is open. Legacy graphics cannot show whether a bar was
     * painted, but this is the one thing in the view that would otherwise tick on forever, so what
     * matters is that it is started and stopped at all — and that both halves still draw.
     */
    @Test
    public void caretBlink_runsWhileOpenAndStopsWhenThePaletteCloses() {
        CommandPaletteView view = palette();
        view.setRows(shortList(), 1);

        view.setCaretBlinking(true);
        assertTrue(view.isCaretBlinking());
        view.draw(new Canvas());

        view.setCaretBlinking(false);
        assertFalse("a closed palette leaves nothing posted", view.isCaretBlinking());
        view.draw(new Canvas());

        // Typing restarts the phase rather than letting an off half swallow the caret; it must not
        // start one on a palette that is closed.
        view.setQuery("wor", "search");
        view.setQueryCursor(3);
        assertFalse(view.isCaretBlinking());
        view.draw(new Canvas());
    }

    /** With animations turned off the caret is shown steady instead of blinking. */
    @Test
    public void caretBlink_isSteadyWhenAnimationsAreOff() {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext().getContentResolver(),
            Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        try {
            CommandPaletteView view = palette();
            view.setRows(shortList(), 1);

            view.setCaretBlinking(true);
            assertFalse("no motion nobody asked for", view.isCaretBlinking());
            view.draw(new Canvas());
        } finally {
            Settings.Global.putFloat(
                ApplicationProvider.getApplicationContext().getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        }
    }

    /** The results start on the best match, unscrolled, however many follow it. */
    @Test
    public void theResultsStartOnTheBestMatch() {
        CommandPaletteView view = palette();
        view.setRows(overflowingList(), 0);
        view.draw(new Canvas());

        assertEquals(0f, view.scrollOffset(), 0f);
    }

    /**
     * Selecting a tile above the card's edge scrolls the lines just far enough to show it whole, and
     * the results stay four lines tall however many there are.
     */
    @Test
    public void aTileSelectedPastTheEdgeScrollsIntoView() {
        CommandPaletteView view = palette();
        view.setRows(overflowingList(), 59);
        view.draw(new Canvas());

        float density = view.getResources().getDisplayMetrics().density;
        assertTrue("the lines scrolled", view.scrollOffset() > FRAME.height());
        assertEquals("four lines for sixty results", 216f * density, view.wantedResultsHeight(), 0.01f);
    }

    /** Walking back to a tile already in view keeps the lines where they are (review P2). */
    @Test
    public void walkingBackToATileInViewKeepsTheScroll() {
        CommandPaletteView view = palette();
        java.util.List<CommandPaletteView.Row> rows = overflowingList();
        view.setRows(rows, 20);
        view.draw(new Canvas());
        float scrolled = view.scrollOffset();
        assertTrue("the lines scrolled", scrolled > 0f);

        view.setRows(rows, 18);
        view.draw(new Canvas());

        assertEquals("the tile below was in view", scrolled, view.scrollOffset(), 0.01f);
    }

    /**
     * The caret is as tall as the query it sits in. It used to take its height from a shared paint
     * that the list's section headers had last sized, so after a frame with a header it stood a
     * quarter of the query's height, shorter than the "S" of "Search".
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void caret_isAsTallAsTheQueryAfterASectionHeaderWasDrawn() {
        CommandPaletteView view = palette();
        view.setRows(shortList(), 1);
        view.draw(new Canvas());

        float caret = caretHeight(view);
        float density = view.getResources().getDisplayMetrics().density;
        float scaled = view.getResources().getDisplayMetrics().scaledDensity;
        // The query is 16sp; its line is taller than its size, and the caret stands 0.78 of it
        // above the baseline and 2dp below.
        assertTrue("caret " + caret + "px is shorter than the 16sp query",
            caret >= 16f * scaled * 0.78f + 2f * density);
    }

    /** A name too long for its tile goes on a second line, whole: German settings are one hyphenated word. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aLongNameBreaksAtASpaceOrAfterAHyphen() {
        assertEquals(Arrays.asList("Android-", "Einstellungen"), drawnWords("Android-Einstellungen"));
        assertEquals(Arrays.asList("Terminal", "Workspace 1"), drawnWords("Terminal · Workspace 1"));
        assertEquals(Collections.singletonList("Maps"), drawnWords("Maps"));
    }

    /** What the one tile named {@code name} writes, line by line, beside an icon and a call button. */
    private static List<String> drawnWords(String name) {
        CommandPaletteView view = palette();
        view.setRows(Collections.singletonList(CommandPaletteView.Row.entry(name, null, "", true,
            new android.graphics.drawable.ColorDrawable(0xFF000000),
            new CommandPaletteView.Row.Action(new android.graphics.drawable.ColorDrawable(0xFF000000)))), 0);
        List<String> words = new ArrayList<>();
        view.draw(new Canvas(Bitmap.createBitmap(420, 920, Bitmap.Config.ARGB_8888)) {
            @Override public void drawText(String text, int start, int end, float x, float y, Paint paint) {
                words.add(text.substring(start, end));
            }
            @Override public void drawText(String text, float x, float y, Paint paint) {
                words.add(text);
            }
        });
        // The query line writes too: only the tile's words stay.
        words.removeIf(word -> !name.contains(word) || word.isEmpty());
        return words;
    }

    /** A white phone vanished on the light theme's pale call button. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "notnight")
    public void theCallButtonsPhoneReadsOnTheButtonInLight() {
        CommandPaletteView view = palette();
        view.refreshPalette();
        view.setRows(Collections.singletonList(CommandPaletteView.Row.entry("Ann", null, "", true, null,
            new CommandPaletteView.Row.Action(new android.graphics.drawable.ColorDrawable(0xFFFFFFFF)))), 0);
        Bitmap shot = Bitmap.createBitmap(420, 920, Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(shot));
        android.util.SparseArray<RectF> chips = ReflectionHelpers.getField(view, "mActionRects");
        RectF chip = chips.get(0);
        int phone = shot.getPixel(Math.round(chip.centerX()), Math.round(chip.centerY()));
        int button = shot.getPixel(Math.round(chip.centerX()), Math.round(chip.top + 3f));
        assertTrue(Integer.toHexString(phone) + " on " + Integer.toHexString(button),
            androidx.core.graphics.ColorUtils.calculateContrast(phone | 0xFF000000, button | 0xFF000000) >= 3.0);
    }

    /** The one rectangle drawn only in the caret's on half. */
    private static float caretHeight(CommandPaletteView view) {
        ReflectionHelpers.setField(view, "mCaretOn", true);
        RectCanvas on = new RectCanvas();
        view.draw(on);
        ReflectionHelpers.setField(view, "mCaretOn", false);
        RectCanvas off = new RectCanvas();
        view.draw(off);
        List<RectF> extra = new ArrayList<>(on.rects);
        extra.removeAll(off.rects);
        assertEquals("one caret", 1, extra.size());
        return extra.get(0).height();
    }

    private static final class RectCanvas extends Canvas {
        final List<RectF> rects = new ArrayList<>();

        RectCanvas() {
            super(Bitmap.createBitmap(420, 920, Bitmap.Config.ARGB_8888));
        }

        @Override
        public void drawRect(float left, float top, float right, float bottom, Paint paint) {
            rects.add(new RectF(left, top, right, bottom));
            super.drawRect(left, top, right, bottom, paint);
        }
    }

    /** The open frame on this screen: the full width less the controller's 14 dp sides. */
    private static RectF openFrame(CommandPaletteView view) {
        float density = view.getResources().getDisplayMetrics().density;
        float side = 14f * density;
        return new RectF(side, 40f * density,
            view.getResources().getDisplayMetrics().widthPixels - side, 240f * density);
    }

    private static CommandPaletteView palette() {
        CommandPaletteView view = new CommandPaletteView(
            ApplicationProvider.getApplicationContext());
        view.setHeader("3 results", "apps");
        view.setQuery("wo", "search");
        view.setQueryCursor(2);
        view.setModalBounds(new RectF(0f, 0f, 420f, 920f));
        // Radius large enough that the corner arcs are the whole point of the clip.
        view.setFrame(FRAME, 26f, 1f, 1f);
        view.layout(0, 0, 420, 920);
        return view;
    }

    private static List<CommandPaletteView.Row> shortList() {
        return Arrays.asList(
            CommandPaletteView.Row.category("apps"),
            CommandPaletteView.Row.entry("work", "hold to bind a key", "C-A-w", true),
            CommandPaletteView.Row.entry("mail", null, "", false));
    }

    /**
     * A pull down brings in the lines above: the finger's own distance, and no further than the last
     * line.
     */
    @Test
    public void pullingDownBringsInTheLinesAbove() {
        CommandPaletteView view = palette();
        view.setCallbacks(new CommandPaletteView.Callbacks() {
            @Override public void onRowTapped(int index) { }
            @Override public void onRowActionTapped(int index) { }
            @Override public void onRowLongPressed(int index) { }
            @Override public void onOutsideTapped() { }
        });
        view.setRows(overflowingList(), 0);
        view.draw(new Canvas());
        float y = view.filterBand().top - 60f;
        long t = android.os.SystemClock.uptimeMillis();
        view.onTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, 60f, y - 100f, 0));
        view.onTouchEvent(android.view.MotionEvent.obtain(t, t + 20, android.view.MotionEvent.ACTION_MOVE, 60f, y - 50f, 0));
        view.onTouchEvent(android.view.MotionEvent.obtain(t, t + 40, android.view.MotionEvent.ACTION_MOVE, 60f, y, 0));
        assertEquals(100f, view.scrollOffset(), 0.01f);
        view.onTouchEvent(android.view.MotionEvent.obtain(t, t + 60, android.view.MotionEvent.ACTION_MOVE, 60f, y - 300f, 0));
        assertEquals("the best match is the end", 0f, view.scrollOffset(), 0f);
    }

    /** Enough rows that the lines overflow the card's height. */
    private static List<CommandPaletteView.Row> overflowingList() {
        List<CommandPaletteView.Row> rows = new ArrayList<>();
        for (int i = 0; i < 60; i++)
            rows.add(CommandPaletteView.Row.entry("row " + i, "description " + i, "", true));
        return rows;
    }
}
