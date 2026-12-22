package com.termux.app.setup;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Installs wait for READY, and the last page says it: a login binary alone is not a terminal. */
public class TerminalStateTest {

    @Test
    public void theTerminalIsReadyOnlyOnceItsSetupEndedWell() {
        assertEquals("the last part of the setup still runs", TerminalState.PREPARING,
            TerminalState.of(true, true, false, false));
        assertEquals(TerminalState.READY, TerminalState.of(true, false, false, false));
        assertEquals("its files stayed, no shell may start", TerminalState.UNSUPPORTED,
            TerminalState.of(true, false, true, false));
        assertEquals(TerminalState.FAILED, TerminalState.of(false, false, true, true));
        assertEquals("not begun yet", TerminalState.PREPARING, TerminalState.of(false, false, false, false));
    }
}
