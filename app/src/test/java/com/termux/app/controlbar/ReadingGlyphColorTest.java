package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.google.android.material.color.utilities.Hct;

import org.junit.Test;

/** The glyph fill colour: uneven bands, smooth edges, harmonized toward the primary at a fixed tone. */
public class ReadingGlyphColorTest {

    private static final int BLUE_PRIMARY = 0xFF4F6BED;
    private static final int GREEN_PRIMARY = 0xFF3B7A3B;

    private static double hue(int argb) {
        return Hct.fromInt(argb).getHue();
    }

    @Test public void theBandsAreFlatInsideAndMeetAtFiftySeventyAndEightyFive() {
        assertEquals(ReadingGlyphColor.HUE_GREEN, ReadingGlyphColor.hueFor(0f), 1e-9);
        assertEquals(ReadingGlyphColor.HUE_GREEN, ReadingGlyphColor.hueFor(44f), 1e-9);
        assertEquals(ReadingGlyphColor.HUE_YELLOW, ReadingGlyphColor.hueFor(56f), 1e-9);
        assertEquals(ReadingGlyphColor.HUE_YELLOW, ReadingGlyphColor.hueFor(65f), 1e-9);
        assertEquals(ReadingGlyphColor.HUE_ORANGE, ReadingGlyphColor.hueFor(76f), 1e-9);
        assertEquals(ReadingGlyphColor.HUE_ORANGE, ReadingGlyphColor.hueFor(80f), 1e-9);
        assertEquals(ReadingGlyphColor.HUE_RED, ReadingGlyphColor.hueFor(91f), 1e-9);
        assertEquals(ReadingGlyphColor.HUE_RED, ReadingGlyphColor.hueFor(100f), 1e-9);
    }

    @Test public void anEdgeIsTheMidpointOfItsTwoHues() {
        assertEquals((ReadingGlyphColor.HUE_GREEN + ReadingGlyphColor.HUE_YELLOW) / 2d,
            ReadingGlyphColor.hueFor(ReadingGlyphColor.GREEN_TO), 1e-9);
        assertEquals((ReadingGlyphColor.HUE_YELLOW + ReadingGlyphColor.HUE_ORANGE) / 2d,
            ReadingGlyphColor.hueFor(ReadingGlyphColor.YELLOW_TO), 1e-9);
        assertEquals((ReadingGlyphColor.HUE_ORANGE + ReadingGlyphColor.HUE_RED) / 2d,
            ReadingGlyphColor.hueFor(ReadingGlyphColor.ORANGE_TO), 1e-9);
    }

    @Test public void theHueNeverJumpsAndNeverRisesWithUse() {
        double last = ReadingGlyphColor.hueFor(0f);
        for (int u = 1; u <= 100; u++) {
            double hue = ReadingGlyphColor.hueFor(u);
            assertTrue("hue at " + u, hue <= last + 1e-9);
            assertTrue("a one percent step moves under 8 degrees at " + u, last - hue < 8d);
            last = hue;
        }
    }

    @Test public void useOutsideZeroToOneHundredIsHeld() {
        assertEquals(ReadingGlyphColor.hueFor(0f), ReadingGlyphColor.hueFor(-30f), 1e-9);
        assertEquals(ReadingGlyphColor.hueFor(100f), ReadingGlyphColor.hueFor(250f), 1e-9);
    }

    @Test public void theFillHasTheThemesToneWhateverTheHue() {
        for (int u : new int[] {0, 30, 60, 80, 95}) {
            double dark = Hct.fromInt(ReadingGlyphColor.fill(u, BLUE_PRIMARY, true)).getTone();
            double light = Hct.fromInt(ReadingGlyphColor.fill(u, BLUE_PRIMARY, false)).getTone();
            assertEquals("dark tone at " + u, ReadingGlyphColor.TONE_DARK, dark, 4d);
            assertEquals("light tone at " + u, ReadingGlyphColor.toneFor(u, false), light, 4d);
            assertTrue(dark > light + 8d);
        }
    }

    @Test public void aLightBarLiftsYellowAndOrangeAboveGreenAndRed() {
        assertEquals(ReadingGlyphColor.TONE_LIGHT_YELLOW, ReadingGlyphColor.toneFor(60f, false), 1e-9);
        assertEquals(ReadingGlyphColor.TONE_LIGHT_ORANGE, ReadingGlyphColor.toneFor(78f, false), 1e-9);
        assertEquals(ReadingGlyphColor.TONE_LIGHT, ReadingGlyphColor.toneFor(10f, false), 1e-9);
        assertEquals(ReadingGlyphColor.TONE_LIGHT, ReadingGlyphColor.toneFor(98f, false), 1e-9);
        assertEquals("a dark bar keeps one tone", ReadingGlyphColor.TONE_DARK, ReadingGlyphColor.toneFor(60f, true), 1e-9);
    }

    @Test public void theBatteryRunsTheOtherWay() {
        assertEquals(ReadingGlyphColor.fill(0f, BLUE_PRIMARY, true),
            ReadingGlyphColor.batteryFill(100f, BLUE_PRIMARY, true));
        assertEquals(ReadingGlyphColor.fill(95f, BLUE_PRIMARY, false),
            ReadingGlyphColor.batteryFill(5f, BLUE_PRIMARY, false));
        assertNotEquals(ReadingGlyphColor.batteryFill(100f, BLUE_PRIMARY, true),
            ReadingGlyphColor.batteryFill(10f, BLUE_PRIMARY, true));
    }

    @Test public void aBatteryUnderFifteenIsRedAndOverFiftyIsGreen() {
        assertEquals(ReadingGlyphColor.fill(95f, GREEN_PRIMARY, true),
            ReadingGlyphColor.batteryFill(5f, GREEN_PRIMARY, true));
        assertEquals(ReadingGlyphColor.fill(10f, GREEN_PRIMARY, true),
            ReadingGlyphColor.batteryFill(90f, GREEN_PRIMARY, true));
    }

    @Test public void theHueLeansTowardThePrimaryByAtMostFifteenDegrees() {
        int plain = ReadingGlyphColor.fill(0f, 0xFF000000 | Hct.from(ReadingGlyphColor.HUE_GREEN, 40d, 60d).toInt(), true);
        int toBlue = ReadingGlyphColor.fill(0f, BLUE_PRIMARY, true);
        double moved = Math.abs(hue(toBlue) - hue(plain));
        assertTrue("moved " + moved, moved > 1d && moved <= 15.5d);
        // A primary of the same hue leaves the design colour alone.
        assertEquals(hue(plain), hue(ReadingGlyphColor.fill(0f, plain, true)), 1.5d);
    }

    @Test public void aWarmPrimaryAndACoolOneDoNotGiveTheSameColour() {
        assertNotEquals(ReadingGlyphColor.fill(60f, 0xFFD0622B, true),
            ReadingGlyphColor.fill(60f, BLUE_PRIMARY, true));
    }
}
