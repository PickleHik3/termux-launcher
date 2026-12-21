package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.JoystickSteps.Dir;

import org.junit.Test;

/** The navigation glyph's lean ({@link NavigationMotion}). */
public class NavigationMotionTest {

    /** A step reaches its full length, comes back by itself, never points the other way, and then asks for no frame. */
    @Test public void aStepGoesOutAndComesBackWithoutPointingBackwards() {
        for (float frame : new float[] {8.3f, 16.7f, 50f}) {
            NavigationMotion motion = new NavigationMotion();
            motion.lean(Dir.LEFT, 0.8f);
            motion.advance(frame);
            motion.went(Dir.LEFT);
            motion.release();
            float most = 0f;
            float ms = 0f;
            while (motion.advance(frame)) {
                ms += frame;
                most = Math.max(most, motion.amount(Dir.LEFT));
                assertEquals("frame " + frame + " at " + ms, 0f, motion.amount(Dir.RIGHT), 0f);
                assertTrue("still moving after a second", ms < 1000f);
            }
            assertTrue("reached " + most, most > 0.9f);
            assertEquals(0f, motion.x(), 0f);
            assertFalse(motion.advance(frame));
        }
    }

    /** A swipe that turns to another way leaves the first one. */
    @Test public void aSwipeThatTurnsLeavesItsFirstWay() {
        NavigationMotion motion = new NavigationMotion();
        motion.lean(Dir.RIGHT, 1f);
        for (int i = 0; i < 30; i++) motion.advance(16f);
        motion.lean(Dir.UP, 1f);
        for (int i = 0; i < 30; i++) motion.advance(16f);
        assertEquals(0f, motion.amount(Dir.RIGHT), 0.01f);
        assertEquals(NavigationMotion.DRAG_MOST, motion.amount(Dir.UP), 0.01f);
    }
}
