package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A leaf may hold a Linux window (#387). */
public final class TerminalPaneLinuxLeafTest {

    @Test
    public void aLinuxLeafHoldsAWindowAndNoShell() {
        TerminalPaneController.Leaf leaf = TerminalPaneController.Leaf.linux(7L);
        assertTrue(leaf.isLinux());
        assertEquals(7L, leaf.linuxWindowId);
        assertNull(leaf.session);
        assertFalse(new TerminalPaneController.Leaf(null).isLinux());
    }
}
