package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/** Where the wallpaper clock sits, the ink it gets from the photo, and the minute it shows. */
public class WallpaperClockPolicyTest {

    private static final int W = 1080;
    private static final int H = 2412;

    private static float[] boxes(float left, float top, float right, float bottom, float size,
                                 float height, boolean date) {
        float[] out = new float[WallpaperClockPolicy.OUT_SIZE];
        WallpaperClockPolicy.boxesInto(left, top, right, bottom, size, height, date, out);
        return out;
    }

    @Test
    public void theClockIsCentredAcrossTheHomeViewAtTheSavedHeight() {
        float[] out = boxes(0, 0, W, H, 0.5f, 0.25f, false);
        float width = W * WallpaperClockPolicy.widthShare(0.5f);
        assertEquals(W / 2f, (out[0] + out[2]) / 2f, 1e-3f);
        assertEquals(width, out[2] - out[0], 1e-3f);
        assertEquals(width * WallpaperClockPolicy.BOX_ASPECT, out[3] - out[1], 1e-3f);
        assertEquals(H * 0.25f, (out[1] + out[3]) / 2f, 1e-3f);
        // No date line: its box is empty.
        assertEquals(0f, out[7] - out[5], 0f);
    }

    @Test
    public void theBoxIsInPictureTermsSoItMovesWithTheHomeView() {
        // The same home view placed further into a wider picture (the reach left of it): the box
        // moves by exactly as much, so it pans with the background.
        float[] atOrigin = boxes(0, 0, W, H, 0.7f, 0.2f, true);
        float[] inPicture = boxes(270, 40, 270 + W, 40 + H, 0.7f, 0.2f, true);
        for (int i = 0; i < WallpaperClockPolicy.OUT_SIZE; i++) {
            float shift = i % 2 == 0 ? 270f : 40f;
            assertEquals("slot " + i, atOrigin[i] + shift, inPicture[i], 1e-2f);
        }
    }

    @Test
    public void theDateLineStandsUnderTheTimeAndTheGroupIsPlaced() {
        float[] out = boxes(0, 0, W, H, 0.6f, 0.3f, true);
        float boxHeight = out[3] - out[1];
        assertEquals(out[0], out[4], 0f);
        assertEquals(out[2], out[6], 0f);
        assertEquals(boxHeight * WallpaperClockPolicy.DATE_SHARE, out[7] - out[5], 1e-3f);
        assertEquals(boxHeight * WallpaperClockPolicy.DATE_GAP_SHARE, out[5] - out[3], 1e-3f);
        // The time and the date together are centred on the saved height.
        assertEquals(H * 0.3f, (out[1] + out[7]) / 2f, 1e-2f);
    }

    @Test
    public void sizeAndHeightAreHeldInsideTheHomeView() {
        for (float size : new float[] {-1f, 0f, 0.5f, 1f, 3f, Float.NaN}) {
            for (float height : new float[] {-1f, 0f, 0.5f, 1f, 2f, Float.NaN}) {
                float[] out = boxes(0, 0, W, H, size, height, true);
                String label = size + "/" + height + " " + Arrays.toString(out);
                assertTrue(label, out[0] >= -1e-3f && out[2] <= W + 1e-3f);
                assertTrue(label, out[1] >= -1e-3f && out[7] <= H + 1e-3f);
                assertTrue(label, out[2] - out[0] >= W * WallpaperClockPolicy.SIZE_MIN - 1e-3f);
            }
        }
        // A landscape home view too short for the group shrinks it, aspect kept.
        float[] wide = boxes(0, 0, 2400, 300, 1f, 0.5f, true);
        assertEquals(300f, wide[7] - wide[1], 1e-2f);
        assertEquals(WallpaperClockPolicy.BOX_ASPECT, (wide[3] - wide[1]) / (wide[2] - wide[0]), 1e-3f);
        assertEquals(1200f, (wide[0] + wide[2]) / 2f, 1e-2f);
    }

