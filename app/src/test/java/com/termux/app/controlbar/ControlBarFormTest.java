package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.ControlBarRows.Zone;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** The bar's shape and the zones each shape holds (#427). */
public class ControlBarFormTest {

    @Test
    public void portraitAtRestIsTwoRows() {
        assertEquals(ControlBarForm.TWO_ROWS, ControlBarForm.of(false, false, false));
    }

    @Test
    public void typingFoldsTheBarToOneRow() {
        assertEquals(ControlBarForm.ONE_ROW, ControlBarForm.of(false, true, false));
    }

    @Test
    public void underTheTerminalLauncherModeTheBarIsAlwaysOneRow() {
        assertEquals(ControlBarForm.ONE_ROW, ControlBarForm.of(false, false, true));
        assertEquals(ControlBarForm.ONE_ROW, ControlBarForm.of(false, true, true));
    }

    @Test
    public void landscapeIsARailWhateverTheKeyboardOrMode() {
        for (boolean typing : new boolean[] {false, true}) {
            for (boolean terminal : new boolean[] {false, true}) {
                ControlBarForm form = ControlBarForm.of(true, typing, terminal);
                assertEquals(ControlBarForm.RAIL, form);
                assertTrue(form.isRail());
                assertFalse(form.ridesKeyboard());
            }
        }
        assertTrue(ControlBarForm.ONE_ROW.ridesKeyboard());
        assertTrue(ControlBarForm.TWO_ROWS.ridesKeyboard());
    }

    @Test
    public void theRailStandsOnTheRightUnlessToldLeft() {
        assertEquals(ControlBarPlacement.RailSide.RIGHT, ControlBarPlacement.RailSide.fromPreference(null));
        assertEquals(ControlBarPlacement.RailSide.RIGHT, ControlBarPlacement.RailSide.fromPreference("right"));
        assertEquals(ControlBarPlacement.RailSide.RIGHT, ControlBarPlacement.RailSide.fromPreference("up"));
        assertEquals(ControlBarPlacement.RailSide.LEFT, ControlBarPlacement.RailSide.fromPreference("left"));
    }

    @Test
    public void aWorkspacesBarIsOneRowARailOnALandscapePhoneAndARowOnAWideView() {
        // Spec "The tiling wall", The Workspace bar.
        assertEquals(ControlBarForm.ONE_ROW, ControlBarForm.of(false, false, false, true, false));
        assertEquals(ControlBarForm.RAIL, ControlBarForm.of(true, false, false, true, false));
        assertEquals(ControlBarForm.ONE_ROW, ControlBarForm.of(true, false, false, true, true));
        // Home keeps its two rows.
        assertEquals(ControlBarForm.TWO_ROWS, ControlBarForm.of(false, false, false, false, false));
    }

    @Test
    public void theAzItemTurnsWithTheOrientationItIsAskedFor() {
        assertTrue(ControlBarForm.azItemRunsDownColumn(true, false, false));
        assertFalse(ControlBarForm.azItemRunsDownColumn(false, false, false));
        // A Workspace's bar is a rail in landscape only while it is not wide.
        assertTrue(ControlBarForm.azItemRunsDownColumn(true, true, false));
        assertFalse(ControlBarForm.azItemRunsDownColumn(true, true, true));
        assertFalse(ControlBarForm.azItemRunsDownColumn(false, true, false));
    }
}
