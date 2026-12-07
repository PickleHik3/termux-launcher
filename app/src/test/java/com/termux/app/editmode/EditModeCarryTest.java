package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.chrome.OverlayRegistry;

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
    public void theTextTabAndPlacesSurviveTheHeader() {
        EditModeCarry.Header in = EditModeCarry.decode(EditModeCarry.encode(
            new EditModeCarry.Header("WINDOWS", true, EditPlaces.HOME, 2)));
        assertEquals("WINDOWS", in.card);
        assertTrue(in.textTab);
        assertEquals(EditPlaces.HOME, in.startPlace);
        assertEquals(2, in.movedTo);
    }

    @Test
    public void theSheetsHeightSurvivesTheHeader() {
        assertTrue(EditModeCarry.decode(EditModeCarry.encode(
            new EditModeCarry.Header("HOME", false, EditPlaces.STAY, EditPlaces.STAY, true))).raised);
        assertFalse(EditModeCarry.decode("HOME").raised);
    }

    @Test
    public void anOldCarryWithTheCardAloneStillReads() {
        EditModeCarry.Header old = EditModeCarry.decode("WINDOWS");
        assertEquals("WINDOWS", old.card);
        assertFalse(old.textTab);
        assertEquals(EditPlaces.STAY, old.startPlace);
        assertEquals(EditPlaces.STAY, old.movedTo);
        assertEquals("rest", EditModeCarry.decode("rest").card);
    }

    @Test
    public void defaultsAreLeftOutOfTheHeader() {
        assertEquals("GLOBAL", EditModeCarry.encode(
            new EditModeCarry.Header("GLOBAL", false, EditPlaces.STAY, EditPlaces.STAY)));
    }

    @Test
    public void closedEditModeCarriesNothing() {
        assertNull(EditModeCarry.afterStop(true, false, null, "old"));
    }

    @Test
    public void aTurnOfThePhoneOrANewLookRebuildsEditModeInPlace() {
        assertTrue(EditModeCarry.reopensInPlace(OverlayRegistry.CloseReason.ROTATION));
        assertTrue(EditModeCarry.reopensInPlace(OverlayRegistry.CloseReason.THEME));
        assertFalse(EditModeCarry.reopensInPlace(OverlayRegistry.CloseReason.STOP));
        assertFalse(EditModeCarry.reopensInPlace(OverlayRegistry.CloseReason.HOME));
    }
}
