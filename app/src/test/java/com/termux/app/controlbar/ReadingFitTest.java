package com.termux.app.controlbar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The readings block in a grid span: only whole readings, inside the span. */
public class ReadingFitTest {

    private static final float DENSITY = 2.625f;
    private static final float PAD = 8f * DENSITY;
    private static final float WEATHER = (ReadingGlyphLayout.WEATHER_ICON_DP + ReadingGlyphLayout.WEATHER_GAP_DP)
        * DENSITY + 28f * DENSITY;
    private static final float VALUE = ReadingDetail.VALUE_GAP_DP * DENSITY + 26f * DENSITY;

    private static float line(ReadingFit fit) {
        return ReadingSpread.lineWidthPx(DENSITY, fit.weather ? WEATHER : 0f, 1f, fit.values ? VALUE : 0f,
            fit.cpu, fit.ram, fit.battery) + 2f * PAD;
    }

    @Test
    public void whatIsShownFitsTheSpanAtEverySize() {
        int[] widths = {411, 360};
        int[] cells = {10, 12};
        int[] spans = {2, 3};
        for (int w : widths) {
            for (int n : cells) {
                for (int span : spans) {
                    float room = (w - 32f) * DENSITY * span / n;
                    ReadingFit fit = new ReadingFit();
                    fit.decide(room, DENSITY, WEATHER, VALUE, PAD, true, true, true);
                    String at = w + "dp " + n + " cells span " + span;
                    boolean any = fit.cpu || fit.ram || fit.battery || fit.weather;
                    if (any) assertTrue(at, line(fit) <= room);
                }
            }
        }
    }

    @Test
    public void aShortSpanDropsFromTheEndOfTheOrder() {
        ReadingFit fit = new ReadingFit();
        float room = ReadingSpread.lineWidthPx(DENSITY, 0f, 1f, 0f, true, true, false) + 2f * PAD;
        fit.decide(room, DENSITY, WEATHER, VALUE, PAD, true, true, true);
        assertFalse(fit.values);
        assertFalse(fit.weather);
        assertFalse(fit.battery);
        assertTrue(fit.cpu);
        assertTrue(fit.ram);
    }

    @Test
    public void aWideSpanShowsEverything() {
        ReadingFit fit = new ReadingFit();
        fit.decide(1000f * DENSITY, DENSITY, WEATHER, VALUE, PAD, true, true, true);
        assertTrue(fit.values && fit.weather && fit.cpu && fit.ram && fit.battery);
    }

    @Test
    public void readingsSwitchedOffStayOff() {
        ReadingFit fit = new ReadingFit();
        fit.decide(1000f * DENSITY, DENSITY, 0f, 0f, PAD, true, false, true);
        assertFalse(fit.ram);
        assertFalse(fit.weather);
        assertFalse(fit.values);
    }
}
