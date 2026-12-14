package com.termux.app.assistant.mood;

import static com.termux.app.assistant.mood.MoodChemicals.ADRENALINE;
import static com.termux.app.assistant.mood.MoodChemicals.CORTISOL;
import static com.termux.app.assistant.mood.MoodChemicals.DOPAMINE;
import static com.termux.app.assistant.mood.MoodChemicals.ENDORPHINS;
import static com.termux.app.assistant.mood.MoodChemicals.GABA;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MoodEngineTest {

    private static final float NO_DRIP = 0f;
    private static final int NONE = MoodEngine.NO_SOURCE;

    @Test
    public void parseIsCaseInsensitiveAndUnknownIsMinusOne() {
        assertEquals(MoodChemicals.DOPAMINE, MoodChemicals.parse("Dopamine"));
        assertEquals(MoodChemicals.GABA, MoodChemicals.parse("GABA"));
        assertEquals(-1, MoodChemicals.parse("joy"));
        assertEquals(-1, MoodChemicals.parse(null));
    }

    // Decay alone: dopamine has no interaction rule. (Adrenaline 0.6 -> 0.35 in 180 s, as the
    // spec has it, ignores that GABA damps adrenaline's excess too: see the catch-up test.)
    @Test
    public void decayHalvesTheGapPerHalfLifeInAnySubStepSplit() {
        float[] steps = {1200f, 1f, 0.5f, 7.5f};
        for (float step : steps) {
            MoodEngine e = new MoodEngine();
            e.impulse(DOPAMINE, 0.4f, NO_DRIP, NONE);
            int n = Math.round(1200f / step);
            for (int i = 0; i < n; i++) {
                e.advance(step);
            }
            assertEquals("step " + step, 0.5f, e.level(DOPAMINE), 2e-4f);
        }
    }

    @Test
    public void pageScaleDividesEveryHalfLifeBy24() {
        MoodEngine page = new MoodEngine(MoodEngine.PAGE_HALF_LIFE_SCALE);
        page.impulse(DOPAMINE, 0.4f, NO_DRIP, NONE);
        page.advance(50.0);
        assertEquals(0.5f, page.level(DOPAMINE), 1e-4f);

        MoodEngine golden = new MoodEngine(1f);
        golden.impulse(DOPAMINE, 0.4f, NO_DRIP, NONE);
        golden.advance(50.0);
        assertEquals(0.3f + 0.4f * (float) Math.pow(2.0, -50.0 / 1200.0), golden.level(DOPAMINE),
            1e-4f);
    }

    @Test
    public void oneHalfSecondSubStepRunsDecayThenInteractions() {
        MoodEngine e = new MoodEngine();
        e.impulse(ADRENALINE, 0.5f, NO_DRIP, NONE);
        e.advance(0.5);
        assertEquals(0.584067f, e.level(ADRENALINE), 2e-6f);
        assertEquals(0.385029f, e.level(GABA), 2e-6f);
    }

    @Test
    public void saturationScalesRepeatsFromOneSource() {
        MoodEngine e = new MoodEngine();
        float[] expected = {1f, 0.769231f, 0.625f};
        for (int i = 0; i < 3; i++) {
            e.advance(1.0);
            float before = e.level(DOPAMINE);
            e.impulse(DOPAMINE, 0.1f, NO_DRIP, 0);
            assertEquals(0.1f * expected[i], e.level(DOPAMINE) - before, 1e-6f);
        }
    }

    @Test
    public void saturationWindowSlides() {
        MoodEngine e = new MoodEngine();
        float[] gaps = {0f, 100f, 100f, 101f};
        float[] expected = {1f, 0.769231f, 0.625f, 0.625f};
        for (int i = 0; i < 4; i++) {
            e.advance(gaps[i]);
            float before = e.level(DOPAMINE);
            e.impulse(DOPAMINE, 0.1f, NO_DRIP, 0);
            assertEquals("event " + i, 0.1f * expected[i], e.level(DOPAMINE) - before, 1e-5f);
        }
    }

    @Test
    public void sourcesAreIndependentAndNoSourceNeverSaturates() {
        MoodEngine e = new MoodEngine();
        e.impulse(DOPAMINE, 0.1f, NO_DRIP, 0);
        e.impulse(DOPAMINE, 0.1f, NO_DRIP, 0);
        float before = e.level(DOPAMINE);
        e.impulse(DOPAMINE, 0.1f, NO_DRIP, 1);
        assertEquals(0.1f, e.level(DOPAMINE) - before, 1e-6f);
        before = e.level(DOPAMINE);
        e.impulse(DOPAMINE, 0.1f, NO_DRIP, NONE);
        assertEquals(0.1f, e.level(DOPAMINE) - before, 1e-6f);
    }

    @Test
    public void sustainedImpulseDripsPerSecondThenEnds() {
        MoodEngine e = new MoodEngine(1000f); // decay negligible
        e.impulse(DOPAMINE, 0.3f, 10f, NONE);
        assertEquals(0.3f, e.level(DOPAMINE), 1e-6f);
        assertEquals(1, e.activeDrips());
        e.advance(1.0);
        assertEquals(0.33f, e.level(DOPAMINE), 1e-4f);
        e.advance(9.0);
        assertEquals(0.6f, e.level(DOPAMINE), 1e-4f);
        assertEquals(0, e.activeDrips());
        e.advance(10.0);
        assertEquals(0.6f, e.level(DOPAMINE), 1e-3f);
    }

    @Test
    public void fullDripPoolDropsTheSlotWithLeastRemaining() {
        MoodEngine e = new MoodEngine(1000f);
        e.impulse(ENDORPHINS, 0.1f, 1f, NONE); // least remaining
        for (int i = 0; i < MoodEngine.DRIP_POOL - 1; i++) {
            e.impulse(DOPAMINE, 0.01f, 2f + i, NONE);
        }
        assertEquals(MoodEngine.DRIP_POOL, e.activeDrips());
        e.impulse(DOPAMINE, 0.01f, 5f, NONE);
        assertEquals(MoodEngine.DRIP_POOL, e.activeDrips());
        e.advance(1.0);
        assertEquals(0.2f, e.level(ENDORPHINS), 1e-5f);
    }

    @Test
    public void atBaselineNothingMoves() {
        float[] scales = {1f, MoodEngine.PAGE_HALF_LIFE_SCALE};
        double[] spans = {500.0, 3600.0};
        for (float scale : scales) {
            for (double span : spans) {
                MoodEngine e = new MoodEngine(scale);
                e.advance(span);
                for (int c = 0; c < MoodChemicals.COUNT; c++) {
                    assertEquals(MoodChemicals.baseline(c), e.level(c), 1e-6f);
                }
            }
        }
    }

    @Test
    public void catchUpPastSixHundredSecondsIsClosedFormWithoutInteractions() {
        MoodEngine e = new MoodEngine();
        e.impulse(DOPAMINE, 0.4f, NO_DRIP, NONE);
        e.impulse(ADRENALINE, 0.5f, NO_DRIP, NONE);
        e.advance(700.0);
        assertEquals(0.3f + 0.4f * (float) Math.pow(2.0, -700.0 / 1200.0), e.level(DOPAMINE),
            1e-5f);
        assertEquals(0.1f + 0.5f * (float) Math.pow(2.0, -700.0 / 180.0), e.level(ADRENALINE),
            1e-5f);
    }

    @Test
    public void subStepAndClosedFormAgreeForAChemicalWithoutInteractions() {
        MoodEngine a = new MoodEngine();
        MoodEngine b = new MoodEngine();
        a.impulse(DOPAMINE, 0.4f, NO_DRIP, NONE);
        b.impulse(DOPAMINE, 0.4f, NO_DRIP, NONE);
        a.advance(600.0);
        b.advance(300.0);
        b.advance(300.0);
        assertEquals(a.level(DOPAMINE), b.level(DOPAMINE), 1e-4f);
    }

    @Test
    public void cortisolBaselineDriftsUpWhenHighAndDownWhenLow() {
        MoodEngine high = new MoodEngine();
        high.impulse(CORTISOL, 0.7f, NO_DRIP, NONE);
        high.advance(0.5);
        assertEquals(0.2005f, high.baseline(CORTISOL), 1e-6f);

        MoodEngine low = new MoodEngine();
        low.impulse(CORTISOL, -0.1f, NO_DRIP, NONE);
        low.advance(0.5);
        assertEquals(0.19975f, low.baseline(CORTISOL), 1e-6f);
    }

    @Test
    public void levelsStayInUnitRange() {
        MoodEngine e = new MoodEngine();
        e.impulse(DOPAMINE, 0.5f, NO_DRIP, NONE);
        e.impulse(DOPAMINE, 0.5f, NO_DRIP, NONE);
        assertEquals(1f, e.level(DOPAMINE), 0f);
        e.impulse(GABA, -0.5f, NO_DRIP, NONE);
        e.impulse(GABA, -0.5f, NO_DRIP, NONE);
        assertEquals(0f, e.level(GABA), 0f);
    }
}
