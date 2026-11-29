package com.termux.ai;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/** The depth cut, its default level and the empty-mask rule on small synthetic planes. */
public class LayeredMathTest {
    private static byte[] plane(int w, int h, java.util.function.IntUnaryOperator value) {
        byte[] out = new byte[w * h];
        for (int i = 0; i < out.length; i++) out[i] = (byte) value.applyAsInt(i);
        return out;
    }

    /** Left half far (26), right half near (230), 8 x 4. */
    private static byte[] twoClass() {
        return plane(8, 4, i -> i % 8 < 4 ? 26 : 230);
    }

    @Test
    public void theDepthCutKeepsWhatIsNearerThanTheLevel() {
        byte[] mask = LayeredMath.depthCut(twoClass(), 0.5f);
        for (int i = 0; i < mask.length; i++) {
            assertEquals(i % 8 < 4 ? 0 : 255, mask[i] & 0xFF);
        }
    }

    @Test
    public void theEdgeOfTheCutIsASoftRampNotAStep() {
        // Nearness 0.50 .. 0.56 in steps of one level: the ramp starts at the level and is SOFT_BAND wide.
        byte[] depth = new byte[256];
        for (int i = 0; i < 256; i++) depth[i] = (byte) i;
        byte[] mask = LayeredMath.depthCut(depth, 0.5f);
        int start = (int) Math.ceil(0.5f * 255f);
        int full = (int) Math.floor((0.5f + LayeredMath.SOFT_BAND) * 255f) + 1;
        assertEquals(0, mask[start - 1] & 0xFF);
        assertEquals(255, mask[full] & 0xFF);
        int middle = (start + full) / 2;
        int m = mask[middle] & 0xFF;
        assertTrue("middle of the band is partial, was " + m, m > 40 && m < 215);
        for (int i = 1; i < 256; i++) assertTrue("ramp must not fall", (mask[i] & 0xFF) >= (mask[i - 1] & 0xFF));
        // More levels of nearness are inside the band than one: it is not a hard step.
        int partial = 0;
        for (byte b : mask) {
            int v = b & 0xFF;
            if (v > 0 && v < 255) partial++;
        }
        assertTrue(partial >= 8);
    }

    @Test
    public void aLevelOfOneCutsNothingAndALevelOfZeroKeepsAlmostEverythingNear() {
        byte[] none = LayeredMath.depthCut(twoClass(), 1f);
        for (byte b : none) assertEquals(0, b);
        byte[] nearest = LayeredMath.depthCut(plane(4, 1, i -> 255), 0f);
        for (byte b : nearest) assertEquals(255, b & 0xFF);
        // A level outside 0..1 is clamped.
        assertArrayEquals(LayeredMath.depthCut(twoClass(), 1f), LayeredMath.depthCut(twoClass(), 7f));
    }

    @Test
    public void theDefaultLevelSitsInTheGapBetweenTheFarAndTheNearClass() {
        float level = LayeredMath.defaultLevel(twoClass());
        assertTrue("level " + level, level > 26 / 255f && level < 230 / 255f);
        byte[] mask = LayeredMath.depthCut(twoClass(), level);
        for (int i = 0; i < mask.length; i++) assertEquals(i % 8 < 4 ? 0 : 255, mask[i] & 0xFF);
    }

    @Test
    public void aSmallNearSubjectOnAFarBackgroundIsFound() {
        byte[] depth = plane(10, 10, i -> (i % 10 >= 4 && i % 10 < 7 && i / 10 >= 4 && i / 10 < 7) ? 220 : 60);
        float level = LayeredMath.defaultLevel(depth);
        byte[] mask = LayeredMath.depthCut(depth, level);
        int covered = 0;
        for (int i = 0; i < mask.length; i++) {
            boolean subject = i % 10 >= 4 && i % 10 < 7 && i / 10 >= 4 && i / 10 < 7;
            assertEquals(subject ? 255 : 0, mask[i] & 0xFF);
            if (subject) covered++;
        }
        assertEquals(9, covered);
    }

    @Test
    public void aFlatOrNearlyFlatPlaneHasNoFront() {
        byte[] flat = plane(6, 6, i -> 128);
        assertEquals(LayeredMath.NO_FRONT_LEVEL, LayeredMath.defaultLevel(flat), 0f);
        assertTrue(LayeredMath.isEmpty(LayeredMath.depthCut(flat, LayeredMath.defaultLevel(flat))));
        byte[] gentle = plane(8, 4, i -> i % 8 < 4 ? 120 : 140);
        assertEquals(LayeredMath.NO_FRONT_LEVEL, LayeredMath.defaultLevel(gentle), 0f);
        assertEquals(LayeredMath.NO_FRONT_LEVEL, LayeredMath.defaultLevel(new byte[0]), 0f);
    }

    @Test
    public void aMaskThatCoversTooLittleIsEmpty() {
        byte[] all = new byte[10_000];
        assertTrue(LayeredMath.isEmpty(all));
        // 0.4 percent covered: below the 0.5 percent rule.
        Arrays.fill(all, 0, 40, (byte) 255);
        assertTrue(LayeredMath.isEmpty(all));
        // 1 percent covered: a front.
        Arrays.fill(all, 0, 100, (byte) 255);
        assertFalse(LayeredMath.isEmpty(all));
        assertEquals(0.01f, LayeredMath.coverage(all), 1e-6f);
        assertTrue(LayeredMath.isEmpty(new byte[0]));
        // A faint soft mask counts by its values.
        byte[] faint = new byte[1000];
        Arrays.fill(faint, (byte) 1);
        assertTrue(LayeredMath.isEmpty(faint));
    }

    @Test
    public void aPlaneResizedKeepsItsShape() {
        byte[] src = plane(2, 2, i -> i < 2 ? 0 : 255);
        byte[] up = LayeredMath.resizePlane(src, 2, 2, 4, 4);
        assertEquals(16, up.length);
        assertEquals(0, up[0] & 0xFF);
        assertEquals(255, up[15] & 0xFF);
        assertArrayEquals(src, LayeredMath.resizePlane(src, 2, 2, 2, 2));
    }
}
