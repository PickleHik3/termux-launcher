package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FocusGlowTest {
    private static int alpha(int c) { return c >>> 24; }
    private static int red(int c) { return (c >> 16) & 0xFF; }

    @Test public void rimIsTranslucentStrongestAtTop() {
        int top = FocusGlow.rim(0xFF3366CC, true, 1f);
        int bottom = FocusGlow.rim(0xFF3366CC, false, 1f);
        assertEquals(FocusGlow.RIM_TOP_ALPHA, alpha(top));
        assertTrue(alpha(top) < 255);
        assertTrue(alpha(top) > alpha(bottom));
    }

    @Test public void rimIsTheAccentLiftedTowardWhite() {
        assertEquals(Math.round(255 * FocusGlow.LIFT), red(FocusGlow.lifted(0xFF000000)));
        assertEquals(0xFFFFFFFF, FocusGlow.lifted(0xFFFFFFFF));
    }

    @Test public void quietCueIsFainterAndZeroIsNothing() {
        assertTrue(alpha(FocusGlow.rim(0xFFAA3300, true, FocusGlow.QUIET))
            < alpha(FocusGlow.rim(0xFFAA3300, true, 1f)));
        assertEquals(0, alpha(FocusGlow.rim(0xFFAA3300, true, 0f)));
        assertEquals(0, alpha(FocusGlow.glow(0xFFAA3300, 0, true, 0f)));
    }

    @Test public void glowKeepsTheAccentAndFadesInward() {
        int a = 0xFF2288AA;
        for (int i = 0; i + 1 < FocusGlow.GLOW_BAND_ALPHA.length; i++) {
            assertTrue(alpha(FocusGlow.glow(a, i, true, 1f)) > alpha(FocusGlow.glow(a, i + 1, true, 1f)));
        }
        int g = FocusGlow.glow(a, 0, true, 1f);
        assertEquals(red(a), red(g));
        assertTrue(alpha(g) > alpha(FocusGlow.glow(a, 0, false, 1f)));
    }

    @Test public void alphasAreSoftEnoughNotToTintContent() {
        assertTrue(FocusGlow.GLOW_BAND_ALPHA[0] <= 0x40);
        assertTrue(FocusGlow.RIM_TOP_ALPHA < 0xFF);
    }

    @Test public void bandsStepInwardAndTheRimSitsAfterItsGap() {
        assertEquals(1.25f, FocusGlow.glowInsetPx(0, 2.5f), 0f);
        assertEquals(6.25f, FocusGlow.glowInsetPx(2, 2.5f), 0f);
        assertEquals(1.5f, FocusGlow.rimInsetPx(1f, 1f), 0f);
    }

    private static int over(int colour, int ground) {
        float a = (colour >>> 24) / 255f;
        int r = Math.round(red(colour) * a + red(ground) * (1 - a));
        int g = Math.round(((colour >> 8) & 0xFF) * a + ((ground >> 8) & 0xFF) * (1 - a));
        int b = Math.round((colour & 0xFF) * a + (ground & 0xFF) * (1 - a));
        return Math.max(Math.abs(r - red(ground)), Math.max(Math.abs(g - ((ground >> 8) & 0xFF)), Math.abs(b - (ground & 0xFF))));
    }

    @Test public void theRimPairReadsOnWhiteAndOnBlack() {
        int min = 40;
        for (int accent : new int[] {0xFF3366CC, 0xFFFFFFFF, 0xFF101010, 0xFFFFD54F}) {
            // The lit line on a dark ground, the dark hairline on a light one, at both ends of the fade.
            assertTrue(over(FocusGlow.rim(accent, true, 1f), 0xFF000000) >= min);
            assertTrue(over(FocusGlow.hairline(accent, true, 1f), 0xFFFFFFFF) >= min);
            assertTrue(over(FocusGlow.hairline(accent, false, 1f), 0xFFFFFFFF) >= min);
        }
    }

    @Test public void bandsTileTheDepthWithoutGapsAndTheRimSitsAtItsGap() {
        float band = 2.5f;
        for (int i = 0; i < 3; i++) {
            assertEquals(i * band, FocusGlow.ringOuterPx(FocusGlow.glowInsetPx(i, band), band), 0f);
            assertEquals((i + 1) * band, FocusGlow.ringInnerPx(FocusGlow.glowInsetPx(i, band), band), 0f);
        }
        float centre = FocusGlow.rimInsetPx(1f, 1f);
        assertEquals(1f, FocusGlow.ringOuterPx(centre, 1f), 0f);
        assertEquals(2f, FocusGlow.ringInnerPx(centre, 1f), 0f);
    }
}
