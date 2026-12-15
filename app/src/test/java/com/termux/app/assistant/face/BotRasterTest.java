package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
    public void restFaceHasRoundEyesNoBrowsAndAStrokedMouth() {
        raster.render(rest(), 0f, 0f, 0f, out);
        assertFalse(raster.happyEyes);
        assertFalse(raster.browsShown);
        assertEquals(2.8027f, raster.eyeHalfHeight, 1e-3f);
        assertTrue(raster.mouthStroked);
        assertEquals(6.748f, raster.mouthHalfWidth, 1e-3f);
        assertEquals(21.18f, raster.mouthPointY(0), 1e-3f);
        assertEquals(21.18f, raster.mouthPointY(16), 1e-3f);
        // The quadratic's middle is the average of the corner and the control: (21.18 + 22.54) / 2.
        assertEquals(21.86f, raster.mouthPointY(8), 1e-3f);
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
    public void appliedSettingMusclesGiveTheArcEyes() {
        float[] m = rest();
        m[MoodProjection.LIP_CORNER_PULL] = 0.45f;
        raster.render(m, 0f, 0f, 0f, out);
        assertTrue(raster.happyEyes);
        // The arc is a thin stroke: the eye centre cell is no longer filled.
        assertTrue(at(10, 10) < 1f);
        float lit = 0;
        for (int c = 5; c < 16; c++) {
            for (int r = 6; r < 14; r++) lit += at(c, r);
        }
        assertTrue(lit > 3f);
    }

    @Test
    public void blinkShutsTheEyeToItsMinimumHeight() {
        raster.render(rest(), 1f, 0f, 0f, out);
        assertEquals(1.0f, raster.eyeHalfHeight, 1e-6f);
        assertEquals(0f, at(10, 8), 0f);
        assertEquals(1f, at(10, 10), 0f);
        // A happy mouth does not keep the arcs through a blink.
        float[] m = rest();
        m[MoodProjection.LIP_CORNER_PULL] = 0.45f;
        raster.render(m, 1f, 0f, 0f, out);
        assertFalse(raster.happyEyes);
    }

    @Test
    public void furrowedBrowsAreDrawnAndAnOpenJawIsAnEllipse() {
        float[] m = rest();
        m[MoodProjection.BROW_LOWER] = 0.5f;
        m[MoodProjection.JAW_OPEN] = 0.4f;
        raster.render(m, 0f, 0f, 0f, out);
        assertTrue(raster.browsShown);
        assertFalse(raster.mouthStroked);
        // Half-height 1.4 + 5.6 * 0.4 = 3.64 around y 21.5 + 1.6 * 0.2.
        assertEquals(1f, at(18, 21), 0f);
        assertEquals(1f, at(18, 24), 0f);
        assertEquals(0f, at(18, 27), 0f);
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
