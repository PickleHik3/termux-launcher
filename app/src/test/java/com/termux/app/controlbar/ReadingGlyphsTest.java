package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** What the glyph cluster draws, when that changes, and where a level's fill line falls. */
public class ReadingGlyphsTest {

    @Test public void aLevelIsDrawnInFivePercentSteps() {
        assertEquals(0, ReadingGlyphs.stepOf(0));
        assertEquals(0, ReadingGlyphs.stepOf(2));
        assertEquals(1, ReadingGlyphs.stepOf(3));
        assertEquals(10, ReadingGlyphs.stepOf(50));
        assertEquals(20, ReadingGlyphs.stepOf(98));
        assertEquals(20, ReadingGlyphs.stepOf(100));
        assertEquals(20, ReadingGlyphs.stepOf(140));
        assertEquals(ReadingGlyphs.UNKNOWN, ReadingGlyphs.stepOf(-1));
    }

    @Test public void aNumberWobblingInsideOneStepDrawsNothingNew() {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        assertTrue("the first numbers are new", glyphs.update(40, 61, 87, false, "21°"));
        assertFalse(glyphs.update(41, 60, 86, false, "21°"));
        assertEquals("the exact numbers are always the latest", 41, glyphs.cpu());
        assertEquals(60, glyphs.ram());
        assertEquals(86, glyphs.battery());
    }

    @Test public void aNewStepTheBoltOrTheTemperatureIsAChange() {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(40, 60, 80, false, "21°");
        assertTrue(glyphs.update(46, 60, 80, false, "21°"));
        assertTrue(glyphs.update(46, 60, 80, true, "21°"));
        assertTrue(glyphs.update(46, 60, 80, true, "22°"));
        assertTrue(glyphs.update(46, 60, 80, true, null));
        assertFalse(glyphs.update(46, 60, 80, true, ""));
        assertEquals("", glyphs.weather());
    }

    @Test public void aReadingThatArrivesIsAChangeAndOneThatLeavesToo() {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        assertFalse(glyphs.update(-1, -1, -1, false, null));
        assertTrue(glyphs.update(10, -1, -1, false, null));
        assertTrue(glyphs.update(-1, -1, -1, false, null));
    }

    @Test public void theFillLineClimbsFromTheBodysBottom() {
        assertEquals("empty: the line is the bottom row", 40, ReadingGlyphLayout.fillTopRow(0, 10, 40));
        assertEquals("full: the line is the top row", 10, ReadingGlyphLayout.fillTopRow(ReadingGlyphs.STEPS, 10, 40));
        assertEquals("half", 25, ReadingGlyphLayout.fillTopRow(10, 10, 40));
        assertEquals("unknown fills nothing", 40, ReadingGlyphLayout.fillTopRow(ReadingGlyphs.UNKNOWN, 10, 40));
        int last = 41;
        for (int step = 0; step <= ReadingGlyphs.STEPS; step++) {
            int row = ReadingGlyphLayout.fillTopRow(step, 10, 40);
            assertTrue(row <= last);
            last = row;
        }
    }

    @Test public void theClusterIsAboutAChipWide() {
        float density = 2.625f;
        float weather = ReadingGlyphLayout.weatherWidthPx(density, 18f * density);
        float dp = ReadingGlyphLayout.rowWidthPx(density, weather) / density;
        assertTrue("all four in under 100dp, got " + dp, dp + 2 * ReadingPill.END_PAD_DP < 108f);
        assertEquals("no temperature, no weather cell", ReadingGlyphLayout.glyphsWidthPx(density),
            ReadingGlyphLayout.rowWidthPx(density, ReadingGlyphLayout.weatherWidthPx(density, 0f)), 1e-3);
    }
}
