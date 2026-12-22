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

    /** The widgets as they stand fill every row of a phone's twelve columns, with the GPU and without it. */
    @Test
    public void theWidgetsFillTheirRows() {
        String[] keys = {"apps", "frequent", "media", "chip", "marks", "clock", "battery", "cpu", "memory", "weather",
            "notifications", "gpu", "az"};
        assertEquals("7@0/0 5@7/0 5@0/1 4@5/1 3@9/1 4@0/2 4@4/2 4@8/2 4@0/3 4@4/3 4@8/3 4@0/4 8@4/4",
            fitted(DockShelf.COLUMNS, keys));
        String[] noGpu = Arrays.copyOf(keys, 12);
        noGpu[11] = "az";
        assertTrue(fitted(DockShelf.COLUMNS, noGpu).endsWith("4@8/3 12@0/4"));
        assertTrue("twice as wide, twice the columns", fitted(DockShelf.columns(800f), keys)
            .startsWith("7@0/0 5@7/0 5@12/0 4@17/0 3@21/0 4@0/1"));
    }

    /** A row with nothing that grows keeps its tiles' sizes, and a heading takes a row of its own. */
    @Test
    public void aRowOfReadingsKeepsTheirSizeAndAHeadingStandsAlone() {
        int[] spans = {4, 4, 0, 3};
        int[] column = new int[4];
        int[] row = new int[4];
        assertEquals(3, DockShelf.fit(spans, new boolean[4], 4, 12, column, row));
        assertArrayEquals(new int[] {4, 4, 0, 3}, spans);
        assertArrayEquals(new int[] {0, 4, 0, 0}, column);
        assertArrayEquals(new int[] {0, 0, 1, 2}, row);
    }

    private static String fitted(int columns, String... ids) {
        int[] spans = new int[ids.length];
        boolean[] grows = new boolean[ids.length];
        for (int i = 0; i < ids.length; i++) {
            spans[i] = DockShelf.widgetSpan("block:" + ids[i]);
            grows[i] = DockShelf.widgetGrows("block:" + ids[i]);
        }
        int[] column = new int[ids.length];
        int[] row = new int[ids.length];
        DockShelf.fit(spans, grows, ids.length, columns, column, row);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < ids.length; i++) {
            out.append(i == 0 ? "" : " ").append(spans[i]).append('@').append(column[i]).append('/').append(row[i]);
        }
        return out.toString();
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
        assertEquals("the widgets stand under their group", Arrays.asList("# " + DockShelf.WIDGETS_APPS, "block:apps"),
            lines(DockShelf.cells(TABLE, item -> true, null, "ITEMS")));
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

    /** Four buttons and the three gaps between them share a phone's width. */
    @Test
    public void fourButtonsStandAcrossAPhone() {
        assertEquals(90, DockShelf.columnStart(350, 10, 12, DockShelf.BUTTON_SPAN));
        assertEquals("the last ends at the edge", 360, DockShelf.columnStart(350, 10, 12, 4 * DockShelf.BUTTON_SPAN));
    }
}
