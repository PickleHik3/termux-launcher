package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;


import org.junit.Test;

public class HeaderCapsuleTest {
    private static final float D = 2f;
    private static final float PAD = 6f * D;
    private static final float HEIGHT = 36f * D;

    @Test public void cornerZeroGivesTheMinimum() {
        assertEquals(4f * D, HeaderCapsule.radiusPx(0f, PAD, HEIGHT, D), 0f);
    }

    @Test public void concentricLessThePadding() {
        assertEquals(20f * D - PAD, HeaderCapsule.radiusPx(20f * D, PAD, HEIGHT, D), 0f);
        assertEquals(HEIGHT / 2f, HeaderCapsule.radiusPx(26f * D, PAD, HEIGHT, D), 0f);
    }

    @Test public void bigCornerStopsAtHalfTheHeight() {
        assertEquals(HEIGHT / 2f, HeaderCapsule.radiusPx(48f * D, PAD, HEIGHT, D), 0f);
    }

    @Test public void smallCapsuleHalfHeightBeatsMinimum() {
        assertEquals(3f * D, HeaderCapsule.radiusPx(48f * D, PAD, 6f * D, D), 0f);
    }
}
