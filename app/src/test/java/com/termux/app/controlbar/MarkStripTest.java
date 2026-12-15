package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The marks' cells along the bar's top row, and what a finger at x is on (#424). */
public class MarkStripTest {

    private static final float DELTA = 0.001f;

    @Test
    public void cellsPackFromTheStartAtTheirOwnWidth() {
        MarkStrip strip = new MarkStrip(3, 32f, 2f, 300f);
        assertEquals(0f, strip.cellStart(0), DELTA);
        assertEquals(32f, strip.cellEnd(0), DELTA);
        assertEquals(34f, strip.cellStart(1), DELTA);
        assertEquals(66f, strip.cellEnd(1), DELTA);
        assertEquals(100f, strip.cellEnd(2), DELTA);
        assertEquals(100f, strip.packedLength(), DELTA);
        assertEquals(32f, strip.cellWidth(), DELTA);
    }

    @Test
    public void cellsShrinkTogetherWhenTheyDoNotFit() {
        MarkStrip strip = new MarkStrip(10, 32f, 2f, 200f);
        assertEquals(200f, strip.packedLength(), DELTA);
        // Ten cells and nine gaps share the length; the gaps keep their size.
        assertEquals((200f - 18f) / 10f, strip.cellWidth(), DELTA);
        assertEquals(200f, strip.cellEnd(9), DELTA);
    }

    @Test
    public void aFingerOnACellOrTheGapBesideItIsOnThatMark() {
        MarkStrip strip = new MarkStrip(3, 32f, 2f, 300f);
        assertEquals(0, strip.indexAt(0f));
        assertEquals(0, strip.indexAt(31f));
        assertEquals(0, strip.indexAt(32.5f));
        assertEquals(1, strip.indexAt(33.5f));
        assertEquals(2, strip.indexAt(99f));
    }

    @Test
    public void aFingerPastTheMarksIsOnNone() {
        MarkStrip strip = new MarkStrip(3, 32f, 2f, 300f);
        assertEquals(MarkStrip.NONE, strip.indexAt(-1f));
        assertEquals(MarkStrip.NONE, strip.indexAt(101f));
        assertEquals(MarkStrip.NONE, new MarkStrip(0, 32f, 2f, 300f).indexAt(0f));
    }

    @Test
    public void theNearestMarkClampsToTheEnds() {
        MarkStrip strip = new MarkStrip(3, 32f, 2f, 300f);
        assertEquals(0, strip.nearestIndex(-50f));
        assertEquals(2, strip.nearestIndex(250f));
        assertEquals(1, strip.nearestIndex(50f));
        assertEquals(MarkStrip.NONE, new MarkStrip(0, 32f, 2f, 300f).nearestIndex(10f));
    }

    @Test
    public void aCellsCentreIsHalfwayAlongIt() {
        MarkStrip strip = new MarkStrip(2, 32f, 2f, 300f);
        assertEquals(16f, strip.cellCentre(0), DELTA);
        assertEquals(50f, strip.cellCentre(1), DELTA);
    }

    @Test
    public void cellsOfTheirOwnWidthsPackOneGapApart() {
        MarkStrip strip = new MarkStrip(new float[] {50f, 70f, 44f}, 2f, 300f);
        assertEquals(0f, strip.cellStart(0), DELTA);
        assertEquals(52f, strip.cellStart(1), DELTA);
        assertEquals(122f, strip.cellEnd(1), DELTA);
        assertEquals(168f, strip.packedLength(), DELTA);
        assertEquals("the narrowest", 44f, strip.cellWidth(), DELTA);
        assertEquals(87f, strip.cellCentre(1), DELTA);
    }

    @Test
    public void cellsOfTheirOwnWidthsShrinkAlikeWhenTheyDoNotFit() {
        MarkStrip strip = new MarkStrip(new float[] {100f, 50f}, 2f, 77f);
        assertEquals(77f, strip.packedLength(), DELTA);
        assertEquals(50f, strip.cellEnd(0), DELTA);
        assertEquals(25f, strip.cellEnd(1) - strip.cellStart(1), DELTA);
    }

    @Test
    public void aFingerFindsTheMarkOfItsOwnWidth() {
        MarkStrip strip = new MarkStrip(new float[] {20f, 80f, 20f}, 4f, 300f);
        assertEquals(0, strip.indexAt(21f));
        assertEquals(1, strip.indexAt(23f));
        assertEquals(1, strip.indexAt(105f));
        assertEquals(2, strip.indexAt(107f));
        assertEquals(2, strip.nearestIndex(500f));
    }
}
