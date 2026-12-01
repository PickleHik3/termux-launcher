package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Under Terl every way into the palette opens the control bar's; off Terl each keeps its own. */
public class CommandPaletteDoorTest {

    @Test
    public void underTerlEveryDoorOpensTheBarsPalette() {
        for (CommandPaletteContext asked : CommandPaletteContext.values()) {
            assertEquals(CommandPaletteContext.CONTROL_BAR, CommandPaletteDoor.presentation(true, asked));
        }
        assertTrue(CommandPaletteDoor.redirectsToBar(true, CommandPaletteContext.TERMINAL));
        assertTrue(CommandPaletteDoor.redirectsToBar(true, CommandPaletteContext.HOME));
        assertFalse("the bar's own door needs no redirect",
            CommandPaletteDoor.redirectsToBar(true, CommandPaletteContext.CONTROL_BAR));
    }

    @Test
    public void offTerlEachDoorKeepsItsOwn() {
        for (CommandPaletteContext asked : CommandPaletteContext.values()) {
            assertEquals(asked, CommandPaletteDoor.presentation(false, asked));
            assertFalse(CommandPaletteDoor.redirectsToBar(false, asked));
        }
    }

    @Test
    public void onlyATerminalPaneInFrontOffersTheTerminalsRows() {
        assertTrue(CommandPaletteDoor.offersTerminalRows(CommandPaletteDoor.Front.TERMINAL));
        assertFalse(CommandPaletteDoor.offersTerminalRows(CommandPaletteDoor.Front.DISPLAY));
        assertFalse(CommandPaletteDoor.offersTerminalRows(CommandPaletteDoor.Front.OTHER));
    }
}
