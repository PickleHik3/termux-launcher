package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.ControlBarTool;
import com.termux.app.controlbar.ControlBarToolOrder;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The shipped layouts equal today's Dock in content, and hold no key rows. */
public class DockLayoutDefaultsTest {

    private static List<String> actionsOf(DockRow row) {
        List<String> actions = new ArrayList<>();
        for (DockItem item : row.itemsOf(0)) {
            if (item.button() != null) {
                assertEquals(DockAct.Kind.ACTION, item.button().tap().kind());
                actions.add(item.button().tap().value());
            }
        }
        return actions;
    }

    @Test
    public void terminalIsOneAlwaysRowOnEveryPage() {
        DockLayout terminal = DockLayoutDefaults.terminal();
        assertEquals(1, terminal.rows().size());
        DockRow row = terminal.rows().get(0);
        assertEquals(DockRow.Show.ALWAYS, row.show());
        assertTrue(row.everyPage());
        assertEquals(DockLayout.DEFAULT_CELLS, terminal.cells());
        assertEquals(DockLayout.DEFAULT_ROW_HEIGHT_DP, terminal.rowHeightDp());
    }

    @Test
    public void terminalsActionsAreNewWindowThenTheToolPill() {
        DockRow row = DockLayoutDefaults.terminal().rows().get(0);
        assertEquals(Arrays.asList(
            ControlBarToolOrder.id(ControlBarTool.NEW_TERMINAL),
            ControlBarToolOrder.id(ControlBarTool.NAVIGATION),
            ControlBarToolOrder.id(ControlBarTool.SEARCH),
            ControlBarToolOrder.id(ControlBarTool.KEYBOARD)), actionsOf(row));
    }

