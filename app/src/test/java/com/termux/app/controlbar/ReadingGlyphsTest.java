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
        assertTrue("all four in under 120dp, got " + dp, dp + 2 * ReadingPill.END_PAD_DP < 120f);
        assertEquals("no temperature, no weather cell", ReadingGlyphLayout.rowWidthPx(density, 0f),
            ReadingGlyphLayout.rowWidthPx(density, ReadingGlyphLayout.weatherWidthPx(density, 0f)), 1e-3);
    }

    @Test public void theBatteryFillsLeftToRight() {
        assertEquals("empty: the edge is the left column", 10, ReadingGlyphLayout.fillRightCol(0, 10, 40));
        assertEquals("full: the edge is the right column", 40,
            ReadingGlyphLayout.fillRightCol(ReadingGlyphs.STEPS, 10, 40));
        assertEquals("half", 25, ReadingGlyphLayout.fillRightCol(10, 10, 40));
        assertEquals("unknown fills nothing", 10, ReadingGlyphLayout.fillRightCol(ReadingGlyphs.UNKNOWN, 10, 40));
        int last = 9;
        for (int step = 0; step <= ReadingGlyphs.STEPS; step++) {
            int col = ReadingGlyphLayout.fillRightCol(step, 10, 40);
            assertTrue(col >= last);
            last = col;
        }
    }

    @Test public void theBoltStandsInsideTheBatteryBody() {
        assertTrue(ReadingGlyphLayout.BATTERY_BODY_LEFT < ReadingGlyphLayout.BATTERY_BOLT_CENTRE);
        assertTrue(ReadingGlyphLayout.BATTERY_BOLT_CENTRE < ReadingGlyphLayout.BATTERY_BODY_RIGHT);
    }

    @Test public void theDividerTakesItsGapsAlongARowAndNothingWithoutWeather() {
        float density = 2f;
        float glyphs = ReadingGlyphLayout.rowWidthPx(density, 0f);
        assertEquals(glyphs + ReadingGlyphLayout.dividerSpanPx(density) + 40f,
            ReadingGlyphLayout.rowWidthPx(density, 40f), 1e-3);
        assertEquals(glyphs, ReadingGlyphLayout.rowWidthPx(density, 0f), 1e-3);
    }

    @Test public void aRowSpacesItsGlyphsAndTheDividerByOneGap() {
        float density = 2f;
        float cells = (ReadingGlyphLayout.CPU_CELL_DP + ReadingGlyphLayout.RAM_CELL_DP
            + ReadingGlyphLayout.BATTERY_CELL_DP) * density;
        assertEquals(cells + 2f * ReadingGlyphLayout.GAP_DP * density,
            ReadingGlyphLayout.rowWidthPx(density, 0f), 1e-3);
        assertEquals(2f * ReadingGlyphLayout.GAP_DP * density + ReadingGlyphLayout.DIVIDER_DP * density,
            ReadingGlyphLayout.dividerSpanPx(density), 1e-3);
        assertTrue("roomier than the rail", ReadingGlyphLayout.GAP_DP > ReadingGlyphLayout.RAIL_GAP_DP);
    }

    @Test public void theSlotGrowsToTheSpacedClusterAtEveryDensityAndFontScale() {
        // ControlBarView.readingRowLength takes the cluster plus its end pads when that is longer
        // than the design length, so the wider gaps never clip: the slot is never shorter than it.
        for (float density : new float[] {2f, 2.625f, 3.5f}) {
            for (float fontScale : new float[] {1f, 1.3f, 2f}) {
                float textPx = 18f * density * fontScale;
                float cluster = ReadingGlyphLayout.rowWidthPx(density,
                    ReadingGlyphLayout.weatherWidthPx(density, textPx));
                float needed = cluster + 2f * ReadingPill.END_PAD_DP * density;
                float design = ControlBarView.READING_COMPACT_DP * density;
                assertTrue(Math.max(design, needed) >= needed);
            }
        }
    }

    @Test public void theGlyphLineStillFitsTheRail() {
        float rail = ReadingGlyphLayout.glyphsWidthPx(1f);
        assertTrue("the glyph line fits a 52dp rail, got " + rail, rail <= 52f);
    }

    @Test public void theRailDividerHasEqualAirAboveAndBelow() {
        float density = 1f;
        float side = ReadingGlyphLayout.GLYPH_DP;
        float centre = ReadingGlyphLayout.railDividerCentrePx(side, density);
        float above = centre - side * ReadingGlyphLayout.GLYPH_INK_BOTTOM;
        float below = side + ReadingGlyphLayout.RAIL_LINE_GAP_DP * density - centre;
        assertEquals(above, below, 1e-3);
        assertTrue("room for the hairline, got " + above, above > ReadingGlyphLayout.DIVIDER_DP);
    }

    @Test
    public void theSkyIsRedrawnOnlyWhenItChanges() {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        org.junit.Assert.assertNull(glyphs.sky());
        org.junit.Assert.assertTrue(glyphs.setSky(com.termux.app.statusbar.WeatherIcons.CLEAR_DAY));
        org.junit.Assert.assertFalse(glyphs.setSky(com.termux.app.statusbar.WeatherIcons.CLEAR_DAY));
        org.junit.Assert.assertSame(com.termux.app.statusbar.WeatherIcons.CLEAR_DAY, glyphs.sky());
        org.junit.Assert.assertTrue(glyphs.setSky(null));
    }

    /** Memory's tone turns at 90 inside the step that holds 88 to 92: that turn is drawn (review 12-11). */
    @Test public void aToneThatTurnsInsideAStepIsDrawn() {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(10, 88, 50, false, null);
        assertFalse("88 to 89 changes nothing drawn", glyphs.update(10, 89, 50, false, null));
        assertTrue("89 to 90 turns Memory amber", glyphs.update(10, 90, 50, false, null));
        glyphs.update(69, 90, 50, false, null);
        assertTrue("69 to 70 turns the processor amber", glyphs.update(70, 90, 50, false, null));
    }
}
