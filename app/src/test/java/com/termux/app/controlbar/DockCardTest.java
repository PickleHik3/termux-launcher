package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.RectF;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** The card's four corners as each flush side leaves them, read through a plate in each corner. */
@RunWith(RobolectricTestRunner.class)
public class DockCardTest {
    private static final float EPS = 1e-4f;

    /** A 40 by 60 plate 6 from each side of a 100 by 80 card, in all four of its corners. */
    private static float[] cornerPlates(ControlBarPlacement.FlushEdge flush) {
        DockCard card = new DockCard(1f);
        card.set(100f, 80f, 24f, 24f, flush);
        float[] out = new float[4];
        card.corners(new RectF(6f, 6f, 40f, 74f), 12f);
        out[0] = card.corner(0);
        out[3] = card.corner(3);
        card.corners(new RectF(60f, 6f, 94f, 74f), 12f);
        out[1] = card.corner(1);
        out[2] = card.corner(2);
        return out;
    }

    @Test public void aFloatingCardRunsItsArcInEveryCorner() {
        float[] c = cornerPlates(ControlBarPlacement.FlushEdge.NONE);
        for (float corner : c) assertEquals(18f, corner, EPS);
    }

    @Test public void aFlushSideKeepsThePlatesOwnCornerThere() {
        float[] left = cornerPlates(ControlBarPlacement.FlushEdge.LEFT);
        assertEquals(12f, left[0], EPS);
        assertEquals(18f, left[1], EPS);
        assertEquals(18f, left[2], EPS);
        assertEquals(12f, left[3], EPS);
        float[] top = cornerPlates(ControlBarPlacement.FlushEdge.TOP);
        assertEquals(12f, top[0], EPS);
        assertEquals(12f, top[1], EPS);
        assertEquals(18f, top[2], EPS);
        assertEquals(18f, top[3], EPS);
        float[] right = cornerPlates(ControlBarPlacement.FlushEdge.RIGHT);
        assertEquals(18f, right[0], EPS);
        assertEquals(12f, right[1], EPS);
        assertEquals(12f, right[2], EPS);
        assertEquals(18f, right[3], EPS);
        float[] bottom = cornerPlates(ControlBarPlacement.FlushEdge.BOTTOM);
        assertEquals(18f, bottom[0], EPS);
        assertEquals(18f, bottom[1], EPS);
        assertEquals(12f, bottom[2], EPS);
        assertEquals(12f, bottom[3], EPS);
    }

    /** A side Dock's plates pass the corners as they scroll; a button cut to nothing else still clears them at either end. */
    @Test public void aScrollingCardLeavesItsArcToThePiecesThatAskForIt() {
        DockCard card = new DockCard(1f);
        card.set(100f, 300f, 50f, 50f, ControlBarPlacement.FlushEdge.NONE);
        card.setPassing(true);
        RectF first = new RectF(10f, 12f, 90f, 60f);
        assertFalse(card.corners(first, 4f));
        assertTrue(card.cornersAtRest(first, 4f));
        assertEquals(38f, card.corner(0), EPS);
        assertFalse(card.cornersAtRest(new RectF(10f, 120f, 90f, 168f), 4f));
    }
}
