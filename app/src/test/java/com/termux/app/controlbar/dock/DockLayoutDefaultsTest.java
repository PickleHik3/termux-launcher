package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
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
    public void terminalsActionsAreTodaysTools() {
        DockRow row = DockLayoutDefaults.terminal().rows().get(0);
        assertEquals(Arrays.asList(
            ControlBarToolOrder.id(ControlBarTool.NEW_TERMINAL),
            ControlBarToolOrder.id(ControlBarTool.MOUSE_MODE),
            ControlBarToolOrder.id(ControlBarTool.NAVIGATION),
            ControlBarToolOrder.id(ControlBarTool.SEARCH)), actionsOf(row));
    }

    @Test
    public void terminalIsTheChipThenAPillOfNewAndMouseThenAPillOfNavigationAndSearchAtTheEnd() {
        List<DockItem> items = DockLayoutDefaults.terminal().rows().get(0).itemsOf(0);
        assertEquals(5, items.size());
        assertEquals(DockBlock.PLACE, items.get(0).block());
        assertEquals(0, items.get(0).first());
        // Two groups: New and Mouse, then Navigation and Search at the end.
        assertEquals(Arrays.asList(new DockGroup(0, 2, 1, 2), new DockGroup(0, 8, 1, 2)),
            DockLayoutDefaults.terminal().rows().get(0).trim(0).groups());
        assertEquals(DockLayout.DEFAULT_CELLS, items.get(4).end());
        // Today's tools are never dimmed: they act with or without a terminal in front.
        for (int i = 1; i < items.size(); i++) assertFalse(items.get(i).button().needsTerminal());
    }

    @Test
    public void linuxAppsShipLinkedToTerminal() {
        DockLayouts shipped = DockLayoutDefaults.shipped(true, true, true);
        assertTrue(shipped.isLinked());
        assertSame(shipped.of(DockLayoutKind.TERMINAL), shipped.of(DockLayoutKind.LINUX_APPS));
        assertEquals(DockLayoutDefaults.terminal(), shipped.of(DockLayoutKind.TERMINAL));
        assertTrue(shipped.buttons().isEmpty());
    }

    @Test
    public void homeWithEverythingIsStatusAppsAndAzRows() {
        DockLayout home = DockLayoutDefaults.home(true, true, true);
        assertEquals(3, home.rows().size());
        DockRow status = home.rows().get(0);
        assertEquals(DockRow.Show.KEYBOARD_DOWN, status.show());
        // The place chip, the marks, then four readings a cell each, across the whole row.
        List<DockBlock> blocks = new java.util.ArrayList<>();
        int cells = 0;
        for (DockItem item : status.itemsOf(0)) {
            blocks.add(item.block());
            cells += item.width();
        }
        assertEquals(java.util.Arrays.asList(DockBlock.PLACE, DockBlock.MARKS, DockBlock.CPU, DockBlock.MEMORY,
            DockBlock.WEATHER, DockBlock.BATTERY), blocks);
        assertEquals(home.cells(), cells);
        DockRow apps = home.rows().get(1);
        assertEquals(DockRow.Show.ALWAYS, apps.show());
        List<DockItem> items = apps.itemsOf(0);
        assertEquals(ControlBarToolOrder.id(ControlBarTool.DRAWER), items.get(0).button().tap().value());
        assertEquals(DockBlock.PINNED_APPS, items.get(1).block());
        assertEquals(1, items.get(1).first());
        assertTrue(home.rows().get(2).isAzStrip());
        assertEquals(DockRow.Show.ALWAYS, home.rows().get(2).show());
    }

    @Test
    public void theFlagsTakeRowsAndTheDrawerAway() {
        DockLayout bare = DockLayoutDefaults.home(false, false, false);
        assertEquals(1, bare.rows().size());
        List<DockItem> items = bare.rows().get(0).itemsOf(0);
        assertEquals(DockBlock.PINNED_APPS, items.get(0).block());
        assertEquals(0, items.get(0).first());
        // The apps block fills the cells the drawer and the trailing pill leave.
        assertEquals(DockLayout.DEFAULT_CELLS - 2, items.get(0).width());
        assertEquals(DockLayout.DEFAULT_CELLS - 3, DockLayoutDefaults.home(false, true, false).rows().get(0)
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
    public void everyRowFillsItsCellsOrLeavesOnlyTheGapTheTerminalDoes() {
        // Home's rows run edge to edge; the Terminal row keeps its four middle cells empty.
        for (DockRow row : DockLayoutDefaults.home(true, true, true).rows()) {
            int covered = 0;
            for (DockItem item : row.itemsOf(0)) covered += item.width();
            assertEquals(DockLayout.DEFAULT_CELLS, covered);
        }
        int covered = 0;
        for (DockItem item : DockLayoutDefaults.terminal().rows().get(0).itemsOf(0)) covered += item.width();
        assertEquals(DockLayout.DEFAULT_CELLS - 4, covered);
    }

    @Test
    public void everyShippedRowHoldsABlockOrIsTheAzStrip() {
        List<DockLayout> shipped = new ArrayList<>();
        shipped.add(DockLayoutDefaults.terminal());
        shipped.add(DockLayoutDefaults.home(true, true, true));
        shipped.add(DockLayoutDefaults.home(false, false, false));
        for (DockLayout layout : shipped) {
            for (DockRow row : layout.rows()) assertTrue(row.toString(), row.holdsBlock() || row.isAzStrip());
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
