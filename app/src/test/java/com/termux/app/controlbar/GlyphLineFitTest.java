package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The pairs on one line share one size: whole, shrunk together, bare of their units together, or
 * some glyphs alone at the size the rest share. Never two lines, never neighbours of two sizes.
 */
public class GlyphLineFitTest {

    private static final float EDGE = 5f;
    private static final float CELL = 100f;
    private static final float ROOM = CELL - 2f * EDGE;

    private static GlyphLineFit.Line line(float[] whole, float[] bare) {
        float[] cells = new float[whole.length];
        java.util.Arrays.fill(cells, CELL);
        GlyphLineFit.Line out = new GlyphLineFit.Line();
        GlyphLineFit.line(whole, bare, cells, whole.length, EDGE, GlyphLineFit.LEAST_SCALE, out);
        return out;
    }

    @Test public void pairsThatFitStandAtFullSize() {
        GlyphLineFit.Line fit = line(new float[] {60f, 80f}, new float[] {50f, 70f});
        assertEquals(1f, fit.scale, 0f);
        assertFalse(fit.bare);
    }

    /** "8%" and "70%" side by side in cramped cells stand at one size (pong 12-10, 22.png). */
    @Test public void oneWidePairShrinksItsWholeLine() {
        GlyphLineFit.Line fit = line(new float[] {80f, ROOM / 0.8f}, new float[] {70f, 85f});
        assertEquals(0.8f, fit.scale, 1e-4f);
        assertFalse("a shrink that holds keeps every unit", fit.bare);
    }

    /** Memory dropped its "%" beside a CPU that kept it (pong 12-10, 24.png): the line drops them together. */
    @Test public void theUnitsGoTogether() {
        float tooWide = ROOM / (GlyphLineFit.LEAST_SCALE * 0.9f);
        GlyphLineFit.Line fit = line(new float[] {80f, tooWide}, new float[] {70f, ROOM / 0.9f});
        assertTrue(fit.bare);
        assertEquals(0.9f, fit.scale, 1e-4f);
    }

    @Test public void aPairThatHoldsNoRoomStandsAsItsGlyphAtTheLinesSize() {
        float hopeless = ROOM / (GlyphLineFit.LEAST_SCALE * 0.5f);
        GlyphLineFit.Line fit = line(new float[] {ROOM / 0.85f, hopeless}, new float[] {ROOM / 0.9f, hopeless});
        assertTrue(fit.bare);
        assertEquals("the pairs that fit set the size", 0.9f, fit.scale, 1e-4f);
        assertTrue(GlyphLineFit.alone(hopeless, CELL, EDGE, fit));
        assertFalse(GlyphLineFit.alone(ROOM / 0.9f, CELL, EDGE, fit));
    }

    @Test public void whenNothingFitsEveryGlyphStandsAtFullSize() {
        float hopeless = ROOM / (GlyphLineFit.LEAST_SCALE * 0.5f);
        GlyphLineFit.Line fit = line(new float[] {hopeless}, new float[] {hopeless});
        assertEquals(1f, fit.scale, 0f);
        assertTrue(GlyphLineFit.alone(hopeless, CELL, EDGE, fit));
    }

    @Test public void aNumberWithoutAUnitDropsNothing() {
        float tooWide = ROOM / (GlyphLineFit.LEAST_SCALE * 0.9f);
        GlyphLineFit.Line fit = line(new float[] {tooWide}, new float[] {tooWide});
        assertFalse(fit.bare);
    }

    /** The least size is the smallest a reading's number is drawn anywhere: the pane row's. */
    @Test public void theLeastSizeIsThePaneRowsReadingSize() {
        assertEquals(com.termux.app.statusbar.PaneRowPolicy.READING_SP,
            BarType.READING_SP * GlyphLineFit.LEAST_SCALE, 1e-4f);
    }

    /**
     * A larger font never takes a number away: the least size stays the pane row's at font scale
     * 1, so as the font grows the pair may shrink further before its number goes (pong 2026-12-11:
     * Weather and Battery lost their numbers at 1.3 with room beside them, every number at 2.0).
     */
    @Test public void theLeastSizeHoldsStillAsTheFontGrows() {
        assertEquals(GlyphLineFit.LEAST_SCALE, GlyphLineFit.leastScale(1f), 1e-6f);
        assertEquals(GlyphLineFit.LEAST_SCALE / 1.3f, GlyphLineFit.leastScale(1.3f), 1e-6f);
        assertEquals(GlyphLineFit.LEAST_SCALE / 2f, GlyphLineFit.leastScale(2f), 1e-6f);
        assertEquals("a font below 1 keeps its own least size",
            GlyphLineFit.LEAST_SCALE, GlyphLineFit.leastScale(0.85f), 1e-6f);
    }

    /** A pair that needs less than the old least size keeps its number at a larger font. */
    @Test public void atALargerFontAPairShrinksPastTheOldLeastSize() {
        float needs = ROOM / (GlyphLineFit.LEAST_SCALE * 0.8f);
        float[] cells = {CELL};
        GlyphLineFit.Line fit = new GlyphLineFit.Line();
        GlyphLineFit.line(new float[] {needs}, new float[] {needs}, cells, 1, EDGE,
            GlyphLineFit.leastScale(1.3f), fit);
        assertFalse("the number stands", GlyphLineFit.alone(needs, CELL, EDGE, fit));
        assertEquals(GlyphLineFit.LEAST_SCALE * 0.8f, fit.scale, 1e-4f);
    }

    @Test public void aReadingsNumberEndsBeforeItsUnit() {
        assertEquals(3, GlyphLineFit.bareEnd("100%"));
        assertEquals("a reading without the unit is its own number", 3, GlyphLineFit.bareEnd("31°"));
        assertEquals("the unit alone is not dropped to nothing", 1, GlyphLineFit.bareEnd("%"));
    }

    /** Minimal's caption shrinks to its cell rather than run into the next ("CPUMEM", pong 12-10 at font 2.0). */
    @Test public void aMinimalCaptionShrinksToItsCell() {
        assertEquals(1f, GlyphLineFit.captionScale(40f, CELL, EDGE), 0f);
        float scale = GlyphLineFit.captionScale(ROOM * 1.25f, CELL, EDGE);
        assertEquals(0.8f, scale, 1e-4f);
        assertEquals(0f, GlyphLineFit.captionScale(10f, 1f, EDGE), 0f);
    }

    /** A number over its meter shrinks to the room beside the glyph ("76%" cut at its "%", pong 12-10 at 1.3). */
    @Test public void aWidthShrinksToItsRoom() {
        assertEquals(1f, GlyphLineFit.fitScale(30f, 40f), 0f);
        assertEquals(0.5f, GlyphLineFit.fitScale(80f, 40f), 1e-6f);
        assertEquals(0f, GlyphLineFit.fitScale(80f, 0f), 0f);
    }
}
