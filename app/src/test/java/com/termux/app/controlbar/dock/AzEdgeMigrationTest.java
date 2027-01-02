package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.StatusPlacement;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockCells;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** home.az_edge is read once into the layout; the layout then says where the strip stands. */
public class AzEdgeMigrationTest {

    private static DockLayout plain() {
        return DockTestHomes.home(false, false, false);
    }

    private static DockRow strip(DockLayout layout) {
        for (DockRow row : layout.rows()) if (row.holdsOnlyAz()) return row;
        return null;
    }

    @Test
    public void bottomPutsTheStripInTheDockWhereNoneStands() {
        DockLayout out = AzEdgeMigration.migrate(plain(), "bottom");
        assertEquals(AzEdgeMigration.BOTTOM, AzEdgeMigration.placeOf(out));
        assertEquals(DockRow.Show.ALWAYS, strip(out).show());
        assertFalse(out.rows().get(out.rows().size() - 1).holdsOnlyAz() && out.rows().get(out.rows().size() - 1).isTop());
    }

    @Test
    public void leftAndRightPutTheStripOnThatSideOfHome() {
        assertEquals(DockRow.Show.LEFT, strip(AzEdgeMigration.migrate(plain(), "left")).show());
        assertEquals(DockRow.Show.RIGHT, strip(AzEdgeMigration.migrate(plain(), "right")).show());
        assertEquals(AzEdgeMigration.RIGHT, AzEdgeMigration.placeOf(AzEdgeMigration.migrate(plain(), "right")));
    }

    @Test
    public void offAndUnknownValuesChangeNothing() {
        DockLayout home = plain();
        assertSame(home, AzEdgeMigration.migrate(home, "off"));
        assertSame(home, AzEdgeMigration.migrate(home, "sideways"));
        assertSame(home, AzEdgeMigration.migrate(home, null));
        assertEquals(AzEdgeMigration.OFF, AzEdgeMigration.placeOf(home));
    }

    @Test
    public void aLayoutThatCarriesTheStripKeepsItWhereItStands() {
        DockLayout carried = AzEdgeMigration.place(plain(), "bottom");
        // Existing installs keep what they see: the setting does not move a strip the layout has.
        assertSame(carried, AzEdgeMigration.migrate(carried, "left"));
        assertSame(carried, AzEdgeMigration.migrate(carried, "off"));
    }

    @Test
    public void placeMovesTheStripAndOffTakesItAway() {
        DockLayout bottom = AzEdgeMigration.place(plain(), "bottom");
        DockLayout left = AzEdgeMigration.place(bottom, "left");
        assertEquals(AzEdgeMigration.LEFT, AzEdgeMigration.placeOf(left));
        assertEquals(bottom.rows().size(), left.rows().size());
        assertEquals(plain(), AzEdgeMigration.place(left, "off"));
    }

    @Test
    public void theStripStaysBeforeTheTopRow() {
        List<DockRow> rows = new ArrayList<>(AzEdgeMigration.place(StatusItems.withTopRow(plain()), "bottom").rows());
        assertTrue(rows.get(rows.size() - 1).isTop());
    }

    @Test
    public void aSideRowIsSavedAndReadBack() {
        DockLayouts layouts = DockLayoutDefaults.sets(false, StatusPlacement.TOP, false, false);
        DockLayouts with = layouts.with(DockLayoutKind.HOME,
            AzEdgeMigration.place(layouts.of(DockLayoutKind.HOME), "right"));
        java.util.Map<String, String> lines = DockLayoutText.format(with, null);
        assertEquals("right, every page", lines.get("bar.home.row.3.show"));
        // And read back as the same layout.
        DockLayoutText.Result back = DockLayoutText.parse(lines);
        assertEquals(with.of(DockLayoutKind.HOME), back.layouts().of(DockLayoutKind.HOME));
    }

    @Test
    public void anAzItemSharingARowStandsAtTheBottomAndMovesOffItWithoutLosingItsNeighbours() {
        // The item beside others in the Dock's first row: the place is "bottom" (it stands in the Dock).
        DockLayout base = plain();
        DockRow first = base.rows().get(0);
        java.util.List<DockItem> items = new ArrayList<>(first.itemsOf(0));
        int run = DockCells.firstFreeRun(items, DockBlock.AZ.leastWidth(), 0, null);
        if (run < 0) return; // the shipped Home has no free run in its first row
        DockItem free = DockItem.block(DockBlock.AZ, run, DockBlock.AZ.leastWidth());
        items.add(free);
        List<DockRow> rows = new ArrayList<>(base.rows());
        rows.set(0, first.withPage(0, items));
        DockLayout shared = base.withRows(rows);
        assertEquals(AzEdgeMigration.BOTTOM, AzEdgeMigration.placeOf(shared));
        // The chip's "left" takes the item out of its row and stands the side row: neighbours stay.
        DockLayout left = AzEdgeMigration.place(shared, "left");
        assertEquals(AzEdgeMigration.LEFT, AzEdgeMigration.placeOf(left));
        assertEquals(first.itemsOf(0).size(), left.rows().get(0).itemsOf(0).size());
        // "off" takes it away altogether.
        assertEquals(AzEdgeMigration.OFF, AzEdgeMigration.placeOf(AzEdgeMigration.place(shared, "off")));
    }

    @Test
    public void aChipValueIsOneOfTheFourAndAnythingElseIsOff() {
        assertEquals("left", AzEdgeMigration.valueOf("left"));
        assertEquals("bottom", AzEdgeMigration.valueOf("bottom"));
        assertEquals("off", AzEdgeMigration.valueOf("top"));
        assertEquals("off", AzEdgeMigration.valueOf(null));
    }
}
