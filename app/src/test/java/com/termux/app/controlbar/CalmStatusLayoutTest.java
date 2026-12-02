package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CalmStatusLayoutTest {

    private final float[] out = new float[CalmStatusLayout.SIZE];

    @Test public void everyPartStandsInOrderWithTheDividerAfterTheMeters() {
        float battery = CalmStatusLayout.glyphCellPx(1f, 24f, true);
        float tail = CalmStatusLayout.glyphCellPx(1f, 20f, true);
        CalmStatusLayout.layout(out, 1f, true, true, battery, tail);
        assertEquals(0f, out[CalmStatusLayout.CPU_LEFT], 0f);
        assertEquals(30f, out[CalmStatusLayout.RAM_LEFT], 0f);
        assertEquals(60f, out[CalmStatusLayout.DIVIDER_LEFT], 0f);
        assertEquals(69f, out[CalmStatusLayout.BATTERY_LEFT], 0f);
        assertEquals(69f + 43f + 8f, out[CalmStatusLayout.TAIL_LEFT], 0f);
        assertEquals(69f + 43f + 8f + 39f, out[CalmStatusLayout.WIDTH], 0f);
    }

    @Test public void aReadingThatIsOffTakesNoRoom() {
        CalmStatusLayout.layout(out, 2f, false, true, 0f, 0f);
        assertTrue(Float.isNaN(out[CalmStatusLayout.CPU_LEFT]));
        assertEquals(0f, out[CalmStatusLayout.RAM_LEFT], 0f);
        assertTrue("no divider with nothing after the meters", Float.isNaN(out[CalmStatusLayout.DIVIDER_LEFT]));
        assertEquals(44f, out[CalmStatusLayout.WIDTH], 0f);
    }

    @Test public void withNoMetersThereIsNoDivider() {
        CalmStatusLayout.layout(out, 1f, false, false, 30f, 0f);
        assertTrue(Float.isNaN(out[CalmStatusLayout.DIVIDER_LEFT]));
        assertEquals(0f, out[CalmStatusLayout.BATTERY_LEFT], 0f);
        assertEquals(30f, out[CalmStatusLayout.WIDTH], 0f);
    }

    @Test public void aMeterFillsItsShareAndAnUnknownOneNothing() {
        assertEquals(11f, CalmStatusLayout.fillPx(22f, 50), 0.001f);
        assertEquals(22f, CalmStatusLayout.fillPx(22f, 140), 0.001f);
        assertEquals(0f, CalmStatusLayout.fillPx(22f, ReadingGlyphs.UNKNOWN), 0f);
    }

    @Test public void valuesReplaceTheMeterCaptionsAndGlyphsKeepThem() {
        org.junit.Assert.assertEquals("23%", CalmStatusLayout.caption(true, "CPU", "23%"));
        org.junit.Assert.assertEquals("CPU", CalmStatusLayout.caption(false, "CPU", "23%"));
        org.junit.Assert.assertEquals("CPU", CalmStatusLayout.caption(true, "CPU", ""));
    }
}
