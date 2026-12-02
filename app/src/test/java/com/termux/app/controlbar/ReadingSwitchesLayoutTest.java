package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The reading switches in both status styles (calm bar, part 1's gaps): Expressive's glyphs take
 * no room when switched off, and a tap on either style opens the tab of a reading it shows.
 */
public class ReadingSwitchesLayoutTest {

    private static final float DENSITY = 2f;
    private static final float WEATHER_PX = 60f;
    private static final float NAN = Float.NaN;

    @Test public void allOnIsTheLayoutItWas() {
        float[] was = new float[ReadingSpread.SIZE];
        float[] now = new float[ReadingSpread.SIZE];
        ReadingSpread.layout(was, DENSITY, WEATHER_PX, 0.3f, 12f);
        ReadingSpread.layout(now, DENSITY, WEATHER_PX, 0.3f, 12f, true, true, true);
        for (int i = 0; i < ReadingSpread.SIZE; i++) assertEquals(was[i], now[i], 1e-4f);
    }

    @Test public void anOffGlyphTakesNoRoom() {
        float[] all = new float[ReadingSpread.SIZE];
        float[] noRam = new float[ReadingSpread.SIZE];
        ReadingSpread.layout(all, DENSITY, WEATHER_PX, 1f, 0f);
        ReadingSpread.layout(noRam, DENSITY, WEATHER_PX, 1f, 0f, true, false, true);
        assertTrue(Float.isNaN(noRam[ReadingSpread.RAM_CENTRE]));
        assertEquals(all[ReadingSpread.CPU_CENTRE], noRam[ReadingSpread.CPU_CENTRE], 1e-4f);
        float gap = ReadingSpread.gapDp(1f) * DENSITY;
        float saved = ReadingGlyphLayout.RAM_CELL_DP * DENSITY + gap;
        assertEquals(all[ReadingSpread.BATTERY_CENTRE] - saved, noRam[ReadingSpread.BATTERY_CENTRE], 1e-4f);
        assertEquals(all[ReadingSpread.LINE_WIDTH] - saved, noRam[ReadingSpread.LINE_WIDTH], 1e-4f);
        assertEquals(noRam[ReadingSpread.LINE_WIDTH],
            ReadingSpread.lineWidthPx(DENSITY, WEATHER_PX, 1f, 0f, true, false, true), 1e-4f);
        // The weather still ends the line.
        assertEquals(noRam[ReadingSpread.LINE_WIDTH], noRam[ReadingSpread.WEATHER_LEFT] + WEATHER_PX, 1e-4f);
    }

    @Test public void theWeatherAloneHasNoDivider() {
        float[] out = new float[ReadingSpread.SIZE];
        ReadingSpread.layout(out, DENSITY, WEATHER_PX, 1f, 0f, false, false, false);
        assertTrue(Float.isNaN(out[ReadingSpread.DIVIDER_LEFT]));
        assertEquals(0f, out[ReadingSpread.WEATHER_LEFT], 0f);
        assertEquals(WEATHER_PX, out[ReadingSpread.LINE_WIDTH], 0f);
    }

    @Test public void theExpressivePillShrinksOnlyToItsDesignLength() {
        float design = 108f * DENSITY;
        float pad = 12f * DENSITY;
        float all = ReadingSpread.pillWidthPx(design, DENSITY, WEATHER_PX, 1f, pad, 40f);
        float one = ReadingSpread.pillWidthPx(design, DENSITY, WEATHER_PX, 1f, pad, 40f, false, false, true);
        assertTrue(one < all);
        assertTrue(one >= design);
    }

    @Test public void anExpressiveTapSkipsAnOffGlyph() {
        // RAM off: a tap where it would have stood goes to the nearer glyph that is on.
        assertEquals(ReadingKind.CPU, ReadingGlyphHit.kindAt(20f, 0f, 10f, NAN, 70f, 90f, NAN));
        assertEquals(ReadingKind.BATTERY, ReadingGlyphHit.kindAt(50f, 0f, 10f, NAN, 70f, 90f, NAN));
        assertEquals(ReadingKind.WEATHER, ReadingGlyphHit.kindAt(95f, 0f, 10f, NAN, 70f, 90f, NAN));
        // Only the weather shown.
        assertEquals(ReadingKind.WEATHER, ReadingGlyphHit.kindAt(5f, 0f, NAN, NAN, NAN, 0f, NAN));
        assertNull(ReadingGlyphHit.kindAt(5f, 0f, NAN, NAN, NAN, NAN, NAN));
    }

    /** Calm: meters 0..22 and 30..52, the battery 70..120, the weather 128..190 (px). */
    @Test public void aCalmTapOpensThePartUnderIt() {
        assertEquals(ReadingKind.CPU, calm(5f, true, true));
        assertEquals(ReadingKind.RAM, calm(40f, true, true));
        // The battery's percent, past its glyph, is still the battery's (not the weather's).
        assertEquals(ReadingKind.BATTERY, calm(115f, true, true));
        assertEquals(ReadingKind.WEATHER, calm(130f, true, true));
        // Between two parts: the nearer.
        assertEquals(ReadingKind.BATTERY, calm(123f, true, true));
    }

    @Test public void aCalmTapNeverOpensAnOffMeter() {
        // The processor off: its place is empty, the nearest shown part takes the tap.
        assertEquals(ReadingKind.RAM, calm(5f, false, true));
        assertEquals(ReadingKind.CPU, calm(40f, true, false));
        assertNull(ReadingGlyphHit.nearest(5f, NAN, NAN, NAN, NAN, NAN, NAN, NAN, NAN, ReadingKind.WEATHER));
    }

    private static ReadingKind calm(float x, boolean cpu, boolean ram) {
        return ReadingGlyphHit.nearest(x, cpu ? 0f : NAN, cpu ? 22f : NAN, ram ? 30f : NAN, ram ? 52f : NAN,
            70f, 120f, 128f, 190f, ReadingKind.WEATHER);
    }
}
