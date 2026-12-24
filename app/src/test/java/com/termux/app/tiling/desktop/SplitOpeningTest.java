package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * Where a pane opened by a split opens from: the edge the pane it was split off gives up first, so
 * the wallpaper never shows beside the two on the way.
 */
public class SplitOpeningTest {

    private static final float[] TOP_HALF = {0f, 0f, 1000f, 900f};
    private static final float[] BOTTOM_HALF = {0f, 910f, 1000f, 1800f};

    @Test
    public void aPaneBelowOpensUpFromTheBottom() {
        assertArrayEquals(new float[] {0f, 1800f, 1000f, 1800f},
            LandingSlide.openingFrom(BOTTOM_HALF, TOP_HALF), 0f);
    }

    @Test
    public void aPaneAboveOpensDownFromTheTop() {
        assertArrayEquals(new float[] {0f, 0f, 1000f, 0f},
            LandingSlide.openingFrom(TOP_HALF, BOTTOM_HALF), 0f);
    }

    @Test
    public void aPaneBesideFollowsTheEdgeOfThePaneItLeaves() {
        float[] leftHalf = {0f, 0f, 495f, 1800f};
        float[] rightHalf = {505f, 0f, 1000f, 1800f};
        float[] from = LandingSlide.openingFrom(rightHalf, leftHalf);
        for (float t = 0f; t <= 1f; t += 0.25f) {
            float givenUp = 1000f + (leftHalf[2] - 1000f) * t;
            float taken = from[0] + (rightHalf[0] - from[0]) * t;
            assertEquals("no more than the gap growing between them", 10f * t, taken - givenUp, 0.01f);
            assertEquals("to the window's edge", 1000f, from[2] + (rightHalf[2] - from[2]) * t, 0f);
        }
    }
}
