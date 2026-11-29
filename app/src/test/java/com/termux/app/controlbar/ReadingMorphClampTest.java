package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The morphing reading pill never crosses a neighbour, at any progress. */
public class ReadingMorphClampTest {

    private static boolean overlap(float[] a, float[] b, int o) {
        return a[0] < b[o + 2] && a[2] > b[o] && a[1] < b[o + 3] && a[3] > b[o + 1];
    }

    @Test
    public void aPartBelowMovesThePillUpClear() {
        float[] pill = {200f, 40f, 400f, 90f};
        float[] search = {300f, 80f, 420f, 160f};
        ReadingMorphClamp.clamp(pill, search, 1, 4f);
        assertEquals(76f, pill[3], 1e-3f);
        assertEquals(50f, pill[3] - pill[1], 1e-3f);
    }

    @Test
    public void aPartLevelWithThePillTrimsItsNearEdge() {
        float[] pill = {50f, 40f, 400f, 90f};
        float[] badge = {10f, 40f, 120f, 90f};
        ReadingMorphClamp.clamp(pill, badge, 1, 8f);
        assertEquals(128f, pill[0], 1e-3f);
        assertEquals(400f, pill[2], 0f);
    }

    @Test
    public void everyProgressValueLeavesNoOverlap() {
        // A wide Home pill closing to a short Workspace one while a Search pill rises under it.
        float[] others = {
            300f, 100f, 420f, 180f,
            10f, 40f, 90f, 90f,
        };
        float[] pill = new float[4];
        for (int i = 0; i <= 100; i++) {
            float p = i / 100f;
            float width = 320f + (110f - 320f) * p;
            pill[0] = 420f - width;
            pill[1] = 44f + 20f * p;
            pill[2] = 420f;
            pill[3] = pill[1] + 50f;
            others[1] = 100f - 40f * (1f - p);
            others[3] = 180f;
            ReadingMorphClamp.clamp(pill, others, 2, 0f);
            assertFalse("overlap at " + p, overlap(pill, others, 0));
            assertFalse("overlap at " + p, overlap(pill, others, 4));
            assertTrue(pill[2] > pill[0]);
        }
    }

    @Test
    public void aClearPillIsLeftAlone() {
        float[] pill = {200f, 10f, 400f, 60f};
        float[] far = {200f, 120f, 400f, 180f};
        ReadingMorphClamp.clamp(pill, far, 1, 4f);
        assertEquals(60f, pill[3], 0f);
        assertEquals(200f, pill[0], 0f);
    }
}
