package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.mood.MoodProjection;

import org.junit.Test;


public class BotRasterTest {

    /** The muscles at the chemistry's baselines (10-bot.md, MoodProjectionTest). */
    static float[] rest() {
        return new float[]{0.04f, 0.07f, 0.055f, 0.07f, 0.105f, 0.195f, 0.085f, 0.26f, 0.06f,
            0.065f, 0.12f, 0.195f};
    }

    private final BotRaster raster = new BotRaster();
    private final float[] out = new float[BotRaster.CELLS];

    private float at(int col, int row) {
        return out[row * BotRaster.COLS + col];
    }

    @Test
    public void restFaceHasRoundEyesNoBrowsAndASlightSmile() {
        raster.render(rest(), 0f, 0f, 0f, out);
        assertEquals(0f, raster.browStrength, 0f);
        assertEquals(2.8027f, raster.eyeHalfHeight, 1e-3f);
        assertTrue("the corners stand above the middle", raster.mouthPointY(0) < raster.mouthPointY(8));
        assertEquals(raster.mouthPointY(0), raster.mouthPointY(16), 1e-3f);
        assertEquals(1f, at(10, 10), 0f);
        assertEquals(1f, at(25, 10), 0f);
        assertEquals(0f, at(0, 0), 0f);
        assertEquals(0f, at(35, 29), 0f);
        assertEquals(1f, at(17, 21), 0f);
    }

    @Test
    public void gazeDownMovesTheEyesDown() {
        raster.render(rest(), 0f, 0f, 0f, out);
        assertEquals(1f, at(10, 8), 0f);
        assertTrue(at(10, 13) < 1f);
        raster.render(rest(), 0f, 0f, 1f, out);
        assertTrue(at(10, 8) < 1f);
        assertEquals(1f, at(10, 13), 0f);
    }

    @Test
    public void gazeSidewaysMovesBothEyes() {
        raster.render(rest(), 0f, 0f, 0f, out);
        float left = at(7, 10);
        raster.render(rest(), 0f, 1.1f, 0f, out);
        assertTrue(at(7, 10) < left);
        assertEquals(1f, at(12, 10), 0f);
    }

    @Test
    public void aSmileLiftsTheLowerLidAndTheEyeStaysAnEye() {
        raster.render(rest(), 0f, 0f, 0f, out);
        float open = at(10, 12);
        float[] m = rest();
        m[MoodProjection.LIP_CORNER_PULL] = 0.6f;
        raster.render(m, 0f, 0f, 0f, out);
        assertTrue(at(10, 12) < open);
        assertEquals(1f, at(10, 9), 0f);
    }

    @Test
    public void blinkShutsTheEyeToItsMinimumHeight() {
        raster.render(rest(), 1f, 0f, 0f, out);
        assertEquals(1.0f, raster.eyeHalfHeight, 1e-6f);
        assertEquals(0f, at(10, 8), 0f);
        assertEquals(1f, at(10, 10), 0f);
    }

    /** The row of a brow's upper edge at a column, above the eyes. */
    private float browTop(int col) {
        for (int row = 0; row < 7; row++) if (at(col, row) > 0f) return row + 1f - at(col, row);
        return 7f;
    }

    /** Kindalive has the two ends of a brow swapped: its sad face looked angry and its angry one sad. */
    @Test
    public void concernLiftsTheBrowsInnerEndsAndAFrownLowersThem() {
        float[] m = rest();
        m[MoodProjection.BROW_INNER_RAISE] = 0.5f;
        raster.render(m, 0f, 0f, 0f, out);
        assertTrue("right eye", browTop(23) < browTop(28));
        assertTrue("left eye", browTop(12) < browTop(7));
        m = rest();
        m[MoodProjection.BROW_LOWER] = 0.5f;
        raster.render(m, 0f, 0f, 0f, out);
        assertTrue("right eye", browTop(23) > browTop(28));
        assertTrue("left eye", browTop(12) > browTop(7));
    }

    @Test
    public void nothingInTheFaceSwitchesWhileAMuscleMoves() {
        float[] last = new float[BotRaster.CELLS];
        for (int muscle = 0; muscle < MoodProjection.MUSCLE_COUNT; muscle++) {
            for (int step = 0; step <= 100; step++) {
                float[] m = rest();
                m[muscle] = step / 100f;
                raster.render(m, 0f, 0f, 0f, out);
                if (step > 0) {
                    float most = 0f;
                    for (int c = 0; c < out.length; c++) most = Math.max(most, Math.abs(out[c] - last[c]));
                    assertTrue("muscle " + muscle + " at " + step + ": a dot changed by " + most, most <= 0.4f);
                }
                System.arraycopy(out, 0, last, 0, out.length);
            }
        }
    }

    @Test
    public void coverageStaysInRangeForEveryMuscleSetting() {
        float[] m = new float[MoodProjection.MUSCLE_COUNT];
        for (int v = 0; v <= 4; v++) {
            for (int i = 0; i < m.length; i++) m[i] = v / 4f;
            raster.render(m, 0f, 0.5f, 1.6f, out);
            for (float c : out) assertTrue(c >= 0f && c <= 1f);
        }
    }

    @Test
    public void renderAllocatesNothing() {
        float[] m = rest();
        for (int i = 0; i < 200; i++) raster.render(m, 0f, 0f, 1f, out);
        long before = AllocProbe.bytes();
        for (int i = 0; i < 100; i++) raster.render(m, 0.3f, 0f, 1f, out);
        long grown = AllocProbe.bytes() - before;
        assertTrue("allocated " + grown, grown < 2048);
    }
}
