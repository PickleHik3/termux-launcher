package com.termux.app.window;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Two small things that move by themselves are drawn in the same frames, at most 30 a second. */
public class FrameBeatTest {

    /** The display's frame that a step booked at {@code frame} for {@code in} ms later runs on. */
    private static double runs(double frame, long in, double vsync) {
        long due = (long) frame + FrameBeat.sharedIn((long) frame, in) - 4L;
        return Math.ceil(due / vsync) * vsync;
    }

    @Test
    public void stepsAreEvenlyApartAtEveryRate() {
        for (int hertz : new int[] {60, 90, 120}) {
            double vsync = 1000d / hertz, now = 100 * vsync;
            int steps = 0;
            double from = now;
            while (now < from + 3_000d) {
                double next = runs(now, 25L, vsync);
                assertTrue(hertz + " Hz: a step of " + (next - now), next - now > 20d && next - now < 46d);
                now = next;
                steps++;
            }
            assertTrue(hertz + " Hz: " + steps + " steps in 3 s", steps >= 86 && steps <= 92);
        }
    }

    @Test
    public void whatBeganAtAnotherTimeFallsIntoStep() {
        double vsync = 1000d / 60d;
        for (int apart = 1; apart < 12; apart++) {
            double one = 600 * vsync, other = (600 + apart) * vsync;
            while (one < other) one = runs(one, 25L, vsync);
            assertEquals(one, runs(other, 25L, vsync), 34d);
            // From the next step on they share every frame.
            other = runs(other, 25L, vsync);
            while (one < other - 1d) one = runs(one, 25L, vsync);
            assertEquals(one, other, .01d);
        }
    }

    @Test
    public void aLongerWaitIsNeverCutShort() {
        for (long frame = 10_000L; frame < 10_100L; frame++) {
            for (long in = 34L; in < 140L; in++) {
                long got = FrameBeat.sharedIn(frame, in);
                assertTrue(got >= in && got <= in + FrameBeat.SHARED_MS + 1L);
            }
        }
    }
}
