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

/** The shipped layouts equal today's Dock in content, and hold no key rows. */
public class DockLayoutDefaultsTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = DockLayout.UNITS / 10;

    /**
     * Terminal Home screen (the developer, 2026-12-13): a Workspace's Dock is the pinned apps, the
     * A-Z strip, then Search, Keyboard and Mouse mode on one plate in the middle; status on top is
     * the place chip and the window marks, then the processor, memory and weather. Home and Linux
     * apps: Home screen's Home, Linux apps as the Workspace.
     */
    @Test
    public void terminalHomeScreensWorkspaceIsAppsThenLettersThenACentredToolGroup() {
        DockLayouts set = DockLayoutDefaults.sets(com.termux.app.wall.UseAs.TERMINAL_HOME, StatusPlacement.TOP, false, false);
        assertEquals(DockLayoutDefaults.home(false, false), set.of(DockLayoutKind.HOME));
        DockLayout ws = set.of(DockLayoutKind.TERMINAL);
        assertEquals(ws, set.of(DockLayoutKind.LINUX_APPS));
        assertFalse(DockLimits.check(set).isProblem());
        assertEquals(4, ws.rows().size());
        assertEquals(Arrays.asList(DockBlock.PINNED_APPS), blocksOf(ws.rows().get(0)));
        assertEquals(DockLayout.UNITS, ws.rows().get(0).itemsOf(0).get(0).width());
        assertEquals(Arrays.asList(DockBlock.AZ), blocksOf(ws.rows().get(1)));
        DockRow tools = ws.rows().get(2);
        assertEquals(Arrays.asList(ControlBarToolOrder.id(ControlBarTool.SEARCH),
            ControlBarToolOrder.id(ControlBarTool.KEYBOARD), ControlBarToolOrder.id(ControlBarTool.MOUSE_MODE)),
            actionsOf(tools));
        List<DockItem> keys = tools.itemsOf(0);
        int left = keys.get(0).first();
        int right = DockLayout.UNITS - keys.get(2).end();
        assertEquals("the group stands in the middle", left, right);
        DockGroup group = tools.trim(0).groups().get(0);
        assertEquals(left, group.first());
        assertEquals(3 * C, group.width());
        DockRow top = ws.rows().get(3);
        assertTrue(top.isTop());
        assertEquals(Arrays.asList(DockBlock.PLACE, DockBlock.MARKS, DockBlock.CPU, DockBlock.MEMORY, DockBlock.WEATHER),
            blocksOf(top));
        assertEquals(0, top.itemsOf(0).get(0).first());
        assertEquals("the marks follow the chip", top.itemsOf(0).get(0).end(), top.itemsOf(0).get(1).first());
        assertEquals("the readings end the row", DockLayout.UNITS, top.itemsOf(0).get(4).end());
        // Within the row caps wherever status stands, so the store takes every later edit.
        for (String at : Arrays.asList(StatusPlacement.DOCK, StatusPlacement.HIDDEN)) {
            DockLayouts other = DockLayoutDefaults.sets(com.termux.app.wall.UseAs.TERMINAL_HOME, at, true, true);
            assertFalse(at + ": " + DockLimits.all(other), DockLimits.check(other).isProblem());
        }
        // The A-Z the Home screen set's switch carries stays Home's.
        assertEquals(DockLayoutDefaults.home(false, true),
            DockLayoutDefaults.sets(com.termux.app.wall.UseAs.TERMINAL_HOME, StatusPlacement.TOP, false, true).of(DockLayoutKind.HOME));
    }

    private static List<DockBlock> blocksOf(DockRow row) {
        List<DockBlock> blocks = new ArrayList<>();
        for (DockItem item : row.itemsOf(0)) if (item.block() != null) blocks.add(item.block());
        return blocks;
    }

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
    }

    @Test
    public void terminalsActionsAreNewPaneThenTheToolPill() {
        DockRow row = DockLayoutDefaults.terminal().rows().get(0);
        assertEquals(Arrays.asList(
            ControlBarToolOrder.id(ControlBarTool.NEW_TERMINAL),
            ControlBarToolOrder.id(ControlBarTool.NAVIGATION),
            ControlBarToolOrder.id(ControlBarTool.SEARCH),
            ControlBarToolOrder.id(ControlBarTool.KEYBOARD)), actionsOf(row));
    }

    @Test
    public void terminalIsNewPaneThenThePinnedAppsThenAPillOfNavigationSearchAndKeyboard() {
        List<DockItem> items = DockLayoutDefaults.terminal().rows().get(0).itemsOf(0);
        assertEquals(5, items.size());
        assertEquals(0, items.get(0).first());
        assertEquals(DockBlock.PINNED_APPS, items.get(1).block());
        assertEquals(C, items.get(1).first());
        assertEquals(DockLayout.UNITS - 4 * C, items.get(1).width());
        // The last three share one group, at the end of the row.
        assertEquals(Arrays.asList(new DockGroup(0, 7 * C, 1, 3 * C)),
            DockLayoutDefaults.terminal().rows().get(0).trim(0).groups());
        assertEquals(DockLayout.UNITS, items.get(4).end());
        // Today's tools are never dimmed: they act with or without a terminal in front.
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).button() != null) assertFalse(items.get(i).button().needsTerminal());
        }
    }

    @Test
    public void linuxAppsAddsMouseModeAfterNewPaneAndShipsAsItsOwnLayout() {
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
    public void theTerminalOnlyRowsHoldThePlaceAndMarksBesideNewPaneAndTheToolPill() {
        List<DockItem> terminal = DockLayoutDefaults.terminalOnlyRow().rows().get(0).itemsOf(0);
        assertEquals(DockBlock.PLACE, terminal.get(0).block());
        assertEquals(DockBlock.MARKS, terminal.get(1).block());
        assertEquals(DockLayout.UNITS, terminal.get(terminal.size() - 1).end());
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
    public void homeIsAppsThenMarksWithSearchAndWeatherThenAz() {
        DockLayout home = DockLayoutDefaults.home(true, true);
        assertEquals(3, home.rows().size());
        DockRow apps = home.rows().get(0);
        assertEquals(DockRow.Show.ALWAYS, apps.show());
        List<DockItem> items = apps.itemsOf(0);
        assertEquals(2, items.size());
        assertEquals(ControlBarToolOrder.id(ControlBarTool.DRAWER), items.get(0).button().tap().value());
        assertEquals(DockBlock.PINNED_APPS, items.get(1).block());
        assertEquals(C, items.get(1).first());
        assertEquals(DockLayout.UNITS - C, items.get(1).width());

        DockRow marks = home.rows().get(1);
        assertEquals(DockRow.Show.ALWAYS, marks.show());
        List<DockItem> second = marks.itemsOf(0);
        assertEquals(DockBlock.MARKS, second.get(0).block());
        assertEquals(0, second.get(0).first());
        assertEquals(4 * C, second.get(0).width());
        assertEquals(ControlBarToolOrder.id(ControlBarTool.SEARCH), second.get(1).button().tap().value());
        assertEquals(DockLayout.UNITS - 3 * C, second.get(1).first());
        assertEquals(DockBlock.WEATHER, second.get(2).block());
        assertEquals(DockLayout.UNITS - 2 * C, second.get(2).first());
        assertEquals(2 * C, second.get(2).width());
        // Search and the weather share one plate, a divider between them.
        DockTrim trim = marks.trim(0);
        assertEquals(1, trim.groups().size());
        assertEquals(DockLayout.UNITS - 3 * C, trim.groups().get(0).first());
        assertEquals(3 * C, trim.groups().get(0).width());
        assertEquals(1, trim.dividers().size());
        assertEquals(DockLayout.UNITS - 2 * C, trim.dividers().get(0).cell());

        assertTrue(home.rows().get(2).holdsOnlyAz());
        assertEquals(DockRow.Show.ALWAYS, home.rows().get(2).show());
        assertTrue(StatusItems.top(home).isEmpty());
    }

    @Test
    public void theFlagsTakeTheAzRowAndTheDrawerAway() {
        DockLayout bare = DockLayoutDefaults.home(false, false);
        assertEquals(2, bare.rows().size());
        List<DockItem> items = bare.rows().get(0).itemsOf(0);
        assertEquals(1, items.size());
        assertEquals(DockBlock.PINNED_APPS, items.get(0).block());
        assertEquals(0, items.get(0).first());
        assertEquals(DockLayout.UNITS, items.get(0).width());
        assertEquals(2, DockLayoutDefaults.home(true, false).rows().size());
        assertEquals(3, DockLayoutDefaults.home(false, true).rows().size());
        assertFalse(DockLimits.check(DockLayoutDefaults.home(true, true)).isProblem());
    }

    @Test
    public void theDrawerSwitchOnTheShippedHomeGivesTheShippedHomeWithTheDrawer() {
        DockSwitchPolicy.Switches off = new DockSwitchPolicy.Switches(false);
        DockSwitchPolicy.Switches on = new DockSwitchPolicy.Switches(true);
        assertEquals(DockLayoutDefaults.home(true, false),
            DockSwitchPolicy.apply(DockLayoutDefaults.home(false, false), off, on));
        // Off again, the Drawer goes and the apps keep their place (the switch never moves them).
        DockLayout off2 = DockSwitchPolicy.apply(DockLayoutDefaults.home(true, false), on, off);
        assertEquals(1, off2.rows().get(0).itemsOf(0).size());
        assertEquals(DockLayoutDefaults.home(false, false).rows().get(1), off2.rows().get(1));
    }

    @Test
    public void homeWearsNoStatusWhereverTheStatusStands() {
        for (String place : java.util.Arrays.asList(StatusPlacement.TOP, StatusPlacement.DOCK, StatusPlacement.HIDDEN)) {
            for (boolean terminalOnly : new boolean[] {false, true}) {
                assertEquals(place, DockLayoutDefaults.home(false, false),
                    DockLayoutDefaults.sets(terminalOnly, place, false, false).of(DockLayoutKind.HOME));
            }
        }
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
    public void everyRowFillsItsLine() {
        // Home's second row leaves a stretch between its marks and Search on purpose.
        DockLayout home = DockLayoutDefaults.home(true, true);
        List<DockRow> rows = new ArrayList<>();
        rows.add(home.rows().get(0));
        rows.add(home.rows().get(2));
        rows.addAll(DockLayoutDefaults.terminal().rows());
        rows.addAll(DockLayoutDefaults.linuxApps().rows());
        rows.addAll(DockLayoutDefaults.terminalOnlyRow().rows());
        rows.addAll(DockLayoutDefaults.terminalOnlyLinuxRow().rows());
        for (DockRow row : rows) {
            int covered = 0;
            for (DockItem item : row.itemsOf(0)) covered += item.width();
            assertEquals(row.toString(), DockLayout.UNITS, covered);
        }
    }

    @Test
    public void everyShippedRowHoldsABlockOrIsTheAzStrip() {
        List<DockLayout> shipped = new ArrayList<>();
        shipped.add(DockLayoutDefaults.terminal());
        shipped.add(DockLayoutDefaults.home(true, true));
        shipped.add(DockLayoutDefaults.home(false, false));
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
