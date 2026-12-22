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

/** The Layout tab's table: a chip per section, one section at a time, a search across all, one fixed grid. */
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
        in("ITEMS", "block:apps", "Apps"), in("MULTIPLEXER", "action:pane.new", "New pane"),
        in("MULTIPLEXER", "action:pane.close_focused", "Close pane"), in("EXTRA_KEYS", "key:esc", "Esc"));

    @Test
    public void theChipsAreTheSectionsInTheCataloguesOrderLessAnyLeftEmpty() {
        assertEquals(Arrays.asList("ITEMS", "MULTIPLEXER", "EXTRA_KEYS"), DockShelf.sections(TABLE, item -> true));
        assertEquals(Arrays.asList("ITEMS", "MULTIPLEXER"),
            DockShelf.sections(TABLE, item -> !item.key.equals("key:esc")));
    }

    /** Suggested comes first, in its own order, and goes when nothing suggested is left to offer. */
    @Test
    public void suggestedIsTheFirstChipWhileItHasAnEntry() {
        List<String> suggested = Arrays.asList("key:esc", "block:apps");
        assertEquals(Arrays.asList(DockShelf.SUGGESTED, "ITEMS", "MULTIPLEXER", "EXTRA_KEYS"),
            DockShelf.sections(TABLE, item -> true, suggested));
        assertEquals(Arrays.asList("key:esc", "block:apps"),
            lines(DockShelf.cells(DockShelf.suggested(TABLE, item -> true, suggested), item -> true)));
        assertEquals(Arrays.asList("ITEMS", "MULTIPLEXER"),
            DockShelf.sections(TABLE, item -> !item.key.equals("key:esc"), Arrays.asList("key:esc")));
    }

    @Test
    public void theChosenSectionIsTheKeptOneOrElseTheFirst() {
        List<String> sections = Arrays.asList("ITEMS", "LAUNCHER", "MULTIPLEXER");
        assertEquals("LAUNCHER", DockShelf.shown(sections, "LAUNCHER"));
        assertEquals("ITEMS", DockShelf.shown(sections, null));
        assertEquals("a kept section the table no longer offers", "ITEMS", DockShelf.shown(sections, "MACRO"));
        assertEquals(null, DockShelf.shown(Collections.<String>emptyList(), "ITEMS"));
    }

    @Test
    public void onlyTheChosenSectionsTilesStandAndNoHeading() {
        assertEquals(Arrays.asList("action:pane.new", "action:pane.close_focused"),
            lines(DockShelf.cells(TABLE, item -> true, "", "MULTIPLEXER")));
        assertEquals(Arrays.asList("block:apps"), lines(DockShelf.cells(TABLE, item -> true, null, "ITEMS")));
    }

    @Test
    public void aSearchLooksInEverySectionUnderItsHeadingAndDropsAnEmptySectionsHeading() {
        assertEquals(Arrays.asList("# MULTIPLEXER", "action:pane.new", "action:pane.close_focused"),
            lines(DockShelf.cells(TABLE, item -> true, "pane", "ITEMS")));
        assertEquals("by what it sends too", Arrays.asList("# EXTRA_KEYS", "key:esc"),
            lines(DockShelf.cells(TABLE, item -> true, "esc", "ITEMS")));
        assertTrue(DockShelf.cells(TABLE, item -> true, "nothing here", "ITEMS").isEmpty());
    }

    @Test
    public void whatTheDockRefusesIsNotOffered() {
        assertEquals(Arrays.asList("action:pane.new"),
            lines(DockShelf.cells(TABLE, item -> !item.key.equals("action:pane.close_focused"), "", "MULTIPLEXER")));
    }

    @Test
    public void anEntryWithNoSectionStandsWhicheverIsChosen() {
        List<AddItem> table = Arrays.asList(in(null, "app:x", "X"), in("ITEMS", "block:apps", "Apps"));
        assertEquals(Arrays.asList("app:x"), lines(DockShelf.cells(table, item -> true, "", "MULTIPLEXER")));
        assertEquals(Arrays.asList("ITEMS"), DockShelf.sections(table, item -> true));
    }

    /** Four tiles and the three gaps between them share the width. */
    @Test
    public void theGridHasFourColumnsWhateverItsWidth() {
        assertEquals(80, DockShelf.columnWidth(350, 10));
        assertEquals(0, DockShelf.columnWidth(20, 10));
    }
}
