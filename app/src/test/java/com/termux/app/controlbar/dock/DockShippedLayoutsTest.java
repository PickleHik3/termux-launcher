package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.StatusPlacement;
import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.page.UseAs;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The Docks that ship: the set Use as picks, status where its setting stands. */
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

    private static String id(ControlBarTool tool) {
        return ControlBarToolOrder.id(tool);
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

    /** What a Dock's rows show: when, then their items. */
    private static List<String> shown(DockLayout layout) {
        List<String> out = new ArrayList<>();
        for (DockRow row : layout.rows()) {
            StringBuilder line = new StringBuilder(row.show().name()).append(':');
            for (DockItem item : row.itemsOf(0))
                line.append(' ').append(item.isBlock() ? item.block().id() : item.button().tap().value());
            out.add(line.toString());
        }
        return out;
    }

    @Test
    public void aNewInstallsWorkspaceIsATilingDesktops() {
        String tools = "ALWAYS: " + String.join(" ", id(ControlBarTool.NEW_TERMINAL), "pane.float", "overview.toggle",
            id(ControlBarTool.NAVIGATION), id(ControlBarTool.SEARCH), id(ControlBarTool.KEYBOARD));
        String status = "TOP: chip marks cpu memory battery";
        for (UseAs useAs : new UseAs[] {UseAs.HOME, UseAs.TERMINAL_HOME}) {
            DockLayouts set = DockShippedLayouts.derive(DockLayoutDefaults.TILED_SETS, useAs, StatusPlacement.TOP, false, false);
            assertEquals(useAs.name(), Arrays.asList("KEYBOARD_DOWN: apps", tools, status),
                shown(set.of(DockLayoutKind.TERMINAL)));
        }
        DockLayouts terminal = DockShippedLayouts.derive(DockLayoutDefaults.TILED_SETS, UseAs.TERMINAL, StatusPlacement.TOP, false, false);
        assertEquals("no apps in Terminal only", Arrays.asList(tools, status), shown(terminal.of(DockLayoutKind.TERMINAL)));
        assertEquals("Linux apps reach Mouse mode",
            Arrays.asList(tools.replace("pane.float", id(ControlBarTool.MOUSE_MODE)), status),
            shown(terminal.of(DockLayoutKind.LINUX_APPS)));
    }

    @Test
    public void everyDockOfEverySetIsWithinTheLimits() {
        for (int sets = DockLayoutDefaults.FIRST_SETS; sets <= DockLayoutDefaults.TILED_SETS; sets++)
            for (UseAs useAs : UseAs.values())
                for (String place : new String[] {StatusPlacement.TOP, StatusPlacement.DOCK, StatusPlacement.HIDDEN})
                    assertSame(sets + " " + useAs + " " + place, DockLimits.Reason.NONE, DockLimits.check(
                        DockShippedLayouts.derive(sets, useAs, place, false, false)).reason());
    }
}
