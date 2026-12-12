package com.termux.app.terminal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Under Trmx every way into the palette opens the control bar's; off Trmx each keeps its own. */
public class CommandPaletteDoorTest {

    @Test
    public void onlyATerminalPaneInFrontOffersTheTerminalsRows() {
        assertTrue(CommandPaletteDoor.offersTerminalRows(CommandPaletteDoor.Front.TERMINAL));
        assertFalse(CommandPaletteDoor.offersTerminalRows(CommandPaletteDoor.Front.DISPLAY));
        assertFalse(CommandPaletteDoor.offersTerminalRows(CommandPaletteDoor.Front.OTHER));
    }
}
