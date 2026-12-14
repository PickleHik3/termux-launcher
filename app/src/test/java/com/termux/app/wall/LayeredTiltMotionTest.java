package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The parallax rig's weight: a damped spring the layers follow the tilt on. */
public class LayeredTiltMotionTest {

    private static final float FRAME_MS = 16f;

    /** Frames until the motion comes to rest, at most {@code max}. */
    private static int framesToRest(LayeredTiltMotion motion, int max) {
        for (int i = 1; i <= max; i++) {
            if (!motion.step(FRAME_MS)) return i;
        }
        return max + 1;
    }

    @Test public void aNewMotionStandsStillAtTheMiddle() {
        LayeredTiltMotion motion = new LayeredTiltMotion();
        assertTrue(motion.atRest());
        assertFalse(motion.step(FRAME_MS));
        assertEquals(0f, motion.x(), 0f);
        assertEquals(0f, motion.y(), 0f);
    }

    /** The layers lag the tilt: they do not jump to it, they get there over frames and stop on it. */
    @Test public void theLayersFollowTheTiltWithWeightAndStopOnIt() {
        LayeredTiltMotion motion = new LayeredTiltMotion();
        motion.setTarget(1f, -0.5f);
        assertTrue(motion.step(FRAME_MS));
        assertTrue("one frame moves them only a little", motion.x() > 0f && motion.x() < 0.2f);
        assertTrue(motion.y() < 0f && motion.y() > -0.1f);
        int frames = framesToRest(motion, 240);
        assertTrue("they settle within about a second: " + frames, frames < 90);
        assertEquals("on the target exactly", 1f, motion.x(), 0f);
        assertEquals(-0.5f, motion.y(), 0f);
        assertTrue(motion.atRest());
    }

    /** Under-damped a little: a quick tilt carries the layers just past it, as a weight would, and back. */
    @Test public void aQuickTiltOvershootsALittleAndComesBack() {
        LayeredTiltMotion motion = new LayeredTiltMotion();
        motion.setTarget(0.5f, 0f);
        float most = 0f;
        for (int i = 0; i < 240 && motion.step(FRAME_MS); i++) most = Math.max(most, motion.x());
        assertTrue("past the target: " + most, most > 0.5f);
        assertTrue("by a little: " + most, most < 0.5f * 1.15f);
        assertEquals(0.5f, motion.x(), 0f);
    }

    /** The same path at any frame rate: the motion steps in small fixed slices. */
    @Test public void theFrameRateDoesNotChangeThePath() {
        LayeredTiltMotion sixty = new LayeredTiltMotion();
        LayeredTiltMotion oneTwenty = new LayeredTiltMotion();
        sixty.setTarget(1f, 1f);
        oneTwenty.setTarget(1f, 1f);
        for (int i = 0; i < 15; i++) {
            sixty.step(16f);
            oneTwenty.step(8f);
            oneTwenty.step(8f);
        }
        assertEquals(sixty.x(), oneTwenty.x(), 0.02f);
    }

    /** A long gap (the screen was busy) is a capped step, never a leap past the target. */
    @Test public void aLongGapIsCapped() {
        LayeredTiltMotion motion = new LayeredTiltMotion();
        motion.setTarget(1f, 0f);
        motion.step(5_000f);
        assertTrue(motion.x() <= 1f);
        assertTrue("a gap moves as far as the cap allows, no more", motion.x() < 0.3f);
    }

    @Test public void snapPutsThemThereStill() {
        LayeredTiltMotion motion = new LayeredTiltMotion();
        motion.setTarget(1f, 1f);
        motion.step(FRAME_MS);
        motion.snapTo(0f, 0f);
        assertTrue(motion.atRest());
        assertEquals(0f, motion.x(), 0f);
        assertFalse(motion.step(FRAME_MS));
    }

    @Test public void whatIsNotANumberIsTheMiddleAndTheEdgesHold() {
        LayeredTiltMotion motion = new LayeredTiltMotion();
        motion.setTarget(Float.NaN, 9f);
        framesToRest(motion, 400);
        assertEquals(0f, motion.x(), 0f);
        assertEquals(1f, motion.y(), 0f);
        assertFalse(motion.step(Float.NaN));
    }
}
