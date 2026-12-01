package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The Workspace bar's miniatures (spec "The tiling wall", The Workspace bar): a cell per bay in
 * its real shape, from the strip's start; a tap picks the pane under the finger, a slide along
 * them moves between bays (each bay standing for its lit window, else its first).
 */
public class MarkStripBaysTest {

    private static final float EPS = 0.01f;

    /** A T (marks 0, 1, 2) and a lone window (mark 3); 1:2 bays, 40 px tall cells, 6 px gaps. */
    private static MarkStrip strip(int lit) {
        int[] bayOf = {0, 0, 0, 1};
        float[] panes = {
            0f, 0f, 1f, 0.5f,
            0f, 0.5f, 0.5f, 1f,
            0.5f, 0.5f, 1f, 1f,
            0f, 0f, 1f, 1f};
        return MarkStrip.bays(bayOf, panes, new float[] {0.5f, 0.5f}, lit, 40f, 6f, 1000f);
    }

    @Test
    public void eachBayIsACellAsWideAsItsShape() {
        MarkStrip strip = strip(-1);
        assertTrue(strip.isBays());
        assertEquals(4, strip.count());
        assertEquals(2, strip.bayCount());
        assertEquals(0f, strip.bayStart(0), EPS);
        assertEquals(20f, strip.bayEnd(0), EPS);
        assertEquals(26f, strip.bayStart(1), EPS);
        assertEquals(46f, strip.packedLength(), EPS);
    }

    @Test
    public void eachMarkIsItsPaneInItsBay() {
        MarkStrip strip = strip(-1);
        assertEquals(0f, strip.cellStart(0), EPS);
        assertEquals(20f, strip.cellEnd(0), EPS);
        assertEquals(10f, strip.cellStart(2), EPS);
        assertEquals(0.5f, strip.acrossStart(2), EPS);
        assertEquals(26f, strip.cellStart(3), EPS);
    }

    @Test
    public void aTapPicksThePaneUnderTheFinger() {
        MarkStrip strip = strip(-1);
        assertEquals(0, strip.indexAt(15f, 0.2f));
        assertEquals(1, strip.indexAt(5f, 0.8f));
        assertEquals(2, strip.indexAt(15f, 0.8f));
        assertEquals(3, strip.indexAt(30f, 0.5f));
        assertEquals(MarkStrip.NONE, strip.indexAt(80f, 0.5f));
    }

    @Test
    public void aSlideMovesBetweenBaysEachStandingForItsLitWindow() {
        assertEquals("its first, with none lit", 0, strip(-1).indexAt(15f));
        assertEquals("the lit one", 2, strip(2).indexAt(5f));
        assertEquals(3, strip(2).nearestIndex(500f));
    }

    @Test
    public void tooManyBaysNarrowAlike() {
        int[] bayOf = {0, 1, 2};
        float[] panes = {0f, 0f, 1f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 1f};
        MarkStrip strip = MarkStrip.bays(bayOf, panes, new float[] {1f, 1f, 1f}, -1, 40f, 6f, 60f);
        assertEquals(60f, strip.packedLength(), EPS);
    }

    // ---- down the rail: the row's strip turned a quarter ----

    /** {@code panes} with each pane's x and y swapped: the same bays seen turned. */
    private static float[] turned(float[] panes) {
        float[] out = new float[panes.length];
        for (int i = 0; i < panes.length; i += 4) {
            out[i] = panes[i + 1];
            out[i + 1] = panes[i];
            out[i + 2] = panes[i + 3];
            out[i + 3] = panes[i + 2];
        }
        return out;
    }

    private static void assertSameCells(MarkStrip row, MarkStrip rail) {
        assertEquals(row.count(), rail.count());
        assertEquals(row.bayCount(), rail.bayCount());
        for (int b = 0; b < row.bayCount(); b++) {
            assertEquals(row.bayStart(b), rail.bayStart(b), EPS);
            assertEquals(row.bayEnd(b), rail.bayEnd(b), EPS);
        }
        for (int i = 0; i < row.count(); i++) {
            assertEquals(row.cellStart(i), rail.cellStart(i), EPS);
            assertEquals(row.cellEnd(i), rail.cellEnd(i), EPS);
            assertEquals(row.acrossStart(i), rail.acrossStart(i), EPS);
            assertEquals(row.acrossEnd(i), rail.acrossEnd(i), EPS);
        }
        assertEquals(row.packedLength(), rail.packedLength(), EPS);
    }

    @Test
    public void downTheRailTheSameBaysGiveTheRowsCellsTurned() {
        int[] bayOf = {0, 0, 0, 1};
        float[] panes = {
            0f, 0f, 1f, 0.5f,
            0f, 0.5f, 0.5f, 1f,
            0.5f, 0.5f, 1f, 1f,
            0f, 0f, 1f, 1f};
        float[] aspects = {2f, 1.25f};
        // The rail's bays of aspect a are the row's bays of aspect 1/a with x and y swapped.
        MarkStrip rail = MarkStrip.bays(bayOf, panes, aspects, 2, 32f, 6f, 1000f, true);
        MarkStrip row = MarkStrip.bays(bayOf, turned(panes), new float[] {0.5f, 0.8f}, 2, 32f, 6f, 1000f);
        assertSameCells(row, rail);
        // Squeezed past the room, both shorten alike.
        assertSameCells(MarkStrip.bays(bayOf, turned(panes), new float[] {0.5f, 0.8f}, 2, 32f, 6f, 30f),
            MarkStrip.bays(bayOf, panes, aspects, 2, 32f, 6f, 30f, true));
    }

    @Test
    public void downTheRailABaysBreadthIsFixedAndItsLengthFollowsItsShape() {
        int[] bayOf = {0, 1};
        float[] panes = {0f, 0f, 1f, 1f, 0f, 0f, 1f, 1f};
        MarkStrip rail = MarkStrip.bays(bayOf, panes, new float[] {2f, 0.5f}, -1, 32f, 6f, 1000f, true);
        assertEquals("a landscape bay is short along the rail", 16f, rail.bayEnd(0), EPS);
        assertEquals(22f, rail.bayStart(1), EPS);
        assertEquals("a portrait bay is long", 86f, rail.bayEnd(1), EPS);
    }

    @Test
    public void downTheRailATapPicksThePaneUnderTheFingerAcrossIt() {
        // A bay split left and right: across the rail is x, so the fraction picks the side.
        int[] bayOf = {0, 0};
        float[] panes = {0f, 0f, 0.5f, 1f, 0.5f, 0f, 1f, 1f};
        MarkStrip rail = MarkStrip.bays(bayOf, panes, new float[] {1f}, -1, 32f, 6f, 1000f, true);
        assertEquals(0, rail.indexAt(16f, 0.2f));
        assertEquals(1, rail.indexAt(16f, 0.8f));
        assertEquals(0f, rail.cellStart(1), EPS);
        assertEquals(32f, rail.cellEnd(1), EPS);
    }
}
