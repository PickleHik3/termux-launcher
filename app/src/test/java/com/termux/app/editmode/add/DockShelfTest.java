package com.termux.app.editmode.add;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.things.AddItem;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The Layout tab's table: sections under headings, a fold, a search, one fixed grid. */
public class DockShelfTest {

    /** Tiles flow left to right and wrap; a heading takes a row of its own. */
    @Test
    public void tilesFlowInRowsThatWrapAndAHeadingStandsAlone() {
        int[] widths = {100, 120, 90, -1, 50};
        int[] heights = {40, 60, 40, 20, 40};
        int[] at = new int[10];
        int height = DockShelf.flow(widths, heights, 5, 250, 10, 8, at);
        // 100 and 120 share the first row (100 + 10 + 120 = 230 <= 250); 90 wraps under them.
        assertArrayEquals(new int[] {0, 0, 110, 0, 0, 68, 0, 116, 0, 144}, at);
        assertEquals("the rows' heights and gaps", 144 + 40, height);
        assertEquals(0, DockShelf.flow(widths, heights, 0, 250, 10, 8, at));
    }

    private static AddItem in(String group, String key, String label) {
        return new AddItem(AddItem.KIND_DOCK, key, label, null, group);
    }

    private static List<String> lines(List<DockTable.Cell> cells) {
        List<String> out = new ArrayList<>();
        for (DockTable.Cell cell : cells) out.add(cell.item == null ? "# " + cell.group : cell.item.key);
        return out;
    }

    private static final List<AddItem> TABLE = Arrays.asList(
        in("ITEMS", "block:apps", "Pinned apps"), in("MULTIPLEXER", "action:pane.new", "New pane"),
        in("MULTIPLEXER", "action:pane.close_focused", "Close pane"), in("EXTRA_KEYS", "key:esc", "Esc"));

    @Test
    public void everySectionStandsUnderItsHeadingInTheCataloguesOrder() {
        assertEquals(Arrays.asList("# ITEMS", "block:apps", "# MULTIPLEXER", "action:pane.new",
            "action:pane.close_focused", "# EXTRA_KEYS", "key:esc"),
            lines(DockShelf.cells(TABLE, item -> true, "", Collections.<String>emptySet())));
    }

    @Test
    public void aFoldedSectionKeepsItsHeadingAlone() {
        assertEquals(Arrays.asList("# ITEMS", "block:apps", "# MULTIPLEXER", "# EXTRA_KEYS", "key:esc"),
            lines(DockShelf.cells(TABLE, item -> true, null, Collections.singleton("MULTIPLEXER"))));
    }

    @Test
    public void aSearchLooksInsideAFoldAndDropsAnEmptySectionsHeading() {
        assertEquals(Arrays.asList("# MULTIPLEXER", "action:pane.new", "action:pane.close_focused"),
            lines(DockShelf.cells(TABLE, item -> true, "pane", Collections.singleton("MULTIPLEXER"))));
        assertEquals("by what it sends too", Arrays.asList("# EXTRA_KEYS", "key:esc"),
            lines(DockShelf.cells(TABLE, item -> true, "esc", Collections.<String>emptySet())));
        assertTrue(DockShelf.cells(TABLE, item -> true, "nothing here", Collections.<String>emptySet()).isEmpty());
    }

    @Test
    public void whatTheDockRefusesIsNotOfferedAndASectionLeftEmptyHasNoHeading() {
        assertEquals(Arrays.asList("# ITEMS", "block:apps", "# MULTIPLEXER", "action:pane.new",
            "action:pane.close_focused"),
            lines(DockShelf.cells(TABLE, item -> !item.key.equals("key:esc"), "", Collections.<String>emptySet())));
    }

    /** Four tiles and the three gaps between them share the width. */
    @Test
    public void theGridHasFourColumnsWhateverItsWidth() {
        assertEquals(4, DockShelf.COLUMNS);
        assertEquals(80, DockShelf.columnWidth(350, 10));
        assertEquals(0, DockShelf.columnWidth(20, 10));
    }
}
