package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PushedEdgeTest {

    @Test public void cutLeftWhenPartLiesLeftOfTheWindow() {
        assertEquals(PushedEdge.LEFT, PushedEdge.sides(-300f, 500f, 0f, 1000f));
    }

    @Test public void cutRightWhenPartLiesRightOfTheWindow() {
        assertEquals(PushedEdge.RIGHT, PushedEdge.sides(600f, 1400f, 0f, 1000f));
    }

    @Test public void notCutInsideTheWindow() {
        assertEquals(PushedEdge.NONE, PushedEdge.sides(100f, 900f, 0f, 1000f));
    }

    @Test public void notCutExactlyAtTheEdges() {
        assertEquals(PushedEdge.NONE, PushedEdge.sides(0f, 1000f, 0f, 1000f));
        assertEquals(PushedEdge.NONE, PushedEdge.sides(-0.5f, 1000.5f, 0f, 1000f));
    }

    @Test public void widerThanTheWindowIsCutBothSides() {
        assertEquals(PushedEdge.LEFT | PushedEdge.RIGHT, PushedEdge.sides(-100f, 1100f, 0f, 1000f));
    }

    @Test public void worksInAnyWindowOfTheStrip() {
        assertEquals(PushedEdge.RIGHT, PushedEdge.sides(1500f, 2400f, 1000f, 2000f));
    }

    @Test public void aSliverTooNarrowForTheFeatherWearsNone() {
        assertFalse(PushedEdge.fits(20f, PushedEdge.LEFT, 14f));
        assertTrue(PushedEdge.fits(60f, PushedEdge.LEFT, 14f));
        assertFalse(PushedEdge.fits(50f, PushedEdge.LEFT | PushedEdge.RIGHT, 14f));
        assertFalse(PushedEdge.fits(500f, PushedEdge.NONE, 14f));
    }

    /** A push that moves the cut edge without a new side still redraws the mark there (review 2026-12-12). */
    @Test
    public void theMarkIsDrawnAgainWheneverTheCutEdgeMoves() {
        org.junit.Assert.assertTrue("a side newly cut", PushedEdge.redraws(PushedEdge.NONE, PushedEdge.LEFT, false));
        org.junit.Assert.assertTrue("the same side, the edge moved", PushedEdge.redraws(PushedEdge.LEFT, PushedEdge.LEFT, true));
        org.junit.Assert.assertTrue("no longer cut", PushedEdge.redraws(PushedEdge.RIGHT, PushedEdge.NONE, false));
        org.junit.Assert.assertFalse("nothing changed", PushedEdge.redraws(PushedEdge.LEFT, PushedEdge.LEFT, false));
        org.junit.Assert.assertFalse("uncut, moving: nothing to draw", PushedEdge.redraws(PushedEdge.NONE, PushedEdge.NONE, true));
    }
}
