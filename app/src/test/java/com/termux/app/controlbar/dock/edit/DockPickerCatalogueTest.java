package com.termux.app.controlbar.dock.edit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockCatalogue;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockTestHomes;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockLimits;
import com.termux.app.controlbar.dock.DockRow;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The Layout tab's table as data: the one list of what the Dock can hold. */
public class DockPickerCatalogueTest {

    private static List<String> ids(List<DockPickerCatalogue.Entry> entries) {
        List<String> out = new ArrayList<>();
        for (DockPickerCatalogue.Entry entry : entries) out.add(entry.id);
        return out;
    }

    @Test
    public void statusAndWidgetsComeFirstThenEverySectionInOrder() {
        List<DockPickerCatalogue.Entry> table = DockPickerCatalogue.table(DockLayout.empty(), DockLayoutKind.HOME);
        List<DockCatalogue.Section> seen = new ArrayList<>();
        boolean blocksOver = false;
        for (DockPickerCatalogue.Entry entry : table) {
            if (entry.block != null) {
                assertFalse("blocks stand together, first", blocksOver);
                assertNull(entry.section);
                continue;
            }
            blocksOver = true;
            if (seen.isEmpty() || seen.get(seen.size() - 1) != entry.section) seen.add(entry.section);
        }
        assertEquals(Arrays.asList(DockCatalogue.Section.values()), seen);
    }

    @Test
    public void placedBlocksStayListedAndTextSizeIsTheButtons() {
        List<String> home = ids(DockPickerCatalogue.table(DockTestHomes.home(true, false, true), DockLayoutKind.HOME));
        assertTrue("the table dims a placed block, it does not drop it", home.contains("block:apps"));
        assertFalse("Switch text size does what the Text size item did", home.contains("block:text_size"));
        assertTrue(home.contains("action:terminal.font_size_toggle_compact"));
        assertTrue("A-Z stands on a Workspace too",
            ids(DockPickerCatalogue.table(DockLayout.empty(), DockLayoutKind.TERMINAL)).contains("block:az"));
    }

    @Test
    public void theCutButtonsAreNotOffered() {
        Set<String> offered = new HashSet<>(ids(DockPickerCatalogue.table(null, DockLayoutKind.TERMINAL)));
        for (String cut : new String[] {"action:pane.new", "action:pane.focus_first", "action:pane.focus_last",
            "action:pane.width_increase", "action:pane.width_decrease", "action:pane.height_increase",
            "action:pane.height_decrease", "action:app.page_switcher", "action:app.open_help",
            "action:app.key_inspector", "action:appearance.toggle_wallpaper", "action:appearance.toggle_cursor_trail",
            "action:keyboard.show", "action:keyboard.hide", "field", "key:paste"}) {
            assertFalse(cut, offered.contains(cut));
        }
        assertTrue("Paste stays, once", offered.contains("action:clipboard.paste"));
    }

    @Test
    public void aNumberButtonOffersTheNextFreeNumber() {
        DockLayouts layouts = DockLayouts.linked(DockLayout.empty(), DockLayoutDefaults.terminal());
        List<String> before = ids(DockPickerCatalogue.table(layouts.of(DockLayoutKind.TERMINAL), DockLayoutKind.TERMINAL));
        assertTrue(before.contains("action:pane.go.1"));
        DockLayouts withRow = DockEdit.addRow(layouts, DockLayoutKind.TERMINAL, 0, DockRow.Show.TYPING).layouts();
        DockEdit.Result result = DockEdit.add(withRow, DockLayoutKind.TERMINAL, 1, 0,
            com.termux.app.controlbar.dock.DockButton.of(DockAct.action("pane.go.1")));
        assertTrue(result.message(), result.isOk());
        DockLayouts placed = result.layouts();
        List<String> after = ids(DockPickerCatalogue.table(placed.of(DockLayoutKind.TERMINAL), DockLayoutKind.TERMINAL));
        assertTrue(after.contains("action:pane.go.2"));
        assertFalse(after.contains("action:pane.go.1"));
    }

    @Test
    public void aValuedButtonIsPlacedCarryingItsDefault() {
        List<DockPickerCatalogue.Entry> table = DockPickerCatalogue.table(null, DockLayoutKind.TERMINAL);
        DockPickerCatalogue.Entry form = null;
        DockPickerCatalogue.Entry layout = null;
        for (DockPickerCatalogue.Entry entry : table) {
            if (entry.button == null || entry.button.tap().kind() != DockAct.Kind.ACTION) continue;
            if (entry.button.tap().value().startsWith("keyboard.set_form")) form = entry;
            if (entry.button.tap().value().startsWith("keyboard.select_layout")) layout = entry;
        }
        assertNotNull(form);
        assertNotNull(layout);
        assertEquals("keyboard.set_form:form=floating", form.button.tap().value());
        assertEquals("keyboard.select_layout:layout=main", layout.button.tap().value());
        assertTrue("an argument is one word of a row line", form.button.tap().isValid());
    }

    @Test
    public void appTextAndMacroOpenAForm() {
        int forms = 0;
        for (DockPickerCatalogue.Entry entry : DockPickerCatalogue.table(null, DockLayoutKind.HOME)) {
            if (!entry.opensForm()) continue;
            forms++;
            assertEquals(DockPickerCatalogue.Group.CUSTOM, entry.group);
        }
        assertEquals("Open app, Type text and Macro", 3, forms);
    }

    @Test
    public void idsAreUniqueAndEveryButtonEntryAddsCleanly() {
        Set<String> ids = new HashSet<>();
        DockLayouts layouts = DockLayouts.linked(DockLayout.empty(), DockLayoutDefaults.terminal());
        for (DockPickerCatalogue.Entry entry : DockPickerCatalogue.table(layouts.of(DockLayoutKind.TERMINAL),
            DockLayoutKind.TERMINAL)) {
            assertTrue("duplicate " + entry.id, ids.add(entry.id));
            if (entry.button == null) continue;
            DockLayouts withRow = DockEdit.addRow(layouts, DockLayoutKind.TERMINAL, 0, DockRow.Show.TYPING).layouts();
            assertNotNull(withRow);
            DockEdit.Result result = DockEdit.add(withRow, DockLayoutKind.TERMINAL, 1, 0, entry.button);
            assertTrue(entry.id + ": " + result.message(), result.isOk());
            assertFalse(DockLimits.check(result.layouts()).isProblem());
        }
    }

    @Test
    public void aBlockIsAddableOnlyWhileTheLayoutHoldsNone() {
        // A Home whose status row holds the place chip.
        DockLayouts shipped = DockLayoutDefaults.shipped(true, false, false)
            .with(DockLayoutKind.HOME, DockTestHomes.home(true, false, false));
        DockLayout home = shipped.of(DockLayoutKind.HOME);
        assertFalse(DockPickerCatalogue.addable(home, DockLayoutKind.HOME, DockBlock.PLACE));
        DockEdit.Result removed = DockEdit.remove(shipped, DockLayoutKind.HOME, DockEdit.Spot.of(0, 0, 0));
        assertTrue(removed.message(), removed.isOk());
        assertTrue(DockPickerCatalogue.addable(removed.layouts().of(DockLayoutKind.HOME), DockLayoutKind.HOME,
            DockBlock.PLACE));
    }
}
