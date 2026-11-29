package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.page.PageKind;
import org.junit.Test;

/**
 * Where a Layered photo's layers sit on top of the pan: zero at rest, the subject a fixed small
 * multiple of the pan's distance from rest with no jump anywhere along the row, tilt on Home
 * only, the entrance ending exactly at rest, and nothing beyond its maximum.
 */
public class LayeredPhotoLayersTest {

    private static final int W = 1080;
    private static final int H = 2412;
    private static final float EPS = 1e-3f;

    private static LayeredPhotoLayers slide(float pan, float rest) {
        return LayeredPhotoLayers.answer(pan, rest, PageKind.HOME, 0f, 0f, 1f, true, W, H);
    }

    private static LayeredPhotoLayers home(float tiltX, float tiltY, float progress) {
        return LayeredPhotoLayers.answer(0f, 0f, PageKind.HOME, tiltX, tiltY, progress, true, W, H);
    }

    private static void assertRest(LayeredPhotoLayers a) {
        assertEquals(0f, a.backgroundX, 0f);
        assertEquals(0f, a.backgroundY, 0f);
        assertEquals(0f, a.clockX, 0f);
        assertEquals(0f, a.clockY, 0f);
        assertEquals(0f, a.subjectX, 0f);
        assertEquals(0f, a.subjectY, 0f);
        assertEquals(1f, a.clockAlpha, 0f);
    }

    @Test
    public void atRestEveryOffsetIsZeroAndTheClockIsShown() {
        assertRest(slide(270f, 270f));
        assertRest(LayeredPhotoLayers.REST);
    }

    @Test
    public void theSubjectIsAFixedSmallMultipleOfThePansDistanceFromRest() {
        LayeredPhotoLayers a = slide(300f, 100f);
        assertEquals(200f * LayeredPhotoLayers.SLIDE_DEPTH, a.subjectX, EPS);
        assertEquals(0f, a.backgroundX, 0f);
        assertEquals(-200f * LayeredPhotoLayers.SLIDE_DEPTH, slide(-100f, 100f).subjectX, EPS);
        assertTrue(LayeredPhotoLayers.SLIDE_DEPTH > 0f && LayeredPhotoLayers.SLIDE_DEPTH < 0.25f);
    }

    @Test
    public void theClockMovesAtTheBackgroundsRate() {
        LayeredPhotoLayers a = slide(540f, 0f);
        assertEquals(a.backgroundX, a.clockX, 0f);
        assertEquals(a.backgroundY, a.clockY, 0f);
        LayeredPhotoLayers tilted = home(1f, 1f, 1f);
        assertEquals(tilted.backgroundX, tilted.clockX, 0f);
        assertEquals(tilted.backgroundY, tilted.clockY, 0f);
    }

    @Test
    public void theMultipleHoldsAcrossAContinuousRunWithNoJump() {
        // A run over a row of 4 pages (Home swipes, the seam, a border drag alike): the pan is
        // continuous, so the subject's offset is too, at the one multiple.
        int sparePx = W / 2;
        int rowCount = 4;
        float rest = WallParallax.offsetPx(1f, rowCount, sparePx);
        float step = 0.01f;
        LayeredPhotoLayers previous = null;
        float previousPan = 0f;
        for (float position = 0f; position <= 3f; position += step) {
            float pan = WallParallax.offsetPx(position, rowCount, sparePx);
            LayeredPhotoLayers a = slide(pan, rest);
            assertEquals((pan - rest) * LayeredPhotoLayers.SLIDE_DEPTH, a.subjectX, EPS);
            if (previous != null) {
                float jump = Math.abs(a.subjectX - previous.subjectX);
                assertTrue(jump <= Math.abs(pan - previousPan) * LayeredPhotoLayers.SLIDE_DEPTH + EPS);
            }
            previous = a;
            previousPan = pan;
        }
    }

    @Test
    public void tiltMovesSubjectAndBackgroundOppositelyByDifferentAmountsOnHome() {
        LayeredPhotoLayers a = home(1f, -1f, 1f);
        assertTrue(a.subjectX > 0f && a.backgroundX < 0f);
        assertTrue(a.subjectY < 0f && a.backgroundY > 0f);
        assertTrue(Math.abs(a.subjectX) > Math.abs(a.backgroundX));
        assertTrue(Math.abs(a.subjectY) > Math.abs(a.backgroundY));
        assertEquals(1f, a.clockAlpha, 0f);
    }

