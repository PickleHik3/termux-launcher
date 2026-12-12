package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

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
}
