package com.termux.ai;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** Tap-to-choose's pure parts: the prompt a tap becomes, the mask chosen, the features kept between taps. */
public class SamMathTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    /** Constants with a recognisable positional matrix, positive embedding and padding point. */
    private static float[] constants() {
        float[] c = new float[SamMath.PROMPT_CONSTANTS];
        for (int j = 0; j < 128; j++) {
            c[j] = 0.25f;          // posmat row x
            c[128 + j] = 0f;       // posmat row y
        }
        for (int j = 0; j < 256; j++) {
            c[256 + j] = 10f + j;  // the positive point
            c[512 + j] = -j;       // the padding point
        }
        return c;
    }

    @Test
    public void aTapBecomesSinAndCosOfItsPlacePlusThePositivePointThenThePaddingPoint() {
        float[] c = constants();
        // u = 1: c = 1, coord = 2 pi * 0.25 = pi / 2: sin 1, cos 0.
        float[] prompt = SamMath.sparsePrompt(c, 1f, 0.3f);
        assertEquals(SamMath.PROMPT_FLOATS, prompt.length);
        for (int j = 0; j < 128; j++) {
            assertEquals(1f + 10f + j, prompt[j], 1e-5f);
            assertEquals(0f + 10f + 128 + j, prompt[128 + j], 1e-5f);
            assertEquals(-j, prompt[256 + j], 0f);
            assertEquals(-(128 + j), prompt[384 + j], 0f);
        }
        // The centre: c = 0, coord = 0: sin 0, cos 1.
        float[] centre = SamMath.sparsePrompt(c, 0.5f, 0.5f);
        assertEquals(10f, centre[0], 1e-5f);
        assertEquals(1f + 10f + 128, centre[128], 1e-5f);
    }

    @Test
    public void aTapOffThePhotoIsHeldToItsEdge() {
        float[] c = constants();
        assertArrayEquals(SamMath.sparsePrompt(c, 1f, 1f), SamMath.sparsePrompt(c, 3f, 9f), 0f);
    }

    @Test(expected = IllegalArgumentException.class)
    public void constantsOfTheWrongSizeAreRefused() {
        SamMath.sparsePrompt(new float[12], 0.5f, 0.5f);
    }

    @Test
    public void theBestScoredMaskIsTakenAndThresholdedAtZero() {
        assertEquals(2, SamMath.best(new float[] {0.1f, 0.4f, 0.9f}, 3));
        assertEquals(0, SamMath.best(new float[] {0.5f, 0.5f, 0.1f}, 3));
        float[] logits = new float[3 * 4];
        logits[2 * 4 + 1] = 3f;
        logits[2 * 4 + 2] = -1f;
        logits[1] = 5f;
        byte[] mask = SamMath.mask(logits, 2, 2);
        assertArrayEquals(new byte[] {0, (byte) 255, 0, 0}, mask);
        assertEquals(1, SamMath.covered(mask));
    }

    @Test
    public void halfFloatsKeepTheValuesTheModelsUse() {
        float[] values = {0f, 1f, -1f, 0.5f, 65504f, 1e-5f, -3.14159f, 1234.5f};
        for (float v : values) {
            float back = SamMath.toFloat(SamMath.toHalf(v));
            assertEquals(v, back, Math.abs(v) * 1e-3f + 1e-7f);
        }
        assertTrue(Float.isInfinite(SamMath.toFloat(SamMath.toHalf(1e6f))));
        assertTrue(Float.isNaN(SamMath.toFloat(SamMath.toHalf(Float.NaN))));
        assertEquals(0f, SamMath.toFloat(SamMath.toHalf(1e-10f)), 0f);
    }

    @Test
    public void theFeaturesRoundTripThroughTheirFile() throws IOException {
        int[][] shapes = {{1, 4, 2, 2}, {1, 2, 4, 4}};
        float[] values = new float[16 + 32];
        for (int i = 0; i < values.length; i++) values[i] = (i - 20) * 0.125f;
        File file = new File(temp.getRoot(), "objects.bin");
        SamEmbedding.write(file, values, shapes);
        assertEquals(12 + 32 + 2 * values.length, file.length());
        float[][] maps = SamEmbedding.read(file, shapes);
        assertEquals(16, maps[0].length);
        assertEquals(32, maps[1].length);
        for (int i = 0; i < 16; i++) assertEquals(values[i], maps[0][i], 0f);
        for (int i = 0; i < 32; i++) assertEquals(values[16 + i], maps[1][i], 0f);
    }

    @Test
    public void theRealFeaturesFileHasItsStatedSize() throws IOException {
        File file = new File(temp.getRoot(), "objects.bin");
        SamEmbedding.write(file, new float[SamEmbedding.VALUES]);
        assertEquals(SamEmbedding.BYTES, file.length());
        assertEquals(8_388_668L, SamEmbedding.BYTES);
        float[][] maps = SamEmbedding.read(file);
        assertEquals(256 * 64 * 64, maps[0].length);
        assertEquals(64 * 128 * 128, maps[1].length);
        assertEquals(32 * 256 * 256, maps[2].length);
    }

    @Test(expected = IOException.class)
    public void aFileThatIsNotFeaturesIsRefused() throws IOException {
        File file = temp.newFile("objects.bin");
        Files.write(file.toPath(), new byte[12 + 32 + 2 * 48]);
        SamEmbedding.read(file, new int[][] {{1, 4, 2, 2}, {1, 2, 4, 4}});
    }

    @Test(expected = IOException.class)
    public void theWrongNumberOfValuesIsRefusedBeforeAnythingIsWritten() throws IOException {
        SamEmbedding.write(new File(temp.getRoot(), "objects.bin"), new float[3]);
    }
}
