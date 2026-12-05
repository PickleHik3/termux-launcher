package com.termux.app.editmode.add;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.things.AddItem;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class DockTableTest {

    private static AddItem cap(String group, String key) {
        return new AddItem(AddItem.KIND_DOCK, key, key.substring(key.indexOf(':') + 1), null, group);
    }

    private static List<AddItem> catalogue() {
        List<AddItem> out = new ArrayList<>();
        out.add(cap("KEYS", "key:esc"));
        out.add(cap("KEYS", "key:tab"));
        out.add(cap("MODIFIERS", "mod:ctrl"));
        out.add(cap("MODIFIERS", "mod:alt"));
        out.add(cap("ACTIONS", "action:keyboard"));
        return out;
    }

    @Test public void columnsAreAsManyCapsAsFit() {
        assertEquals("four across a phone", 4, DockTable.columns(360));
        assertEquals(3, DockTable.columns(300));
        assertEquals(1, DockTable.columns(79));
        assertEquals("never fewer than one", 1, DockTable.columns(0));
        assertEquals(8, DockTable.columns(700));
    }

    @Test public void headersComeWhereTheGroupChanges() {
        List<DockTable.Cell> cells = DockTable.cells(catalogue(), "");
        String last = null;
        int headers = 0;
        for (DockTable.Cell cell : cells) {
            if (cell.isHeader()) {
                assertTrue("one header per run", !cell.group.equals(last));
                last = cell.group;
                headers++;
            } else {
                assertEquals("a cap sits under its own group's header", last, cell.group);
            }
        }
        assertEquals(3, headers);
        assertTrue(cells.get(0).isHeader());
    }

    @Test public void searchKeepsMatchesAndDropsEmptyGroups() {
        List<DockTable.Cell> cells = DockTable.cells(catalogue(), "ctrl");
        assertEquals(2, cells.size());
        assertTrue(cells.get(0).isHeader());
        assertEquals("MODIFIERS", cells.get(0).group);
        assertEquals("mod:ctrl", cells.get(1).item.key);
    }

    @Test public void searchFindsACapByWhatItSendsNotOnlyItsName() {
        AddItem arrow = new AddItem(AddItem.KIND_DOCK, "key:up", "↑", null);
        assertTrue(DockTable.matches(arrow, "up"));
        assertFalse(DockTable.matches(arrow, "down"));
    }

    @Test public void noMatchLeavesNoCells() {
        assertTrue(DockTable.cells(catalogue(), "zzzz").isEmpty());
    }

    @Test public void namedCapsAreTallEnoughForTwoNameLinesAtEveryFontScale() {
        // Glyph 18 + gap 2 + two 11 sp lines + 2 x 6 room.
        assertEquals(60, DockTableAdapter.namedCapHeightDp(1.0f));
        assertEquals("a smaller font keeps the base", 60, DockTableAdapter.namedCapHeightDp(0.85f));
        assertTrue("a larger font grows the one height", DockTableAdapter.namedCapHeightDp(1.3f)
            > DockTableAdapter.namedCapHeightDp(1.0f));
    }
}
