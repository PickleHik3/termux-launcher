package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** One line holds a glyph and its number whole, shrunk, or the glyph alone: never two lines. */
public class GlyphLineFitTest {

    private static final float DENSITY = 2.625f;

    @Test public void aPairThatFitsStandsAtFullSize() {
        assertEquals(1f, GlyphLineFit.scale(80f, 100f, DENSITY), 0f);
    }

    @Test public void aPairALittleTooWideShrinksToTheRoom() {
        float room = 100f - 2f * GlyphLineFit.EDGE_DP * DENSITY;
        float pair = room / 0.9f;
        assertEquals(0.9f, GlyphLineFit.scale(pair, 100f, DENSITY), 1e-4f);
    }

    @Test public void belowTheLeastSizeTheGlyphStandsAlone() {
        float room = 100f - 2f * GlyphLineFit.EDGE_DP * DENSITY;
        float pair = room / (GlyphLineFit.LEAST_SCALE * 0.99f);
        assertEquals(GlyphLineFit.GLYPH_ALONE, GlyphLineFit.scale(pair, 100f, DENSITY), 0f);
        assertEquals("exactly the least size still holds the number", GlyphLineFit.LEAST_SCALE,
            GlyphLineFit.scale(room / GlyphLineFit.LEAST_SCALE, 100f, DENSITY), 1e-4f);
    }

    @Test public void aCellWithNoRoomHoldsTheGlyphAlone() {
        assertEquals(GlyphLineFit.GLYPH_ALONE, GlyphLineFit.scale(10f, 1f, DENSITY), 0f);
    }

    /** The least size is the smallest a reading's number is drawn anywhere: the pane row's. */
    @Test public void theLeastSizeIsThePaneRowsReadingSize() {
        assertEquals(com.termux.app.statusbar.PaneRowPolicy.READING_SP,
            BarType.READING_SP * GlyphLineFit.LEAST_SCALE, 1e-4f);
    }

    @Test public void aReadingsNumberEndsBeforeItsUnit() {
        assertEquals(3, GlyphLineFit.bareEnd("100%"));
        assertEquals("a reading without the unit is its own number", 3, GlyphLineFit.bareEnd("31°"));
        assertEquals("the unit alone is not dropped to nothing", 1, GlyphLineFit.bareEnd("%"));
    }

    /** The unit goes only where the whole does not fit at the least size, and the number then does. */
    @Test public void theUnitGoesBeforeTheNumber() {
        float room = 100f - 2f * GlyphLineFit.EDGE_DP * DENSITY;
        float least = room / GlyphLineFit.LEAST_SCALE;
        assertFalse("a whole that shrinks to fit keeps its unit",
            GlyphLineFit.dropsUnit(least, least * 0.8f, 100f, DENSITY));
        assertTrue("a whole too wide even shrunk drops it",
            GlyphLineFit.dropsUnit(least * 1.1f, least * 0.9f, 100f, DENSITY));
        assertFalse("where the number does not fit either the glyph stands alone",
            GlyphLineFit.dropsUnit(least * 1.3f, least * 1.1f, 100f, DENSITY));
    }

    /** Minimal's caption shrinks to its cell rather than run into the next ("CPUMEM", pong 12-10 at font 2.0). */
    @Test public void aMinimalCaptionShrinksToItsCell() {
        assertEquals(1f, GlyphLineFit.captionScale(40f, 100f, DENSITY), 0f);
        float room = 100f - 2f * GlyphLineFit.EDGE_DP * DENSITY;
        float scale = GlyphLineFit.captionScale(room * 1.25f, 100f, DENSITY);
        assertEquals(0.8f, scale, 1e-4f);
        assertTrue("it fits after the shrink", room * 1.25f * scale <= room + 1e-3f);
        assertEquals(0f, GlyphLineFit.captionScale(10f, 1f, DENSITY), 0f);
    }

    /** A number over its meter shrinks to the room beside the glyph ("76%" cut at its "%", pong 12-10 at 1.3). */
    @Test public void aWidthShrinksToItsRoom() {
        assertEquals(1f, GlyphLineFit.fitScale(30f, 40f), 0f);
        assertEquals(0.5f, GlyphLineFit.fitScale(80f, 40f), 1e-6f);
        assertEquals(0f, GlyphLineFit.fitScale(80f, 0f), 0f);
    }
}
