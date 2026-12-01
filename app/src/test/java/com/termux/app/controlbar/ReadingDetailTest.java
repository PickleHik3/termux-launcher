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
    public void valuesWidenEachCellAndKeepTheGlyphsAtTheirCellsStart() {
        float[] glyphs = new float[ReadingSpread.SIZE];
        float[] values = new float[ReadingSpread.SIZE];
        ReadingSpread.layout(glyphs, DENSITY, 0f, 1f);
        ReadingSpread.layout(values, DENSITY, 0f, 1f, 40f);
        assertEquals(glyphs[ReadingSpread.CPU_CENTRE], values[ReadingSpread.CPU_CENTRE], 0f);
        assertEquals(glyphs[ReadingSpread.RAM_CENTRE] + 40f, values[ReadingSpread.RAM_CENTRE], 1e-4f);
        assertEquals(glyphs[ReadingSpread.BATTERY_CENTRE] + 80f, values[ReadingSpread.BATTERY_CENTRE], 1e-4f);
        assertEquals(glyphs[ReadingSpread.LINE_WIDTH] + 120f, values[ReadingSpread.LINE_WIDTH], 1e-4f);
    }

    /** A 412 dp top row at 1.3x font scale: the widest value is about 34 dp, and the pill still fits beside the page segments. */
    @Test
    public void valuesFitATopRowAt412dpWithLargeText() {
        float widest = 34f * DENSITY;
        float pill = ReadingSpread.pillWidthPx(108f * DENSITY, DENSITY, 0f, 1f, 12f * DENSITY,
            ReadingDetail.valuePx(true, DENSITY, widest));
        float room = ReadingDetail.roomPx((412f - 2 * 16f) * DENSITY, 48f * DENSITY, 60f * DENSITY, 3, 8f * DENSITY);
        assertTrue(ReadingDetail.showValues(true, false, pill, room));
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
