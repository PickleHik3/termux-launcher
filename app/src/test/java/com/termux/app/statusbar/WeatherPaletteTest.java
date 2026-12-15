package com.termux.app.statusbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.color.utilities.Hct;

import android.app.Application;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class WeatherPaletteTest {
    private static final int PRIMARY = 0xFF6750A4;
    /** Light ink: a dark surface. */
    private static final int LIGHT_INK = 0xFFCAC4D0;
    /** Dark ink: a light surface. */
    private static final int DARK_INK = 0xFF49454F;
    private static final int ACCENT = 0xFFAA5500;

    private static WeatherPalette full(int ink) {
        return WeatherPalette.of(WeatherPalette.Mode.FULL, PRIMARY, ink, PRIMARY);
    }

    private static double tone(int color) { return Hct.fromInt(color).getTone(); }

    @Test
    public void fullRainOnADarkSurfaceIsToneSeventyTwo() {
        assertEquals(72d, tone(full(LIGHT_INK).color(WeatherIcons.RAIN)), 1d);
        assertEquals(80d, tone(full(LIGHT_INK).color(WeatherIcons.SUN)), 1d);
        assertEquals(82d, tone(full(LIGHT_INK).color(WeatherIcons.BOLT)), 1d);
        assertEquals(86d, tone(full(LIGHT_INK).color(WeatherIcons.SNOW)), 1d);
        assertEquals(80d, tone(full(LIGHT_INK).color(WeatherIcons.ICE)), 1d);
    }

    @Test
    public void fullOnALightSurfaceUsesTheDarkerTones() {
        WeatherPalette palette = full(DARK_INK);
        assertEquals(45d, tone(palette.color(WeatherIcons.RAIN)), 1d);
        assertEquals(62d, tone(palette.color(WeatherIcons.SUN)), 1d);
        assertEquals(66d, tone(palette.color(WeatherIcons.BOLT)), 1d);
        assertEquals(58d, tone(palette.color(WeatherIcons.SNOW)), 1d);
        assertEquals(52d, tone(palette.color(WeatherIcons.ICE)), 1d);
    }

    @Test
    public void fullNeutralIsTheInkAndTheMoonIsThePrimary() {
        WeatherPalette palette = full(LIGHT_INK);
        assertEquals(LIGHT_INK, palette.color(WeatherIcons.NEUTRAL));
        assertEquals(PRIMARY, palette.color(WeatherIcons.MOON));
    }

    @Test
    public void fullColoursKeepTheirChromaAndLeanTowardThePrimaryHue() {
        int rainSeed = 0xFF2D7FE0;
        int rain = full(LIGHT_INK).color(WeatherIcons.RAIN);
        assertTrue(Hct.fromInt(rain).getChroma() > 30d);
        double seedHue = Hct.fromInt(rainSeed).getHue();
        double primaryHue = Hct.fromInt(PRIMARY).getHue();
        double harmonizedHue = Hct.fromInt(MaterialColors.harmonize(rainSeed, PRIMARY)).getHue();
        // Harmonizing moves the hue toward the primary, so the drawn hue is not the seed's.
        assertTrue(hueGap(harmonizedHue, primaryHue) < hueGap(seedHue, primaryHue));
        assertEquals(harmonizedHue, Hct.fromInt(rain).getHue(), 4d);
    }

    @Test
    public void quietIsTodaysLook() {
        WeatherPalette palette = WeatherPalette.of(WeatherPalette.Mode.QUIET, PRIMARY, LIGHT_INK,
            ACCENT);
        int accent = WeatherIconDrawable.legibleAccent(ACCENT, LIGHT_INK);
        assertEquals(LIGHT_INK, palette.color(WeatherIcons.NEUTRAL));
        assertEquals(LIGHT_INK, palette.color(WeatherIcons.RAIN));
        assertEquals(LIGHT_INK, palette.color(WeatherIcons.SNOW));
        assertEquals(LIGHT_INK, palette.color(WeatherIcons.ICE));
        assertEquals(accent, palette.color(WeatherIcons.SUN));
        assertEquals(accent, palette.color(WeatherIcons.MOON));
        assertEquals(accent, palette.color(WeatherIcons.BOLT));
    }

    @Test
    public void temperatureEndsAreTheColdAndWarmSeedsAtTheSurfacesTone() {
        double low = -5d, high = 30d;
        int cold = WeatherPalette.temperature(low, low, high, PRIMARY, LIGHT_INK);
        int warm = WeatherPalette.temperature(high, low, high, PRIMARY, LIGHT_INK);
        assertEquals(74d, tone(cold), 1d);
        assertEquals(74d, tone(warm), 1d);
        assertNotEquals(cold, warm);
        // The cold end is bluer than the warm end: its hue is nearer 260 than 50 would be.
        assertTrue(hueGap(Hct.fromInt(cold).getHue(), 260d) < hueGap(Hct.fromInt(warm).getHue(), 260d));
        int coldLight = WeatherPalette.temperature(low, low, high, PRIMARY, DARK_INK);
        assertEquals(52d, tone(coldLight), 1d);
    }

    @Test
    public void temperatureBetweenTheEndsHasAnInBetweenTone() {
        int mid = WeatherPalette.temperature(12.5d, -5d, 30d, PRIMARY, LIGHT_INK);
        assertEquals(74d, tone(mid), 1d);
        int cold = WeatherPalette.temperature(-5d, -5d, 30d, PRIMARY, LIGHT_INK);
        int warm = WeatherPalette.temperature(30d, -5d, 30d, PRIMARY, LIGHT_INK);
        assertNotEquals(cold, mid);
        assertNotEquals(warm, mid);
    }

    @Test
    public void aFlatWeekAndOutOfRangeReadingsStayOnTheScale() {
        int cold = WeatherPalette.temperature(5d, 5d, 5d, PRIMARY, LIGHT_INK);
        assertEquals(cold, WeatherPalette.temperature(5d, 5d, 30d, PRIMARY, LIGHT_INK));
        assertEquals(WeatherPalette.temperature(30d, 5d, 30d, PRIMARY, LIGHT_INK),
            WeatherPalette.temperature(99d, 5d, 30d, PRIMARY, LIGHT_INK));
    }

    @Test
    public void equalPalettesAreEqual() {
        assertEquals(full(LIGHT_INK), full(LIGHT_INK));
        assertNotEquals(full(LIGHT_INK), full(DARK_INK));
    }

    private static double hueGap(double a, double b) {
        double d = Math.abs(a - b) % 360d;
        return d > 180d ? 360d - d : d;
    }

    @Test
    public void theInkSideIsOneRule() {
        // Tone about 63: light by the palette's rule, though under half luminance.
        int midGrey = 0xFF999999;
        org.junit.Assert.assertTrue(WeatherPalette.lightInk(midGrey));
        org.junit.Assert.assertFalse(WeatherPalette.lightInk(0xFF555555));
        // The helper and of() agree: a light ink gets the dark surface's colours.
        int primary = 0xFF6750A4;
        org.junit.Assert.assertEquals(
            WeatherPalette.of(WeatherPalette.Mode.FULL, primary, 0xFFFFFFFF, primary).color(WeatherIcons.SUN),
            WeatherPalette.of(WeatherPalette.Mode.FULL, primary, midGrey, primary).color(WeatherIcons.SUN));
        // The luminance rule is the tone rule, either side of the line.
        for (int v = 0; v < 256; v++) {
            int grey = 0xFF000000 | (v << 16) | (v << 8) | v;
            double tone = com.termux.app.theme.SchemeTone.tone(grey);
            if (Math.abs(tone - WeatherIconDrawable.INK_SIDE_TONE) < 0.5d) continue;
            org.junit.Assert.assertEquals("grey " + v, tone >= WeatherIconDrawable.INK_SIDE_TONE,
                WeatherPalette.lightInk(grey));
        }
    }
}
