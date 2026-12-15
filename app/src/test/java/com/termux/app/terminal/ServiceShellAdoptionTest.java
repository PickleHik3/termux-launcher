package com.termux.app.terminal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ServiceShellAdoptionTest {

    @Test
    public void anOrdinaryShellNoWindowHoldsBecomesATile() {
        assertTrue(ServiceShellAdoption.canBecomeTile("tasker", false, false));
        assertTrue(ServiceShellAdoption.canBecomeTile(null, false, false));
    }

    @Test
    public void aWidgetShellAScratchpadAndAHeldShellDoNot() {
        assertFalse(ServiceShellAdoption.canBecomeTile("tasker", true, false));
        assertFalse(ServiceShellAdoption.canBecomeTile("tasker", false, true));
        assertFalse(ServiceShellAdoption.canBecomeTile(
            TerminalPaneController.SCRATCHPAD_SESSION_NAME, false, false));
    }

    @Test
    public void isScratchpadShellName_acceptsBothSpellingsAndNothingElse() {
        assertTrue(TerminalPaneController.isScratchpadShellName(
            TerminalPaneController.SCRATCHPAD_SESSION_NAME));
        assertTrue(TerminalPaneController.isScratchpadShellName(
            TerminalPaneController.LEGACY_SCRATCHPAD_SESSION_NAME));
        assertFalse(TerminalPaneController.isScratchpadShellName(null));
        assertFalse(TerminalPaneController.isScratchpadShellName(""));
        // The old five-character truncation of "scratchpad" is a real user-visible name now.
        assertFalse(TerminalPaneController.isScratchpadShellName("scrat"));
    }

    @Test
    public void anOldScratchpadShellIsNotAdoptedAsATile() {
        assertFalse(ServiceShellAdoption.canBecomeTile(
            TerminalPaneController.LEGACY_SCRATCHPAD_SESSION_NAME, false, false));
        assertTrue(ServiceShellAdoption.canBecomeTile("scrat", false, false));
    }

    @Test
    public void onlyTheStoredSessionOpensFocused() {
        Object first = new Object();
        Object second = new Object();
        assertTrue(ServiceShellAdoption.opensFocused(second, second));
        assertFalse(ServiceShellAdoption.opensFocused(first, second));
    }

    @Test
    public void withNoStoredSessionEveryShellOpensQuietly() {
        assertFalse(ServiceShellAdoption.opensFocused(new Object(), null));
        assertFalse(ServiceShellAdoption.opensFocused(null, null));
    }
}
