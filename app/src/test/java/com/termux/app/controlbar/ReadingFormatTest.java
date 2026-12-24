package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ReadingFormatTest {

    @Test
    public void aRealZeroIsAReadingAndAnUnknownOneIsNeverZero() {
        assertEquals(0, ReadingFormat.percent(0));
        assertEquals(42, ReadingFormat.percent(42));
        assertEquals(100, ReadingFormat.percent(104));
        assertEquals(ReadingGlyphs.UNKNOWN, ReadingFormat.percent(-7));
    }

    @Test
    public void theWeatherIsWholeDegreesInTheChosenScale() {
        assertEquals("21°", ReadingFormat.weather(true, 21.4, false));
        assertEquals("71°", ReadingFormat.weather(true, 21.4, true));
        assertEquals("", ReadingFormat.weather(false, 21.4, false));
    }
}