    @Test
    public void theDefaultInkReadsOnADarkPhoto() {
        int[] night = new int[WallpaperClockPolicy.SAMPLE_COUNT];
        for (int i = 0; i < night.length; i++) night[i] = i % 2 == 0 ? 0xFF0A1428 : 0xFF14203A;
        int ink = WallpaperClockPolicy.inkFrom(night, night.length);
        assertTrue("light ink on a dark photo", WallpaperClockPolicy.isLightInk(ink));
        assertTrue(WallpaperClockPolicy.contrast(WallpaperClockPolicy.luminance(ink),
            WallpaperClockPolicy.luminance(0xFF0F1A31)) >= WallpaperClockPolicy.MIN_CONTRAST);
        // It carries the photo's hue: a blue night gives a blue-white, not plain white.
        assertTrue((ink & 0xFF) > ((ink >> 16) & 0xFF));
    }

    @Test
    public void theDefaultInkReadsOnABrightPhoto() {
        int[] snow = new int[WallpaperClockPolicy.SAMPLE_COUNT];
        Arrays.fill(snow, 0xFFF2EEE6);
        int ink = WallpaperClockPolicy.inkFrom(snow, snow.length);
        assertFalse("dark ink on a bright photo", WallpaperClockPolicy.isLightInk(ink));
        assertTrue(WallpaperClockPolicy.contrast(WallpaperClockPolicy.luminance(ink),
            WallpaperClockPolicy.luminance(0xFFF2EEE6)) >= WallpaperClockPolicy.MIN_CONTRAST);
    }

    @Test
    public void theDefaultInkReadsOnAMidTonePhotoAndWithNothingMeasured() {
        for (int grey = 0; grey <= 255; grey += 15) {
            int[] flat = new int[4];
            Arrays.fill(flat, 0xFF000000 | grey << 16 | grey << 8 | grey);
            int ink = WallpaperClockPolicy.inkFrom(flat, flat.length);
            double ratio = WallpaperClockPolicy.contrast(WallpaperClockPolicy.luminance(ink),
                WallpaperClockPolicy.luminance(flat[0]));
            assertTrue("grey " + grey + " contrast " + ratio, ratio >= WallpaperClockPolicy.MIN_CONTRAST);
        }
        assertEquals(WallpaperClockPolicy.FALLBACK_INK, WallpaperClockPolicy.inkFrom(new int[0], 0));
    }

    @Test
    public void thePhotoIsMeasuredEvenlyInsideTheClocksBox() {
        float[] points = new float[WallpaperClockPolicy.SAMPLE_COUNT * 2];
        WallpaperClockPolicy.samplePointsInto(100f, 200f, 700f, 500f, points);
        for (int i = 0; i < points.length; i += 2) {
            assertTrue(points[i] > 100f && points[i] < 700f);
            assertTrue(points[i + 1] > 200f && points[i + 1] < 500f);
        }
        assertEquals(125f, points[0], 1e-3f);
        assertEquals(225f, points[1], 1e-3f);
    }

    @Test
    public void theTickLandsJustAfterTheMinuteTurns() {
        assertEquals(60_000L + WallpaperClockPolicy.TICK_SLACK_MS,
            WallpaperClockPolicy.msToNextMinute(120_000L));
        assertEquals(1_000L + WallpaperClockPolicy.TICK_SLACK_MS,
            WallpaperClockPolicy.msToNextMinute(179_000L));
    }

    @Test
    public void theStampChangesOnTheMinuteAndIsZeroWithTheClockOff() {
        assertEquals(0, WallpaperClockPolicy.stamp(false, 123_456L));
        int a = WallpaperClockPolicy.stamp(true, 120_000L);
        assertNotEquals(0, a);
        assertEquals(a, WallpaperClockPolicy.stamp(true, 179_999L));
        assertNotEquals(a, WallpaperClockPolicy.stamp(true, 180_000L));
        assertTrue(WallpaperClockPolicy.stamp(true, Long.MAX_VALUE / 2) <= 0xFFFF);
    }

