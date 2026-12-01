package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** A tap on one glyph of the status group opens the popover on its tab (#494). */
public class ReadingGlyphHitTest {

    private static final float NAN = Float.NaN;

    @Test public void alongARowEachGlyphTakesItsHalfOfTheGaps() {
        assertEquals(ReadingKind.CPU, ReadingGlyphHit.kindAt(5f, 0f, 10f, 40f, 70f, 90f, NAN));
        assertEquals(ReadingKind.CPU, ReadingGlyphHit.kindAt(24f, 0f, 10f, 40f, 70f, 90f, NAN));
        assertEquals(ReadingKind.RAM, ReadingGlyphHit.kindAt(26f, 0f, 10f, 40f, 70f, 90f, NAN));
        assertEquals(ReadingKind.BATTERY, ReadingGlyphHit.kindAt(60f, 0f, 10f, 40f, 70f, 90f, NAN));
        assertEquals(ReadingKind.WEATHER, ReadingGlyphHit.kindAt(95f, 0f, 10f, 40f, 70f, 90f, NAN));
    }

    @Test public void withNoWeatherThePastTheBatteryIsTheBattery() {
        assertEquals(ReadingKind.BATTERY, ReadingGlyphHit.kindAt(200f, 0f, 10f, 40f, 70f, NAN, NAN));
    }

    @Test public void downTheRailTheWeatherIsItsOwnLine() {
        assertEquals(ReadingKind.WEATHER, ReadingGlyphHit.kindAt(5f, 30f, 10f, 40f, 70f, NAN, 25f));
        assertEquals(ReadingKind.CPU, ReadingGlyphHit.kindAt(5f, 10f, 10f, 40f, 70f, NAN, 25f));
    }
}
