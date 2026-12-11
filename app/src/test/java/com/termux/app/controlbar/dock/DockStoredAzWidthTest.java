package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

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

    private static DockLayouts load(DockLayouts layouts, String from, String to) {
        Map<String, String> lines = new LinkedHashMap<>(DockLayoutText.format(layouts));
        boolean changed = false;
        for (Map.Entry<String, String> line : lines.entrySet()) {
            if (line.getValue().contains(from)) {
                line.setValue(line.getValue().replace(from, to));
                changed = true;
            }
        }
        assertTrue("the text holds " + from + ": " + lines, changed);
        DockLayoutText.Result result = DockLayoutText.parse(lines);
        assertTrue(result.problems().toString(), result.problems().isEmpty());
        assertNotNull(result.layouts());
        return result.layouts();
    }

    @Test
    public void aStoredOneCellAzRowStillLoadsAndIsWidened() {
        int cells = DockLayout.DEFAULT_CELLS;
        DockLayout home = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, true,
            Collections.singletonList(DockItem.block(DockBlock.AZ, 0, cells)))));
        DockLayouts loaded = load(DockLayouts.linked(home, DockLayoutDefaults.terminal()), "az*" + cells, "az");
        assertEquals(DockBlock.AZ.leastWidth(), azIn(loaded.of(DockLayoutKind.HOME)).width());
    }

    @Test
    public void aTwoCellAzWithNoFreeCellIsKeptNotDropped() {
        int cells = DockLayout.DEFAULT_CELLS;
        DockLayout home = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, true,
            Arrays.asList(DockItem.block(DockBlock.PINNED_APPS, 0, cells - 3),
                DockItem.block(DockBlock.AZ, cells - 3, 3)))));
        DockLayouts loaded = load(DockLayouts.linked(home, DockLayoutDefaults.terminal()),
            "apps*" + (cells - 3) + " az*3", "apps*" + (cells - 2) + " az*2");
        assertEquals(2, azIn(loaded.of(DockLayoutKind.HOME)).width());
    }

    @Test
    public void aStoredSideAzAndDockAzStillLoad() {
        int cells = DockLayout.DEFAULT_CELLS;
        DockLayout home = DockLayout.of(Arrays.asList(
            DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(DockItem.block(DockBlock.AZ, 0, cells))),
            DockRow.of(DockRow.Show.LEFT, false, Collections.singletonList(DockItem.block(DockBlock.AZ, 0, 10)))));
        DockLayouts stored = DockLayouts.linked(home, DockLayoutDefaults.terminal());
        DockLayoutText.Result result = DockLayoutText.parse(DockLayoutText.format(stored));
        assertTrue(result.problems().toString(), result.problems().isEmpty());
        assertNotNull(result.layouts());
        assertEquals(2, result.layouts().of(DockLayoutKind.HOME).rows().size());
    }
}
