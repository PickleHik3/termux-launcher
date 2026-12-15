package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.ControlBarTool;
import com.termux.app.controlbar.ControlBarToolOrder;
import com.termux.app.controlbar.StatusPlacement;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The Docks that ship: the set Use as picks, status where its setting stands (spec dock-defaults-2026-12-10). */
public class DockShippedLayoutsTest {

    /** Each item of {@code row} as "what at first*width", in written order, in the shipped ten cells. */
    private static List<String> itemsOf(DockRow row) {
        List<String> out = new ArrayList<>();
        for (DockItem item : row.itemsOf(0)) {
            String what = item.isBlock() ? item.block().id() : item.button().tap().value();
            assertEquals(what, 0, item.first() % DockTestKit.C);
            assertEquals(what, 0, item.width() % DockTestKit.C);
            out.add(what + "@" + item.first() / DockTestKit.C + "*" + item.width() / DockTestKit.C);
        }
        return out;
    }

    private static DockRow dockRow(DockLayout layout) {
        for (DockRow row : layout.rows()) if (row.show() == DockRow.Show.ALWAYS) return row;
        throw new AssertionError("no row shown always");
    }

    private static String id(ControlBarTool tool) {
        return ControlBarToolOrder.id(tool);
    }

    @Test
    public void theHomeScreenSetGivesHomeAndEachWorkspaceTheirPinnedApps() {
        DockLayouts set = DockShippedLayouts.derive(false, StatusPlacement.TOP, false, false);
        DockLayout home = set.of(DockLayoutKind.HOME);
        assertEquals(Arrays.asList("apps@0*10"), itemsOf(home.rows().get(0)));
        assertEquals(Arrays.asList("marks@0*4", id(ControlBarTool.SEARCH) + "@7*1", "weather@8*2"),
            itemsOf(home.rows().get(1)));
        assertEquals(Arrays.asList(id(ControlBarTool.NEW_TERMINAL) + "@0*1", "apps@1*6",
                id(ControlBarTool.NAVIGATION) + "@7*1", id(ControlBarTool.SEARCH) + "@8*1",
                id(ControlBarTool.KEYBOARD) + "@9*1"),
            itemsOf(dockRow(set.of(DockLayoutKind.TERMINAL))));
        assertEquals(Arrays.asList(id(ControlBarTool.NEW_TERMINAL) + "@0*1", id(ControlBarTool.MOUSE_MODE) + "@1*1",
                "apps@2*5", id(ControlBarTool.NAVIGATION) + "@7*1", id(ControlBarTool.SEARCH) + "@8*1",
                id(ControlBarTool.KEYBOARD) + "@9*1"),
            itemsOf(dockRow(set.of(DockLayoutKind.LINUX_APPS))));
        assertFalse("Linux apps ship as their own layout", set.isLinked());
    }

    @Test
    public void theTerminalOnlySetGivesEachWorkspaceItsPlaceAndMarks() {
        DockLayouts set = DockShippedLayouts.derive(true, StatusPlacement.TOP, false, false);
        assertEquals(Arrays.asList("chip@0*2", "marks@2*4", id(ControlBarTool.NEW_TERMINAL) + "@6*1",
                id(ControlBarTool.NAVIGATION) + "@7*1", id(ControlBarTool.SEARCH) + "@8*1",
                id(ControlBarTool.KEYBOARD) + "@9*1"),
            itemsOf(dockRow(set.of(DockLayoutKind.TERMINAL))));
        assertEquals(Arrays.asList("chip@0*2", "marks@2*3", id(ControlBarTool.NEW_TERMINAL) + "@5*1",
                id(ControlBarTool.MOUSE_MODE) + "@6*1", id(ControlBarTool.NAVIGATION) + "@7*1",
                id(ControlBarTool.SEARCH) + "@8*1", id(ControlBarTool.KEYBOARD) + "@9*1"),
            itemsOf(dockRow(set.of(DockLayoutKind.LINUX_APPS))));
        assertFalse(set.isLinked());
    }

