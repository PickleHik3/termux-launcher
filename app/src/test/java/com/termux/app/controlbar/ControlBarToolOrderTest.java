package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.ControlBarToolOrder.Place;
import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.page.PaneKind;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** Which tools each place holds, and in what order (#452). */
public class ControlBarToolOrderTest {

    @Test
    public void nothingStoredLeavesTheBarsOwnLists() {
        // A Workspace's bar holds New window, and Mouse mode for a Linux window.
        assertEquals(Collections.singletonList(ControlBarTool.NEW_TERMINAL),
            ControlBarToolOrder.resolve(Place.TERMINAL, null, false));
        assertEquals(Arrays.asList(ControlBarTool.NEW_TERMINAL, ControlBarTool.MOUSE_MODE),
            ControlBarToolOrder.resolve(Place.LINUX_APP, "", false));
        assertEquals(Arrays.asList(ControlBarTool.DRAWER, ControlBarTool.PINNED_APPS),
            ControlBarToolOrder.resolve(Place.HOME, null, true));
        assertEquals(Collections.singletonList(ControlBarTool.PINNED_APPS),
            ControlBarToolOrder.resolve(Place.HOME, null, false));
    }

    @Test
    public void storedToolsStandInTheirOrderAndAToolLeftOutIsOff() {
        assertEquals(Arrays.asList(ControlBarTool.MOUSE_MODE, ControlBarTool.NEW_TERMINAL),
            ControlBarToolOrder.resolve(Place.LINUX_APP, "mouse_mode,new_terminal", false));
        assertEquals(Collections.singletonList(ControlBarTool.MOUSE_MODE),
            ControlBarToolOrder.resolve(Place.LINUX_APP, "mouse_mode", false));
    }

    @Test
    public void unknownRepeatedAndForeignNamesAreIgnored() {
        // The tools that moved to the pills are foreign to a Workspace's bar now.
        assertEquals(Arrays.asList(ControlBarTool.MOUSE_MODE, ControlBarTool.NEW_TERMINAL),
            ControlBarToolOrder.resolve(Place.LINUX_APP,
                "mouse_mode,bogus,keyboard,mouse_mode,pinned_apps, new_terminal,split,window_menu", false));
    }

    @Test
    public void noToolAtAllIsStoredAsADashAndStaysEmpty() {
        assertEquals("-", ControlBarToolOrder.format(Collections.<ControlBarTool>emptyList()));
        assertTrue(ControlBarToolOrder.resolve(Place.TERMINAL, "-", false).isEmpty());
        assertEquals("-", ControlBarToolOrder.normalise(Place.TERMINAL, ""));
    }

    @Test
    public void homeHoldsTheDrawerOnlyWhileItsSettingIsOn() {
        assertEquals(Arrays.asList(ControlBarTool.PINNED_APPS, ControlBarTool.DRAWER),
            ControlBarToolOrder.resolve(Place.HOME, "pinned_apps,drawer", true));
        assertEquals(Collections.singletonList(ControlBarTool.PINNED_APPS),
            ControlBarToolOrder.resolve(Place.HOME, "pinned_apps,drawer", false));
        // Switched on but missing from the stored order: it leads.
        assertEquals(Arrays.asList(ControlBarTool.DRAWER, ControlBarTool.PINNED_APPS),
            ControlBarToolOrder.resolve(Place.HOME, "pinned_apps", true));
    }

    @Test
    public void everyPlaceOffersToolsItsRowsCanHold() {
        assertTrue(ControlBarToolOrder.options(Place.HOME).contains(ControlBarTool.DRAWER));
        assertTrue(ControlBarToolOrder.options(Place.HOME).contains(ControlBarTool.PINNED_APPS));
        // Mouse mode joins the bar while a Linux window has focus.
        assertFalse(ControlBarToolOrder.options(Place.TERMINAL).contains(ControlBarTool.MOUSE_MODE));
        assertTrue(ControlBarToolOrder.options(Place.LINUX_APP).contains(ControlBarTool.MOUSE_MODE));
        assertNull(Place.ofId("bogus"));
        assertEquals(Place.LINUX_APP, Place.ofId("linux"));
    }

    @Test
    public void rowsReadTheStoredToolsForThePlaceInFront() {
        ControlBarRows.StoredTools stored = new ControlBarRows.StoredTools(
            "pinned_apps", "split,keyboard", "window_menu");
        ControlBarFront shell = ControlBarFront.workspace(1, PaneKind.SHELL,
            Collections.singletonList(new ControlBarFront.Pane(5, PaneKind.SHELL, null)), 5);
        // The tools that moved to the pills leave a stored list; New window always stays.
        assertEquals(Collections.singletonList(ControlBarTool.NEW_TERMINAL),
            ControlBarRows.of(shell, true, stored).tools);
        ControlBarFront app = ControlBarFront.workspace(1, PaneKind.LINUX_APP,
            Collections.singletonList(new ControlBarFront.Pane(6, PaneKind.LINUX_APP, null)), 6);
        ControlBarRows.StoredTools mouseFirst = new ControlBarRows.StoredTools(
            "pinned_apps", "mouse_mode,new_terminal", "mouse_mode,new_terminal");
        assertEquals("a stored order stands", Arrays.asList(ControlBarTool.MOUSE_MODE, ControlBarTool.NEW_TERMINAL),
            ControlBarRows.of(app, true, mouseFirst).tools);
        assertEquals("Mouse mode only for a Linux window", Collections.singletonList(ControlBarTool.NEW_TERMINAL),
            ControlBarRows.of(shell, true, mouseFirst).tools);
        assertEquals(Arrays.asList(ControlBarTool.DRAWER, ControlBarTool.PINNED_APPS),
            ControlBarRows.of(ControlBarFront.home(1, 0), true, stored).tools);
    }

}
