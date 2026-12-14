package com.termux.app.chrome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class ConcentricCornerTest {
    private static final float D = 2f;

    @Test public void cornerLessGap() {
        assertEquals(40f, ConcentricCorner.radiusPx(52f, 12f, 200f, D), 1e-4f);
    }

    @Test public void neverBelowTheFloor() {
        assertEquals(8f, ConcentricCorner.radiusPx(10f, 20f, 200f, D), 1e-4f);
    }

    @Test public void neverPastHalfTheHeight() {
        assertEquals(32f, ConcentricCorner.radiusPx(200f, 12f, 64f, D), 1e-4f);
    }

    @Test public void defaultTrmxCornerGivesAPillAtTenDp() {
        // 26 dp corner, 10 dp gap, 32 dp tall: 16 dp, exactly half.
        assertEquals(16f * D, ConcentricCorner.radiusPx(26f * D, 10f * D, 32f * D, D), 1e-4f);
    }

    @Test public void aPieceInTheTopCornerTakesTheTopCornerAtItsLeastGap() {
        // 100 by 80 card; the piece 4 from the top and 6 from the right: 30 less 4.
        assertEquals(26f, ConcentricCorner.insidePx(34f, 4f, 94f, 70f, 100f, 80f, 30f, 0f, 1f), 1e-4f);
    }

    @Test public void aPieceNearerTheBottomTakesTheBottomCorner() {
        // A flush card's square bottom: the floor, not the top's corner.
        assertEquals(4f * D, ConcentricCorner.insidePx(10f, 40f, 40f, 74f, 100f, 80f, 30f, 0f, D), 1e-4f);
        assertEquals(14f, ConcentricCorner.insidePx(10f, 40f, 40f, 74f, 100f, 80f, 30f, 20f, 1f), 1e-4f);
    }

    private static float[] facing(float l, float t, float r, float b, float topCorner, float bottomCorner, float own) {
        float[] out = new float[8];
        ConcentricCorner.facingPx(l, t, r, b, 100f, 80f, topCorner, bottomCorner, own, 1f, out);
        return new float[] {out[0], out[2], out[4], out[6]};
    }

    @Test public void aPlateInTheCardsCornerRunsWithItsArcAtTheLargerGap() {
        // Top right, 6 from the side and the top; 14 above the bottom. A 24 card corner: 18 at the
        // top right, 24 less 14 at the bottom right, its own 12 away from the card's corners.
        assertArrayEquals(new float[] {12f, 18f, 10f, 12f}, facing(60f, 6f, 94f, 66f, 24f, 24f, 12f), 1e-4f);
        // Gaps of 6 and 9: the larger, so the arc never comes nearer the card's edge than 6.
        assertArrayEquals(new float[] {12f, 15f, 10f, 12f}, facing(60f, 9f, 94f, 66f, 24f, 24f, 12f), 1e-4f);
    }

    @Test public void aNarrowPillsFacingCornerPassesHalfAndItsOthersMakeRoom() {
        // 24 wide, a pill (12): the facing corner takes 18, the corners beside it the 6 left.
        assertArrayEquals(new float[] {6f, 18f, 10f, 6f}, facing(70f, 6f, 94f, 66f, 24f, 24f, 12f), 1e-4f);
    }

    @Test public void aPlateBesideAFlushSideKeepsItsOwnThere() {
        // A Docked rail flush on the left: its left corners are square, so a plate at the top left
        // keeps its own 12 there; the right corners still run with the card's arc.
        float[] out = new float[8];
        ConcentricCorner.facingPx(6f, 6f, 40f, 66f, 100f, 80f, 0f, 24f, 24f, 0f, 12f, 1f, out);
        assertEquals(12f, out[0], 1e-4f);
        float[] right = new float[8];
        ConcentricCorner.facingPx(60f, 6f, 94f, 66f, 100f, 80f, 0f, 24f, 24f, 0f, 12f, 1f, right);
        assertEquals(18f, right[2], 1e-4f);
    }

    @Test public void aPlateAwayFromTheCornersOrInASquareCardKeepsItsOwn() {
        float[] out = new float[8];
        assertFalse(ConcentricCorner.facingPx(40f, 6f, 60f, 40f, 100f, 80f, 24f, 24f, 12f, 1f, out));
        assertFalse(ConcentricCorner.facingPx(70f, 6f, 94f, 66f, 100f, 80f, 0f, 0f, 12f, 1f, out));
        assertArrayEquals(new float[] {12f, 12f, 12f, 12f, 12f, 12f, 12f, 12f}, out, 0f);
    }

    @Test public void aSmallCardCornerSquaresTheFacingCornerToTheFloor() {
        // An 8 corner, gaps of 6: 2 is under the floor of 4.
        assertArrayEquals(new float[] {12f, 4f, 12f, 12f}, facing(60f, 6f, 94f, 66f, 8f, 8f, 12f), 1e-4f);
    }
}
