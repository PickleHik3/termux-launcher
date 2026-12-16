package com.termux.app.tiling;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PushedEdgeTest {

    private final float[] cuts = new float[4];
    private final float[] reach = new float[4];

    @Test public void aPanePushedDownIsCutAtTheBottomByHowFarItWent() {
        // A stacked split: the lower pane slid 300 px down past a 0..1000 window.
        int sides = PushedEdge.cuts(0f, 600f, 500f, 1300f, 0f, 0f, 500f, 1000f, cuts);
        assertEquals(PushedEdge.BOTTOM, sides);
        assertArrayEquals(new float[]{0f, 0f, 0f, 300f}, cuts, 0f);
    }

    @Test public void everySideCanBeCut() {
        assertEquals(PushedEdge.LEFT, PushedEdge.cuts(-300f, 0f, 500f, 1000f, 0f, 0f, 1000f, 1000f, cuts));
        assertEquals(PushedEdge.RIGHT, PushedEdge.cuts(600f, 0f, 1400f, 1000f, 0f, 0f, 1000f, 1000f, cuts));
        assertEquals(PushedEdge.TOP, PushedEdge.cuts(0f, -200f, 1000f, 400f, 0f, 0f, 1000f, 1000f, cuts));
        assertEquals(PushedEdge.LEFT | PushedEdge.RIGHT,
            PushedEdge.cuts(-100f, 0f, 1100f, 1000f, 0f, 0f, 1000f, 1000f, cuts));
    }

    @Test public void aPaneThatOnlyEndsAtTheEdgeIsNotCut() {
        assertEquals(PushedEdge.NONE, PushedEdge.cuts(0f, 0f, 1000f, 1000f, 0f, 0f, 1000f, 1000f, cuts));
        assertEquals(PushedEdge.NONE, PushedEdge.cuts(-0.5f, -0.5f, 1000.5f, 1000.5f, 0f, 0f, 1000f, 1000f, cuts));
    }

    @Test public void aSecondWindowCutsAgainstItsOwnEdges() {
        assertEquals(PushedEdge.RIGHT, PushedEdge.cuts(1500f, 0f, 2400f, 900f, 1000f, 0f, 2000f, 900f, cuts));
    }

    @Test public void theReachGrowsWithTheCutUpToTheMost() {
        float max = 56f; // 28 dp at 2x
        float[] c = {10f, 0f, 0f, 400f};
        assertTrue(PushedEdge.reaches(c, 500f, 800f, max, reach));
        assertArrayEquals(new float[]{10f, 0f, 0f, 56f}, reach, 0f);
    }

    @Test public void facingFadesNeverCross() {
        float[] c = {200f, 0f, 200f, 0f};
        PushedEdge.reaches(c, 60f, 800f, 56f, reach);
        assertEquals(30f, reach[0], 0f);
        assertEquals(30f, reach[2], 0f);
    }

    @Test public void noCutNoFade() {
        assertFalse(PushedEdge.reaches(new float[4], 500f, 800f, 56f, reach));
    }

    @Test public void theCurveRunsClearToWholeSmoothly() {
        assertEquals(0f, PushedEdge.keepAt(0f, 56f), 0f);
        assertEquals(0.5f, PushedEdge.keepAt(28f, 56f), 1e-6f);
        assertEquals(1f, PushedEdge.keepAt(56f, 56f), 0f);
        assertEquals(1f, PushedEdge.keepAt(5f, 0f), 0f);
        float last = 0f;
        for (float x = 1f; x <= 56f; x += 1f) {
            float k = PushedEdge.keepAt(x, 56f);
            assertTrue("rises at " + x, k >= last);
            last = k;
        }
        // Slow at both ends: the first quarter gains less than the middle quarter.
        assertTrue(PushedEdge.keepAt(14f, 56f) - PushedEdge.keepAt(0f, 56f)
            < PushedEdge.keepAt(35f, 56f) - PushedEdge.keepAt(21f, 56f));
    }

    @Test public void redrawsWhenTheCutOrItsEdgeMoves() {
        assertTrue("a side newly cut", PushedEdge.redraws(PushedEdge.NONE, PushedEdge.LEFT, false));
        assertTrue("the same side, the edge moved", PushedEdge.redraws(PushedEdge.BOTTOM, PushedEdge.BOTTOM, true));
        assertTrue("no longer cut", PushedEdge.redraws(PushedEdge.RIGHT, PushedEdge.NONE, false));
        assertFalse("nothing changed", PushedEdge.redraws(PushedEdge.LEFT, PushedEdge.LEFT, false));
        assertFalse("uncut, moving: nothing to draw", PushedEdge.redraws(PushedEdge.NONE, PushedEdge.NONE, true));
    }
}
