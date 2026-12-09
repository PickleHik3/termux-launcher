package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The shipped layouts are today's settings: the flags, then the stored tool orders on top. */
public class DockShippedLayoutsTest {

    private static List<String> actionsOf(DockLayout layout, int row) {
        List<String> actions = new ArrayList<>();
        for (DockItem item : layout.rows().get(row).itemsOf(0)) {
            if (!item.isBlock()) actions.add(item.button().tap().value());
        }
        return actions;
    }

    @Test
    public void withNoStoredOrderTheResultIsTheDefaultsForEveryFlag() {
        boolean[] both = {false, true};
        for (boolean drawer : both) for (boolean az : both) {
            // Home always holds the status row: where status stands is applied when drawing.
            DockLayouts expected = DockLayoutDefaults.shipped(true, drawer, az);
            assertEquals(expected, DockShippedLayouts.derive(drawer, az, null, null, null));
            assertEquals(expected, DockShippedLayouts.derive(drawer, az, "", "  ", ""));
            assertTrue(DockShippedLayouts.derive(drawer, az, null, null, null).isLinked());
        }
    }

    @Test
    public void aStoredHomeOrderThatIsTheBarsOwnLeavesHomeAsShipped() {
        DockLayouts derived = DockShippedLayouts.derive(true, false, "drawer,pinned_apps", null, null);
        assertEquals(DockLayoutDefaults.shipped(true, true, false), derived);
    }

    @Test
    public void terminalsStoredOrderDecidesItsToolsAndLinuxAppsBecomesItsOwnLayout() {
        DockLayouts derived = DockShippedLayouts.derive(false, false, null, "new_terminal", null);
        assertEquals(Arrays.asList("new_terminal", "navigation", "search"),
            actionsOf(derived.of(DockLayoutKind.TERMINAL), 0));
        assertFalse(derived.isLinked());
        // Linux apps keeps what it showed: it has no stored order of its own.
        assertEquals(DockLayoutDefaults.terminal(), derived.ownLinuxApps());
        assertFalse(DockLimits.check(derived).isProblem());
    }

    @Test
    public void aTerminalWithNoToolsKeepsTheChipAndTheTrailingPair() {
        DockLayouts derived = DockShippedLayouts.derive(false, false, null, "-", null);
        DockLayout terminal = derived.of(DockLayoutKind.TERMINAL);
        assertEquals(Arrays.asList("navigation", "search"), actionsOf(terminal, 0));
        assertEquals(DockBlock.PLACE, terminal.rows().get(0).itemsOf(0).get(0).block());
        assertFalse(DockLimits.check(derived).isProblem());
    }

    @Test
    public void linuxAppsOrderDecidesTheOrderOfItsTools() {
        DockLayouts derived = DockShippedLayouts.derive(false, false, null, null, "mouse_mode,new_terminal");
        assertFalse(derived.isLinked());
        assertEquals(Arrays.asList("mouse_mode", "new_terminal", "navigation", "search"),
            actionsOf(derived.of(DockLayoutKind.LINUX_APPS), 0));
        assertEquals(DockLayoutDefaults.terminal(), derived.of(DockLayoutKind.TERMINAL));
        assertFalse(DockLimits.check(derived).isProblem());
    }

    @Test
    public void linuxAppsStaysLinkedWhileItsOrderSaysWhatTerminalShips() {
        DockLayouts derived = DockShippedLayouts.derive(false, false, null, null, "new_terminal,mouse_mode");
        assertTrue(derived.isLinked());
        assertEquals(DockLayoutDefaults.shipped(true, false, false), derived);
    }

    @Test
    public void homeOrderPutsThePinnedAppsBeforeTheDrawerOrDropsThem() {
        DockLayouts flipped = DockShippedLayouts.derive(true, false, "pinned_apps,drawer", null, null);
        // Row 0 is the status row; the apps row follows it.
        List<DockItem> items = flipped.of(DockLayoutKind.HOME).rows().get(1).itemsOf(0);
        DockItem first = items.get(0);
        assertTrue(first.isBlock());
        assertEquals(DockBlock.PINNED_APPS, first.block());
        assertEquals(0, first.first());
        DockItem second = items.get(1);
        assertEquals("drawer", second.button().tap().value());
        assertEquals(first.end(), second.first());
        assertFalse(DockLimits.check(flipped).isProblem());

        DockLayouts none = DockShippedLayouts.derive(true, false, "drawer", null, null);
        for (DockItem item : none.of(DockLayoutKind.HOME).rows().get(1).itemsOf(0)) {
            assertFalse(item.isBlock());
        }
        assertFalse(DockLimits.check(none).isProblem());
        assertNotEquals(DockLayoutDefaults.shipped(true, true, false), none);
    }

    @Test
    public void theDrawerSwitchDecidesWhetherTheDrawerIsThereWhateverIsStored() {
        DockLayouts off = DockShippedLayouts.derive(false, false, "drawer,pinned_apps", null, null);
        assertEquals(DockLayoutDefaults.shipped(true, false, false), off);
        assertNull(off.ownLinuxApps());
    }

    /** A stored Home order that moves the Pinned apps keeps the row's groups: the plate is not lost. */
    @Test
    public void aStoredHomeOrderKeepsTheRowsGroups() {
        DockLayout shipped = DockShippedLayouts.derive(true, false, null, null, null).of(DockLayoutKind.HOME);
        int groups = 0;
        for (DockRow row : shipped.rows()) groups += row.trim(0).groups().size();
        for (String order : new String[] {"pinned_apps,drawer", "drawer"}) {
            DockLayout home = DockShippedLayouts.derive(true, false, order, null, null).of(DockLayoutKind.HOME);
            int kept = 0;
            for (DockRow row : home.rows()) kept += row.trim(0).groups().size();
            assertEquals(order, groups, kept);
            assertTrue(order + ": " + DockLimits.all(DockLayouts.linked(home, DockLayoutDefaults.terminal())),
                DockLimits.all(DockLayouts.linked(home, DockLayoutDefaults.terminal())).isEmpty());
        }
    }
}
