package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PushedEdgeTest {

    @Test public void cutLeftWhenPartLiesLeftOfTheBay() {
        assertEquals(PushedEdge.LEFT, PushedEdge.sides(-300f, 500f, 0f, 1000f));
    }

    @Test public void cutRightWhenPartLiesRightOfTheBay() {
        assertEquals(PushedEdge.RIGHT, PushedEdge.sides(600f, 1400f, 0f, 1000f));
    }

    @Test public void notCutInsideTheBay() {
        assertEquals(PushedEdge.NONE, PushedEdge.sides(100f, 900f, 0f, 1000f));
    }

    @Test public void notCutExactlyAtTheEdges() {
        assertEquals(PushedEdge.NONE, PushedEdge.sides(0f, 1000f, 0f, 1000f));
        assertEquals(PushedEdge.NONE, PushedEdge.sides(-0.5f, 1000.5f, 0f, 1000f));
    }

    @Test public void widerThanTheBayIsCutBothSides() {
        assertEquals(PushedEdge.LEFT | PushedEdge.RIGHT, PushedEdge.sides(-100f, 1100f, 0f, 1000f));
    }

    @Test public void worksInAnyBayOfTheStrip() {
        assertEquals(PushedEdge.RIGHT, PushedEdge.sides(1500f, 2400f, 1000f, 2000f));
    }

    @Test public void aSliverTooNarrowForTheFeatherWearsNone() {
        assertFalse(PushedEdge.fits(20f, PushedEdge.LEFT, 14f));
        assertTrue(PushedEdge.fits(60f, PushedEdge.LEFT, 14f));
        assertFalse(PushedEdge.fits(50f, PushedEdge.LEFT | PushedEdge.RIGHT, 14f));
        assertFalse(PushedEdge.fits(500f, PushedEdge.NONE, 14f));
    }
}
