package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The widget behind the subject's box in its home view (ADR 0064). */
public class BehindBoxTest {

    /**
     * A tall widget on a short home view (a phone turned to landscape) shrinks with its shape kept
     * and stands inside, wherever its place says, so it is never cut off by the screen's edge.
     */
    @Test
    public void aBoxTallerThanItsHomeViewShrinksWithItsShapeAndStandsInside() {
        float[] box = new float[BehindBox.BOX_SIZE];
        // 0.9 of 1000 wide at shape 2 would be 1800 tall in a 400-tall home view.
        BehindBox.boxInto(0f, 100f, 1000f, 500f, 0.95f, 0.95f, 0.9f, 2f, box);
        float w = box[BehindBox.RIGHT] - box[BehindBox.LEFT];
        float h = box[BehindBox.BOTTOM] - box[BehindBox.TOP];
        assertEquals(400f, h, 1e-3f);
        assertEquals("its shape kept", 2f, h / w, 1e-3f);
        assertTrue(box[BehindBox.TOP] >= 100f && box[BehindBox.BOTTOM] <= 500f + 1e-3f);
        assertTrue("pushed in from the right edge", box[BehindBox.RIGHT] <= 1000f + 1e-3f);

        // What a hand reads back from that box is a place that draws the same box.
        float[] place = new float[BehindBox.PLACE_SIZE];
        BehindBox.placeInto(0f, 100f, 1000f, 500f, box[BehindBox.LEFT], box[BehindBox.TOP], w, h, Float.NaN,
            false, place);
        float[] again = new float[BehindBox.BOX_SIZE];
        BehindBox.boxInto(0f, 100f, 1000f, 500f, place[BehindBox.ACROSS], place[BehindBox.HEIGHT],
            place[BehindBox.WIDTH], place[BehindBox.SHAPE], again);
        for (int i = 0; i < BehindBox.BOX_SIZE; i++) assertEquals("slot " + i, box[i], again[i], 1e-2f);
    }
}
