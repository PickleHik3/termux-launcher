package com.termux.app.editmode.add;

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