    @Test
    public void tiltGivesNothingWhenThePageInFrontIsNotHome() {
        assertRest(LayeredPhotoLayers.answer(0f, 0f, PageKind.TERMINAL, 1f, 1f, 1f, true, W, H));
        assertRest(LayeredPhotoLayers.answer(0f, 0f, null, 1f, 1f, 1f, true, W, H));
    }

    @Test
    public void noOffsetEverExceedsItsMaximum() {
        float maxX = LayeredPhotoLayers.MAX_X_FRACTION * W;
        float maxY = LayeredPhotoLayers.MAX_Y_FRACTION * H;
        float[] pans = {-1e9f, -5000f, 0f, 540f, 1e9f};
        float[] tilts = {-1e9f, -1f, 0f, 1f, 1e9f};
        for (float pan : pans) {
            for (float tx : tilts) {
                for (float ty : tilts) {
                    for (float p = 0f; p <= 1f; p += 0.125f) {
                        LayeredPhotoLayers a = LayeredPhotoLayers.answer(
                            pan, 0f, PageKind.HOME, tx, ty, p, true, W, H);
                        float[] xs = {a.backgroundX, a.clockX, a.subjectX};
                        float[] ys = {a.backgroundY, a.clockY, a.subjectY};
                        for (float x : xs) assertTrue(Math.abs(x) <= maxX);
                        for (float y : ys) assertTrue(Math.abs(y) <= maxY);
                        assertTrue(a.clockAlpha >= 0f && a.clockAlpha <= 1f);
                    }
                }
            }
        }
    }

    @Test
    public void theEntranceStartsWithTheClockDownAndHiddenAndTheLayersParted() {
        LayeredPhotoLayers a = home(0f, 0f, 0f);
        assertEquals(0f, a.clockAlpha, 0f);
        assertEquals(LayeredPhotoLayers.ENTRANCE_CLOCK_DROP_FRACTION * H, a.clockY, EPS);
        assertTrue(a.subjectX > 0f && a.backgroundX < 0f);
    }

    @Test
    public void theEntranceEndsExactlyAtRestAndIsMonotonicOnTheWay() {
        assertRest(home(0f, 0f, 1f));
        float lastY = Float.MAX_VALUE;
        float lastAlpha = -1f;
        float lastParting = Float.MAX_VALUE;
        for (float p = 0f; p <= 1f; p += 0.01f) {
            LayeredPhotoLayers a = home(0f, 0f, p);
            assertTrue(a.clockY <= lastY);
            assertTrue(a.clockAlpha >= lastAlpha);
            assertTrue(a.subjectX - a.backgroundX <= lastParting);
            lastY = a.clockY;
            lastAlpha = a.clockAlpha;
            lastParting = a.subjectX - a.backgroundX;
        }
    }

    @Test
    public void withAnimationsOffTheAnswerIsRestForEveryInput() {
        assertSame(LayeredPhotoLayers.REST, LayeredPhotoLayers.answer(
            900f, 0f, PageKind.HOME, 1f, 1f, 0f, false, W, H));
        assertSame(LayeredPhotoLayers.REST, LayeredPhotoLayers.answer(
            -50f, 70f, PageKind.TERMINAL, -1f, 0.5f, 0.3f, false, W, H));
    }

    @Test
    public void inputsThatAreNotNumbersAreTreatedAsRest() {
        float nan = Float.NaN;
        assertRest(LayeredPhotoLayers.answer(nan, 0f, PageKind.HOME, nan, nan, nan, true, W, H));
        assertRest(LayeredPhotoLayers.answer(Float.POSITIVE_INFINITY, 0f, PageKind.HOME,
            0f, 0f, 1f, true, W, H));
        assertRest(LayeredPhotoLayers.answer(0f, nan, null, 0f, 0f, 1f, true, W, H));
        assertRest(LayeredPhotoLayers.answer(0f, 0f, PageKind.HOME, 0f, 0f, 1f, true, 0, 0));
    }
}