    /** A clock dragged up stops with its top on the bars' bottom, wherever its drag began. */
    @Test public void aDraggedClockStopsUnderTheTopBars() {
        float home = 2000f;
        float[] out = new float[WallpaperClockPolicy.OUT_SIZE];
        for (float start : new float[] {0f, 0.05f, 0.3f, 0.8f}) {
            WallpaperClockPolicy.boxesInto(0f, 0f, 1000f, home, 0.5f, start, true, out);
            float group = out[WallpaperClockPolicy.DATE_BOTTOM] - out[WallpaperClockPolicy.CLOCK_TOP];
            float lowest = WallpaperClockPolicy.lowestHeight(start, out[WallpaperClockPolicy.CLOCK_TOP],
                group, home, 250f);
            WallpaperClockPolicy.boxesInto(0f, 0f, 1000f, home, 0.5f, lowest, true, out);
            assertEquals("from " + start, 250f, out[WallpaperClockPolicy.CLOCK_TOP], 0.5f);
        }
        // No bars: the clock may go to the top of the home view.
        WallpaperClockPolicy.boxesInto(0f, 0f, 1000f, home, 0.5f, 0.5f, false, out);
        float box = out[WallpaperClockPolicy.CLOCK_BOTTOM] - out[WallpaperClockPolicy.CLOCK_TOP];
        float free = WallpaperClockPolicy.lowestHeight(0.5f, out[WallpaperClockPolicy.CLOCK_TOP], box, home, 0f);
        WallpaperClockPolicy.boxesInto(0f, 0f, 1000f, home, 0.5f, free, false, out);
        assertEquals(0f, out[WallpaperClockPolicy.CLOCK_TOP], 0.5f);
    }

    /**
     * Mostly dark rock behind the clock with a bright patch of sky: the average is a grey a dark
     * ink would read on, but the ink must read over the rock (pong, 2026-12-10).
     */
    @Test public void thePhotoInkReadsOverWhatMostlyLiesBehindTheClock() {
        int[] pixels = new int[10];
        for (int i = 0; i < 10; i++) pixels[i] = i < 7 ? 0xFF505050 : 0xFFF0F0F0;
        int average = WallpaperClockPolicy.averageOf(pixels, pixels.length);
        assertFalse("the average alone gives a dark ink", WallpaperClockPolicy.isLightInk(
            WallpaperClockPolicy.inkOver(average)));
        int ink = WallpaperClockPolicy.inkFrom(pixels, pixels.length);
        assertTrue("a light ink over the rock", WallpaperClockPolicy.isLightInk(ink));
        assertTrue(WallpaperClockPolicy.contrast(WallpaperClockPolicy.luminance(ink),
            WallpaperClockPolicy.luminance(0xFF505050)) >= WallpaperClockPolicy.MIN_CONTRAST);
    }

    /** A new make's clock goes where the subject hides it least: here above a subject in the top half. */
    @Test public void aNewClockGoesWhereTheSubjectHidesItLeast() {
        float home = 2000f;
        // The subject fills the frame from 10% to 55% of its height.
        float placed = WallpaperClockPolicy.leastHiddenHeight(0f, 0f, 1000f, home, 0.5f, false, 0.2f,
            (x, y) -> y > 200f && y < 1100f);
        float[] out = new float[WallpaperClockPolicy.OUT_SIZE];
        WallpaperClockPolicy.boxesInto(0f, 0f, 1000f, home, 0.5f, placed, false, out);
        assertTrue("clear of the subject: " + placed, out[WallpaperClockPolicy.CLOCK_TOP] >= 1100f
            || out[WallpaperClockPolicy.CLOCK_BOTTOM] <= 200f);
        // Nothing in front: the clock stays where a new make puts it.
        assertEquals(0.2f, WallpaperClockPolicy.leastHiddenHeight(0f, 0f, 1000f, home, 0.5f, false, 0.2f,
            (x, y) -> false), 1e-4f);
    }

    // ---- Across, and the clock under a hand ----

