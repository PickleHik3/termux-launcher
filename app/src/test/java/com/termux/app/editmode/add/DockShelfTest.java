package com.termux.app.editmode.add;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.things.AddItem;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Arrange's shelf offers the Add sheet's Dock entries the Dock can place, laid out as the sheet lays them out. */
public class DockShelfTest {

    private static AddItem key(String key, String label) {
        return new AddItem(AddItem.KIND_DOCK, "key:" + key, label, DockButton.of(DockAct.key(key)));
    }

    private static List<String> keys(List<DockTable.Cell> cells) {
        List<String> out = new ArrayList<>();
        for (DockTable.Cell cell : cells) if (cell.item != null) out.add(cell.item.key);
        return out;
    }

    /** A tile's size line: the default size, then the largest where the kind can grow (prototype 4). */
    @Test
    public void theSizeLineNamesTheDefaultAndTheLargest() {
        assertEquals("1 × 1 to 12 × 4", DockShelf.sizeWords(new int[] {1, 1, 12, 4, 1, 1}, "%1$d × %2$d", "%1$s to %2$s"));
        assertEquals("6 × 1 to 12 × 1", DockShelf.sizeWords(new int[] {6, 1, 12, 1, 6, 1}, "%1$d × %2$d", "%1$s to %2$s"));
        assertEquals("a kind that cannot grow names one size", "1 × 1",
            DockShelf.sizeWords(new int[] {1, 1, 1, 1, 1, 1}, "%1$d × %2$d", "%1$s to %2$s"));
    }

    /** A Terminal Place tile draws two cells wide, and its range starts at the least it can be narrowed to. */
    @Test
    public void placeFootprintUsesDefaultButRangeUsesMinimum() {
        // columns, rows (the drawing), most columns, most rows, fewest columns, fewest rows
        int[] place = {2, 1, 12, 2, 1, 1};
        assertEquals("1 × 1 to 12 × 2", DockShelf.sizeWords(place, "%1$d × %2$d", "%1$s to %2$s"));
        assertEquals("the footprint is the default", 2, place[0]);
    }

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

    @Test
    public void offersOnlyWhatTheDockCanPlaceAsTheAddSheetLaysItOut() {
        List<AddItem> items = Arrays.asList(key("tab", "Tab"), key("esc", "Esc"), key("ctrl", "Ctrl"));
        List<DockTable.Cell> shelf = DockShelf.cells(items, item -> !item.key.equals("key:esc"), null, "Back");
        assertFalse("an entry the Dock refuses is not offered", keys(shelf).contains("key:esc"));
        assertTrue(keys(shelf).contains("key:tab"));
        // The same tiles as the Add sheet's Dock section for the same entries, with no search.
        List<AddItem> placeable = Arrays.asList(items.get(0), items.get(2));
        assertEquals(keys(DockTable.quickCells(placeable, "", null, "Back")), keys(shelf));
    }

    @Test
    public void theFirstPageHasNoBackAndAPageHasOne() {
        List<AddItem> items = Arrays.asList(key("tab", "Tab"));
        assertFalse(keys(DockShelf.cells(items, item -> true, null, "Back")).contains(DockTable.BACK_KEY));
        assertTrue(keys(DockShelf.cells(items, item -> true, DockTable.PAGE_KEYS, "Back"))
            .contains(DockTable.BACK_KEY));
    }
}
