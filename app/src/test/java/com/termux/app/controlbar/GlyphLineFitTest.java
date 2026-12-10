package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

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
}
