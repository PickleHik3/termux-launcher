package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockSwitchPolicy.Switches;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A switch flip reaches an edited Home layout: Drawer item and A-Z edge, nothing else moves. */
public class DockSwitchPolicyTest {

    private static final Switches OFF = new Switches(false, false);
    private static final Switches DRAWER = new Switches(true, false);
    private static final Switches AZ = new Switches(false, true);

    private static DockLayout withButtonRow(DockLayout home) {
        List<DockRow> rows = new ArrayList<>(home.rows());
        rows.add(0, DockTestKit.row(DockRow.Show.KEYBOARD_DOWN, false, DockTestKit.key("esc", 0)));
        return home.withRows(rows);
    }

    @Test
    public void drawerOnGoesWhereTheShippedRowPutsIt() {
        DockLayout edited = withButtonRow(DockLayoutDefaults.home(false, false, false));
        DockLayout out = DockSwitchPolicy.apply(edited, OFF, DRAWER);
        // Every other row is kept; the apps row reads exactly as shipped with the drawer.
        assertEquals(edited.rows().get(0), out.rows().get(0));
        assertEquals(DockLayoutDefaults.home(false, true, false).rows().get(0), out.rows().get(1));
        assertFalse(DockLimits.check(DockLayoutDefaults.shipped(false, true, false)
            .with(DockLayoutKind.HOME, out)).isProblem());
    }

