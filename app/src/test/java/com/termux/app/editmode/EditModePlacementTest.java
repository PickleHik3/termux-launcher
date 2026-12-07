package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class EditModePlacementTest {

    @Test
    public void aKeyboardOverTheFootCoversItsReach() {
        // Window 2400 tall, overlay bottom at 2400 (not resized), keyboard reach 880.
        assertEquals(880, EditModePlacement.imeOverlapPx(true, 880, 2400, 2400));
    }

    @Test
    public void aWindowAlreadyResizedForTheKeyboardOrNoKeyboardCoversNothing() {
        assertEquals(0, EditModePlacement.imeOverlapPx(true, 880, 2400, 1520));
        assertEquals(0, EditModePlacement.imeOverlapPx(false, 880, 2400, 2400));
    }

    @Test
    public void onlyAnOwnedKeyboardCounts() {
        assertEquals(880, EditModePlacement.ownedImeBottomPx(true, 880));
        assertEquals(0, EditModePlacement.ownedImeBottomPx(false, 880));
    }
}
