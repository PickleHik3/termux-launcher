package com.termux.app.editmode.add;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.things.AddItem;
import com.termux.app.things.ThingIds;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class AddSheetPolicyTest {

    @Test public void opensOnWhatFitsTheSelection() {
        assertEquals("the Dock's items are added from its Layout table", AddSheetPolicy.Section.WIDGETS,
            AddSheetPolicy.opening(ThingIds.DOCK, ThingIds.DOCK));
        assertEquals(AddSheetPolicy.Section.WIDGETS, AddSheetPolicy.opening("dock:esc", null));
        assertEquals(AddSheetPolicy.Section.WIDGETS, AddSheetPolicy.opening(ThingIds.HOME, null));
        assertEquals(AddSheetPolicy.Section.WIDGETS, AddSheetPolicy.opening(ThingIds.widget(4), ThingIds.WIDGET));
        assertEquals(AddSheetPolicy.Section.PAGES, AddSheetPolicy.opening(ThingIds.WORKSPACE, null));
        assertEquals(AddSheetPolicy.Section.PAGES, AddSheetPolicy.opening("page:2", ThingIds.PAGE));
        assertEquals("nothing selected: the first section", AddSheetPolicy.Section.WIDGETS,
            AddSheetPolicy.opening(null, null));
    }

    @Test public void everySectionWithoutAReplacedThing() {
        assertEquals("the Dock's items are added on its Layout tab", Arrays.asList(AddSheetPolicy.Section.WIDGETS,
            AddSheetPolicy.Section.APPS, AddSheetPolicy.Section.PAGES), AddSheetPolicy.sections(null));
    }

    @Test public void replaceModeKeepsToTheReplacedThingsSection() {
        assertEquals(Arrays.asList(AddSheetPolicy.Section.WIDGETS), AddSheetPolicy.sections(ThingIds.widget(3)));
        assertEquals(Arrays.asList(AddSheetPolicy.Section.PAGES), AddSheetPolicy.sections(ThingIds.WORKSPACE));
    }

    @Test public void aWidgetFitsThePlaceOfTheOneItReplaces() {
        assertTrue(AddSheetPolicy.widgetFitsPlace(2, 2, 2, 2));
        assertTrue(AddSheetPolicy.widgetFitsPlace(1, 1, 4, 2));
        assertTrue("an unset minimum counts as one cell", AddSheetPolicy.widgetFitsPlace(0, 0, 1, 1));
        assertFalse(AddSheetPolicy.widgetFitsPlace(3, 1, 2, 2));
        assertFalse(AddSheetPolicy.widgetFitsPlace(1, 3, 4, 2));
    }

    @Test public void searchKeepsEntriesWithEveryWord() {
        List<AddItem> items = Arrays.asList(
            new AddItem(AddItem.KIND_DOCK, "key:esc", "Escape key", null),
            new AddItem(AddItem.KIND_DOCK, "key:tab", "Tab key", null),
            new AddItem(AddItem.KIND_DOCK, "action:kb", "Keyboard", null));
        assertEquals(3, AddSheetPolicy.filter(items, "").size());
        assertEquals("any case; a word inside a word counts", 3, AddSheetPolicy.filter(items, "KEY").size());
        assertEquals(1, AddSheetPolicy.filter(items, "esc key").size());
        assertEquals(0, AddSheetPolicy.filter(items, "nothing").size());
        assertTrue(AddSheetPolicy.matches(null, "x"));
    }

    @Test public void everySectionButPagesIsSearchedWithItsOwnHint() {
        java.util.Set<Integer> hints = new java.util.HashSet<>();
        for (AddSheetPolicy.Section section : AddSheetPolicy.Section.values()) {
            if (section == AddSheetPolicy.Section.PAGES) {
                org.junit.Assert.assertFalse(AddSheetPolicy.searchable(section));
                continue;
            }
            org.junit.Assert.assertTrue(AddSheetPolicy.searchable(section));
            org.junit.Assert.assertTrue("one hint each", hints.add(AddSheetPolicy.searchHint(section)));
        }
    }
}
