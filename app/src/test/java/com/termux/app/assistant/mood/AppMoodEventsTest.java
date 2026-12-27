package com.termux.app.assistant.mood;

import static com.termux.app.assistant.mood.MoodChemicals.ADRENALINE;
import static com.termux.app.assistant.mood.MoodChemicals.CORTISOL;
import static com.termux.app.assistant.mood.MoodChemicals.DOPAMINE;
import static com.termux.app.assistant.mood.MoodChemicals.ENDORPHINS;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AppMoodEventsTest {

    private static final float EPS = 1e-5f;

    private static float smile(MoodEngine e) {
        float[] m = new float[MoodProjection.MUSCLE_COUNT];
        MoodProjection.muscles(e, m);
        return m[MoodProjection.LIP_CORNER_PULL] - m[MoodProjection.LIP_CORNER_DEPRESS];
    }

    @Test
    public void eachEventAppliesItsImpulsesFromRest() {
        MoodEngine e = new MoodEngine();
        AppMoodEvents.apply(e, AppMoodEvents.SEND);
        assertEquals(0.15f, e.level(ADRENALINE), EPS);

        e = new MoodEngine();
        AppMoodEvents.apply(e, AppMoodEvents.ANSWER_DONE);
        assertEquals(0.38f, e.level(DOPAMINE), EPS);
        assertEquals(0.25f, e.level(ENDORPHINS), EPS);

        e = new MoodEngine();
        AppMoodEvents.apply(e, AppMoodEvents.ERROR);
        assertEquals(0.50f, e.level(CORTISOL), EPS);
        assertEquals(0.15f, e.level(DOPAMINE), EPS);

        e = new MoodEngine();
        AppMoodEvents.apply(e, AppMoodEvents.SETTING_APPLIED);
        assertEquals(0.55f, e.level(DOPAMINE), EPS);
        assertEquals(0.35f, e.level(ENDORPHINS), EPS);

        e = new MoodEngine();
        AppMoodEvents.apply(e, AppMoodEvents.SETTING_FAILED);
        assertEquals(0.40f, e.level(CORTISOL), EPS);
        assertEquals(0.20f, e.level(DOPAMINE), EPS);
    }

    @Test
    public void settingAppliedLiftsTheSmileFromRest() {
        MoodEngine e = new MoodEngine();
        assertEquals(0.20f, smile(e), 1e-3f);
        AppMoodEvents.apply(e, AppMoodEvents.SETTING_APPLIED);
        assertEquals(0.3675f, smile(e), 1e-3f);
    }

    /** The inner brow as the face wears it. */
    private static float concern(MoodEngine e) {
        float[] m = new float[MoodProjection.MUSCLE_COUNT], worn = new float[MoodProjection.MUSCLE_COUNT];
        MoodProjection.muscles(e, m);
        com.termux.app.assistant.face.FaceManner.wear(m, worn);
        assertEquals("never a frown at the user", 0f, worn[MoodProjection.BROW_LOWER], EPS);
        return worn[MoodProjection.BROW_INNER_RAISE];
    }

    @Test
    public void anErrorLooksConcernedAndPassesInAFewMinutes() {
        MoodEngine e = new MoodEngine(MoodEngine.PAGE_HALF_LIFE_SCALE);
        float rest = concern(e);
        AppMoodEvents.apply(e, AppMoodEvents.ERROR);
        assertTrue(concern(e) > 0.3f);
        e.advance(360);
        assertTrue(concern(e) < rest + 0.08f);
    }

    @Test
    public void repeatsOfOneEventSaturateWholeEventAtOnce() {
        MoodEngine e = new MoodEngine(1000f);
        AppMoodEvents.apply(e, AppMoodEvents.SETTING_APPLIED);
        float dopamine = e.level(DOPAMINE);
        float endorphins = e.level(ENDORPHINS);
        AppMoodEvents.apply(e, AppMoodEvents.SETTING_APPLIED);
        assertEquals(0.25f / 1.3f, e.level(DOPAMINE) - dopamine, EPS);
        assertEquals(0.15f / 1.3f, e.level(ENDORPHINS) - endorphins, EPS);
    }

    @Test
    public void eventsDoNotSaturateEachOther() {
        MoodEngine e = new MoodEngine(1000f);
        AppMoodEvents.apply(e, AppMoodEvents.ANSWER_DONE);
        float before = e.level(DOPAMINE);
        AppMoodEvents.apply(e, AppMoodEvents.SETTING_APPLIED);
        assertEquals(0.25f, e.level(DOPAMINE) - before, EPS);
    }

    @Test
    public void unknownEventDoesNothing() {
        MoodEngine e = new MoodEngine();
        AppMoodEvents.apply(e, 99);
        AppMoodEvents.apply(e, -1);
        assertEquals(0.3f, e.level(DOPAMINE), 0f);
    }
}
