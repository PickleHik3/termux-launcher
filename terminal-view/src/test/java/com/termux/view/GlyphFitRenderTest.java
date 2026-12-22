package com.termux.view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * What the terminal draws for characters whose font gives them another width than their cells: never
 * distorted, always on the grid, and in as few draws as plain text.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class GlyphFitRenderTest {

    private static final int TEXT_SIZE = 37;

    /** One piece of text that reached the canvas, with the size and place it was drawn at. */
    private static final class Draw {
        String text;
        float left;
        float advance;
        float size;

        float right() {
            return left + advance;
        }
    }

    private static final class RecordingCanvas extends Canvas {
        final List<Draw> draws = new ArrayList<>();

        RecordingCanvas() {
            super(Bitmap.createBitmap(1200, 400, Bitmap.Config.ARGB_8888));
        }

        @Override
        public void drawTextRun(char[] text, int index, int count, int contextIndex,
                                int contextCount, float x, float y, boolean isRtl, Paint paint) {
            Draw draw = new Draw();
            draw.text = new String(text, index, count);
            draw.left = x;
            draw.size = paint.getTextSize();
            draw.advance = paint.getTextRunAdvances(text, index, count, index, count, false, null, 0);
            if (!draw.text.trim().isEmpty()) draws.add(draw);
            super.drawTextRun(text, index, count, contextIndex, contextCount, x, y, isRtl, paint);
        }

        @Override
        public void scale(float sx, float sy) {
            assertEquals("a glyph was stretched on one axis", sx, sy, 0f);
            super.scale(sx, sy);
        }

        Draw of(String text) {
            for (Draw draw : draws) if (draw.text.trim().equals(text)) return draw;
            throw new AssertionError("nothing drew \"" + text + "\"");
        }
    }

    private static RecordingCanvas render(TerminalRenderer renderer, String text) {
        TerminalEmulator emulator = new TerminalEmulator(new SilentOutput(), false, 40, 2, 10, 20,
            100, null);
        byte[] bytes = (text + "\033[2;1H").getBytes(StandardCharsets.UTF_8);
        emulator.append(bytes, bytes.length);
        RecordingCanvas canvas = new RecordingCanvas();
        renderer.render(emulator, canvas, 0, -1, -1, -1, -1, false, 0, 0f);
        return canvas;
    }

    private static TerminalRenderer renderer() {
        return new TerminalRenderer(TEXT_SIZE, Typeface.MONOSPACE, null);
    }

    @Test
    public void eastAsianTextFillsItsCellsInOneDraw() {
        TerminalRenderer renderer = renderer();
        RecordingCanvas canvas = render(renderer, "漢字漢字ab");
        assertEquals(2, canvas.draws.size());
        Draw han = canvas.of("漢字漢字");
        assertEquals(8 * renderer.mFontWidth, han.advance, 0.5f);
        assertTrue("grown to fill its cells", han.size > TEXT_SIZE);
        assertEquals(8 * renderer.mFontWidth, canvas.of("ab").left, 0.01f);
    }

    @Test
    public void aWideSymbolShrinksIntoItsCellBesideText() {
        TerminalRenderer renderer = renderer();
        RecordingCanvas canvas = render(renderer, "a\u23FAb");
        Draw symbol = canvas.of("\u23FA");
        assertTrue(symbol.size < TEXT_SIZE);
        assertTrue(symbol.left >= renderer.mFontWidth - 0.5f);
        assertTrue(symbol.right() <= 2 * renderer.mFontWidth + 0.5f);
        assertEquals(2 * renderer.mFontWidth, canvas.of("b").left, 0.01f);
    }

    @Test
    public void aWideSymbolUsesTheBlankAfterIt() {
        TerminalRenderer renderer = renderer();
        RecordingCanvas canvas = render(renderer, "a\u23FA b");
        Draw symbol = canvas.of("\u23FA");
        assertTrue("wider than its own cell", symbol.advance > 1.5f * renderer.mFontWidth);
        assertTrue(symbol.right() <= 3 * renderer.mFontWidth + 0.5f);
        assertEquals(3 * renderer.mFontWidth, canvas.of("b").left, 0.01f);
    }

    @Test
    public void symbolsInARowKeepOneSize() {
        RecordingCanvas canvas = render(renderer(), "\u23FA\u23FA b");
        assertEquals(3, canvas.draws.size());
        assertEquals(canvas.draws.get(0).size, canvas.draws.get(1).size, 0.01f);

        canvas = render(renderer(), "\u26A0\uFE0F\u26A0\uFE0F b");
        assertEquals(canvas.draws.get(0).size, canvas.draws.get(1).size, 0.01f);
    }

    @Test
    public void aWideSymbolBesideABoxBorderUsesTheBlankAfterIt() {
        TerminalRenderer renderer = renderer();
        Draw symbol = render(renderer, "\u2502\u23FA b").of("\u23FA");
        assertTrue("wider than its own cell", symbol.advance > 1.5f * renderer.mFontWidth);
    }

    @Test
    public void aNarrowerBoldFaceStaysOnTheGridInOneDraw() {
        // A bold face at another width: here the platform's sans digits, which are all as wide.
        TerminalRenderer renderer = new TerminalRenderer(TEXT_SIZE, Typeface.MONOSPACE,
            Typeface.DEFAULT, null, null);
        RecordingCanvas canvas = render(renderer, "\033[1m0123456789");
        assertEquals(1, canvas.draws.size());
        assertEquals(10 * renderer.mFontWidth, canvas.draws.get(0).advance, 0.5f);
    }

    @Test
    public void aLetterOfAProportionalFontIsCentredInItsCell() {
        TerminalRenderer renderer = new TerminalRenderer(TEXT_SIZE, Typeface.DEFAULT, null);
        Draw letter = render(renderer, "XiX").of("i");
        assertEquals(TEXT_SIZE, letter.size, 0f);
        assertEquals(1.5f * renderer.mFontWidth, letter.left + letter.advance / 2f, 0.5f);
    }

    @Test
    public void aWideSymbolInASizedBlockIsNotCutOff() {
        TerminalRenderer renderer = renderer();
        Draw symbol = render(renderer, "\033]66;s=2;\u23FA\033\\").of("\u23FA");
        assertTrue(symbol.left >= -0.5f);
        assertTrue("inside its two cells", symbol.right() <= 2 * renderer.mFontWidth + 0.5f);
    }

    @Test
    public void sizedTextStaysOnItsOwnGrid() {
        TerminalRenderer renderer = renderer();
        RecordingCanvas canvas = render(renderer, "\033]66;s=2:w=6;ab\u6F22cd\033\\");
        Draw han = canvas.of("\u6F22");
        assertEquals("in the middle of cells 4 to 8", 6 * renderer.mFontWidth,
            han.left + han.advance / 2f, 0.5f);
        assertTrue(han.advance <= 4 * renderer.mFontWidth + 0.5f);
        assertEquals(8 * renderer.mFontWidth, canvas.of("cd").left, 0.5f);
    }

    @Test
    public void aCharacterOfSeveralCodePointsInASizedBlockStaysWhole() {
        String flag = "\uD83C\uDDEF\uD83C\uDDF5";
        String thumbWithSkinTone = "\uD83D\uDC4D\uD83C\uDFFD";
        String family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67";
        String consonantWithVowelSign = "\u0939\u093F";
        for (String character : new String[] {flag, thumbWithSkinTone, family,
            consonantWithVowelSign}) {
            RecordingCanvas canvas = render(renderer(),
                "\033]66;s=2:w=6;" + character + "\033\\");
            assertEquals(character, 1, canvas.draws.size());
        }
    }

    private static final class SilentOutput extends TerminalOutput {
        @Override
        public void write(byte[] data, int offset, int count) {
        }

        @Override
        public void titleChanged(String oldTitle, String newTitle) {
        }

        @Override
        public void onCopyTextToClipboard(String text) {
        }

        @Override
        public void onPasteTextFromClipboard() {
        }

        @Override
        public void onBell() {
        }

        @Override
        public void onColorsChanged() {
        }
    }
}
