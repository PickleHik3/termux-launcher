package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ScreenBendTest {

    private static final float DEEPEST = RetroTuning.bend(100);
    /** A tall pane, a wide one and one standing off the origin. */
    private static final float[][] CARDS = {
        {0f, 0f, 540f, 1980f}, {0f, 60f, 1080f, 500f}, {33f, 210f, 733f, 910f}};

    /** What is drawn over the picture and what a finger points at are the same place. */
    @Test public void aPointShownAndTouchedIsTheSamePoint() {
        float[] at = new float[2];
        for (float[] card : CARDS) {
            for (float fx = 0f; fx <= 1f; fx += 0.125f) {
                for (float fy = 0f; fy <= 1f; fy += 0.125f) {
                    float x = card[0] + fx * (card[2] - card[0]);
                    float y = card[1] + fy * (card[3] - card[1]);
                    ScreenBend.shown(DEEPEST, card, x, y, at);
                    assertTrue("no cell leaves the pane", at[0] >= card[0] - 0.1f
                        && at[0] <= card[2] + 0.1f && at[1] >= card[1] - 0.1f && at[1] <= card[3] + 0.1f);
                    ScreenBend.source(DEEPEST, card, at[0], at[1], at);
                    assertEquals(x, at[0], 0.15f);
                    assertEquals(y, at[1], 0.15f);
                }
            }
        }
    }

    @Test public void thePictureTouchesTheMiddleOfEachEdgeAndLeavesTheCorners() {
        float[] at = new float[2];
        for (float[] card : CARDS) {
            ScreenBend.shown(DEEPEST, card, card[2], (card[1] + card[3]) / 2f, at);
            assertEquals(card[2], at[0], 0.1f);
            ScreenBend.shown(DEEPEST, card, card[2], card[3], at);
            assertTrue(at[0] < card[2] - 4f && at[1] < card[3] - 4f);
        }
    }

    @Test public void aFlatPictureIsLeftWhereItIs() {
        float[] at = new float[2];
        ScreenBend.source(0f, CARDS[0], 12f, 34f, at);
        assertEquals(12f, at[0], 0f);
        assertEquals(34f, at[1], 0f);
    }
}
