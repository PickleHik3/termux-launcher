package com.termux.app.controlbar;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Home's roomy status readings, the compact cluster, and the line between them. */
public class ReadingSpreadTest {

    private static final float DENSITY = 2.75f;
    private static final float WEATHER_PX = 44f * DENSITY;
    private static final float PAD = ReadingPill.END_PAD_DP * DENSITY;
    private static final float DESIGN = ControlBarView.READING_WIDTH_DP * DENSITY;

    @Test
    public void compactIsTodaysCluster() {
        assertEquals(ReadingGlyphLayout.rowWidthPx(DENSITY, WEATHER_PX),
            ReadingSpread.lineWidthPx(DENSITY, WEATHER_PX, 1f), 1e-3);
        assertEquals(ReadingGlyphLayout.rowWidthPx(DENSITY, 0f),
            ReadingSpread.lineWidthPx(DENSITY, 0f, 1f), 1e-3);
    }

    @Test
    public void homeHasMoreAirThanCompact() {
        assertTrue(ReadingSpread.HOME_GAP_DP > ReadingGlyphLayout.GAP_DP);
        assertTrue(ReadingSpread.lineWidthPx(DENSITY, WEATHER_PX, 0f)
            > ReadingSpread.lineWidthPx(DENSITY, WEATHER_PX, 1f));
    }

    @Test
    public void layoutAtTheEndsAndTheMiddle() {
        float[] home = new float[ReadingSpread.SIZE];
        float[] mid = new float[ReadingSpread.SIZE];
        float[] compact = new float[ReadingSpread.SIZE];
        ReadingSpread.layout(home, DENSITY, WEATHER_PX, ReadingSpread.tAt(0f, 1f, 0f));
        ReadingSpread.layout(mid, DENSITY, WEATHER_PX, ReadingSpread.tAt(0f, 1f, 0.5f));
        ReadingSpread.layout(compact, DENSITY, WEATHER_PX, ReadingSpread.tAt(0f, 1f, 1f));
        float homeGap = ReadingSpread.HOME_GAP_DP * DENSITY;
        float compactGap = ReadingGlyphLayout.GAP_DP * DENSITY;
        // CPU, then RAM: the centres are a half cell, a gap and a half cell apart.
        assertEquals((ReadingGlyphLayout.CPU_CELL_DP + ReadingGlyphLayout.RAM_CELL_DP) / 2f * DENSITY + homeGap,
            home[ReadingSpread.RAM_CENTRE] - home[ReadingSpread.CPU_CENTRE], 1e-3);
        assertEquals((ReadingGlyphLayout.CPU_CELL_DP + ReadingGlyphLayout.RAM_CELL_DP) / 2f * DENSITY + compactGap,
            compact[ReadingSpread.RAM_CENTRE] - compact[ReadingSpread.CPU_CENTRE], 1e-3);
        assertEquals((homeGap + compactGap) / 2f,
            (mid[ReadingSpread.RAM_CENTRE] - mid[ReadingSpread.CPU_CENTRE])
                - (ReadingGlyphLayout.CPU_CELL_DP + ReadingGlyphLayout.RAM_CELL_DP) / 2f * DENSITY, 1e-3);
        assertEquals(ReadingSpread.lineWidthPx(DENSITY, WEATHER_PX, 1f), compact[ReadingSpread.LINE_WIDTH], 1e-3);
        assertEquals(ReadingSpread.lineWidthPx(DENSITY, WEATHER_PX, 0f), home[ReadingSpread.LINE_WIDTH], 1e-3);
    }

    @Test
    public void nothingOverlapsAndEverythingStaysInsideThePillAtAnyProgress() {
        float[] out = new float[ReadingSpread.SIZE];
        for (int step = 0; step <= 20; step++) {
            float t = ReadingSpread.tAt(0f, 1f, step / 20f);
            for (float weather : new float[] {0f, WEATHER_PX}) {
                ReadingSpread.layout(out, DENSITY, weather, t);
                float cpuHalf = ReadingGlyphLayout.CPU_CELL_DP * DENSITY / 2f;
                float ramHalf = ReadingGlyphLayout.RAM_CELL_DP * DENSITY / 2f;
                float batteryHalf = ReadingGlyphLayout.BATTERY_CELL_DP * DENSITY / 2f;
                assertTrue("cpu starts inside", out[ReadingSpread.CPU_CENTRE] - cpuHalf >= -1e-3);
                assertTrue("cpu before ram", out[ReadingSpread.CPU_CENTRE] + cpuHalf
                    <= out[ReadingSpread.RAM_CENTRE] - ramHalf + 1e-3);
                assertTrue("ram before battery", out[ReadingSpread.RAM_CENTRE] + ramHalf
                    <= out[ReadingSpread.BATTERY_CENTRE] - batteryHalf + 1e-3);
                float line = out[ReadingSpread.LINE_WIDTH];
                float batteryRight = out[ReadingSpread.BATTERY_CENTRE] + batteryHalf;
                if (weather <= 0f) {
                    assertEquals(batteryRight, line, 1e-3);
                } else {
                    assertTrue("battery before divider", batteryRight <= out[ReadingSpread.DIVIDER_LEFT] + 1e-3);
                    assertTrue("divider before weather", out[ReadingSpread.DIVIDER_LEFT]
                        + ReadingGlyphLayout.DIVIDER_DP * DENSITY <= out[ReadingSpread.WEATHER_LEFT] + 1e-3);
                    assertEquals("weather ends the line", line, out[ReadingSpread.WEATHER_LEFT] + weather, 1e-3);
                }
                float pill = ReadingSpread.pillWidthPx(DESIGN, DENSITY, weather, t, PAD);
                assertTrue("the line fits the pill with its end pads", line + 2f * PAD <= pill + 1e-3);
            }
        }
    }

    @Test
    public void thePillNeverGrowsAsTheProgressGoesFromHomeToCompact() {
        float last = Float.MAX_VALUE;
        for (int step = 0; step <= 20; step++) {
            float width = ReadingSpread.pillWidthPx(DESIGN, DENSITY, WEATHER_PX,
                ReadingSpread.tAt(0f, 1f, step / 20f), PAD);
            assertTrue(width <= last + 1e-3);
            last = width;
        }
    }

    @Test
    public void tFollowsProgressBothWaysAndClamps() {
        assertEquals(0f, ReadingSpread.tAt(0f, 1f, -1f), 0f);
        assertEquals(1f, ReadingSpread.tAt(0f, 1f, 2f), 0f);
        assertEquals(0.75f, ReadingSpread.tAt(1f, 0f, 0.25f), 1e-6);
        assertEquals(0.4f, ReadingSpread.tAt(0.4f, 0.4f, 0.5f), 1e-6);
    }

    @Test
    public void homeStaysCompactWhenItsPillWouldTakeTooMuchOfTheRow() {
        assertEquals(0f, ReadingSpread.restT(true, 150f, 400f), 0f);
        assertEquals(1f, ReadingSpread.restT(true, 250f, 400f), 0f);
        assertEquals(1f, ReadingSpread.restT(false, 10f, 400f), 0f);
    }
}