    @Test
    public void theClockStandsWhereItWasPutAcross() {
        float[] out = new float[WallpaperClockPolicy.OUT_SIZE];
        WallpaperClockPolicy.boxesInto(0f, 0f, 1000f, 2000f, 0f, 0.3f, 0.5f, true, out);
        float width = 1000f * WallpaperClockPolicy.SIZE_MIN;
        assertEquals(300f, (out[WallpaperClockPolicy.CLOCK_LEFT] + out[WallpaperClockPolicy.CLOCK_RIGHT]) / 2f, 1e-3f);
        assertEquals(width, out[WallpaperClockPolicy.CLOCK_RIGHT] - out[WallpaperClockPolicy.CLOCK_LEFT], 1e-3f);
        assertEquals("the date line stands under it", out[WallpaperClockPolicy.CLOCK_LEFT],
            out[WallpaperClockPolicy.DATE_LEFT], 0f);
        // Past the edge it is held inside.
        WallpaperClockPolicy.boxesInto(0f, 0f, 1000f, 2000f, 0f, 0f, 0.5f, false, out);
        assertEquals(0f, out[WallpaperClockPolicy.CLOCK_LEFT], 1e-3f);
        WallpaperClockPolicy.boxesInto(0f, 0f, 1000f, 2000f, 0f, 1f, 0.5f, false, out);
        assertEquals(1000f, out[WallpaperClockPolicy.CLOCK_RIGHT], 1e-3f);
        // The old call is the middle, as every saved clock was.
        float[] centred = new float[WallpaperClockPolicy.OUT_SIZE];
        WallpaperClockPolicy.boxesInto(0f, 0f, 1000f, 2000f, 0.4f, 0.5f, true, centred);
        WallpaperClockPolicy.boxesInto(0f, 0f, 1000f, 2000f, 0.4f, WallpaperClockPolicy.CENTRE, 0.5f, true, out);
        assertTrue(Arrays.equals(centred, out));
        WallpaperClockPolicy.boxesInto(0f, 0f, 1000f, 2000f, 0.4f, Float.NaN, 0.5f, true, out);
        assertTrue("not a number is the middle", Arrays.equals(centred, out));
    }

    /** Placing a box by hand and reading it back is the same box: the two are each other's inverse. */
    @Test
    public void aPlacedBoxReadsBackAsTheSameBox() {
        float[] place = new float[WallpaperClockPolicy.PLACE_SIZE_OUT];
        float[] out = new float[WallpaperClockPolicy.OUT_SIZE];
        float[][] boxes = {{100f, 300f, 500f}, {50f, 1200f, 700f}, {420f, 80f, 380f}};
        for (boolean date : new boolean[] {false, true}) {
            for (float[] b : boxes) {
                WallpaperClockPolicy.placeBoxInto(0f, 40f, 1000f, 2040f, b[0], b[1], b[2], date, 0f, false, place);
                WallpaperClockPolicy.boxesInto(0f, 40f, 1000f, 2040f, place[WallpaperClockPolicy.PLACE_SIZE],
                    place[WallpaperClockPolicy.PLACE_ACROSS], place[WallpaperClockPolicy.PLACE_HEIGHT], date, out);
                assertEquals(b[0], out[WallpaperClockPolicy.CLOCK_LEFT], 0.05f);
                assertEquals(b[1], out[WallpaperClockPolicy.CLOCK_TOP], 0.05f);
                assertEquals(b[2], out[WallpaperClockPolicy.CLOCK_RIGHT] - out[WallpaperClockPolicy.CLOCK_LEFT], 0.05f);
            }
        }
    }

