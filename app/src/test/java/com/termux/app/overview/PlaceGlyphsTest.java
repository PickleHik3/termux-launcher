package com.termux.app.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.overview.PlaceGlyphs.Kind;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class PlaceGlyphsTest {

    @Test
    public void bothShowWhileNeitherIsPlaced() {
        assertEquals(Arrays.asList(Kind.AI_PAGE, Kind.DISPLAY), PlaceGlyphs.shown(true, false, true, false));
    }

    @Test
    public void aPlacedPlaceLeavesTheHeader() {
        assertEquals(Collections.singletonList(Kind.DISPLAY), PlaceGlyphs.shown(true, true, true, false));
        assertEquals(Collections.singletonList(Kind.AI_PAGE), PlaceGlyphs.shown(true, false, true, true));
        assertTrue(PlaceGlyphs.shown(true, true, true, true).isEmpty());
    }

    @Test
    public void aPlaceThatCannotBeAddedHereShowsNoGlyph() {
        // The AI page off but Home not shown (the wall would not lay it out); no Display editor.
        assertTrue(PlaceGlyphs.shown(false, false, false, false).isEmpty());
    }

    @Test
    public void theAiPageTakesOnlyOnHomesRow() {
        assertTrue(PlaceGlyphs.takes(Kind.AI_PAGE, true));
        assertFalse(PlaceGlyphs.takes(Kind.AI_PAGE, false));
        assertTrue(PlaceGlyphs.takes(Kind.DISPLAY, false));
        assertTrue(PlaceGlyphs.takes(Kind.DISPLAY, true));
    }

    @Test
    public void theDisplayLandsBeforeOrAfterTheRowUnderTheFinger() {
        assertEquals(1, PlaceGlyphs.displayNumber(true, 0, false));
        assertEquals(1, PlaceGlyphs.displayNumber(true, 0, true));
        assertEquals(2, PlaceGlyphs.displayNumber(false, 2, false));
        assertEquals(3, PlaceGlyphs.displayNumber(false, 2, true));
        assertEquals(1, PlaceGlyphs.displayNumber(false, 1, false));
    }
}
