package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.google.android.material.color.utilities.Hct;
import com.termux.app.controlbar.ReadingGlyphTone.Role;

import org.junit.Test;

/** The glyph fill colour: the scheme's role at low saturation, amber and red only for alerts. */
public class ReadingGlyphColorTest {

    private static final int PRIMARY = 0xFF4F6BED;
    private static final int TERTIARY = 0xFF8A4FA0;
    private static final int SECONDARY = 0xFF3B7A6B;
    private static final int LOUD = 0xFFFF0000;

    @Test public void aNormalFillKeepsTheSchemeRolesHue() {
        for (int scheme : new int[] {PRIMARY, TERTIARY, SECONDARY}) {
            int fill = ReadingGlyphColor.fill(Role.NORMAL, scheme, true);
            double diff = Math.abs(Hct.fromInt(fill).getHue() - Hct.fromInt(scheme).getHue());
            assertTrue("hue moved " + diff, Math.min(diff, 360d - diff) < 6d);
        }
    }

    @Test public void theThreeRolesGiveThreeDifferentFills() {
        int cpu = ReadingGlyphColor.fill(Role.NORMAL, PRIMARY, true);
        int ram = ReadingGlyphColor.fill(Role.NORMAL, TERTIARY, true);
        int battery = ReadingGlyphColor.fill(Role.NORMAL, SECONDARY, true);
        assertNotEquals(cpu, ram);
        assertNotEquals(ram, battery);
        assertNotEquals(cpu, battery);
    }

    @Test public void aNormalFillIsMutedNotLoud() {
        double chroma = Hct.fromInt(ReadingGlyphColor.fill(Role.NORMAL, LOUD, true)).getChroma();
        assertTrue("chroma " + chroma, chroma <= ReadingGlyphColor.TONAL_CHROMA_MAX + 3d);
    }

    @Test public void aNormalFillIsNeverGreyEvenFromAPaleSchemeColour() {
        double chroma = Hct.fromInt(ReadingGlyphColor.fill(Role.NORMAL, 0xFF808080, false)).getChroma();
        assertTrue("chroma " + chroma, chroma >= ReadingGlyphColor.TONAL_CHROMA_MIN - 3d);
    }

    @Test public void aNormalFillHasThePolaritysTone() {
        assertEquals(ReadingGlyphColor.TONE_DARK,
            Hct.fromInt(ReadingGlyphColor.fill(Role.NORMAL, PRIMARY, true)).getTone(), 4d);
        assertEquals(ReadingGlyphColor.TONE_LIGHT,
            Hct.fromInt(ReadingGlyphColor.fill(Role.NORMAL, PRIMARY, false)).getTone(), 4d);
    }

    @Test public void warningIsAmberAndCriticalIsRedWhateverTheScheme() {
        for (boolean dark : new boolean[] {true, false}) {
            assertEquals(ReadingGlyphColor.fill(Role.WARNING, PRIMARY, dark),
                ReadingGlyphColor.fill(Role.WARNING, TERTIARY, dark));
            assertEquals(ReadingGlyphColor.fill(Role.CRITICAL, PRIMARY, dark),
                ReadingGlyphColor.fill(Role.CRITICAL, SECONDARY, dark));
            double amber = Hct.fromInt(ReadingGlyphColor.fill(Role.WARNING, PRIMARY, dark)).getHue();
            double red = Hct.fromInt(ReadingGlyphColor.fill(Role.CRITICAL, PRIMARY, dark)).getHue();
            assertEquals(ReadingGlyphColor.HUE_AMBER, amber, 8d);
            assertEquals(ReadingGlyphColor.HUE_RED, red, 8d);
        }
    }
}
