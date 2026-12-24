package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The keyboard's corners and rim in each Style (ADR 0007). */
public class KeyboardShapeTest {

    private static void corners(KeyboardShape.Clip clip, float top, float bottom) {
        assertEquals(top, clip.topLeft, 0f);
        assertEquals(top, clip.topRight, 0f);
        assertEquals(bottom, clip.bottomLeft, 0f);
        assertEquals(bottom, clip.bottomRight, 0f);
    }

    @Test
    public void aCardIsRoundAllRoundAndDockedOnlyWhereItFacesThePage() {
        corners(KeyboardShape.card(24f), 24f, 24f);
        corners(KeyboardShape.docked(24f, false), 24f, 0f);
        assertEquals(ChromeEdgeRule.TOP, KeyboardShape.dockedRimEdges(false));
    }

    @Test
    public void besideAColumnOfLettersDockedIsSquareWithNoRim() {
        corners(KeyboardShape.docked(24f, true), 0f, 0f);
        assertEquals(ChromeEdgeRule.NONE, KeyboardShape.dockedRimEdges(true));
    }

    @Test
    public void cornersNeverPassHalfTheKeysHeight() {
        assertEquals(24f, KeyboardShape.radiusPx(24f, 500), 0f);
        assertEquals(20f, KeyboardShape.radiusPx(24f, 40), 0f);
    }
}
