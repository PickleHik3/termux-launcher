package com.termux.app.editmode.add;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import com.termux.R;

import org.junit.Test;

/** A search that finds nothing says so in the section's own words. */
public class AddSheetNoMatchesTest {

    @Test public void eachSectionHasItsOwnLine() {
        assertEquals(R.string.add_dock_no_matches, AddSheetController.noMatchesText(AddSheetPolicy.Section.DOCK));
        assertEquals(R.string.add_apps_no_matches, AddSheetController.noMatchesText(AddSheetPolicy.Section.APPS));
        assertEquals(R.string.add_pages_no_matches, AddSheetController.noMatchesText(AddSheetPolicy.Section.PAGES));
        assertEquals(R.string.widget_picker_no_matches,
            AddSheetController.noMatchesText(AddSheetPolicy.Section.WIDGETS));
    }

    @Test public void dockDoesNotSayWidgets() {
        assertNotEquals(R.string.widget_picker_no_matches,
            AddSheetController.noMatchesText(AddSheetPolicy.Section.DOCK));
    }
}
