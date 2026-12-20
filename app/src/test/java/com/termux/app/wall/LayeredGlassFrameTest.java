package com.termux.app.wall;

import static com.termux.app.wall.LayeredGlassFrame.DROP_COMPOSED;
import static com.termux.app.wall.LayeredGlassFrame.FLAT;
import static com.termux.app.wall.LayeredGlassFrame.RECUT;
import static com.termux.app.wall.LayeredGlassFrame.SERVE_COMPOSED;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.page.PageKind;

import org.junit.Test;

/** Which frame glass samples over a Layered photo's layers, and when it is cut again (#473). */
public class LayeredGlassFrameTest {

    private static float[] restAt(float panPx, boolean animationsOn) {
        float[] out = new float[LayeredPhotoLayers.OUT_SIZE];
        LayeredPhotoLayers.answerInto(panPx, PageKind.HOME, 0f, 0f, 1f, animationsOn, 1080, 2412,
            out);
        return out;
    }

    @Test
    public void homePageOneWantsThePhoto() {
        assertEquals(FLAT, LayeredGlassFrame.keyFor(restAt(0f, true), true));
    }

    @Test
    public void aPageWhereTheLayersPartWantsAComposedFrameNamedByTheirOffsets() {
        float[] offsets = restAt(540f, true);
        long key = LayeredGlassFrame.keyFor(offsets, true);
        assertNotEquals(FLAT, key);
        assertEquals(Math.round(offsets[LayeredPhotoLayers.OUT_SUBJECT_X]),
            LayeredGlassFrame.subjectX(key));
        assertEquals(0, LayeredGlassFrame.backgroundX(key));
        assertEquals(0, LayeredGlassFrame.backgroundY(key));
        assertEquals(0, LayeredGlassFrame.subjectY(key));
    }

    @Test
    public void negativeOffsetsSurviveThePacking() {
        float[] offsets = new float[LayeredPhotoLayers.OUT_SIZE];
        LayeredPhotoLayers.writeRest(offsets);
        offsets[LayeredPhotoLayers.OUT_BACKGROUND_X] = -3.4f;
        offsets[LayeredPhotoLayers.OUT_BACKGROUND_Y] = 7.6f;
        offsets[LayeredPhotoLayers.OUT_SUBJECT_X] = -22f;
        offsets[LayeredPhotoLayers.OUT_SUBJECT_Y] = -1f;
        long key = LayeredGlassFrame.keyFor(offsets, true);
        assertEquals(-3, LayeredGlassFrame.backgroundX(key));
        assertEquals(8, LayeredGlassFrame.backgroundY(key));
        assertEquals(-22, LayeredGlassFrame.subjectX(key));
        assertEquals(-1, LayeredGlassFrame.subjectY(key));
    }

    @Test
    public void twoPagesApartWantDifferentFrames() {
        long two = LayeredGlassFrame.keyFor(restAt(270f, true), true);
        long three = LayeredGlassFrame.keyFor(restAt(540f, true), true);
        assertTrue(LayeredGlassFrame.isStale(two, three));
        assertFalse(LayeredGlassFrame.isStale(three, three));
    }

    @Test
    public void withAnimationsOffNoPageWantsACut() {
        assertEquals(FLAT, LayeredGlassFrame.keyFor(restAt(540f, false), false));
        // Even offsets that moved, if animations went off since, want the photo.
        assertEquals(FLAT, LayeredGlassFrame.keyFor(restAt(540f, true), false));
    }

    @Test
    public void subPixelOffsetsWantThePhoto() {
        float[] offsets = restAt(4f, true);
        assertTrue(Math.abs(offsets[LayeredPhotoLayers.OUT_SUBJECT_X]) < 0.5f);
        assertEquals(FLAT, LayeredGlassFrame.keyFor(offsets, true));
    }

    @Test
    public void withoutLayersPartedThePhotoIsServedAndNothingIsCut() {
        for (boolean moving : new boolean[] {false, true}) {
            for (boolean flatReady : new boolean[] {false, true}) {
                assertEquals(0, LayeredGlassFrame.decide(FLAT, moving, false, FLAT, flatReady,
                    false));
            }
        }
    }

    @Test
    public void aRestWithTheRightComposedFrameServesIt() {
        assertEquals(SERVE_COMPOSED, LayeredGlassFrame.decide(42L, false, true, 42L, true, false));
        assertEquals(SERVE_COMPOSED, LayeredGlassFrame.decide(42L, true, true, 42L, false, false));
    }

    @Test
    public void aRestWithNoComposedFrameServesThePhotoAndCutsOne() {
        assertEquals(RECUT, LayeredGlassFrame.decide(42L, false, false, FLAT, true, false));
    }

    @Test
    public void aStaleComposedFrameIsKeptWhileTheNewOneIsCut() {
        assertEquals(SERVE_COMPOSED | RECUT,
            LayeredGlassFrame.decide(42L, false, true, 7L, true, false));
    }

