package com.termux.app.tiling;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PushedEdgeTest {

    /** 12 px of air at the sides, 16 over the window, 20 under it. */
    private static final float[] NO_AIR = new float[4];
    private static final float[] AIR = {12f, 16f, 12f, 20f};
    private final float[] cuts = new float[4];
    private final float[] reach = new float[4];

    @Test public void aPanePushedDownIsCutAtTheBottomByHowFarItWent() {
        // A stacked split: the lower pane slid 300 px down past a 0..1000 window.
        int sides = PushedEdge.cuts(0f, 600f, 500f, 1300f, 0f, 0f, 500f, 1000f, NO_AIR, cuts);
        assertEquals(PushedEdge.BOTTOM, sides);
        assertArrayEquals(new float[]{0f, 0f, 0f, 300f}, cuts, 0f);
    }

    @Test public void everySideCanBeCut() {
        assertEquals(PushedEdge.LEFT, PushedEdge.cuts(-300f, 0f, 500f, 1000f, 0f, 0f, 1000f, 1000f, NO_AIR, cuts));
        assertEquals(PushedEdge.RIGHT, PushedEdge.cuts(600f, 0f, 1400f, 1000f, 0f, 0f, 1000f, 1000f, NO_AIR, cuts));
        assertEquals(PushedEdge.TOP, PushedEdge.cuts(0f, -200f, 1000f, 400f, 0f, 0f, 1000f, 1000f, NO_AIR, cuts));
        assertEquals(PushedEdge.LEFT | PushedEdge.RIGHT,
            PushedEdge.cuts(-100f, 0f, 1100f, 1000f, 0f, 0f, 1000f, 1000f, NO_AIR, cuts));
    }

    @Test public void aPaneThatOnlyEndsAtTheEdgeIsNotCut() {
        assertEquals(PushedEdge.NONE, PushedEdge.cuts(0f, 0f, 1000f, 1000f, 0f, 0f, 1000f, 1000f, NO_AIR, cuts));
        assertEquals(PushedEdge.NONE, PushedEdge.cuts(-0.5f, -0.5f, 1000.5f, 1000.5f, 0f, 0f, 1000f, 1000f, NO_AIR, cuts));
    }

    @Test public void aSecondWindowCutsAgainstItsOwnEdges() {
        assertEquals(PushedEdge.RIGHT, PushedEdge.cuts(1500f, 0f, 2400f, 900f, 1000f, 0f, 2000f, 900f, NO_AIR, cuts));
    }

    @Test public void theReachGrowsWithTheCutUpToTheMost() {
        float max = 56f; // 28 dp at 2x
        float[] c = {10f, 0f, 0f, 400f};
        assertTrue(PushedEdge.reaches(c, 500f, 800f, max, NO_AIR, reach));
        assertArrayEquals(new float[]{10f, 0f, 0f, 56f}, reach, 0f);
    }

    @Test public void facingFadesNeverCross() {
        float[] c = {200f, 0f, 200f, 0f};
        PushedEdge.reaches(c, 60f, 800f, 56f, NO_AIR, reach);
        assertEquals(30f, reach[0], 0f);
        assertEquals(30f, reach[2], 0f);
    }

    @Test public void aPanePushedPastTheWindowGoesOnUnderTheAirToTheBarAndTheDock() {
        // The room's air: 16 px up to the top bar's edge, 20 px down to the Dock's.
        assertEquals(PushedEdge.BOTTOM, PushedEdge.cuts(0f, 600f, 500f, 1300f, 0f, 0f, 500f, 1000f, AIR, cuts));
        assertArrayEquals("cut where the Dock starts, not at the window", new float[]{0f, 0f, 0f, 280f}, cuts, 0f);
        assertEquals(PushedEdge.TOP, PushedEdge.cuts(0f, -300f, 500f, 400f, 0f, 0f, 500f, 1000f, AIR, cuts));
        assertEquals(284f, cuts[1], 0f);
        assertEquals("one that ends in the air is not cut",
            PushedEdge.NONE, PushedEdge.cuts(0f, 600f, 500f, 1010f, 0f, 0f, 500f, 1000f, AIR, cuts));
        assertEquals(PushedEdge.RIGHT, PushedEdge.cuts(600f, 0f, 1100f, 1000f, 0f, 0f, 1000f, 1000f, AIR, cuts));
        assertEquals("cut at the screen's side", 88f, cuts[2], 0f);
    }

    @Test public void aLoneCutSideFadesOverWhatShowsAndTheAir() {
        float max = 56f;
        // A 40 px sliver of a pane pushed down: its one fade takes all of it, not half.
        PushedEdge.reaches(new float[]{0f, 0f, 0f, 400f}, 500f, 40f, max, new float[] {0f, 0f, 0f, 20f}, reach);
        assertEquals(40f, reach[3], 0f);
        // With room to spare it runs over the air as well as the most.
        PushedEdge.reaches(new float[]{0f, 0f, 0f, 400f}, 500f, 800f, max, AIR, reach);
        assertEquals(76f, reach[3], 0f);
        PushedEdge.reaches(new float[]{0f, 400f, 0f, 0f}, 500f, 800f, max, AIR, reach);
        assertEquals(72f, reach[1], 0f);
    }

    @Test public void noCutNoFade() {
        assertFalse(PushedEdge.reaches(new float[4], 500f, 800f, 56f, NO_AIR, reach));
    }

    @Test public void aCutSideTakesTheHaloBackToWhereItsFadeStarts() {
        float[] room = {-10f, -10f, 510f, 810f};
        assertTrue(PushedEdge.haloRoom(room, new float[]{0f, 0f, 0f, 28f}));
        assertArrayEquals("the bottom fade's reach comes off the bottom only",
            new float[]{-10f, -10f, 510f, 782f}, room, 0f);

        float[] whole = {-10f, -10f, 510f, 810f};
        assertTrue(PushedEdge.haloRoom(whole, new float[4]));
        assertArrayEquals("no cut keeps all its room", new float[]{-10f, -10f, 510f, 810f}, whole, 0f);

        float[] sides = {0f, 0f, 40f, 100f};
        assertFalse("facing fades that meet leave no room",
            PushedEdge.haloRoom(sides, new float[]{20f, 0f, 20f, 0f}));
    }

    @Test public void redrawsWhenTheCutOrItsEdgeMoves() {
        assertTrue("a side newly cut", PushedEdge.redraws(PushedEdge.NONE, PushedEdge.LEFT, false));
        assertTrue("the same side, the edge moved", PushedEdge.redraws(PushedEdge.BOTTOM, PushedEdge.BOTTOM, true));
        assertTrue("no longer cut", PushedEdge.redraws(PushedEdge.RIGHT, PushedEdge.NONE, false));
        assertFalse("nothing changed", PushedEdge.redraws(PushedEdge.LEFT, PushedEdge.LEFT, false));
        assertFalse("uncut, moving: nothing to draw", PushedEdge.redraws(PushedEdge.NONE, PushedEdge.NONE, true));
    }
}
