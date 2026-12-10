package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.ReadingGlyphTone.Role;

import org.junit.Test;

public class ReadingGlyphToneTest {

    @Test public void anUnknownReadingIsADashAndFillsNothing() {
        assertTrue(ReadingGlyphTone.isUnknown(ReadingGlyphs.UNKNOWN));
        assertEquals(0f, ReadingGlyphTone.fraction(ReadingGlyphs.UNKNOWN), 0f);
        assertFalse("a real zero is not unknown", ReadingGlyphTone.isUnknown(ReadingGlyphs.stepOf(0)));
    }

    @Test public void aLevelFillsItsShareOfTheBody() {
        assertEquals(0f, ReadingGlyphTone.fraction(0), 0f);
        assertEquals(0.5f, ReadingGlyphTone.fraction(ReadingGlyphs.stepOf(50)), 1e-6f);
        assertEquals(1f, ReadingGlyphTone.fraction(ReadingGlyphs.stepOf(100)), 0f);
        assertEquals(1f, ReadingGlyphTone.fraction(ReadingGlyphs.STEPS + 5), 0f);
    }

    @Test public void aLoadIsAmberFromSeventyAndRedFromEightyFive() {
        assertEquals(Role.NORMAL, ReadingGlyphTone.loadRole(0));
        assertEquals(Role.NORMAL, ReadingGlyphTone.loadRole(69));
        assertEquals(Role.WARNING, ReadingGlyphTone.loadRole(70));
        assertEquals(Role.WARNING, ReadingGlyphTone.loadRole(84));
        assertEquals(Role.CRITICAL, ReadingGlyphTone.loadRole(85));
        assertEquals(Role.CRITICAL, ReadingGlyphTone.loadRole(100));
    }

    /** Memory sat at 70-78 % all day and stood amber at rest (pong 12-10, 39z.png). */
    @Test public void memoryIsAmberFromNinetyAndRedFromNinetyFive() {
        assertEquals(Role.NORMAL, ReadingGlyphTone.memoryRole(78));
        assertEquals(Role.NORMAL, ReadingGlyphTone.memoryRole(89));
        assertEquals(Role.WARNING, ReadingGlyphTone.memoryRole(90));
        assertEquals(Role.CRITICAL, ReadingGlyphTone.memoryRole(95));
        assertEquals(Role.NORMAL, ReadingGlyphTone.memoryRole(-1));
    }

    @Test public void aBatteryIsAmberAtTwentyAndRedAtTen() {
        assertEquals(Role.NORMAL, ReadingGlyphTone.batteryRole(100, false));
        assertEquals(Role.NORMAL, ReadingGlyphTone.batteryRole(21, false));
        assertEquals(Role.WARNING, ReadingGlyphTone.batteryRole(20, false));
        assertEquals(Role.WARNING, ReadingGlyphTone.batteryRole(11, false));
        assertEquals(Role.CRITICAL, ReadingGlyphTone.batteryRole(10, false));
        assertEquals(Role.CRITICAL, ReadingGlyphTone.batteryRole(0, false));
    }

    @Test public void aChargingBatteryIsNeverAWarning() {
        assertEquals(Role.NORMAL, ReadingGlyphTone.batteryRole(5, true));
    }

    @Test public void anUnknownReadingIsNeverAWarning() {
        assertEquals(Role.NORMAL, ReadingGlyphTone.loadRole(-1));
        assertEquals(Role.NORMAL, ReadingGlyphTone.batteryRole(-1, false));
    }
}
