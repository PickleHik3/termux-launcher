package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class NewShellPlacementTest {

    @Test
    public void onlyAnExplicitAskJoinsThePlaceOnScreen() {
        assertEquals(NewShellPlacement.Where.JOIN_PLACE, NewShellPlacement.of(true, true));
        // The + card's Workspace, an intent, a command: a Workspace of its own.
        assertEquals(NewShellPlacement.Where.NEW_PLACE, NewShellPlacement.of(false, true));
        assertEquals(NewShellPlacement.Where.START_ROW, NewShellPlacement.of(true, false));
        assertEquals(NewShellPlacement.Where.START_ROW, NewShellPlacement.of(false, false));
    }
}
