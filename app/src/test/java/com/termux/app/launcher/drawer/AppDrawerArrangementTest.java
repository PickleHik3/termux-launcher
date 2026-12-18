package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AppDrawerArrangementTest {

    private static final AppDrawerLayoutConfig VERTICAL =
        new AppDrawerLayoutConfig(AppDrawerViewType.VERTICAL, 0, 0, 0, 0, 0);
    private static final AppDrawerLayoutConfig PAGES =
        new AppDrawerLayoutConfig(AppDrawerViewType.HORIZONTAL, 0, 0, 0, 0, 0);

    @Test public void aSearchShowsRowsOnTopAndTheGridAtTheBottom() {
        assertTrue(AppDrawerArrangement.searchShowsRows(false));
        assertFalse(AppDrawerArrangement.searchShowsRows(true));
    }

    @Test public void defaultKeepsTheSheetsRailWhateverWasChosenAndTheOtherTypesKeepTheChoice() {
        for (AppDrawerAzSide chosen : AppDrawerAzSide.values()) {
            assertTrue(AppDrawerArrangement.azSide(AppDrawerViewType.DEFAULT, chosen).shown());
            for (AppDrawerViewType type : new AppDrawerViewType[]{AppDrawerViewType.VERTICAL,
                AppDrawerViewType.HORIZONTAL, AppDrawerViewType.CATEGORIES}) {
                assertEquals(chosen, AppDrawerArrangement.azSide(type, chosen));
            }
        }
        assertEquals(AppDrawerAzSide.LEFT,
            AppDrawerArrangement.azSide(AppDrawerViewType.DEFAULT, AppDrawerAzSide.LEFT));
        assertEquals(AppDrawerAzSide.RIGHT,
            AppDrawerArrangement.azSide(AppDrawerViewType.DEFAULT, AppDrawerAzSide.OFF));
    }

    @Test public void aTypeOrPositionChangeRelaysOutAndNothingChangedDoesNot() {
        assertFalse(AppDrawerArrangement.changed(VERTICAL, true, VERTICAL, true));
        assertFalse(AppDrawerArrangement.changed(VERTICAL, false, VERTICAL, false));
        assertTrue(AppDrawerArrangement.changed(VERTICAL, true, PAGES, true));
        assertTrue(AppDrawerArrangement.changed(VERTICAL, true, VERTICAL, false));
        assertTrue(AppDrawerArrangement.changed(VERTICAL, false, PAGES, true));
    }
}