    @Test
    public void onTopTheStatusHoldsThePlaceAndMarksOnlyWhereTheDockRowDoesNot() {
        List<DockBlock> placeMarksReadings = Arrays.asList(DockBlock.PLACE, DockBlock.MARKS,
            DockBlock.CPU, DockBlock.MEMORY, DockBlock.WEATHER);
        DockLayouts home = DockShippedLayouts.derive(false, StatusPlacement.TOP, false, false);
        assertTrue("Home's Dock holds its marks and weather", StatusItems.top(home.of(DockLayoutKind.HOME)).isEmpty());
        for (DockLayoutKind kind : Arrays.asList(DockLayoutKind.TERMINAL, DockLayoutKind.LINUX_APPS)) {
            DockLayout layout = home.of(kind);
            assertEquals(kind.name(), placeMarksReadings, blocksOf(StatusItems.top(layout)));
            assertEquals("one Dock row under the top row", 2, layout.rows().size());
        }
        DockLayouts terminal = DockShippedLayouts.derive(true, StatusPlacement.TOP, false, false);
        for (DockLayoutKind kind : Arrays.asList(DockLayoutKind.TERMINAL, DockLayoutKind.LINUX_APPS)) {
            assertEquals(kind.name(), Arrays.asList(DockBlock.CPU, DockBlock.MEMORY, DockBlock.WEATHER),
                blocksOf(StatusItems.top(terminal.of(kind))));
        }
    }

    @Test
    public void inTheDockTheStatusIsARowOverTheDockRowShownWithTheKeyboardDown() {
        DockLayouts set = DockShippedLayouts.derive(false, StatusPlacement.DOCK, false, false);
        for (DockLayoutKind kind : Arrays.asList(DockLayoutKind.TERMINAL, DockLayoutKind.LINUX_APPS)) {
            DockLayout layout = set.of(kind);
            assertEquals(kind.name(), 2, layout.rows().size());
            DockRow status = layout.rows().get(0);
            assertEquals(DockRow.Show.KEYBOARD_DOWN, status.show());
            assertEquals(Arrays.asList(DockBlock.PLACE, DockBlock.MARKS, DockBlock.CPU, DockBlock.MEMORY,
                DockBlock.WEATHER), blocksOf(status.itemsOf(0)));
            assertTrue(StatusItems.top(layout).isEmpty());
            assertFalse(DockLimits.check(layout).isProblem());
        }
    }

    @Test
    public void hiddenStatusLeavesTheDockRowAlone() {
        for (boolean terminalOnly : new boolean[] {false, true}) {
            DockLayouts set = DockShippedLayouts.derive(terminalOnly, StatusPlacement.HIDDEN, false, false);
            for (DockLayoutKind kind : Arrays.asList(DockLayoutKind.TERMINAL, DockLayoutKind.LINUX_APPS)) {
                assertEquals(1, set.of(kind).rows().size());
                assertEquals(DockRow.Show.ALWAYS, set.of(kind).rows().get(0).show());
            }
        }
    }

    @Test
    public void theSwitchesStillAddTheDrawerItemAndTheLettersToHome() {
        DockLayout home = DockShippedLayouts.derive(false, StatusPlacement.HIDDEN, true, true).of(DockLayoutKind.HOME);
        assertEquals(Arrays.asList(id(ControlBarTool.DRAWER) + "@0*1", "apps@1*9"),
            itemsOf(home.rows().get(0)));
        assertTrue(home.rows().get(2).holdsOnlyAz());
    }

    @Test
    public void everySetIsWithinTheLimits() {
        for (boolean terminalOnly : new boolean[] {false, true}) {
            for (String place : Arrays.asList(StatusPlacement.TOP, StatusPlacement.DOCK, StatusPlacement.HIDDEN)) {
                DockLayouts set = StatusItems.withTopRows(DockShippedLayouts.derive(terminalOnly, place, false, false));
                assertFalse(terminalOnly + " " + place, DockLimits.check(set).isProblem());
            }
        }
    }

    @Test
    public void noUnknownPlaceLeavesTheStatusOut() {
        assertEquals(DockShippedLayouts.derive(false, StatusPlacement.TOP, false, false),
            DockShippedLayouts.derive(false, null, false, false));
    }

    private static List<DockBlock> blocksOf(List<DockItem> items) {
        List<DockBlock> out = new ArrayList<>();
        for (DockItem item : items) if (item.isBlock()) out.add(item.block());
        return out;
    }
}
