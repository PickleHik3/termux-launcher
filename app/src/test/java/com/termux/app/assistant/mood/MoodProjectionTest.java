package com.termux.app.assistant.mood;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MoodProjectionTest {

    private static final float EPS = 1e-5f;

    @Test
    public void emotionsAtBaselines() {
        float[] out = new float[MoodProjection.EMOTION_COUNT];
        MoodProjection.emotions(new MoodEngine(), out);
        float[] expected = {0.30f, 0.21f, 0.085f, 0.34f, 0.29f, 0f, 0.12f, 0.21f};
        for (int i = 0; i < expected.length; i++) {
            assertEquals(MoodProjection.emotionName(i), expected[i], out[i], EPS);
        }
        assertEquals(MoodProjection.CALM, MoodProjection.dominant(out));
    }

    @Test
    public void musclesAtBaselines() {
        float[] out = new float[MoodProjection.MUSCLE_COUNT];
        MoodProjection.muscles(new MoodEngine(), out);
        float[] expected = {0.04f, 0.07f, 0.055f, 0.07f, 0.105f, 0.195f, 0.085f, 0.26f, 0.06f,
            0.065f, 0.12f, 0.195f};
        for (int i = 0; i < expected.length; i++) {
            assertEquals(MoodProjection.muscleName(i), expected[i], out[i], EPS);
        }
    }

    @Test
    public void indexOrderIsKindalives() {
        assertEquals("happiness", MoodProjection.emotionName(0));
        assertEquals("euphoria", MoodProjection.emotionName(7));
        assertEquals("brow_inner_raise", MoodProjection.muscleName(0));
        assertEquals("jaw_open", MoodProjection.muscleName(MoodProjection.JAW_OPEN));
        assertEquals("lip_press", MoodProjection.muscleName(11));
    }

    @Test
    public void invertedTermsCountOnlyTheDeficitBelowBaseline() {
        MoodEngine e = new MoodEngine();
        float[] out = new float[MoodProjection.EMOTION_COUNT];
        e.impulse(MoodChemicals.DOPAMINE, -0.2f, 0f, MoodEngine.NO_SOURCE);
        MoodProjection.emotions(e, out);
        assertEquals(0.12f + 0.5f * 0.2f, out[MoodProjection.SADNESS], EPS);
        // Above baseline the inverted term is zero, not negative.
        MoodEngine up = new MoodEngine();
        up.impulse(MoodChemicals.DOPAMINE, 0.3f, 0f, MoodEngine.NO_SOURCE);
        MoodProjection.emotions(up, out);
        assertEquals(0.12f, out[MoodProjection.SADNESS], EPS);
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
