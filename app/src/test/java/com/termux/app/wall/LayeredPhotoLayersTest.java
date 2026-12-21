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

    private static LayeredPhotoLayers slide(float pan) {
        return LayeredPhotoLayers.answer(pan, PageKind.HOME, 0f, 0f, 1f, true, W, H);
    }

    private static LayeredPhotoLayers home(float tiltX, float tiltY, float progress) {
        return LayeredPhotoLayers.answer(0f, PageKind.HOME, tiltX, tiltY, progress, true, W, H);
    }

    private static void assertRest(LayeredPhotoLayers a) {
        assertEquals(0f, a.backgroundX, 0f);
        assertEquals(0f, a.backgroundY, 0f);
        assertEquals(0f, a.behindX, 0f);
        assertEquals(0f, a.behindY, 0f);
        assertEquals(0f, a.subjectX, 0f);
        assertEquals(0f, a.subjectY, 0f);
        assertEquals(1f, a.behindAlpha, 0f);
    }

    @Test
    public void onTheHomeViewEveryOffsetIsZeroAndTheClockIsShown() {
        assertRest(slide(0f));
        assertRest(LayeredPhotoLayers.REST);
    }

    @Test
    public void theSubjectIsAFixedShareOfThePanSignedEitherSideOfTheHomeView() {
        LayeredPhotoLayers a = slide(300f);
        assertEquals(300f * LayeredPhotoLayers.SLIDE_DEPTH, a.subjectX, EPS);
        assertEquals(0f, a.backgroundX, 0f);
        assertEquals("left of the home view (the AI page)",
            -270f * LayeredPhotoLayers.SLIDE_DEPTH, slide(-270f).subjectX, EPS);
        assertTrue(LayeredPhotoLayers.SLIDE_DEPTH > 0f && LayeredPhotoLayers.SLIDE_DEPTH < 0.25f);
    }

    @Test
    public void theClockSlidesAtTheBackgroundsRateAndTiltsBetweenTheLayers() {
        LayeredPhotoLayers a = slide(540f);
        assertEquals(a.backgroundX, a.behindX, 0f);
        assertEquals(a.backgroundY, a.behindY, 0f);
        // Parallax: the clock is a layer of the rig, between the background and the subject.
        LayeredPhotoLayers tilted = home(1f, 1f, 1f);
        assertTrue(tilted.backgroundX > 0f && tilted.behindX > tilted.backgroundX && tilted.subjectX > tilted.behindX);
        assertTrue(tilted.backgroundY > 0f && tilted.behindY > tilted.backgroundY && tilted.subjectY > tilted.behindY);
        assertEquals(LayeredPhotoLayers.NEAR_BEHIND / LayeredPhotoLayers.NEAR_SUBJECT,
            tilted.behindX / tilted.subjectX, EPS);
    }

    @Test
    public void strengthScalesTheWholeRig() {
        LayeredPhotoLayers full = LayeredPhotoLayers.answer(0f, PageKind.HOME, 1f, -1f, 1f, 1f, true, W, H);
        LayeredPhotoLayers half = LayeredPhotoLayers.answer(0f, PageKind.HOME, 1f, -1f, 0.5f, 1f, true, W, H);
        assertEquals(full.subjectX / 2f, half.subjectX, EPS);
        assertEquals(full.behindY / 2f, half.behindY, EPS);
        assertEquals(full.backgroundX / 2f, half.backgroundX, EPS);
        assertEquals("full strength is the travel stated",
            LayeredPhotoLayers.TILT_TRAVEL_FRACTION * W, full.subjectX, EPS);
        assertRest(LayeredPhotoLayers.answer(0f, PageKind.HOME, 1f, 1f, 0f, 1f, true, W, H));
        assertEquals("a strength that is not a number is the default's, not a jump", true,
            Math.abs(LayeredPhotoLayers.answer(0f, PageKind.HOME, 1f, 0f, Float.NaN, 1f, true, W, H).subjectX)
                <= full.subjectX + EPS);
    }

    @Test
    public void aContinuousSweepHasNoJumpAndRegistersOnlyOnTheHomeView() {
        // [AI][Home 1][Home 2][Terminal]: the anchored pan through Home swipes, the seam into the
        // Terminal and a border drag alike. The subject is the one share of the pan throughout,
        // so nothing jumps when a swipe commits, and only Home page 1 registers.
        int rowCount = 4;
        int anchor = 1;
        float step = 0.01f;
        LayeredPhotoLayers previous = null;
        float previousPan = 0f;
        for (float position = 0f; position <= 3f; position += step) {
            float pan = WallCanvas.anchoredPanPx(position, rowCount, anchor, W / 4, W / 2);
            LayeredPhotoLayers a = slide(pan);
            assertEquals(pan * LayeredPhotoLayers.SLIDE_DEPTH, a.subjectX, EPS);
            if (previous != null) {
                float jump = Math.abs(a.subjectX - previous.subjectX);
                assertTrue(jump <= Math.abs(pan - previousPan) * LayeredPhotoLayers.SLIDE_DEPTH + EPS);
            }
            previous = a;
            previousPan = pan;
        }
        assertRest(slide(WallCanvas.anchoredPanPx(anchor, rowCount, anchor, W / 4, W / 2)));
        assertTrue(slide(WallCanvas.anchoredPanPx(2f, rowCount, anchor, W / 4, W / 2)).subjectX > 0f);
        assertTrue(slide(WallCanvas.anchoredPanPx(0f, rowCount, anchor, W / 4, W / 2)).subjectX < 0f);
    }

    @Test
    public void theMarginsAreSlideDepthsShareOfEachSidesReachPlusTilt() {
        float[] m = new float[4];
        LayeredPhotoLayers.marginsInto(0f, WallCanvas.STANDARD_REACH_RIGHT, m);
        float tilt = LayeredPhotoLayers.TILT_TRAVEL_FRACTION;
        assertEquals("right: 0.04 + the tilt + 0.01, held to 0.06", 0.06f, m[WallCanvas.RIGHT], EPS);
        assertEquals("left: the subject's full tilt", tilt, m[WallCanvas.LEFT], EPS);
        assertEquals(tilt, m[WallCanvas.TOP], EPS);
        assertEquals(tilt, m[WallCanvas.BOTTOM], EPS);
        LayeredPhotoLayers.marginsInto(WallCanvas.STANDARD_REACH_LEFT, WallCanvas.STANDARD_REACH_RIGHT, m);
        assertEquals("left with the AI page: 0.02 + the tilt", 0.02f + tilt, m[WallCanvas.LEFT], EPS);
        LayeredPhotoLayers.marginsInto(0f, 0f, m);
        assertEquals("right with no reach: the tilt + 0.01", tilt + 0.01f, m[WallCanvas.RIGHT], EPS);
    }

    @Test
    public void theMarginsCoverTheMostTheLayersMove() {
        float[] m = new float[4];
        float reachLeft = WallCanvas.STANDARD_REACH_LEFT;
        float reachRight = WallCanvas.STANDARD_REACH_RIGHT;
        LayeredPhotoLayers.marginsInto(reachLeft, reachRight, m);
        float[] pans = {-reachLeft * W, 0f, reachRight * W};
        float[] tilts = {-1f, 0f, 1f};
        for (float pan : pans) {
            for (float tx : tilts) {
                for (float ty : tilts) {
                    for (float p = 0f; p <= 1f; p += 0.25f) {
                        LayeredPhotoLayers a = LayeredPhotoLayers.answer(pan, PageKind.HOME, tx, ty,
                            p, true, W, H);
                        for (float x : new float[] {a.backgroundX, a.subjectX}) {
                            assertTrue(x <= m[WallCanvas.RIGHT] * W + EPS);
                            assertTrue(-x <= m[WallCanvas.LEFT] * W + EPS);
                        }
                        for (float y : new float[] {a.backgroundY, a.subjectY}) {
                            assertTrue(y <= m[WallCanvas.TOP] * H + EPS);
                            assertTrue(-y <= m[WallCanvas.BOTTOM] * H + EPS);
                        }
                    }
                }
            }
        }
    }

    @Test
    public void aSideWithLessRoomHoldsTheLayersToWhatItHas() {
        float[] out = new float[LayeredPhotoLayers.OUT_SIZE];
        LayeredPhotoLayers.answerInto(540f, PageKind.HOME, -1f, 1f, 1f, true, W, H, out);
        float subjectX = out[LayeredPhotoLayers.OUT_SUBJECT_X];
        assertTrue(subjectX > 10f);
        LayeredPhotoLayers.holdInto(out, 600f, 0f, 10f, 100f);
        assertEquals(10f, out[LayeredPhotoLayers.OUT_SUBJECT_X], 0f);
        assertEquals("no room above: nothing moves down", 0f, out[LayeredPhotoLayers.OUT_SUBJECT_Y], 0f);
        assertEquals("nor the background", 0f, out[LayeredPhotoLayers.OUT_BACKGROUND_Y], 0f);
        assertEquals("nor the clock: the rig stops as one", 0f, out[LayeredPhotoLayers.OUT_BEHIND_Y], 0f);
        LayeredPhotoLayers.answerInto(-270f, PageKind.HOME, 0f, 0f, 1f, true, W, H, out);
        LayeredPhotoLayers.holdInto(out, 0f, 0f, 500f, 0f);
        assertEquals("a side with no margin does not move that way",
            0f, out[LayeredPhotoLayers.OUT_SUBJECT_X], 0f);
        LayeredPhotoLayers.writeRest(out);
        LayeredPhotoLayers.holdInto(out, 0f, 0f, 0f, 0f);
        assertTrue(LayeredPhotoLayers.isRest(out));
    }

    @Test
    public void tiltMovesEveryLayerTheSameWayTheNearestMostOnHome() {
        LayeredPhotoLayers a = home(1f, -1f, 1f);
        assertTrue(a.subjectX > 0f && a.backgroundX > 0f && a.behindX > 0f);
        assertTrue(a.subjectY < 0f && a.backgroundY < 0f && a.behindY < 0f);
        assertTrue(Math.abs(a.subjectX) > Math.abs(a.behindX) && Math.abs(a.behindX) > Math.abs(a.backgroundX));
        assertTrue(Math.abs(a.subjectY) > Math.abs(a.behindY) && Math.abs(a.behindY) > Math.abs(a.backgroundY));
        assertEquals(1f, a.behindAlpha, 0f);
    }

    /** Out of room on one side, the rig is scaled for every layer at once: the clock stops with the pictures. */
    @Test
    public void theRigIsHeldAsOne() {
        float[] out = new float[LayeredPhotoLayers.OUT_SIZE];
        LayeredPhotoLayers.answerInto(0f, PageKind.HOME, 1f, 0f, 1f, 1f, true, W, H, out);
        float subject = out[LayeredPhotoLayers.OUT_SUBJECT_X];
        float clock = out[LayeredPhotoLayers.OUT_BEHIND_X];
        float background = out[LayeredPhotoLayers.OUT_BACKGROUND_X];
        // Room on the right for half the subject's travel: every layer moves half as far.
        LayeredPhotoLayers.holdInto(out, 1000f, 1000f, subject / 2f, 1000f);
        assertEquals(subject / 2f, out[LayeredPhotoLayers.OUT_SUBJECT_X], EPS);
        assertEquals(clock / 2f, out[LayeredPhotoLayers.OUT_BEHIND_X], EPS);
        assertEquals(background / 2f, out[LayeredPhotoLayers.OUT_BACKGROUND_X], EPS);
        assertEquals(out[LayeredPhotoLayers.OUT_SUBJECT_X], out[LayeredPhotoLayers.OUT_RIG_X], EPS);
    }

    @Test
    public void tiltGivesNothingWhenThePageInFrontIsNotHome() {
        assertRest(LayeredPhotoLayers.answer(0f, PageKind.TERMINAL, 1f, 1f, 1f, true, W, H));
        assertRest(LayeredPhotoLayers.answer(0f, null, 1f, 1f, 1f, true, W, H));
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
                            pan, PageKind.HOME, tx, ty, p, true, W, H);
                        float[] xs = {a.backgroundX, a.behindX, a.subjectX};
                        float[] ys = {a.backgroundY, a.behindY, a.subjectY};
                        for (float x : xs) assertTrue(Math.abs(x) <= maxX);
                        for (float y : ys) assertTrue(Math.abs(y) <= maxY);
                        assertTrue(a.behindAlpha >= 0f && a.behindAlpha <= 1f);
                    }
                }
            }
        }
    }

    @Test
    public void theEntranceStartsWithTheClockDownAndHiddenAndTheLayersParted() {
        LayeredPhotoLayers a = home(0f, 0f, 0f);
        assertEquals(0f, a.behindAlpha, 0f);
        assertEquals(LayeredPhotoLayers.ENTRANCE_BEHIND_DROP_FRACTION * H, a.behindY, EPS);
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
            assertTrue(a.behindY <= lastY);
            assertTrue(a.behindAlpha >= lastAlpha);
            assertTrue(a.subjectX - a.backgroundX <= lastParting);
            lastY = a.behindY;
            lastAlpha = a.behindAlpha;
            lastParting = a.subjectX - a.backgroundX;
        }
    }

    @Test
    public void withAnimationsOffTheAnswerIsRestForEveryInput() {
        assertSame(LayeredPhotoLayers.REST, LayeredPhotoLayers.answer(
            900f, PageKind.HOME, 1f, 1f, 0f, false, W, H));
        assertSame(LayeredPhotoLayers.REST, LayeredPhotoLayers.answer(
            -50f, PageKind.TERMINAL, -1f, 0.5f, 0.3f, false, W, H));
    }

    @Test
    public void inputsThatAreNotNumbersAreTreatedAsRest() {
        float nan = Float.NaN;
        assertRest(LayeredPhotoLayers.answer(nan, PageKind.HOME, nan, nan, nan, true, W, H));
        assertRest(LayeredPhotoLayers.answer(Float.POSITIVE_INFINITY, PageKind.HOME,
            0f, 0f, 1f, true, W, H));
        assertRest(LayeredPhotoLayers.answer(0f, null, nan, 0f, 1f, true, W, H));
        assertRest(LayeredPhotoLayers.answer(0f, PageKind.HOME, 0f, 0f, 1f, true, 0, 0));
    }
}
