package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** What the benchmark is told before it runs the lent-frames check */
public class LinuxLentCheckTest {

    @Test public void theCheckRunsOnlyWhereOwnLayersAreAvailableAndTheProgramIsThere() {
        assertEquals("ready", LinuxLentCheck.ready(31, false, true));
        assertEquals("ready", LinuxLentCheck.ready(35, false, true));
        assertEquals("Android 11 has no own layers", "sdk", LinuxLentCheck.ready(30, false, true));
        assertEquals("the debug view-only switch keeps every window on its view", "switch-off", LinuxLentCheck.ready(33, true, true));
        assertEquals("an add-on older than the test program", "no-program", LinuxLentCheck.ready(33, false, false));
    }
}