    @Test
    public void drawerOnTakesTheNearestFreeSlot() {
        DockItem apps = DockItem.block(DockBlock.PINNED_APPS, 0, 5);
        DockLayout edited = DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, true, DockTestKit.items(apps, DockTestKit.key("esc", 6)))));
        DockLayout out = DockSwitchPolicy.apply(edited, OFF, DRAWER);
        List<DockItem> items = out.rows().get(0).itemsOf(0);
        assertEquals(apps, items.get(0));
        assertEquals(5, items.get(1).first());
        assertEquals(6, items.get(2).first());
    }

    @Test
    public void drawerOnWithoutAnyRoomShrinksTheAppsFromTheLeft() {
        DockLayout out = DockSwitchPolicy.apply(DockLayoutDefaults.home(false, false, false), OFF, DRAWER);
        assertEquals(DockLayoutDefaults.home(false, true, false), out);
    }

    @Test
    public void drawerOnTwiceAddsOnce() {
        DockLayout home = DockLayoutDefaults.home(false, true, false);
        assertSame(home, DockSwitchPolicy.apply(home, OFF, DRAWER));
    }

    @Test
    public void drawerOffRemovesOnlyTheDrawer() {
        DockLayout edited = withButtonRow(DockLayoutDefaults.home(false, true, false));
        DockLayout out = DockSwitchPolicy.apply(edited, DRAWER, OFF);
        assertEquals(edited.rows().get(0), out.rows().get(0));
        List<DockItem> before = edited.rows().get(1).itemsOf(0);
        List<DockItem> after = out.rows().get(1).itemsOf(0);
        assertEquals(before.size() - 1, after.size());
        for (DockItem item : after) assertTrue(before.contains(item));
    }

    @Test
    public void azFollowsTheSwitch() {
        DockLayout edited = withButtonRow(DockLayoutDefaults.home(false, false, false));
        DockLayout on = DockSwitchPolicy.apply(edited, OFF, AZ);
        assertTrue(on.rows().get(on.rows().size() - 1).isAzStrip());
        assertEquals(edited.rows().size() + 1, on.rows().size());
        DockLayout off = DockSwitchPolicy.apply(on, AZ, OFF);
        assertEquals(edited, off);
    }

    @Test
    public void unchangedSwitchesChangeNothing() {
        DockLayout home = withButtonRow(DockLayoutDefaults.home(false, true, true));
        assertSame(home, DockSwitchPolicy.apply(home, DRAWER, DRAWER));
    }

    @Test
    public void storeCarriesAFlipIntoAStoredHome() {
        Map<String, String> file = new LinkedHashMap<>();
        DockLayoutStore.Storage storage = new DockLayoutStore.Storage() {
            @Override public Map<String, String> read() { return new LinkedHashMap<>(file); }
            @Override public void write(Map<String, String> lines) { file.clear(); file.putAll(lines); }
        };
        final Switches[] now = {OFF};
        DockShippedLayouts.Source source = new DockShippedLayouts.Source() {
            @Override public DockLayouts layouts() {
                return DockLayoutDefaults.shipped(true, now[0].drawerItem, now[0].azStrip);
            }
            @Override public Switches switches() { return now[0]; }
        };
        DockLayoutStore store = new DockLayoutStore(storage, source, Runnable::run);
        DockLayouts edited = store.current().with(DockLayoutKind.HOME,
            withButtonRow(store.current().of(DockLayoutKind.HOME)));
        assertEquals(null, store.update(edited));
        assertTrue(store.isStored(DockLayoutKind.HOME));

        now[0] = new Switches(true, true);
        store.refresh();
        DockLayout home = store.current().of(DockLayoutKind.HOME);
        assertTrue(home.rows().get(0).itemsOf(0).size() == 1);
        // The A-Z strip is the last row of the grid; Home's top row is held after it.
        assertTrue(home.rows().get(home.rows().size() - 1).isTop());
        assertTrue(home.rows().get(home.rows().size() - 2).isAzStrip());
        boolean drawer = false;
        for (DockRow row : home.rows()) {
            for (DockItem item : row.itemsOf(0)) drawer |= !item.isBlock() && item.button().tap().value().equals("drawer");
        }
        assertTrue(drawer);

        // Rebuilt from the saved lines (a new store) it reads the same.
        assertEquals(home, new DockLayoutStore(storage, source, Runnable::run).current().of(DockLayoutKind.HOME));

        now[0] = OFF;
        store.refresh();
        // The drawer and the strip are gone; the Pinned apps block keeps the cells it has.
        DockLayout gone = store.current().of(DockLayoutKind.HOME);
        assertEquals(edited.of(DockLayoutKind.HOME).rows().size(), gone.rows().size());
        for (DockRow row : gone.rows()) {
            assertFalse(row.isAzStrip());
            for (DockItem item : row.itemsOf(0)) {
                assertTrue(item.isBlock() || !item.button().tap().value().equals("drawer"));
            }
        }
    }

    @Test
    public void drawerOffKeepsABandWithTallPinnedApps() {
        DockLayout home = DockLayoutDefaults.home(false, true, false);
        List<DockRow> rows = new ArrayList<>(home.rows());
        int apps = -1;
        for (int r = 0; r < rows.size(); r++) if (rows.get(r).holds(DockBlock.PINNED_APPS)) apps = r;
        List<DockItem> items = new ArrayList<>();
        for (DockItem item : rows.get(apps).pages().get(0)) {
            items.add(item.block() == DockBlock.PINNED_APPS ? item.withHeight(2) : item);
        }
        rows.set(apps, rows.get(apps).withPage(0, items).withLines(2));
        DockLayout tall = home.withRows(rows);
        assertFalse(DockLimits.check(tall).toString(), DockLimits.check(tall).isProblem());
        DockLayout out = DockSwitchPolicy.apply(tall, DRAWER, OFF);
        assertFalse(DockLimits.check(out).toString(), DockLimits.check(out).isProblem());
        DockRow band = out.rows().get(apps);
        assertEquals(2, band.lines());
        assertEquals(items.size() - 1, band.itemsOf(0).size());
        for (DockItem item : band.itemsOf(0)) {
            assertTrue(items.contains(item));
            if (item.block() == DockBlock.PINNED_APPS) assertEquals(2, item.height());
        }
    }

    @Test
    public void drawerOnWithLowerLineAppsKeepsLayoutValid() {
        // A two-line band: a key in every cell of line 1, the Pinned apps on line 2 from cell 2.
        // Read column by column it is full; cells 0 and 1 of line 2 are free.
        DockLayout base = DockLayoutDefaults.home(false, false, false);
        int cells = base.cells();
        List<DockItem> items = new ArrayList<>();
        for (int c = 0; c < cells; c++) items.add(DockTestKit.key("k" + c, c));
        DockItem apps = DockItem.block(DockBlock.PINNED_APPS, 2, cells - 2).withLine(1);
        items.add(apps);
        DockLayout home = DockLayout.of(Collections.singletonList(
            new DockRow(Collections.singletonList(items), DockRow.Show.ALWAYS, true, 2))).withCells(cells);
        assertFalse(DockLimits.check(home).toString(), DockLimits.check(home).isProblem());
        DockLayout out = DockSwitchPolicy.apply(home, OFF, DRAWER);
        assertFalse(DockLimits.check(out).toString(), DockLimits.check(out).isProblem());
        DockRow band = out.rows().get(0);
        DockItem drawer = band.itemAt(0, 1, 0);
        assertTrue("the drawer stands in the first free cell of the apps' line",
            drawer != null && !drawer.isBlock() && drawer.button().tap().value().equals("drawer"));
        assertEquals(1, drawer.line());
        assertTrue("the apps keep their cells", band.itemsOf(0).contains(apps));
        for (int c = 0; c < cells; c++) assertEquals(DockTestKit.key("k" + c, c), band.itemAt(0, 0, c));
    }

    @Test
    public void drawerOnWithAppsStoredBelowTheBandStaysInTheBand() {
        DockLayout base = DockLayoutDefaults.home(false, false, false);
        int cells = base.cells();
        List<DockItem> items = new ArrayList<>();
        items.add(DockTestKit.key("k0", 0));
        items.add(DockTestKit.key("k1", 1));
        items.add(DockItem.block(DockBlock.PINNED_APPS, 2, cells - 2).withLine(3));
        DockLayout home = DockLayout.of(Collections.singletonList(
            new DockRow(Collections.singletonList(items), DockRow.Show.ALWAYS, true, 1))).withCells(cells);
        DockLayout out = DockSwitchPolicy.apply(home, OFF, DRAWER);
        DockRow band = out.rows().get(0);
        for (DockItem item : band.itemsOf(0)) {
            if (!item.isBlock() && item.button().tap().value().equals("drawer")) {
                assertTrue("the drawer is on a line of the band", item.line() < band.lines());
            }
        }
    }
}
