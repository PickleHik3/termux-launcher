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

    private final FacePose pose = new FacePose();

    private void render(float[] muscles, float blink, float gx, float gy) {
        pose.set(muscles, blink, gx, gy, 0f, 0f);
        raster.render(pose, out);
    }

    private float at(int col, int row) {
        return out[row * BotRaster.COLS + col];
    }

    @Test
    public void restFaceHasRoundEyesNoBrowsAndASlightSmile() {
        render(rest(), 0f, 0f, 0f);
        assertEquals(0f, pose.browStrength, 0f);
        assertTrue("taller than wide", pose.eyeHalfHeight > pose.eyeHalfWidth);
        assertTrue("the corners stand above the middle", raster.mouthPointY(0) < raster.mouthPointY(8));
        assertEquals(raster.mouthPointY(0), raster.mouthPointY(16), 1e-3f);
        assertEquals(1f, at(13, 12), 0f);
        assertEquals(1f, at(22, 12), 0f);
        assertEquals(0f, at(0, 0), 0f);
        assertEquals(0f, at(35, 29), 0f);
        assertEquals(1f, at(17, 21), 0f);
    }

    @Test
    public void gazeDownMovesTheEyesDown() {
        render(rest(), 0f, 0f, 0f);
        float top = at(13, 8), bottom = at(13, 16);
        render(rest(), 0f, 0f, 1f);
        assertTrue(at(13, 8) < top);
        assertTrue(at(13, 16) > bottom);
    }

    @Test
    public void gazeSidewaysMovesBothEyes() {
        render(rest(), 0f, 0f, 0f);
        float left = at(12, 12);
        render(rest(), 0f, 1.1f, 0f);
        assertTrue(at(12, 12) < left);
        assertEquals(1f, at(15, 12), 0f);
    }

    @Test
    public void aSmileLiftsTheLowerLidAndTheEyeStaysAnEye() {
        render(rest(), 0f, 0f, 0f);
        float open = at(13, 16);
        float[] m = rest();
        m[MoodProjection.LIP_CORNER_PULL] = 0.6f;
        render(m, 0f, 0f, 0f);
        assertTrue(at(13, 16) < open);
        assertEquals(1f, at(13, 11), 0f);
    }

    /** The upper edge of what is lit in a column, from {@code from} down. */
    private float top(int col, int from) {
        int row = from;
        while (row < BotRaster.ROWS - 1 && at(col, row) == 0f) row++;
        return row + 1f - at(col, row);
    }

    /** A shut eye was a bar, which read as a face with its eyes crossed out. */
    @Test
    public void aShutEyeIsACurveWithItsEndsUp() {
        render(rest(), 1f, 0f, 0f);
        assertEquals(0f, at(13, 12), 0f);
        float middle = top(13, 10);
        assertTrue("outer end", top(11, 10) < middle - 0.5f);
        assertTrue("inner end", top(15, 10) < middle - 0.5f);
        assertTrue("it lies over the mouth", middle < 16f);
    }

    /** The lids fall over the eye: no dot of it lights up on the way but where the curve ends. */
    @Test
    public void nothingSwitchesInABlink() {
        float[] last = new float[BotRaster.CELLS];
        for (int step = 0; step <= 100; step++) {
            render(rest(), step / 100f, 0f, 0f);
            for (int c = 0; step > 0 && c < out.length; c++) {
                assertTrue("at " + step + " dot " + c, Math.abs(out[c] - last[c]) <= 0.4f);
            }
            System.arraycopy(out, 0, last, 0, out.length);
        }
    }

    @Test
    public void theHeadHoldsTheWholeFaceAndTurnsWithALook() {
        float[] head = new float[BotRaster.CELLS];
        BotRaster.head(0f, 0f, head);
        render(rest(), 0f, 0f, 0.8f);
        for (int c = 0; c < out.length; c++) {
            if (out[c] > 0f) assertTrue("a lit dot off the head: " + c, head[c] > 0.5f);
        }
        assertEquals("it ends before the grid does", 0f, head[15 * BotRaster.COLS], 0f);
        int rim = 15 * BotRaster.COLS + 7;
        float still = head[rim];
        BotRaster.head(-2f, 0f, head);
        assertTrue(head[rim] > still);
    }

    private float browTop(int col) {
        return Math.min(10f, top(col, 0));
    }

    /** Kindalive has the two ends of a brow swapped: its sad face looked angry and its angry one sad. */
    @Test
    public void concernLiftsTheBrowsInnerEndsAndAFrownLowersThem() {
        float[] m = rest();
        m[MoodProjection.BROW_INNER_RAISE] = 0.5f;
        render(m, 0f, 0f, 0f);
        assertTrue("right eye", browTop(21) < browTop(24));
        assertTrue("left eye", browTop(14) < browTop(11));
        m = rest();
        m[MoodProjection.BROW_LOWER] = 0.5f;
        render(m, 0f, 0f, 0f);
        assertTrue("right eye", browTop(21) > browTop(24));
        assertTrue("left eye", browTop(14) > browTop(11));
    }

    @Test
    public void nothingInTheFaceSwitchesWhileAMuscleMoves() {
        float[] last = new float[BotRaster.CELLS];
        for (int muscle = 0; muscle < MoodProjection.MUSCLE_COUNT; muscle++) {
            for (int step = 0; step <= 100; step++) {
                float[] m = rest();
                m[muscle] = step / 100f;
                render(m, 0f, 0f, 0f);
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
            render(m, 0f, 0.5f, 1.6f);
            for (float c : out) assertTrue(c >= 0f && c <= 1f);
        }
    }

    @Test
    public void renderAllocatesNothing() {
        float[] m = rest();
        for (int i = 0; i < 200; i++) render(m, 0f, 0f, 1f);
        long before = AllocProbe.bytes();
        for (int i = 0; i < 100; i++) render(m, 0.3f, 0f, 1f);
        long grown = AllocProbe.bytes() - before;
        assertTrue("allocated " + grown, grown < 2048);
    }
}
