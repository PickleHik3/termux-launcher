package com.termux.app.assistant.mood;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MoodProjectionTest {

    private static final float EPS = 1e-5f;

    @Test
    public void musclesAtBaselines() {
        float[] out = new float[MoodProjection.MUSCLE_COUNT];
        MoodProjection.muscles(new MoodEngine(), out);
        float[] expected = {0.04f, 0.07f, 0.055f, 0.07f, 0.105f, 0.195f, 0.085f, 0.26f, 0.06f,
            0.065f, 0.12f, 0.195f};
        for (int i = 0; i < expected.length; i++) {
            assertEquals("muscle " + i, expected[i], out[i], EPS);
        }
    }

    @Test
    public void invertedTermsCountOnlyTheDeficitBelowBaseline() {
        MoodEngine e = new MoodEngine();
        float[] out = new float[MoodProjection.MUSCLE_COUNT];
        e.impulse(MoodChemicals.DOPAMINE, -0.2f, 0f, MoodEngine.NO_SOURCE);
        MoodProjection.muscles(e, out);
        assertEquals(0.06f + 0.35f * 0.2f, out[MoodProjection.LIP_CORNER_DEPRESS], EPS);
        // Above baseline the inverted term is zero, not negative.
        MoodEngine up = new MoodEngine();
        up.impulse(MoodChemicals.DOPAMINE, 0.3f, 0f, MoodEngine.NO_SOURCE);
        MoodProjection.muscles(up, out);
        assertEquals(0.06f, out[MoodProjection.LIP_CORNER_DEPRESS], EPS);
    }

    @Test
    public void outputsAreClamped() {
        MoodEngine e = new MoodEngine();
        for (int c = 0; c < MoodChemicals.COUNT; c++) {
            e.impulse(c, 0.5f, 0f, MoodEngine.NO_SOURCE);
            e.impulse(c, 0.5f, 0f, MoodEngine.NO_SOURCE);
        }
        float[] m = new float[MoodProjection.MUSCLE_COUNT];
        MoodProjection.muscles(e, m);
        for (float v : m) {
            assertTrue(v >= 0f && v <= 1f);
        }
    }
}
