package com.termux.app.editmode.add;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.things.AddItem;

import org.junit.Test;

/** The table's search: a tile is found by its name or by what it sends. */
public class DockTableTest {

    @Test public void searchFindsACapByWhatItSendsNotOnlyItsName() {
        AddItem arrow = new AddItem(AddItem.KIND_DOCK, "key:up", "↑", null);
        assertTrue(DockTable.matches(arrow, "up"));
        assertFalse(DockTable.matches(arrow, "down"));
    }

    @Test public void everyWordOfTheSearchMustBeFound() {
        AddItem split = new AddItem(AddItem.KIND_DOCK, "action:pane.split", "Split pane", null);
        assertTrue(DockTable.matches(split, "split pane"));
        assertFalse(DockTable.matches(split, "split window"));
    }
}