    @Test
    public void terminalIsNewWindowThenThePinnedAppsThenAPillOfNavigationSearchAndKeyboard() {
        List<DockItem> items = DockLayoutDefaults.terminal().rows().get(0).itemsOf(0);
        assertEquals(5, items.size());
        assertEquals(0, items.get(0).first());
        assertEquals(DockBlock.PINNED_APPS, items.get(1).block());
        assertEquals(1, items.get(1).first());
        assertEquals(DockLayout.DEFAULT_CELLS - 4, items.get(1).width());
        // The last three share one group, at the end of the row.
        assertEquals(Arrays.asList(new DockGroup(0, 7, 1, 3)),
            DockLayoutDefaults.terminal().rows().get(0).trim(0).groups());
        assertEquals(DockLayout.DEFAULT_CELLS, items.get(4).end());
        // Today's tools are never dimmed: they act with or without a terminal in front.
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).button() != null) assertFalse(items.get(i).button().needsTerminal());
        }
    }

    @Test
    public void linuxAppsAddsMouseModeAfterNewWindowAndShipsAsItsOwnLayout() {
        DockLayouts shipped = DockLayoutDefaults.shipped(true, true, true);
        assertFalse(shipped.isLinked());
        assertEquals(DockLayoutDefaults.linuxApps().rows().get(0), dockRowOf(shipped.of(DockLayoutKind.LINUX_APPS)));
        assertEquals(Arrays.asList(
            ControlBarToolOrder.id(ControlBarTool.NEW_TERMINAL),
            ControlBarToolOrder.id(ControlBarTool.MOUSE_MODE),
            ControlBarToolOrder.id(ControlBarTool.NAVIGATION),
            ControlBarToolOrder.id(ControlBarTool.SEARCH),
            ControlBarToolOrder.id(ControlBarTool.KEYBOARD)), actionsOf(DockLayoutDefaults.linuxApps().rows().get(0)));
        assertEquals(DockLayoutDefaults.terminal().rows().get(0), dockRowOf(shipped.of(DockLayoutKind.TERMINAL)));
        assertTrue(shipped.buttons().isEmpty());
    }

    @Test
    public void theTerminalOnlyRowsHoldThePlaceAndMarksBesideNewWindowAndTheToolPill() {
        List<DockItem> terminal = DockLayoutDefaults.terminalOnlyRow().rows().get(0).itemsOf(0);
        assertEquals(DockBlock.PLACE, terminal.get(0).block());
        assertEquals(DockBlock.MARKS, terminal.get(1).block());
        assertEquals(DockLayout.DEFAULT_CELLS, terminal.get(terminal.size() - 1).end());
        List<String> linux = actionsOf(DockLayoutDefaults.terminalOnlyLinuxRow().rows().get(0));
        assertEquals(Arrays.asList(
            ControlBarToolOrder.id(ControlBarTool.NEW_TERMINAL),
            ControlBarToolOrder.id(ControlBarTool.MOUSE_MODE),
            ControlBarToolOrder.id(ControlBarTool.NAVIGATION),
            ControlBarToolOrder.id(ControlBarTool.SEARCH),
            ControlBarToolOrder.id(ControlBarTool.KEYBOARD)), linux);
    }

    private static DockRow dockRowOf(DockLayout layout) {
        for (DockRow row : layout.rows()) if (row.show() == DockRow.Show.ALWAYS) return row;
        throw new AssertionError("no row shown always");
    }

    @Test
    public void homeWithEverythingIsStatusAppsAndAzRows() {
        DockLayout home = DockLayoutDefaults.home(true, true, true);
        assertEquals(3, home.rows().size());
        DockRow status = home.rows().get(0);
        assertEquals(DockRow.Show.KEYBOARD_DOWN, status.show());
        // The place chip, the marks, then three readings a cell each, across the whole row.
        List<DockBlock> blocks = new java.util.ArrayList<>();
        int cells = 0;
        for (DockItem item : status.itemsOf(0)) {
            blocks.add(item.block());
            cells += item.width();
        }
        assertEquals(java.util.Arrays.asList(DockBlock.PLACE, DockBlock.MARKS, DockBlock.CPU, DockBlock.MEMORY,
            DockBlock.WEATHER), blocks);
        assertEquals(home.cells(), cells);
        DockRow apps = home.rows().get(1);
        assertEquals(DockRow.Show.ALWAYS, apps.show());
        List<DockItem> items = apps.itemsOf(0);
        assertEquals(ControlBarToolOrder.id(ControlBarTool.DRAWER), items.get(0).button().tap().value());
        assertEquals(DockBlock.PINNED_APPS, items.get(1).block());
        assertEquals(1, items.get(1).first());
        assertEquals(ControlBarToolOrder.id(ControlBarTool.SEARCH), items.get(2).button().tap().value());
        assertEquals(DockLayout.DEFAULT_CELLS - 1, items.get(2).first());
        assertTrue(home.rows().get(2).holdsOnlyAz());
        assertEquals(DockRow.Show.ALWAYS, home.rows().get(2).show());
    }

    @Test
    public void theFlagsTakeRowsAndTheDrawerAway() {
        DockLayout bare = DockLayoutDefaults.home(false, false, false);
        assertEquals(1, bare.rows().size());
        List<DockItem> items = bare.rows().get(0).itemsOf(0);
        assertEquals(DockBlock.PINNED_APPS, items.get(0).block());
        assertEquals(0, items.get(0).first());
        // The apps block fills the cells Search leaves.
        assertEquals(DockLayout.DEFAULT_CELLS - 1, items.get(0).width());
        assertEquals(DockLayout.DEFAULT_CELLS - 2, DockLayoutDefaults.home(false, true, false).rows().get(0)
            .itemsOf(0).get(1).width());
        assertEquals(2, DockLayoutDefaults.home(true, false, false).rows().size());
        assertEquals(2, DockLayoutDefaults.home(false, false, true).rows().size());
    }

    @Test
    public void noShippedRowHoldsAKey() {
        for (int flags = 0; flags < 8; flags++) {
            DockLayouts shipped = DockLayoutDefaults.shipped((flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0);
            for (DockLayoutKind kind : DockLayoutKind.values()) {
                for (DockRow row : shipped.of(kind).rows()) {
                    for (DockItem item : row.itemsOf(0)) {
                        if (item.button() == null) continue;
                        assertEquals(DockAct.Kind.ACTION, item.button().tap().kind());
                    }
                }
            }
        }
    }

    @Test
    public void everyRowFillsItsCells() {
        List<DockRow> rows = new ArrayList<>(DockLayoutDefaults.home(true, true, true).rows());
        rows.addAll(DockLayoutDefaults.terminal().rows());
        rows.addAll(DockLayoutDefaults.linuxApps().rows());
        rows.addAll(DockLayoutDefaults.terminalOnlyRow().rows());
        rows.addAll(DockLayoutDefaults.terminalOnlyLinuxRow().rows());
        for (DockRow row : rows) {
            int covered = 0;
            for (DockItem item : row.itemsOf(0)) covered += item.width();
            assertEquals(row.toString(), DockLayout.DEFAULT_CELLS, covered);
        }
    }

    @Test
    public void everyShippedRowHoldsABlockOrIsTheAzStrip() {
        List<DockLayout> shipped = new ArrayList<>();
        shipped.add(DockLayoutDefaults.terminal());
        shipped.add(DockLayoutDefaults.home(true, true, true));
        shipped.add(DockLayoutDefaults.home(false, false, false));
        for (DockLayout layout : shipped) {
            for (DockRow row : layout.rows()) assertTrue(row.toString(), row.holdsBlock() || row.holdsOnlyAz());
        }
    }

    @Test
    public void everyShippedRowStaysOnEveryPage() {
        DockLayouts shipped = DockLayoutDefaults.shipped(true, true, true);
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            for (DockRow row : shipped.of(kind).rows()) {
                assertTrue(kind + " row turns with the page", row.everyPage());
            }
        }
    }
}
