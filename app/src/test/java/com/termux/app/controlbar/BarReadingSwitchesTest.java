package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.ReadingKind;

import org.junit.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

public class BarReadingSwitchesTest {

    @Test public void everyReadingIsOnUntilItsSwitchIsTurnedOff() {
        Set<String> offKeys = new HashSet<>();
        assertTrue(BarReadingSwitches.off(key -> !offKeys.contains(key)).isEmpty());
        offKeys.add(BarReadingSwitches.keyOf(ReadingKind.WEATHER));
        offKeys.add(BarReadingSwitches.keyOf(ReadingKind.CPU));
        assertEquals(EnumSet.of(ReadingKind.CPU, ReadingKind.WEATHER),
            BarReadingSwitches.off(key -> !offKeys.contains(key)));
    }
}
