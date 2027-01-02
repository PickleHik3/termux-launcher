package com.termux.app.page;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Which page is Home. Start in is the one store, and Display holds only while the display starts with the launcher.
 */
public class StartInPolicyTest {

    private static final String HOME = StartInPolicy.START_IN_HOME;
    private static final String TERMINAL = StartInPolicy.START_IN_TERMINAL;
    private static final String DISPLAY = StartInPolicy.START_IN_DISPLAY;

    @Test
    public void storedValuesKeepTheirMeaningAndAnythingUnknownIsHome() {
        assertEquals(HOME, StartInPolicy.read("home"));
        assertEquals(TERMINAL, StartInPolicy.read("workspace"));
        assertEquals(DISPLAY, StartInPolicy.read("display"));
        assertEquals(StartInPolicy.START_IN_ASSISTANT, StartInPolicy.read("assistant"));
        assertEquals(HOME, StartInPolicy.read(null));
        assertEquals(HOME, StartInPolicy.read("TERMINAL"));
    }

    @Test
    public void displayAsStartInTurnsTheDisplaysStartOn() {
        assertTrue(StartInPolicy.choose(DISPLAY).startsDisplay);
        assertFalse(StartInPolicy.choose(TERMINAL).startsDisplay);
        assertEquals(HOME, StartInPolicy.choose("bogus").startIn);
    }

    @Test
    public void displayHoldsOnlyWhileTheDisplayStartsWithTheLauncher() {
        assertEquals(DISPLAY, StartInPolicy.effective(DISPLAY, true));
        assertEquals("off", HOME, StartInPolicy.effective(DISPLAY, false));
        // Home and the Terminal do not depend on the display.
        assertEquals(HOME, StartInPolicy.effective(HOME, false));
        assertEquals(TERMINAL, StartInPolicy.effective(TERMINAL, false));
    }
}
