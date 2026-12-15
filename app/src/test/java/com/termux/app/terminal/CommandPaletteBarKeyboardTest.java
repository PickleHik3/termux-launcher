package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import com.termux.app.terminal.CommandPaletteBarKeyboard.Raise;

import org.junit.Test;

/**
 * Review P2: the control bar's search raises a keyboard only when none is up, so it never puts
 * away one that was already there (the system keyboard with the launcher's off, too).
 */
public class CommandPaletteBarKeyboardTest {

    @Test
    public void aSystemKeyboardAlreadyUpIsNotRaisedSoItIsNotHidden() {
        assertEquals(Raise.NONE, CommandPaletteBarKeyboard.raise(false, false, false, false, true));
        assertEquals(Raise.SYSTEM, CommandPaletteBarKeyboard.raise(false, false, false, false, false));
    }

    @Test
    public void theLaunchersKeyboardIsRaisedOnlyWhenDown() {
        assertEquals(Raise.IN_APP, CommandPaletteBarKeyboard.raise(true, false, false, false, false));
        assertEquals(Raise.NONE, CommandPaletteBarKeyboard.raise(true, true, false, false, false));
        assertEquals("a hardware keyboard types", Raise.NONE,
            CommandPaletteBarKeyboard.raise(true, false, true, true, false));
    }

    @Test
    public void thePhonesOwnKeysNeedNoKeyboard() {
        assertEquals(Raise.NONE, CommandPaletteBarKeyboard.raise(false, false, false, true, false));
    }

    private static final CommandPaletteDoor.Front DISPLAY = CommandPaletteDoor.Front.DISPLAY;

    @Test
    public void overTheDisplayThePhonesKeyboardIsRaisedOverItsViewNeverTheTerminals() {
        assertEquals(Raise.DISPLAY_SYSTEM,
            CommandPaletteBarKeyboard.raise(DISPLAY, true, true, false, false, false, false));
        assertEquals("already up over the Display: it types into the palette as it is", Raise.NONE,
            CommandPaletteBarKeyboard.raise(DISPLAY, true, true, false, false, false, true));
        assertEquals(Raise.NONE,
            CommandPaletteBarKeyboard.raise(DISPLAY, true, false, false, false, true, false));
    }

    @Test
    public void overTheDisplayOnTheLaunchersKeyboardItIsThatOne() {
        assertEquals(Raise.IN_APP,
            CommandPaletteBarKeyboard.raise(DISPLAY, false, true, false, false, false, false));
        assertEquals(Raise.NONE,
            CommandPaletteBarKeyboard.raise(DISPLAY, false, true, true, false, false, false));
    }

    @Test
    public void overTheDisplayWithTheLaunchersKeyboardOffThePhonesComesUpOverTheDisplaysView() {
        assertEquals("the phone's keyboard over the Display's view, never the hidden terminal's",
            Raise.DISPLAY_SYSTEM,
            CommandPaletteBarKeyboard.raise(DISPLAY, false, false, false, false, false, false));
        assertEquals("the phone's own keys type", Raise.NONE,
            CommandPaletteBarKeyboard.raise(DISPLAY, false, false, false, false, true, false));
    }

    @Test
    public void overTheDisplayTheTerminalsSystemRouteIsNeverTaken() {
        for (boolean android : new boolean[] {false, true})
            for (boolean inApp : new boolean[] {false, true})
                for (boolean hardware : new boolean[] {false, true})
                    for (boolean ime : new boolean[] {false, true})
                        assertNotEquals(Raise.SYSTEM, CommandPaletteBarKeyboard.raise(DISPLAY,
                            android, inApp, false, false, hardware, ime));
    }

    @Test
    public void overATerminalTheRuleIsUnchanged() {
        for (CommandPaletteDoor.Front front : new CommandPaletteDoor.Front[] {
            CommandPaletteDoor.Front.TERMINAL, CommandPaletteDoor.Front.OTHER}) {
            assertEquals(Raise.SYSTEM,
                CommandPaletteBarKeyboard.raise(front, true, false, false, false, false, false));
            assertEquals(Raise.IN_APP,
                CommandPaletteBarKeyboard.raise(front, true, true, false, false, false, false));
        }
    }
}
