package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The sheet's search and the words after adding the old extra keys. */
public class DockEditorSearchTest {

    private static final List<DockPickerCatalogue.Entry> ENTRIES = DockPickerCatalogue.entries(null);

    private static List<String> ids(List<DockPickerCatalogue.Entry> entries) {
        List<String> out = new ArrayList<>();
        for (DockPickerCatalogue.Entry entry : entries) out.add(entry.id);
        return out;
    }

    @Test
    public void nothingTypedKeepsEveryEntry() {
        assertSame(ENTRIES, DockEditorSearch.filter(ENTRIES, DockEditorSearch.query("  "), e -> e.id));
    }

    @Test
    public void legendOrIdHoldingTheTextKeepsAnEntryWhateverTheCase() {
        // The legend is what the sheet shows; the id is the model's.
        List<DockPickerCatalogue.Entry> byLegend = DockEditorSearch.filter(ENTRIES,
            DockEditorSearch.query(" PAGE "), e -> e.id.equals("key:pgup") ? "Page up" : "");
        assertEquals(Collections.singletonList("key:pgup"), ids(byLegend));
        List<DockPickerCatalogue.Entry> byId = DockEditorSearch.filter(ENTRIES,
            DockEditorSearch.query("mod:CT"), e -> "");
        assertEquals(Collections.singletonList("mod:ctrl"), ids(byId));
    }

    @Test
    public void aTextWithNoMatchLeavesNothing() {
        assertTrue(DockEditorSearch.filter(ENTRIES, DockEditorSearch.query("zzzzqq"), e -> e.id).isEmpty());
    }

    @Test
    public void otherLabelsMatchByTheirOwnWords() {
        assertTrue(DockEditorSearch.matches("", "Anything"));
        assertTrue(DockEditorSearch.matches(DockEditorSearch.query("fire"), "Firefox"));
        assertFalse(DockEditorSearch.matches(DockEditorSearch.query("fire"), "Chrome", null));
    }

    private static final DockEditorImportNotice.Phrases WORDS = new DockEditorImportNotice.Phrases() {
        @Override public String added(int count) { return "added " + count + "."; }
        @Override public String leftOut(String keys) { return "left out " + keys + "."; }
        @Override public String noRoom() { return "no room."; }
        @Override public String nothing() { return "nothing."; }
    };

    @Test
    public void theNoticeSaysWhatCameOverAndWhatDidNot() {
        assertEquals("added 3.", DockEditorImportNotice.of(WORDS, 3, Collections.<String>emptyList(), false));
        assertEquals("added 3. left out A, B.", DockEditorImportNotice.of(WORDS, 3, Arrays.asList("A", "B"), false));
        assertEquals("left out A.", DockEditorImportNotice.of(WORDS, 0, Collections.singletonList("A"), false));
        assertEquals("nothing.", DockEditorImportNotice.of(WORDS, 0, Collections.<String>emptyList(), false));
        assertEquals("no room.", DockEditorImportNotice.of(WORDS, 0, Collections.singletonList("A"), true));
    }

    @Test
    public void aLongListOfLeftOutKeysEndsWithAnEllipsis() {
        List<String> keys = Arrays.asList("1", "2", "3", "4", "5", "6", "7");
        assertEquals("left out 1, 2, 3, 4, 5, 6, ….", DockEditorImportNotice.of(WORDS, 0, keys, false));
    }
}
