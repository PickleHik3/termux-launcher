package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FaceMorphTest {
    private final FaceParams a = new FaceParams();
    private final FaceParams b = new FaceParams();
    private final FaceParams out = new FaceParams();

    private void setup() {
        FacePoses.fill(FaceState.READY, FaceParams.HERO, a);
        FacePoses.fill(FaceState.THINKING, FaceParams.HERO, b);
    }

    @Test
    public void endpointsAreExact() {
        setup();
        FaceMorph.morph(a, b, 0, .8, out);
        assertEquals(a.energy, out.energy, 0);
        assertEquals(a.mood, out.mood, 0);
        assertEquals(a.gazeX, out.gazeX, 0);
        assertEquals(a.mouthWidth, out.mouthWidth, 0);
        assertEquals(a.spark, out.spark, 0);
        FaceMorph.morph(a, b, .8, .8, out);
        assertEquals(b.energy, out.energy, 1e-12);
        assertEquals(b.mood, out.mood, 1e-12);
        assertEquals(b.gazeX, out.gazeX, 1e-12);
        assertEquals(b.gazeY, out.gazeY, 1e-12);
        assertEquals(b.followX, out.followX, 1e-12);
        assertEquals(b.mouthWidth, out.mouthWidth, 1e-12);
        assertEquals(b.mouthX, out.mouthX, 1e-12);
        assertEquals(b.spark, out.spark, 1e-12);
    }

    @Test
    public void velocityIsContinuous() {
        setup();
        double dt = .001;
        double d = .8;
        double prevMood = 0, prevV = 0;
        double maxJump = 0;
        for (int i = 0; i <= (int) (d / dt); i++) {
            FaceMorph.morph(a, b, i * dt, d, out);
            if (i > 0) {
                double v = (out.mood - prevMood) / dt;
                if (i > 1) maxJump = Math.max(maxJump, Math.abs(v - prevV));
                prevV = v;
            }
            prevMood = out.mood;
        }
        // A velocity step would be about the peak speed in one sample.
        assertTrue("max velocity jump " + maxJump, maxJump < .3);
    }

    @Test
    public void springSettlesWithinOneHundredEightyMillisecondsOfTheEnd() {
        setup();
        for (double d : new double[] {.7, .87, 1.67}) {
            FaceMorph.morph(a, b, d - .18, d, out);
            assertEquals("d=" + d, b.mood, out.mood, 1e-3);
            assertEquals("d=" + d, b.energy, out.energy, 1e-3);
        }
    }

    @Test
    public void aliasedOutputGivesTheSameAnswer() {
        setup();
        FaceMorph.morph(a, b, .3, .8, out);
        FaceParams copy = new FaceParams().set(a);
        FaceMorph.morph(copy, b, .3, .8, copy);
        assertEquals(out.mood, copy.mood, 0);
        assertEquals(out.gazeX, copy.gazeX, 0);
        assertEquals(out.spark, copy.spark, 0);
    }
}
