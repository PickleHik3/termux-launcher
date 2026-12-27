package com.termux.app.terminal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** When a terminal's shell counts as never started, so its pane stays and offers Bash. */
public class FailedShellStartTest {

    @Test
    public void aShellThatEndsWithAnErrorAtOnceNeverStarted() {
        assertTrue(FailedShellStart.failed(true, 1, false, false, 40L));
        assertTrue("not found", FailedShellStart.failed(true, 127, false, false, 900L));
    }

    @Test
    public void aShellThatRanClosesItsPaneAsBefore() {
        assertFalse("left with exit", FailedShellStart.failed(true, 0, false, false, 40L));
        assertFalse("left after typing", FailedShellStart.failed(true, 1, false, true, 2_000L));
        assertFalse("ran for a while", FailedShellStart.failed(true, 1, false, false, FailedShellStart.START_MS));
        assertFalse("its pane was closed", FailedShellStart.failed(true, 1, true, false, 40L));
        assertFalse("killed: KilledShellNotice's", FailedShellStart.failed(true, -9, false, false, 40L));
        assertFalse("a command or failsafe", FailedShellStart.failed(false, 1, false, false, 40L));
    }
}
