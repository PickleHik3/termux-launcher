package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** What the benchmark is told before it runs the lent-frames check, and which app ids the host is asked about. */
public class LinuxLentCheckTest {

    @Test public void theCheckRunsOnlyWhereOwnLayersAreAvailableAndTheProgramIsThere() {
        assertEquals("ready", LinuxLentCheck.ready(31, false, true));
        assertEquals("ready", LinuxLentCheck.ready(35, false, true));
        assertEquals("Android 11 has no own layers", "sdk", LinuxLentCheck.ready(30, false, true));
        assertEquals("the debug view-only switch keeps every window on its view", "switch-off", LinuxLentCheck.ready(33, true, true));
        assertEquals("an add-on older than the test program", "no-program", LinuxLentCheck.ready(33, false, false));
    }

    @Test public void onlyPlainAppIdsAreAsked() {
        assertTrue(LinuxLentCheck.validAppId("tl-gl-check"));
        assertTrue(LinuxLentCheck.validAppId("org.mozilla.firefox"));
        assertFalse(LinuxLentCheck.validAppId(""));
        assertFalse(LinuxLentCheck.validAppId(null));
        assertFalse(LinuxLentCheck.validAppId("a b"));
        assertFalse(LinuxLentCheck.validAppId("../x"));
    }
}
