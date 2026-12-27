package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.mood.MoodProjection;

import org.junit.Test;

/** The assistant's face never grins or gapes, and its brows say what the mood means. */
public class FaceMannerTest {

    private static float[] worn(int muscle, float value) {
        float[] mood = new float[MoodProjection.MUSCLE_COUNT], out = new float[MoodProjection.MUSCLE_COUNT];
        mood[muscle] = value;
        FaceManner.wear(mood, out);
        return out;
    }

    @Test
    public void aSmileGrowsWithTheMoodAndStaysSmall() {
        float last = -1f;
        for (float v = 0f; v <= 1f; v += 0.05f) {
            float smile = worn(MoodProjection.LIP_CORNER_PULL, v)[MoodProjection.LIP_CORNER_PULL];
            assertTrue(smile > last && smile <= 0.52f);
            last = smile;
        }
        assertEquals("a small smile is worn as it is", 0.2f,
            worn(MoodProjection.LIP_CORNER_PULL, 0.2f)[MoodProjection.LIP_CORNER_PULL], 0f);
    }

    @Test
    public void aMoodAloneNeverOpensTheMouth() {
        assertEquals(0f, worn(MoodProjection.JAW_OPEN, 1f)[MoodProjection.JAW_OPEN], 0f);
    }

    @Test
    public void sadnessLiftsTheInnerBrowsAndAngerOnlyLowersThem() {
        float[] mood = new float[MoodProjection.MUSCLE_COUNT], out = new float[MoodProjection.MUSCLE_COUNT];
        // The projection's sadness 0.8 and anger 1.
        mood[MoodProjection.BROW_INNER_RAISE] = 0.38f;
        mood[MoodProjection.BROW_LOWER] = 0.20f;
        FaceManner.wear(mood, out);
        assertTrue(out[MoodProjection.BROW_INNER_RAISE] > 0.4f);
        assertEquals(0f, out[MoodProjection.BROW_LOWER], 0f);
        mood[MoodProjection.BROW_INNER_RAISE] = 0.05f;
        mood[MoodProjection.BROW_LOWER] = 0.55f;
        FaceManner.wear(mood, out);
        assertEquals(0f, out[MoodProjection.BROW_INNER_RAISE], 0f);
        assertTrue(out[MoodProjection.BROW_LOWER] > 0.3f);
    }
}
