package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.DockAssistantFace;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** The widget's face moves from one state to the next and for a moment when it is glad, and is still otherwise. */
@RunWith(RobolectricTestRunner.class)
public class DockFaceTest {
    private static final int BLUE = 0xFF0000FF, AMBER = 0xFFFFB84D;
    private final DockFace face = new DockFace(2f);

    @Test
    public void itMovesOnlyBetweenTwoStates() {
        face.show(DockAssistantFace.Mood.REST, 0f, 0f, BLUE, 0L, false);
        assertFalse("nothing changed", face.movingAt(0L));
        face.show(DockAssistantFace.Mood.WORK, 0f, 0f, BLUE, 1_000L, false);
        assertTrue(face.movingAt(1_000L));
        assertTrue(face.movingAt(1_000L + DockFace.EASE_MS - 1));
        assertFalse(face.movingAt(1_000L + DockFace.EASE_MS));
        // Said again, as every draw does, and in the theme's new colour.
        face.show(DockAssistantFace.Mood.WORK, 0f, 0f, AMBER, 90_000L, false);
        assertFalse(face.movingAt(90_000L));
        face.show(DockAssistantFace.Mood.ASK, 0f, 0f, AMBER, 95_000L, false);
        face.show(DockAssistantFace.Mood.ASK, 0f, 0f, BLUE, 95_300L, false);
        assertFalse("a new colour on the way does not start it over", face.movingAt(95_000L + DockFace.EASE_MS));
    }

    @Test
    public void itTurnsToItsCard() {
        face.show(DockAssistantFace.Mood.ASK, 0f, 0f, AMBER, 0L, true);
        assertFalse(face.movingAt(0L));
        face.show(DockAssistantFace.Mood.ASK, 0f, -2.6f, AMBER, 1_000L, false);
        assertTrue(face.movingAt(1_100L));
    }

    @Test
    public void itIsGladOnceAndWithNoMotionNotAtAll() {
        face.cheer(1_000L, false);
        assertEquals(1f, face.gladAt(1_000L + DockFace.CHEER_MS / 2), 0f);
        assertTrue(face.movingAt(1_000L + DockFace.CHEER_MS - 1));
        assertFalse(face.movingAt(1_000L + DockFace.CHEER_MS));
        assertEquals(0f, face.gladAt(1_000L + DockFace.CHEER_MS), 0f);
        DockFace still = new DockFace(2f);
        still.cheer(1_000L, true);
        assertFalse(still.movingAt(1_001L));
    }
}
