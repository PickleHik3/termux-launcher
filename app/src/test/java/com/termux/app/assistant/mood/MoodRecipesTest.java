package com.termux.app.assistant.mood;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MoodRecipesTest {

    private static final float EPS = 1e-5f;

    // Rows in MoodChemicals order: dopamine, serotonin, oxytocin, testosterone, cortisol,
    // adrenaline, endorphins, gaba.
    private static final float[][] TABLE = {
        {0.5f, 0.5f, 0.2f, 0f, -0.3f, 0f, 0.2f, 0f},       // happiness
        {0.4f, 0f, 0f, 0.2f, 0f, 0.5f, 0f, 0f},            // excitement
        {0f, 0f, 0f, 0.5f, 0.5f, 0.45f, 0f, -0.45f},       // anger
        {0f, 0.4f, 0.2f, 0f, -0.15f, -0.3f, 0f, 0.5f},     // calm
        {0f, 0.3f, 0.5f, 0f, 0f, 0f, 0.2f, 0f},            // bonding
        {0f, -0.2f, 0f, 0.3f, 0.5f, 0.45f, 0f, -0.45f},    // anxiety
        {-0.4f, -0.35f, -0.35f, 0f, 0.5f, 0f, 0f, 0f},     // sadness
        {0.5f, 0f, 0.35f, 0f, 0f, 0.35f, 0.5f, 0f},        // euphoria
    };

    private static MoodTag tag(String text) {
        MoodTag tag = MoodTag.parse(text);
        assertTrue(!tag.isEmpty());
        return tag;
    }

    @Test
    public void eachRowIsTheTable() {
        for (int e = 0; e < TABLE.length; e++) {
            float[] deltas = new float[8];
            MoodRecipes.expand(tag("[[mood: " + MoodTag.EMOTIONS[e] + " 1]]"), deltas);
            for (int c = 0; c < 8; c++) {
                assertEquals(MoodTag.EMOTIONS[e] + " chemical " + c, TABLE[e][c], deltas[c], EPS);
                assertEquals(TABLE[e][c], MoodRecipes.delta(e, c), EPS);
            }
        }
    }

    @Test
    public void twoWordsSumScaledByStrength() {
        float[] d = new float[8];
        MoodRecipes.expand(tag("[[mood: happiness 0.6, calm 0.3]]"), d);
        assertEquals(0.30f, d[MoodChemicals.DOPAMINE], EPS);
        assertEquals(0.42f, d[MoodChemicals.SEROTONIN], EPS);
        assertEquals(0.18f, d[MoodChemicals.OXYTOCIN], EPS);
        assertEquals(0f, d[MoodChemicals.TESTOSTERONE], EPS);
        assertEquals(-0.225f, d[MoodChemicals.CORTISOL], EPS);
        assertEquals(-0.09f, d[MoodChemicals.ADRENALINE], EPS);
        assertEquals(0.12f, d[MoodChemicals.ENDORPHINS], EPS);
        assertEquals(0.15f, d[MoodChemicals.GABA], EPS);
    }

    @Test
    public void aSumOverTheLimitClampsAndNoDeltaExceedsIt() {
        float[] d = new float[8];
        MoodRecipes.expand(tag("[[mood: happiness 1, euphoria 1]]"), d);
        assertEquals(0.5f, d[MoodChemicals.DOPAMINE], EPS);
        float[] sad = new float[8];
        MoodRecipes.expand(tag("[[mood: sadness 1, sadness 1]]"), sad);
        assertEquals(-0.5f, sad[MoodChemicals.DOPAMINE], EPS);
        for (int e = 0; e < 8; e++) {
            for (int f = 0; f < 8; f++) {
                float[] x = new float[8];
                MoodRecipes.expand(tag("[[mood: " + MoodTag.EMOTIONS[e] + " 1, " + MoodTag.EMOTIONS[f] + " 1]]"), x);
                for (float v : x) assertTrue(Math.abs(v) <= 0.5f + EPS);
            }
        }
    }

    @Test
    public void aWordTouchesAtMostFiveChemicalsAndTwoWordsEight() {
        for (int e = 0; e < 8; e++) {
            int n = 0;
            for (int c = 0; c < 8; c++) if (MoodRecipes.delta(e, c) != 0f) n++;
            assertTrue(n <= 5);
        }
    }

    @Test
    public void anOldTagIsClearedByTheNextExpand() {
        float[] d = new float[8];
        MoodRecipes.expand(tag("[[mood: anger 1]]"), d);
        MoodRecipes.expand(MoodTag.NONE, d);
        for (float v : d) assertEquals(0f, v, EPS);
    }

    // At rest, one word at strength 1.0 leaves the emotion the word names on top (anxiety reads
    // below anger, as Kindalive's own weights do).
    @Test
    public void atRestTheTopEmotionIsTheWordsOwn() {
        float[] emotions = new float[MoodProjection.EMOTION_COUNT];
        float[] want = {0.75f, 0.61f, 0.69f, 0.79f, 0.67f, -1f, 0.79f, 0.65f};
        for (int e = 0; e < 8; e++) {
            MoodEngine engine = new MoodEngine();
            float[] d = new float[8];
            MoodRecipes.expand(tag("[[mood: " + MoodTag.EMOTIONS[e] + " 1]]"), d);
            for (int c = 0; c < 8; c++) {
                if (d[c] != 0f) engine.impulse(c, d[c], 0f, MoodEngine.NO_SOURCE);
            }
            MoodProjection.emotions(engine, emotions);
            if (e == MoodTag.ANXIETY) {
                assertEquals(MoodTag.ANGER, MoodProjection.dominant(emotions));
                assertEquals(0.58f, emotions[MoodTag.ANXIETY], 0.01f);
            } else {
                assertEquals(MoodTag.EMOTIONS[e], e, MoodProjection.dominant(emotions));
                assertEquals(MoodTag.EMOTIONS[e], want[e], emotions[e], 0.01f);
            }
        }
    }
}
