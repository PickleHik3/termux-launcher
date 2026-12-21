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

    private static final int SIZE = 100;

    private static byte[] block(int x0, int y0, int x1, int y1, int value) {
        byte[] out = new byte[SIZE * SIZE];
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) out[y * SIZE + x] = (byte) value;
        }
        return out;
    }

    private static void paint(byte[] plane, int x0, int y0, int x1, int y1, int value) {
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) plane[y * SIZE + x] = (byte) value;
        }
    }

    private static int at(byte[] plane, int x, int y) {
        return plane[y * SIZE + x] & 0xFF;
    }

    @Test
    public void aMidGreyInteriorComesOutSolid() {
        for (int grey : new int[] {128, 150, 204}) {
            byte[] hard = LayeredMath.harden(block(20, 20, 80, 80, grey), SIZE, SIZE);
            for (int y = 20; y < 80; y++) {
                for (int x = 20; x < 80; x++) assertEquals("grey " + grey, 255, at(hard, x, y));
            }
            assertEquals(0, at(hard, 10, 10));
        }
    }

    @Test
    public void faintHazeVanishesAndLeavesAnEmptyFront() {
        byte[] hard = LayeredMath.harden(block(0, 0, SIZE, SIZE, 80), SIZE, SIZE);
        for (byte b : hard) assertEquals(0, b);
        assertTrue(LayeredMath.isEmpty(hard));
        assertTrue(LayeredMath.isEmpty(LayeredMath.harden(new byte[SIZE * SIZE], SIZE, SIZE)));
    }

    @Test
    public void anAntialiasedEdgeStaysOnePixelWide() {
        byte[] soft = block(20, 20, 80, 80, 255);
        for (int y = 20; y < 80; y++) soft[y * SIZE + 19] = (byte) 110;
        byte[] hard = LayeredMath.harden(soft, SIZE, SIZE);
        for (int y = 20; y < 80; y++) {
            int partial = 0;
            for (int x = 0; x < SIZE; x++) {
                int v = at(hard, x, y);
                if (v != 0 && v != 255) partial++;
            }
            assertEquals(1, partial);
            assertTrue(at(hard, 19, y) > 0 && at(hard, 19, y) < 255);
            assertEquals(0, at(hard, 18, y));
            assertEquals(255, at(hard, 20, y));
        }
    }

    @Test
    public void theDepthCutsSoftBandSurvivesAsAnEdgeNotAGreyZone() {
        byte[] depth = new byte[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) depth[y * SIZE + x] = (byte) Math.round(x * 255f / (SIZE - 1));
        }
        byte[] hard = LayeredMath.harden(LayeredMath.depthCut(depth, 0.5f), SIZE, SIZE);
        for (int y = 0; y < SIZE; y++) {
            int partial = 0;
            for (int x = 0; x < SIZE; x++) {
                int v = at(hard, x, y);
                if (v != 0 && v != 255) partial++;
            }
            assertTrue("partial " + partial, partial >= 1 && partial <= 2);
            assertEquals(0, at(hard, 10, y));
            assertEquals(255, at(hard, 90, y));
        }
    }

    @Test
    public void specksAreDroppedButARegionOfTheSizeLimitStays() {
        byte[] soft = new byte[SIZE * SIZE];
        paint(soft, 2, 2, 5, 5, 255);
        paint(soft, 90, 2, 96, 8, 255);
        byte[] hard = LayeredMath.harden(soft, SIZE, SIZE);
        assertEquals(0, at(hard, 3, 3));
        assertEquals(255, at(hard, 92, 4));
    }

    /**
     * A busy photo: the subject, a second subject of its size, and particles floating round them
     * that are far past a speck. Only the two subjects stay in front (2026-12-19: the particles
     * smeared the front of busy photos).
     */
    @Test
    public void onlyTheMainSubjectAndItsPeersStayInFront() {
        byte[] soft = block(10, 30, 40, 90, 255);
        paint(soft, 60, 40, 88, 90, 255);
        // Particles: 8 x 8 and 10 x 10, each over the speck size and well under a quarter of a subject.
        paint(soft, 50, 5, 58, 13, 255);
        paint(soft, 80, 5, 90, 15, 255);
        byte[] hard = LayeredMath.harden(soft, SIZE, SIZE);
        assertEquals("the subject", 255, at(hard, 25, 60));
        assertEquals("its peer", 255, at(hard, 74, 60));
        assertEquals("a particle", 0, at(hard, 54, 9));
        assertEquals("another", 0, at(hard, 85, 10));
    }

    @Test
    public void smallHolesInsideTheSubjectAreClosedButBigOnesAndEdgeNotchesStay() {
        byte[] soft = block(20, 20, 80, 80, 255);
        paint(soft, 30, 30, 33, 33, 0);
        paint(soft, 40, 40, 60, 60, 0);
        byte[] hard = LayeredMath.harden(soft, SIZE, SIZE);
        assertEquals(255, at(hard, 31, 31));
        assertEquals(0, at(hard, 50, 50));
        byte[] full = block(0, 0, SIZE, SIZE, 255);
        paint(full, 0, 0, 2, 2, 0);
        assertEquals(0, at(LayeredMath.harden(full, SIZE, SIZE), 0, 0));
    }

    @Test
    public void aMaskWithOnlyAnEdgeBetweenTheLevelsIsDecided() {
        // A solid subject with a two-pixel soft edge on two sides: 2.4% of the picture sits between the levels.
        byte[] soft = block(20, 20, 80, 80, 255);
        paint(soft, 18, 20, 20, 80, 110);
        paint(soft, 80, 20, 82, 80, 110);
        assertEquals(0.024f, LayeredMath.undecidedShare(soft), 1e-4f);
        assertFalse(LayeredMath.isUndecided(soft));
        // Faint haze and near-solid grey are outside the levels: hardening settles both.
        byte[] settled = block(0, 0, SIZE, SIZE, 60);
        paint(settled, 20, 20, 80, 80, 200);
        assertEquals(0f, LayeredMath.undecidedShare(settled), 0f);
    }

    @Test
    public void aMaskThatHoversBetweenTheLevelsOverAPatchIsUndecided() {
        // The model half-believes a tenth of the picture: hardening would leave it see-through.
        byte[] soft = block(20, 20, 60, 60, 255);
        paint(soft, 60, 0, 100, 25, 105);
        assertEquals(0.10f, LayeredMath.undecidedShare(soft), 1e-4f);
        assertTrue(LayeredMath.isUndecided(soft));
        assertFalse("an empty picture is not undecided", LayeredMath.isUndecided(new byte[0]));
    }
}
