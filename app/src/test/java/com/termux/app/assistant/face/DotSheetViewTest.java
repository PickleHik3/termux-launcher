package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Build;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.terminal.PaneRetroStyle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class, qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DotSheetViewTest {

    private static final int W = 412, H = 800;
    private static final float CELL = 8f, FACE_Y = 180f;

    private static final class CountingCanvas extends Canvas {
        int points;

        CountingCanvas(Bitmap b) {
            super(b);
        }

        @Override
        public void drawPoints(float[] pts, int offset, int count, Paint paint) {
            points += count / 2;
        }
    }

    private static DotSheetView sheet() {
        DotSheetView v = new DotSheetView(ApplicationProvider.getApplicationContext());
        v.setColors(0x40FFFFFF, Color.WHITE);
        v.setPage(W, H, FACE_Y, CELL, 120f, CELL / 2f, 0f, 0f, 0f);
        v.standAt(0f);
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, W, H);
        return v;
    }

    private static BotView bot(DotSheetView v) {
        return (BotView) v.getChildAt(1);
    }

    private static int drawn(DotSheetView v) {
        CountingCanvas c = new CountingCanvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888));
        v.draw(c);
        return c.points;
    }

    /** A lit block, columns 10 to 14 and rows 13 to 17. */
    private static float[] block() {
        float[] cov = new float[BotRaster.CELLS];
        for (int row = 13; row < 18; row++) {
            for (int col = 10; col < 15; col++) cov[row * BotRaster.COLS + col] = 1f;
        }
        return cov;
    }

    private static float[] round() {
        float[] head = new float[BotRaster.CELLS];
        BotRaster.head(0f, 0f, head);
        return head;
    }

    @Test
    public void lightingADotAddsItsGlowAndTakesNoDotAway() {
        DotSheetView v = sheet();
        int dark = drawn(v);
        assertTrue("the face's grid and a page round it: " + dark, dark > BotRaster.CELLS + 500);
        bot(v).onBotFrame(block(), new float[BotRaster.CELLS]);
        assertEquals(dark + 25, drawn(v));
    }

    @Test
    public void aLitFeatureReadsAsOneSoftShapeThatEndsNearIt() {
        DotSheetView v = sheet();
        v.setColors(0, Color.WHITE);
        bot(v).onBotFrame(block(), new float[BotRaster.CELLS]);
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        canvas.drawColor(Color.BLACK);
        v.draw(canvas);
        int dot = lum(b, 12.5f, 15.5f), gap = lum(b, 12f, 15f);
        assertTrue("dot " + dot, dot > 220);
        assertTrue("between four dots " + gap, gap > 40 && gap < dot);
        assertEquals("two and a half cells out", 0, lum(b, 17f, 15.5f));
    }

    private static int lum(Bitmap b, float col, float row) {
        return Color.red(b.getPixel(Math.round(W / 2f + (col - BotRaster.COLS / 2f) * CELL),
            Math.round(FACE_Y + (row - BotRaster.ROWS / 2f) * CELL)));
    }

    @Test
    public void aPageWithNoRoomForAFaceIsStillCoveredAndLightsNothing() {
        DotSheetView v = new DotSheetView(ApplicationProvider.getApplicationContext());
        v.setPage(H, W, 0f, 0f, 0f, 0f, 0f, 0f, 0f);
        v.standAt(0f);
        v.measure(View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, H, W);
        int flat = drawn(v);
        assertTrue("dots on the page: " + flat, flat > 1000);
        bot(v).onBotFrame(block(), new float[BotRaster.CELLS]);
        assertEquals(flat, drawn(v));
        assertEquals(0f, v.cellPx(), 0f);
    }

    @Test
    public void drawingAllocatesNothing() {
        DotSheetView v = sheet();
        bot(v).onBotFrame(block(), round());
        CountingCanvas c = new CountingCanvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888));
        for (int i = 0; i < 200; i++) bot(v).onDraw(c);
        long before = AllocProbe.bytes();
        for (int i = 0; i < 100; i++) bot(v).onDraw(c);
        long grown = AllocProbe.bytes() - before;
        assertTrue("allocated " + grown, grown < 4096);
    }

    /** Each effect adds what it draws and takes the last one's away; the dots are square on the TFT alone. */
    @Test
    public void anEffectIsPutOnAndTakenOff() {
        DotSheetView v = sheet();
        int plain = v.getChildCount(), dots = drawn(v);
        v.setEffect(PaneRetroStyle.STARFIELD, 1f);
        assertEquals("the stars, under the dots", plain + 1, v.getChildCount());
        assertTrue(v.getChildAt(0) instanceof SheetSkyView);
        assertTrue(!v.isSquare());
        v.setEffect(PaneRetroStyle.TFT, 1f);
        assertEquals("the grid, over them", plain + 1, v.getChildCount());
        assertTrue(v.getChildAt(plain) instanceof SheetLinesView);
        assertTrue(v.isSquare());
        v.setEffect(PaneRetroStyle.CRT_GREEN, 1f);
        assertEquals(plain + 1, v.getChildCount());
        assertTrue(!v.isSquare());
        v.setEffect(PaneRetroStyle.NONE, 0f);
        assertEquals(plain, v.getChildCount());
        assertEquals("the same dots as before", dots, drawn(v));
    }

    /** The far stars stay behind the page as it slides, and stand in their place once it has landed. */
    @Test
    public void theStarsStayBehindASlide() {
        DotSheetView v = sheet();
        v.slide(-100f);
        v.setEffect(PaneRetroStyle.STARFIELD, 1f);
        SheetSkyView sky = (SheetSkyView) v.getChildAt(0);
        float far = sky.getChildAt(0).getTranslationX();
        assertTrue(far + "", far > 0f && far <= 100f);
        v.slide(0f);
        for (int i = 0; i < sky.getChildCount(); i++) assertEquals(0f, sky.getChildAt(i).getTranslationX(), 1e-4f);
    }
}
