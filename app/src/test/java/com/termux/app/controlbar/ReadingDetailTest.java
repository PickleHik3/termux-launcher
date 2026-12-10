package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Indicators' values are a wish (#493): they stand only where the pill holding them fits its line. */
public class ReadingDetailTest {

    private static final float DENSITY = 2.75f;

    @Test
    public void glyphsAddNothingToACell() {
        assertEquals(0f, ReadingDetail.valuePx(false, DENSITY, 30f), 0f);
        assertEquals(ReadingDetail.VALUE_GAP_DP * DENSITY + 30f, ReadingDetail.valuePx(true, DENSITY, 30f), 1e-4f);
    }

    @Test
    public void valuesStandOnlyAlongARowAndWhereTheyFit() {
        assertTrue(ReadingDetail.showValues(true, false, 200f, 200f));
        assertFalse(ReadingDetail.showValues(true, false, 201f, 200f));
        assertFalse(ReadingDetail.showValues(true, true, 100f, 200f));
        assertFalse(ReadingDetail.showValues(false, false, 100f, 200f));
    }

    @Test
    public void roomIsTheLineLessTheOtherZonesTheFillAndTheGaps() {
        assertEquals(1000f - 200f - 300f - 2 * 10f, ReadingDetail.roomPx(1000f, 200f, 300f, 3, 10f), 1e-4f);
    }

    @Test
    public void aValueReadsAsAPercentOrADash() {
        assertEquals("23%", ReadingDetail.text(23));
        assertEquals("100%", ReadingDetail.text(140));
        assertEquals("–", ReadingDetail.text(ReadingGlyphs.UNKNOWN));
    }

    @Test
    public void withValuesAWholePercentRedraws() {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(40, 50, 60, false, null);
        assertFalse(glyphs.update(41, 50, 60, false, null));
        glyphs.setValues(true);
        assertTrue(glyphs.update(42, 50, 60, false, null));
        assertEquals("42%", glyphs.cpuText());
    }
}
