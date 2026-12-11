package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.RectF;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** Where Arrange's resize bracket stands: inside a ring with room, outside a one-cell item's. */
@RunWith(RobolectricTestRunner.class)
public class ArrangeBracketTest {

    private static final float RADIUS = 10f;
    private static final float SHARE = 0.3f;
    private static final float INSET = 5f;
    private static final float ARM = 9f;

    /** On a one-cell item the cyan corner printed over its glyph (pong 2026-12-11). */
    @Test public void aOneCellRingHasTheBracketOutsideItsCorner() {
        RectF ring = new RectF(100f, 0f, 136f, 44f);
        float[] at = new float[2];
        ArrangeBracket.vertex(ring, RADIUS, SHARE, INSET, ARM, false, at);
        assertEquals(ring.right + INSET, at[0], 0f);
        assertEquals(ring.bottom + INSET, at[1], 0f);
        ArrangeBracket.vertex(ring, RADIUS, SHARE, INSET, ARM, true, at);
        assertEquals("right to left: the start corner", ring.left - INSET, at[0], 0f);
        assertTrue("a press on the drawn bracket still pulls it",
            ArrangeBracket.hits(ring, at[0], at[1], 44f, true, at[0], at[1]));
    }

    @Test public void aWideRingKeepsTheBracketInside() {
        RectF ring = new RectF(0f, 0f, 144f, 44f);
        assertFalse(ArrangeBracket.outside(ring, RADIUS, SHARE, INSET, ARM));
        float[] at = new float[2];
        ArrangeBracket.vertex(ring, RADIUS, SHARE, INSET, ARM, false, at);
        assertTrue(at[0] < ring.right);
        assertTrue(at[1] < ring.bottom);
    }
}
