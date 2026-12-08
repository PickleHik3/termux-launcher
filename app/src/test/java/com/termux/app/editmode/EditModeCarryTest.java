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
    public void theTabAndPlacesSurviveTheHeader() {
        EditModeCarry.Header in = EditModeCarry.decode(EditModeCarry.encode(
            new EditModeCarry.Header("WINDOWS", 1, EditPlaces.HOME, 2)));
        assertEquals("WINDOWS", in.card);
        assertEquals(1, in.tab);
        assertEquals(EditPlaces.HOME, in.startPlace);
        assertEquals(2, in.movedTo);
    }

    @Test
    public void theSheetsHeightSurvivesTheHeader() {
        assertTrue(EditModeCarry.decode(EditModeCarry.encode(
            new EditModeCarry.Header("HOME", 0, EditPlaces.STAY, EditPlaces.STAY, true))).raised);
        assertFalse(EditModeCarry.decode("HOME").raised);
    }

    @Test
    public void anOldCarryWithTheCardAloneStillReads() {
        EditModeCarry.Header old = EditModeCarry.decode("WINDOWS");
        assertEquals("WINDOWS", old.card);
        assertEquals(0, old.tab);
        assertEquals(EditPlaces.STAY, old.startPlace);
        assertEquals(EditPlaces.STAY, old.movedTo);
        assertEquals("rest", EditModeCarry.decode("rest").card);
    }

    @Test
    public void everyCardsTabSurvivesTheHeader() {
        for (int tab = 0; tab < 4; tab++) {
            assertEquals(tab, EditModeCarry.decode(EditModeCarry.encode(
                new EditModeCarry.Header("GLOBAL", tab, EditPlaces.STAY, EditPlaces.STAY, true))).tab);
        }
        assertEquals("GLOBAL;tab=2", EditModeCarry.encode(
            new EditModeCarry.Header("GLOBAL", 2, EditPlaces.STAY, EditPlaces.STAY)));
    }

    @Test
    public void anEarlierWorkspaceTextTabReadsAsTheSecondTab() {
        assertEquals(1, EditModeCarry.decode("WINDOWS;text=1").tab);
        assertEquals(0, EditModeCarry.decode("WINDOWS;tab=x").tab);
    }

    @Test
    public void defaultsAreLeftOutOfTheHeader() {
        assertEquals("GLOBAL", EditModeCarry.encode(
            new EditModeCarry.Header("GLOBAL", 0, EditPlaces.STAY, EditPlaces.STAY)));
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

    @org.junit.Test public void aSettingsTripKeepsEditModeOpenThroughTheStop() {
        org.junit.Assert.assertTrue(EditModeCarry.staysThroughStop(
            com.termux.app.chrome.OverlayRegistry.CloseReason.STOP, true));
        org.junit.Assert.assertFalse("a plain stop leaves", EditModeCarry.staysThroughStop(
            com.termux.app.chrome.OverlayRegistry.CloseReason.STOP, false));
        org.junit.Assert.assertFalse("only the stop of the trip stays", EditModeCarry.staysThroughStop(
            com.termux.app.chrome.OverlayRegistry.CloseReason.ROTATION, true));
    }
}
