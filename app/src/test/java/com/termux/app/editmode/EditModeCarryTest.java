package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class EditModeCarryTest {

    @Test
    public void aStopInsideARebuildKeepsTheVisit() {
        assertEquals("TEXT\nnow", EditModeCarry.afterStop(true, true, "TEXT\nnow", "old"));
    }

    @Test
    public void theEarlierCarryStandsWhenTheVisitCannotBeSavedAgain() {
        assertEquals("old", EditModeCarry.afterStop(true, true, null, "old"));
    }

    @Test
    public void aPlainStopCarriesNothing() {
        assertNull(EditModeCarry.afterStop(false, true, "now", "old"));
    }

    @Test
    public void closedEditModeCarriesNothing() {
        assertNull(EditModeCarry.afterStop(true, false, null, "old"));
    }
}
