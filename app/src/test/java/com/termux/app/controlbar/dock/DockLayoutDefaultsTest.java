package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.StatusPlacement;
import com.termux.app.controlbar.dock.model.DockAct;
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

/** The shipped layouts equal today's Dock in content, and hold no key rows. */
public class DockLayoutDefaultsTest {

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

    /** Terminal first's set is built apart from the others, so the store takes every later edit only if it is checked apart. */
    @Test
    public void terminalHomeScreensSetIsWithinTheLimitsWhereverStatusStands() {
        for (String at : Arrays.asList(StatusPlacement.TOP, StatusPlacement.DOCK, StatusPlacement.HIDDEN)) {
            for (boolean flags : new boolean[] {false, true}) {
                DockLayouts set = DockLayoutDefaults.sets(UseAs.TERMINAL_HOME, at, flags, flags);
                assertFalse(at + " " + flags + ": " + DockLimits.all(set), DockLimits.check(set).isProblem());
            }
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
}
