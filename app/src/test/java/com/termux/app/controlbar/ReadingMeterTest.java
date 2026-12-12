package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ReadingMeterTest {

    @Test public void aMeterFillsItsShareAndAnUnknownOneNothing() {
        assertEquals(11f, ReadingMeter.fillPx(22f, 50), 0.001f);
        assertEquals(22f, ReadingMeter.fillPx(22f, 140), 0.001f);
        assertEquals(0f, ReadingMeter.fillPx(22f, ReadingGlyphs.UNKNOWN), 0f);
    }

}
