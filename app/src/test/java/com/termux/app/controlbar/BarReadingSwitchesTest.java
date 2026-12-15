package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

public class BarReadingSwitchesTest {

    @Test public void everyReadingIsOnUntilItsSwitchIsTurnedOff() {
        Set<String> offKeys = new HashSet<>();
        assertTrue(BarReadingSwitches.off(key -> !offKeys.contains(key)).isEmpty());
        assertEquals("cpu,ram,battery,weather,media", BarReadingSwitches.shownList(key -> !offKeys.contains(key)));
        offKeys.add(BarReadingSwitches.keyOf(ReadingKind.WEATHER));
        offKeys.add(BarReadingSwitches.keyOf(ReadingKind.CPU));
        assertEquals(EnumSet.of(ReadingKind.CPU, ReadingKind.WEATHER),
            BarReadingSwitches.off(key -> !offKeys.contains(key)));
        assertEquals("ram,battery,media", BarReadingSwitches.shownList(key -> !offKeys.contains(key)));
    }

    @Test public void allOffIsADash() {
        assertEquals("-", BarReadingSwitches.shownList(key -> false));
        assertFalse(BarReadingSwitches.listed("-", ReadingKind.CPU));
    }

    @Test public void aToggleKeepsTheRowsOrder() {
        assertEquals("cpu,battery", BarReadingSwitches.toggled("battery", ReadingKind.CPU, true));
        assertEquals("battery", BarReadingSwitches.toggled("cpu,battery", ReadingKind.CPU, false));
        assertEquals("-", BarReadingSwitches.toggled("media", ReadingKind.MEDIA, false));
    }

    @Test public void theFiveKeysAreDistinctAndKnown() {
        Set<String> keys = new HashSet<>();
        for (ReadingKind kind : BarReadingSwitches.SWITCHED) {
            keys.add(BarReadingSwitches.keyOf(kind));
            assertTrue(BarReadingSwitches.isSwitchKey(BarReadingSwitches.keyOf(kind)));
        }
        assertEquals(5, keys.size());
        assertFalse(BarReadingSwitches.isSwitchKey("terl_bar_reading_kind"));
        assertFalse(BarReadingSwitches.isSwitchKey(null));
    }
}
