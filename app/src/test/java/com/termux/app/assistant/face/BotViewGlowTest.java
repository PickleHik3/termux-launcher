package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Build;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The lit dots carry Kindalive's glow (face3d.js:249-251): it fills the gaps between a feature's
 * dots, so the feature reads as one soft shape rather than a perforated cluster, and it ends
 * within about two cells of the feature.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class, qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BotViewGlowTest {

    private static final float CELL_DP = 7.75f;

    private Bitmap drawBlock() {
        Context c = ApplicationProvider.getApplicationContext();
        BotView v = new BotView(c);
        v.setCellDp(CELL_DP);
        v.setColors(0x00000000, 0xFFFFFFFF);
        v.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
        float[] cov = new float[BotRaster.CELLS];
        for (int row = 13; row < 18; row++) {
            for (int col = 10; col < 15; col++) cov[row * BotRaster.COLS + col] = 1f;
        }
        v.onBotFrame(cov, 0.5f);
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        canvas.drawColor(Color.BLACK);
        v.draw(canvas);
        return b;
    }

    private static int lum(Bitmap b, float col, float row, float cell) {
        return Color.red(b.getPixel((int) (col * cell), (int) (row * cell)));
    }

    @Test
    public void theGlowFillsTheGapBetweenFourLitDots() {
        Bitmap b = drawBlock();
        float cell = CELL_DP * ApplicationProvider.getApplicationContext().getResources()
                .getDisplayMetrics().density;
        int centre = lum(b, 12.5f, 15.5f, cell);
        // The corner shared by cells (11,14), (12,14), (11,15), (12,15): no dot reaches it. Four
        // shadows at 0.71 cell, each 0.18 of the dot's alpha 0.88 there, give roughly 0.5 to 0.7 of white.
        int gap = lum(b, 12f, 15f, cell);
        assertTrue("dot centre " + centre, centre > 200);
        assertTrue("gap " + gap + " is lit by the glow (without it about 0)", gap > 100 && gap < 200);
    }

    @Test
    public void theGlowEndsWithinTwoCellsOfTheFeature() {
        Bitmap b = drawBlock();
        float cell = CELL_DP * ApplicationProvider.getApplicationContext().getResources()
                .getDisplayMetrics().density;
        // The block's last column is 14 (centre 14.5); the glow of a full dot reaches 1.74 cells.
        assertTrue("half a cell out is still lit", lum(b, 15.5f, 15.5f, cell) > 10);
        assertEquals("two and a half cells out is dark", 0, lum(b, 17.0f, 15.5f, cell));
    }

    @Test
    public void theProfileFallsToZeroAtTheGlowEdge() {
        float[] p = BotView.GLOW_PROFILE;
        for (int i = 1; i < p.length; i++) assertTrue(p[i] <= p[i - 1]);
        assertEquals(0f, p[p.length - 1], 0f);
    }

    @Test
    public void theHaloOutsideTheCoreOnlyBrightensAsCoverageRises() {
        Context c = ApplicationProvider.getApplicationContext();
        BotView v = new BotView(c);
        v.setCellDp(CELL_DP);
        v.setColors(0x00000000, 0xFFFFFFFF);
        v.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
        float cell = CELL_DP * c.getResources().getDisplayMetrics().density;
        int idx = 15 * BotRaster.COLS + 18;
        float[] cov = new float[BotRaster.CELLS];
        int[] prev = null;
        // 0.55 to 1.65 cells right of the dot's centre, past the largest core (0.48 cell).
        for (float lit = 0.07f; lit <= 1.0001f; lit += 0.01f) {
            cov[idx] = lit;
            v.onBotFrame(cov, 0.5f);
            Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(b);
            canvas.drawColor(Color.BLACK);
            v.draw(canvas);
            int[] now = new int[12];
            for (int i = 0; i < now.length; i++) {
                now[i] = lum(b, 18.5f + 0.55f + 0.1f * i, 15.5f, cell);
            }
            if (prev != null) {
                for (int i = 0; i < now.length; i++) {
                    assertTrue("lit " + lit + " sample " + i + ": " + prev[i] + " -> " + now[i],
                            now[i] >= prev[i] - 1);
                }
            }
            prev = now;
        }
    }
}