    @Test
    public void duringASlideGlassKeepsWhatItHasAndNothingIsCut() {
        assertEquals(SERVE_COMPOSED, LayeredGlassFrame.decide(42L, true, true, 7L, true, false));
        assertEquals(0, LayeredGlassFrame.decide(42L, true, false, FLAT, true, false));
        assertEquals(SERVE_COMPOSED, LayeredGlassFrame.decide(FLAT, true, true, 7L, true, false));
    }

    @Test
    public void nothingIsCutBeforeThePhotosOwnFrameIsInHandOrWhileADragHoldsTheBakes() {
        assertEquals(0, LayeredGlassFrame.decide(42L, false, false, FLAT, false, false));
        assertEquals(0, LayeredGlassFrame.decide(42L, false, false, FLAT, true, true));
    }

    @Test
    public void withAWidgetBehindHomePageOneWantsAComposedFrameForItsPicture() {
        int stamp = LayeredGlassFrame.behindStamp(true, 3);
        long key = LayeredGlassFrame.keyFor(restAt(0f, true), true, stamp);
        assertNotEquals(FLAT, key);
        assertTrue(LayeredGlassFrame.hasBehind(key));
        assertEquals(stamp, LayeredGlassFrame.behindStamp(key));
        assertEquals(0, LayeredGlassFrame.subjectX(key));
        // Animations off: no layer moves, but the widget is still drawn into the frame.
        assertEquals(key, LayeredGlassFrame.keyFor(restAt(540f, true), false, stamp));
        // Nothing behind is exactly the key without it.
        assertEquals(LayeredGlassFrame.keyFor(restAt(540f, true), true),
            LayeredGlassFrame.keyFor(restAt(540f, true), true, LayeredGlassFrame.behindStamp(false, 3)));
        assertFalse(LayeredGlassFrame.hasBehind(LayeredGlassFrame.keyFor(restAt(540f, true), true)));
        // The first picture of all (counted from 0) still marks the key.
        assertTrue(LayeredGlassFrame.hasBehind(LayeredGlassFrame.keyFor(restAt(0f, true), true,
            LayeredGlassFrame.behindStamp(true, 0x8000))));
    }

    @Test
    public void theWidgetAndTheOffsetsShareTheKeyWithoutTouching() {
        float[] offsets = new float[LayeredPhotoLayers.OUT_SIZE];
        LayeredPhotoLayers.writeRest(offsets);
        offsets[LayeredPhotoLayers.OUT_BACKGROUND_X] = -2047f;
        offsets[LayeredPhotoLayers.OUT_BACKGROUND_Y] = 2047f;
        offsets[LayeredPhotoLayers.OUT_SUBJECT_X] = -5000f;
        offsets[LayeredPhotoLayers.OUT_SUBJECT_Y] = -1f;
        int stamp = 0xFFFF;
        long key = LayeredGlassFrame.keyFor(offsets, true, stamp);
        assertEquals(-2047, LayeredGlassFrame.backgroundX(key));
        assertEquals(2047, LayeredGlassFrame.backgroundY(key));
        assertEquals(-2047, LayeredGlassFrame.subjectX(key));
        assertEquals(-1, LayeredGlassFrame.subjectY(key));
        assertEquals(stamp, LayeredGlassFrame.behindStamp(key));
    }

    @Test
    public void aNewPictureIsARecutWhileTheOldIsServedAndNothingIsCutWhileTheRowMoves() {
        long nine = LayeredGlassFrame.keyFor(restAt(0f, true), true, LayeredGlassFrame.behindStamp(true, 9));
        long ten = LayeredGlassFrame.keyFor(restAt(0f, true), true, LayeredGlassFrame.behindStamp(true, 10));
        assertTrue(LayeredGlassFrame.isStale(nine, ten));
        assertEquals(SERVE_COMPOSED | RECUT, LayeredGlassFrame.decide(ten, false, true, nine, true, false));
        assertEquals(SERVE_COMPOSED, LayeredGlassFrame.decide(ten, true, true, nine, true, false));
        assertEquals(SERVE_COMPOSED, LayeredGlassFrame.decide(ten, false, true, ten, true, false));
    }

    @Test
    public void aNewPictureWaitsForTheMinuteToTurnAndASecondMore() {
        assertEquals(60_000L - 5_000L + LayeredGlassFrame.BEHIND_SLACK_MS,
            LayeredGlassFrame.msToNextBehindRecut(10 * 60_000L + 5_000L));
        assertEquals("on the minute: the next one", 60_000L + LayeredGlassFrame.BEHIND_SLACK_MS,
            LayeredGlassFrame.msToNextBehindRecut(10 * 60_000L));
    }

    @Test
    public void backOnHomePageOneTheComposedFrameGoesOnceThePhotosIsInHand() {
        assertEquals(DROP_COMPOSED, LayeredGlassFrame.decide(FLAT, false, true, 42L, true, false));
        assertEquals(SERVE_COMPOSED,
            LayeredGlassFrame.decide(FLAT, false, true, 42L, false, false));
    }
}
