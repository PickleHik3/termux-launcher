package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The status item sizes follow the number, so a larger font scale keeps the pair's proportions. */
public class DockMetricsTest {

    private static final float DENSITY = 2.625f;

    @Test public void atFontScaleOneTheGlyphIsSixteenDp() {
        float number = BarType.px(BarType.READING_SP, 1f, DENSITY);
        assertEquals(16f * DENSITY, DockMetrics.glyphPx(1f, DENSITY), 1e-3f);
        assertEquals(2f * DENSITY, DockMetrics.gapPx(number), 1e-3f);
        assertEquals(2f * DENSITY, DockMetrics.edgePx(number), 1e-3f);
    }

    /**
     * At 1.3 the digits grew 30 % beside an unchanged 16 dp glyph (pong 12-10, 24.png). The glyph
     * grows too, by less than the digits, so a one-cell item at 2.0 keeps room for its number.
     */
    @Test public void theGlyphGrowsWithTheFontScaleByLessThanTheDigits() {
        float small = DockMetrics.glyphPx(1f, DENSITY);
        assertEquals((float) Math.sqrt(1.3f), DockMetrics.glyphPx(1.3f, DENSITY) / small, 1e-4f);
        assertEquals((float) Math.sqrt(2f), DockMetrics.glyphPx(2f, DENSITY) / small, 1e-4f);
        assertEquals("a smaller font scale keeps the glyph", small, DockMetrics.glyphPx(0.85f, DENSITY), 1e-4f);
    }
}
