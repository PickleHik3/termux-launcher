package com.termux.app.assistant.cursor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.DockAssistant.State;
import com.termux.app.controlbar.DockAssistantSign;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** The cursor turns while the Assistant works, by eighths, and does not move otherwise but from one state to the next. */
@RunWith(RobolectricTestRunner.class)
public class CursorSignTest {
    private static final int TEAL = 0xFF1D665E, AMBER = 0xFFFFB84D;
    private static final long STEP = CursorSign.STEP_MS;
    private final CursorSign sign = new CursorSign();

    @Test
    public void atWorkItTurnsAnEighthAtATimeAndHoldsBetween() {
        sign.show(State.WORKS, TEAL, 1_000L, false);
        for (int step = 0; step < 8; step++) {
            float from = 45f * (step % 4);
            assertEquals(from, sign.turnAt(1_000L + step * STEP), .01f);
            // The most of an eighth is behind it at the step's middle.
            assertTrue(sign.turnAt(1_000L + step * STEP + STEP / 2) > from + 30f);
            assertEquals(from + 45f, sign.turnAt(1_000L + step * STEP + STEP - 1), .5f);
        }
    }

    @Test
    public void nothingIsDrawnWhileItHolds() {
        sign.show(State.WORKS, TEAL, 0L, false);
        long held = 0L, now = CursorSign.CHANGE_MS;
        while (now < CursorSign.CHANGE_MS + 4 * STEP) {
            long wait = sign.waitAt(now);
            assertTrue("it goes on by itself", wait != DockAssistantSign.STILL);
            float before = sign.turnAt(now);
            if (wait > CursorSign.TURNS_EVERY_MS) {
                held += wait;
                float moved = Math.abs(sign.turnAt(now + wait) - before);
                assertEquals("it stood through its hold", 0f, Math.min(moved, 180f - moved), 1.2f);
            }
            now += Math.max(wait, 8L);
        }
        assertTrue("a part of every turn is held, " + held, held > 4 * STEP / 5);
    }

    /** HTC, 1 Jan: at the screen's own rate a job kept two thirds of a core busy, since each frame draws the whole window. */
    @Test
    public void itTurnsAtThirtyFramesASecond() {
        for (int hertz : new int[] {60, 90, 120}) {
            sign.show(State.REST, TEAL, 0L, true);
            sign.show(State.WORKS, TEAL, 0L, false);
            double vsync = 1000d / hertz, now = CursorSign.CHANGE_MS;
            int drawn = 0;
            while (now < CursorSign.CHANGE_MS + 8 * STEP) {
                drawn++;
                // Drawn a little after the vsync, and shown again on the first one past the wait.
                now = Math.ceil((now + 2d + sign.waitAt((long) now)) / vsync) * vsync;
            }
            assertTrue(hertz + " Hz: " + drawn + " frames in " + 8 * STEP + " ms", drawn > 80 && drawn < 8 * STEP * 30 / 1000);
        }
    }

    @Test
    public void itStandsAgainWithoutTurningBack() {
        sign.show(State.WORKS, TEAL, 0L, false);
        long ends = 2 * STEP + STEP / 2;
        float last = sign.turnAt(ends);
        sign.show(State.REST, TEAL, ends, false);
        for (long t = ends; t <= ends + CursorSign.CHANGE_MS; t += 16L) {
            assertTrue(sign.turnAt(t) >= last - .01f);
            last = sign.turnAt(t);
        }
        assertEquals("half a turn on it is the same bar", 180f, sign.turnAt(ends + CursorSign.CHANGE_MS), .01f);
        assertEquals(DockAssistantSign.STILL, sign.waitAt(ends + CursorSign.CHANGE_MS));
    }

    /** Emulator, 31 Dec: animations turned off between two jobs, and the second one still turned. */
    @Test
    public void motionTurnedOffWhileItWorksHoldsIt() {
        sign.show(State.WORKS, TEAL, 0L, false);
        long now = 5 * STEP + STEP / 2;
        assertEquals(CursorSign.TURNS_EVERY_MS, sign.waitAt(now));
        sign.show(State.WORKS, TEAL, now, true);
        assertEquals(DockAssistantSign.STILL, sign.waitAt(now));
        assertEquals(sign.turnAt(now), sign.turnAt(now + STEP / 3), 0f);
        sign.show(State.WORKS, TEAL, now, false);
        assertEquals(CursorSign.TURNS_EVERY_MS, sign.waitAt(now));
    }

    @Test
    public void saidAgainItDoesNotStartOver() {
        sign.show(State.ASKS, AMBER, 1_000L, false);
        assertEquals(0L, sign.waitAt(1_100L));
        // As every draw says it, and in the theme's new colour.
        sign.show(State.ASKS, TEAL, 1_200L, false);
        assertEquals(DockAssistantSign.STILL, sign.waitAt(1_000L + CursorSign.CHANGE_MS));
        sign.show(State.ASKS, AMBER, 90_000L, false);
        assertEquals(DockAssistantSign.STILL, sign.waitAt(90_000L));
    }

    @Test
    public void withMotionOffWorkIsTheBarAtASlant() {
        sign.show(State.WORKS, TEAL, 0L, true);
        for (long t = 0L; t < 4 * STEP; t += 100L) {
            assertEquals(45f, sign.turnAt(t), 0f);
            assertEquals(DockAssistantSign.STILL, sign.waitAt(t));
        }
        sign.show(State.DONE, TEAL, 5_000L, true);
        assertEquals("a change is there at once", DockAssistantSign.STILL, sign.waitAt(5_000L));
    }
}
