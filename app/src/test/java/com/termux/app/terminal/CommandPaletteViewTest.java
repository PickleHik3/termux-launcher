package com.termux.app.terminal;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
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

        // Overflowing is the case that draws the fade, the fill that used to overhang both
        // bottom corner arcs as a near-opaque square-ended band.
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

    /**
     * The top fade's shader is modulated by the paint's alpha. It used to inherit whatever the
     * previous fill left, so it drew near-opaque on the caret's on half and faint on its off half:
     * the edge of an overflowing list blinked with the caret.
     */
    @Test
    public void topFade_drawsAtTheSameAlphaInBothHalvesOfTheCaretBlink() {
        CommandPaletteView view = palette();
        view.setRows(overflowingList(), 40);

        ReflectionHelpers.setField(view, "mCaretOn", true);
        FadeCanvas on = new FadeCanvas();
        view.draw(on);
        ReflectionHelpers.setField(view, "mCaretOn", false);
        FadeCanvas off = new FadeCanvas();
        view.draw(off);

        assertEquals("one fade with the caret on", 1, on.fadeAlphas.size());
        assertEquals("one fade with the caret off", 1, off.fadeAlphas.size());
        assertEquals("the caret's phase does not reach the fade", on.fadeAlphas.get(0),
            off.fadeAlphas.get(0));
        assertEquals("the gradient carries its own alpha", 255, (int) off.fadeAlphas.get(0));
    }

    /** Over the control bar's glass the palette has no glass of its own to deepen. */
    @Test
    public void topFade_isNotDrawnOverTheBarsGlass() {
        CommandPaletteView view = palette();
        view.setOverBarGlass(true);
        view.setRows(overflowingList(), 40);

        FadeCanvas canvas = new FadeCanvas();
        view.draw(canvas);

        assertTrue("no fade band over the bar", canvas.fadeAlphas.isEmpty());
    }

    /** An overflowing list rests on its last line, where the best match stands by the keyboard. */
    @Test
    public void anOverflowingListRestsOnTheBestMatchAtTheBottom() {
        CommandPaletteView view = palette();
        view.setRows(overflowingList(), 0);
        view.draw(new Canvas());

        float density = view.getResources().getDisplayMetrics().density;
        float content = (2f * CommandPaletteTiles.VERTICAL_PAD_DP + 60f * CommandPaletteTiles.TILE_H_DP
            + 59f * CommandPaletteTiles.TILE_GAP_DP) * density;
        float viewport = FRAME.height() - view.chromeHeight();
        assertEquals(content - viewport, view.scrollOffset(), 0.5f);
        assertTrue("rows wait above", view.drawsTopFade());
    }

    /** Selecting the topmost row scrolls up to it, and then nothing waits above. */
    @Test
    public void theTopmostRowSelectedScrollsToTheTop() {
        CommandPaletteView view = palette();
        view.setRows(overflowingList(), 59);
        view.draw(new Canvas());

        assertEquals(0f, view.scrollOffset(), 0f);
        assertFalse(view.drawsTopFade());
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

    /** Records the paint alpha of each rectangle drawn with a linear gradient: the top fade. */
    private static final class FadeCanvas extends Canvas {
        final List<Integer> fadeAlphas = new ArrayList<>();

        @Override
        public void drawRect(float left, float top, float right, float bottom, Paint paint) {
            // The colour's alpha: legacy graphics keep getAlpha() apart from setColor().
            if (paint.getShader() instanceof LinearGradient) fadeAlphas.add(Color.alpha(paint.getColor()));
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

    /** Enough rows that the list overflows its viewport and draws the top fade. */
    private static List<CommandPaletteView.Row> overflowingList() {
        List<CommandPaletteView.Row> rows = new ArrayList<>();
        for (int i = 0; i < 60; i++)
            rows.add(CommandPaletteView.Row.entry("row " + i, "description " + i, "", true));
        return rows;
    }
}
