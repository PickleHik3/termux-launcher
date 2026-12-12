package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WordsFitTest {

    @Test public void aLineThatFitsStandsAtItsMost() {
        assertEquals(1.3f, WordsFit.scale(100f, 200f, 1.3f, 0.6f), 1e-4f);
    }

    @Test public void aLineTooWideShrinksToItsRoomWhole() {
        float scale = WordsFit.scale(200f, 150f, 1.2f, 0.6f);
        assertEquals(0.75f, scale, 1e-4f);
        assertTrue(WordsFit.fits(200f, 150f, scale));
    }

    @Test public void belowTheLeastTheLineStopsShrinkingAndNoLongerFits() {
        float scale = WordsFit.scale(400f, 100f, 1.2f, 0.6f);
        assertEquals(0.6f, scale, 1e-4f);
        assertFalse(WordsFit.fits(400f, 100f, scale));
    }

    @Test public void aShortItemsMostIsUnderItsLeastAndWins() {
        assertEquals(0.5f, WordsFit.scale(400f, 100f, 0.5f, 0.6f), 1e-4f);
    }

    @Test public void theHeightSetsTheMostUpAndDown() {
        // A 44dp line with 17dp text: a little larger than its own size.
        assertEquals(44f * WordsFit.LINE_FILL / 17f, WordsFit.heightScale(44f, 17f), 1e-4f);
        // A low band: smaller than its own size.
        assertTrue(WordsFit.heightScale(24f, 17f) < 1f);
        // A tall item stops at the most.
        assertEquals(WordsFit.MOST_SCALE, WordsFit.heightScale(400f, 17f), 1e-4f);
    }

    @Test public void nothingToMeasureStandsAtTheMostOrTheFloor() {
        assertEquals(1.2f, WordsFit.scale(0f, 100f, 1.2f, 0.6f), 1e-4f);
        assertEquals(0.6f, WordsFit.scale(100f, 0f, 1.2f, 0.6f), 1e-4f);
        assertEquals(1f, WordsFit.heightScale(0f, 17f), 1e-4f);
    }
}
