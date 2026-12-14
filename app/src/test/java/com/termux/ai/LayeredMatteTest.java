package com.termux.ai;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/** The front refined against the photo, on synthetic pictures with a known edge. */
public class LayeredMatteTest {
    private static final int SUBJECT = 0xFF2A5A30;
    private static final int SKY = 0xFF78B4F0;

    /** A {@code w x h} photo: the subject colour left of column {@code edge}, sky right of it. */
    private static int[] split(int w, int h, int edge) {
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) out[y * w + x] = x < edge ? SUBJECT : SKY;
        }
        return out;
    }

    /** A {@code fw x fh} front, solid left of column {@code edge}. */
    private static byte[] frontLeftOf(int fw, int fh, int edge) {
        byte[] out = new byte[fw * fh];
        for (int y = 0; y < fh; y++) {
            for (int x = 0; x < Math.min(edge, fw); x++) out[y * fw + x] = (byte) 255;
        }
        return out;
    }

    private static int at(byte[] plane, int w, int x, int y) {
        return plane[y * w + x] & 0xFF;
    }

    /** The first column in row {@code y} where the matte drops below half. */
    private static int edgeIn(byte[] matte, int w, int y) {
        for (int x = 0; x < w; x++) if (at(matte, w, x, y) < 128) return x;
        return w;
    }

    @Test
    public void aCoarseEdgeOffByAFewPixelsLandsOnThePhotosEdge() {
        // A photo as large as a made one's long side, with a model's front a quarter its size
        // whose edge stands at 121 of 256: 484 in the photo, 4 px off the photo's 480.
        int w = 2048;
        int h = 64;
        int[] photo = split(w, h, 480);
        byte[] front = frontLeftOf(512, 16, 121);
        byte[] matte = LayeredMatte.refine(photo, w, h, front, 512, 16);
        int edge = edgeIn(matte, w, h / 2);
        assertTrue("the matte's edge is at " + edge, Math.abs(edge - 480) <= 1);
        // Solid inside, nothing outside, the ramp no wider than a few pixels.
        assertEquals(255, at(matte, w, 470, h / 2));
        assertEquals(0, at(matte, w, 490, h / 2));
    }

    @Test
    public void aFrontWithNothingInItGivesAnEmptyMatte() {
        int[] photo = split(64, 64, 32);
        byte[] matte = LayeredMatte.refine(photo, 64, 64, new byte[16 * 16], 16, 16);
        assertArrayEquals(new byte[64 * 64], matte);
        assertFalse(LayeredMatte.regionOf(new byte[16 * 16], 16, 16, 64, 64, new int[4]));
    }

    @Test
    public void theMatteNeverStandsFarFromTheGivenFront() {
        // A second subject-coloured block far from the front: the photo says subject, the front
        // says nothing there. The matte keeps to the front.
        int w = 256;
        int h = 128;
        int[] photo = split(w, h, 60);
        for (int y = 20; y < 60; y++) {
            for (int x = 180; x < 220; x++) photo[y * w + x] = SUBJECT;
        }
        byte[] front = frontLeftOf(64, 32, 15);
        byte[] matte = LayeredMatte.refine(photo, w, h, front, 64, 32);
        for (int y = 20; y < 60; y++) {
            for (int x = 180; x < 220; x++) assertEquals(0, at(matte, w, x, y));
        }
    }

    @Test
    public void whereThePhotoHasNoEdgeTheFrontsOwnEdgeIsKept() {
        // One flat colour: nothing to follow, so the matte keeps the front's edge, not a smear.
        int w = 128;
        int h = 64;
        int[] photo = new int[w * h];
        Arrays.fill(photo, SKY);
        byte[] front = frontLeftOf(32, 16, 16);
        byte[] matte = LayeredMatte.refine(photo, w, h, front, 32, 16);
        int edge = edgeIn(matte, w, h / 2);
        assertTrue("the matte's edge is at " + edge, Math.abs(edge - 64) <= 2);
        assertEquals(255, at(matte, w, 40, h / 2));
        assertEquals(0, at(matte, w, 90, h / 2));
    }

    @Test
    public void aRegionGivesTheWholePicturesMatteOverItsPixels() {
        int w = 256;
        int h = 128;
        int[] photo = split(w, h, 120);
        byte[] front = frontLeftOf(64, 32, 31);
        byte[] whole = LayeredMatte.refine(photo, w, h, front, 64, 32);
        int[] box = new int[4];
        assertTrue(LayeredMatte.regionOf(front, 64, 32, w, h, box));
        int left = 60;
        int rw = 120;
        int[] region = new int[rw * h];
        for (int y = 0; y < h; y++) System.arraycopy(photo, y * w + left, region, y * rw, rw);
        byte[] part = LayeredMatte.refineRegion(region, rw, h, left, 0, w, h, front, 64, 32);
        int y = h / 2;
        for (int x = 40; x < 100; x++) {
            assertTrue("column " + (left + x), Math.abs(at(part, rw, x, y) - at(whole, w, left + x, y)) <= 24);
        }
    }

    @Test
    public void theRegionCoversTheFrontAndTheRoomItsWindowsRead() {
        byte[] front = new byte[64 * 32];
        front[16 * 64 + 32] = (byte) 255;
        int[] box = new int[4];
        assertTrue(LayeredMatte.regionOf(front, 64, 32, 256, 128, box));
        assertTrue(box[0] < 128 && box[2] > 132 && box[1] < 64 && box[3] > 68);
        assertTrue(box[0] >= 0 && box[1] >= 0 && box[2] <= 256 && box[3] <= 128);
    }

    @Test
    public void extremeTakesTheLeastAndTheMostOfEachSquare() {
        byte[] plane = new byte[5 * 5];
        plane[12] = (byte) 200;
        byte[] most = LayeredMatte.extreme(plane, 5, 5, 1, true);
        byte[] least = LayeredMatte.extreme(plane, 5, 5, 1, false);
        assertEquals(200, most[6] & 0xFF);
        assertEquals(200, most[18] & 0xFF);
        assertEquals(0, most[0] & 0xFF);
        assertEquals(0, least[12] & 0xFF);
    }

    @Test
    public void theReachGrowsWithThePictureAndNeverFallsBelowTwoFrontPixels() {
        assertEquals(2, LayeredMatte.reachPx(100, 100, 100, 100));
        assertTrue(LayeredMatte.reachPx(2048, 1024, 2048, 1024) >= 16);
        assertEquals(LayeredMatte.REACH_FRONT_PX, LayeredMatte.reachPx(2048, 1024, 64, 32));
    }
}
