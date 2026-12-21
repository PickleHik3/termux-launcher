package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import com.termux.shared.termux.settings.preferences.TerminalContrastLevel;

import org.junit.Test;

/** Band legibility follows Contrast, the one reading control (#500, ADR 0014). */
public class LegibilityLevelTest {

    private static final double EPS = 1e-9;

    /** Without preferences the bands are held to the default targets. */
    @Test
    public void bandTargetsAreDefaultWithoutPreferences() {
        LegibilityLevel level = LegibilityLevel.of(
            (com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences) null);
        assertSame(LegibilityLevel.DEFAULT, level);
        assertEquals(4.5d, level.target(OnGlass.TARGET_BODY_TEXT), EPS);
        assertEquals(3.0d, level.target(OnGlass.TARGET_LARGE_TEXT), EPS);
        assertEquals(2.0d, level.target(OnGlass.TARGET_DECORATION), EPS);
    }

    /** The other tiers move proportionally with body text. */
    @Test
    public void largeTextAndDecorationScaleProportionally() {
        assertEquals(3.0d * 7.0d / 4.5d,
            LegibilityLevel.HARDER.target(OnGlass.TARGET_LARGE_TEXT), EPS);
        assertEquals(2.0d * 7.0d / 4.5d,
            LegibilityLevel.HARDER.target(OnGlass.TARGET_DECORATION), EPS);
        assertEquals(2.0d, LegibilityLevel.SOFTER.target(OnGlass.TARGET_LARGE_TEXT), EPS);
    }

    /** Softer would put the separator dots at 1.33:1, where they measured invisible; it holds at 2. */
    @Test
    public void decorationNeverDropsBelowTwo() {
        assertEquals(OnGlass.TARGET_DECORATION,
            LegibilityLevel.SOFTER.target(OnGlass.TARGET_DECORATION), EPS);
    }

    /** The palette and the bands read one control: no second key. */
    @Test
    public void theLevelIsThePalettesContrastChoice() {
        assertSame(LegibilityLevel.SOFTER, LegibilityLevel.of(TerminalContrastLevel.SOFTER));
        assertSame(LegibilityLevel.DEFAULT, LegibilityLevel.of(TerminalContrastLevel.DEFAULT));
        assertSame(LegibilityLevel.HARDER, LegibilityLevel.of(TerminalContrastLevel.HARDER));
        assertSame(LegibilityLevel.DEFAULT, LegibilityLevel.of((TerminalContrastLevel) null));
        for (LegibilityLevel level : LegibilityLevel.values()) {
            assertSame(level, LegibilityLevel.of(level.terminalContrast));
        }
        assertSame(TerminalContrastLevel.DEFAULT, LegibilityLevel.terminalContrast(null));
    }

    /** Android's High contrast text is a floor (#518): text reads at the top Contrast step. */
    @Test
    public void androidsHighContrastTextReadsAsTheTopStep() {
        AndroidReading.setForTest(true);
        try {
            assertSame(com.termux.shared.termux.settings.preferences.TerminalContrastLevel.HARDER,
                LegibilityLevel.terminalContrast(null));
            assertSame(LegibilityLevel.HARDER, LegibilityLevel.of(
                (com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences) null));
        } finally {
            AndroidReading.setForTest(false);
        }
        assertSame(com.termux.shared.termux.settings.preferences.TerminalContrastLevel.DEFAULT,
            LegibilityLevel.terminalContrast(null));
    }
}
