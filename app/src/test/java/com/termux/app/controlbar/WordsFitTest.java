package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WordsFitTest {

    @Test public void aLineThatFitsStandsAtItsMost() {
        assertEquals(1.3f, WordsFit.scale(100f, 200f, 1.3f, 0.6f), 1e-4f);
    }

    @Test public void aLineTooWideShrinksToItsRoomWhole() {
        float scale = WordsFit.scale(200f, 150f, 1.2f, 0.6f);
        assertEquals(0.75f, scale, 1e-4f);
        assertTrue(200f * scale <= 150f + 1e-3f);
    }

    @Test public void belowTheLeastTheLineStopsShrinkingAndNoLongerFits() {
        float scale = WordsFit.scale(400f, 100f, 1.2f, 0.6f);
        assertEquals(0.6f, scale, 1e-4f);
        assertTrue("still overruns: the caller cuts", 400f * scale > 100f);
    }

    @Test public void aShortItemsMostIsUnderItsLeastAndWins() {
        assertEquals(0.5f, WordsFit.scale(400f, 100f, 0.5f, 0.6f), 1e-4f);
    }

    @Test public void nothingToMeasureStandsAtTheMostOrTheFloor() {
        assertEquals(1.2f, WordsFit.scale(0f, 100f, 1.2f, 0.6f), 1e-4f);
        assertEquals(0.6f, WordsFit.scale(100f, 0f, 1.2f, 0.6f), 1e-4f);
    }
}