    @Test
    public void aBoxPlacedByHandIsHeldInsideUnderTheBarsAndToItsSizes() {
        float[] place = new float[WallpaperClockPolicy.PLACE_SIZE_OUT];
        float[] out = new float[WallpaperClockPolicy.OUT_SIZE];
        WallpaperClockPolicy.placeBoxInto(0f, 0f, 1000f, 2000f, -300f, -300f, 5000f, true, 120f, false, place);
        assertEquals("no wider than the widest", 1f, place[WallpaperClockPolicy.PLACE_SIZE], 0f);
        WallpaperClockPolicy.boxesInto(0f, 0f, 1000f, 2000f, place[WallpaperClockPolicy.PLACE_SIZE],
            place[WallpaperClockPolicy.PLACE_ACROSS], place[WallpaperClockPolicy.PLACE_HEIGHT], true, out);
        assertTrue(out[WallpaperClockPolicy.CLOCK_LEFT] >= -0.01f);
        assertEquals("its top under the bars", 120f, out[WallpaperClockPolicy.CLOCK_TOP], 0.05f);
        WallpaperClockPolicy.placeBoxInto(0f, 0f, 1000f, 2000f, 900f, 1990f, 1f, true, 0f, false, place);
        assertEquals("no narrower than the narrowest", 0f, place[WallpaperClockPolicy.PLACE_SIZE], 0f);
        WallpaperClockPolicy.boxesInto(0f, 0f, 1000f, 2000f, 0f, place[WallpaperClockPolicy.PLACE_ACROSS],
            place[WallpaperClockPolicy.PLACE_HEIGHT], true, out);
        assertTrue(out[WallpaperClockPolicy.CLOCK_RIGHT] <= 1000.01f);
        assertTrue(out[WallpaperClockPolicy.DATE_BOTTOM] <= 2000.01f);
    }

    @Test
    public void nearTheMiddleItSnapsThere() {
        float[] place = new float[WallpaperClockPolicy.PLACE_SIZE_OUT];
        float width = 500f;
        float off = WallpaperClockPolicy.CENTRE_SNAP * 1000f * 0.8f;
        WallpaperClockPolicy.placeBoxInto(0f, 0f, 1000f, 2000f, 250f + off, 500f, width, false, 0f, true, place);
        assertEquals(WallpaperClockPolicy.CENTRE, place[WallpaperClockPolicy.PLACE_ACROSS], 0f);
        WallpaperClockPolicy.placeBoxInto(0f, 0f, 1000f, 2000f, 250f + off, 500f, width, false, 0f, false, place);
        assertNotEquals("without snap it stays where it was put",
            WallpaperClockPolicy.CENTRE, place[WallpaperClockPolicy.PLACE_ACROSS], 0f);
        WallpaperClockPolicy.placeBoxInto(0f, 0f, 1000f, 2000f, 250f + 3f * off, 500f, width, false, 0f, true, place);
        assertNotEquals("farther off it does not snap",
            WallpaperClockPolicy.CENTRE, place[WallpaperClockPolicy.PLACE_ACROSS], 0f);
    }

    /** The corner follows the finger along the box's diagonal, either layout direction. */
    @Test
    public void aPulledCornerGrowsTheBoxAlongItsDiagonal() {
        float w = 400f;
        float h = WallpaperClockPolicy.groupHeight(w, true);
        assertEquals("a pull along the diagonal is all width", w + 40f,
            WallpaperClockPolicy.pulledWidth(w, h, 40f, 40f * h / w, false), 1e-3f);
        assertEquals("a pull across the diagonal changes nothing", w,
            WallpaperClockPolicy.pulledWidth(w, h, h, -w, false), 1e-3f);
        assertEquals("right-to-left: the corner is the bottom left", w + 40f,
            WallpaperClockPolicy.pulledWidth(w, h, -40f, 40f * h / w, true), 1e-3f);
        assertTrue(WallpaperClockPolicy.pulledWidth(w, h, -2000f, -2000f, false) >= 0f);
        assertEquals(0f, WallpaperClockPolicy.pulledWidth(0f, 0f, 10f, 10f, false), 0f);
    }

    @Test
    public void theGroupIsTheBoxAndItsDateLine() {
        assertEquals(100f * WallpaperClockPolicy.BOX_ASPECT, WallpaperClockPolicy.groupHeight(100f, false), 1e-4f);
        assertEquals(100f * WallpaperClockPolicy.BOX_ASPECT
                * (1f + WallpaperClockPolicy.DATE_GAP_SHARE + WallpaperClockPolicy.DATE_SHARE),
            WallpaperClockPolicy.groupHeight(100f, true), 1e-4f);
        assertEquals(WallpaperClockPolicy.SIZE_MIN * 1000f, WallpaperClockPolicy.heldWidth(1f, 1000f), 0f);
        assertEquals(WallpaperClockPolicy.SIZE_MAX * 1000f, WallpaperClockPolicy.heldWidth(1e6f, 1000f), 0f);
    }
}
