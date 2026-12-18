package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

/** Where a pane opened by a window's first split opens from (spec bare-single-window "Motion"). */
public class SplitOpeningTest {

    private static final float[] TOP_HALF = {0f, 0f, 1000f, 900f};

    @Test
    public void aPaneBelowOpensDownFromTheEdgeItShares() {
        assertArrayEquals(new float[] {0f, 910f, 1000f, 910f},
            LandingSlide.openingFrom(new float[] {0f, 910f, 1000f, 1800f}, TOP_HALF), 0f);
    }

    @Test
    public void aPaneBesideOpensOutOfItsLeftEdge() {
        float[] leftHalf = {0f, 0f, 500f, 1800f};
        assertArrayEquals(new float[] {510f, 0f, 510f, 1800f},
            LandingSlide.openingFrom(new float[] {510f, 0f, 1000f, 1800f}, leftHalf), 0f);
    }

    @Test
    public void aPaneAboveOpensUpFromItsBottomEdge() {
        float[] bottomHalf = {0f, 910f, 1000f, 1800f};
        assertArrayEquals(new float[] {0f, 900f, 1000f, 900f},
            LandingSlide.openingFrom(TOP_HALF, bottomHalf), 0f);
    }
}
