package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** An A-Z stored narrower than the fold's least width still loads: widened if room allows, else kept. */
public class DockStoredAzWidthTest {

    private static DockItem azIn(DockLayout layout) {
        for (DockRow row : layout.rows()) {
            for (DockItem item : row.itemsOf(0)) if (item.block() == DockBlock.AZ) return item;
        }
        return null;
    }

    /** The layouts the old (format 3) lines make: Home's one row is {@code row}, on {@code cells} cells. */
    private static DockLayouts loadOld(int cells, String row) {
        Map<String, String> lines = new LinkedHashMap<>();
        lines.put("bar.home.cells", String.valueOf(cells));
        lines.put("bar.home.row.1", row);
        lines.put("bar.home.row.1.show", "always, every page");
        lines.put("bar.terminal.cells", "10");
        lines.put("bar.linux_apps", "follow");
        lines.put("bar.terminal.row.1", "new apps*6 (navigation search keyboard)");
        lines.put("bar.terminal.row.1.show", "always, every page");
        DockLayoutText.Result result = DockLayoutText.parse(lines);
        assertTrue(result.problems().toString(), result.problems().isEmpty());
        assertNotNull(result.layouts());
        return result.layouts();
    }

    @Test
    public void aStoredOneCellAzRowStillLoadsAndIsWidened() {
        // A-Z alone on a line of ten cells, stored one cell wide: widened to the fold's least.
        DockLayouts loaded = loadOld(10, "az*1");
        // Widened by whole cells of the line it was stored on: the fold's three of ten.
        assertEquals(3 * DockCellLayouts.SHIPPED_KEY_WIDTH,
            azIn(loaded.of(DockLayoutKind.HOME)).width());
    }

    @Test
    public void aTwoCellAzWithNoFreeCellIsKeptNotDropped() {
        // Apps fill the cells beside it, so a two-cell A-Z cannot be widened: it keeps its width.
        DockLayouts loaded = loadOld(10, "apps*8 az*2");
        assertEquals(2 * DockCellLayouts.SHIPPED_KEY_WIDTH, azIn(loaded.of(DockLayoutKind.HOME)).width());
    }

    @Test
    public void aStoredSideAzAndDockAzStillLoad() {
        DockLayout home = DockLayout.of(Arrays.asList(
            DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(DockItem.block(DockBlock.AZ, 0, DockLayout.UNITS))),
            DockRow.of(DockRow.Show.LEFT, false, Collections.singletonList(DockItem.block(DockBlock.AZ, 0, DockLayout.UNITS)))));
        DockLayouts stored = DockLayouts.linked(home, DockLayoutDefaults.terminal());
        DockLayoutText.Result result = DockLayoutText.parse(DockLayoutText.format(stored));
        assertTrue(result.problems().toString(), result.problems().isEmpty());
        assertNotNull(result.layouts());
        assertEquals(2, result.layouts().of(DockLayoutKind.HOME).rows().size());
    }
}
