package com.termux.app.fragments.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The one ranking both Settings searches read. */
public class SettingsSearchRankTest {

    private static int rank(String title, String otherWords, String query) {
        return SettingsSearchRank.of(title, otherWords, query, SettingsSearchRank.singularOf(query), query.split("\\s+"));
    }

    @Test
    public void aTitleRanksByWhereTheQueryStands() {
        assertEquals(SettingsSearchRank.TITLE, rank("start in", "", "start in"));
        assertEquals(SettingsSearchRank.TITLE_START, rank("start in the lower half", "", "start in"));
        assertEquals(SettingsSearchRank.WORD_START, rank("key corners", "", "corners"));
        assertEquals(SettingsSearchRank.IN_TITLE, rank("keyboard", "", "board"));
        assertEquals(SettingsSearchRank.IN_WORDS, rank("corner radius", "round rounded", "round"));
        assertEquals(SettingsSearchRank.NONE, rank("corner radius", "round rounded", "tint"));
    }

    @Test
    public void everyWordOfAQueryMustBeFoundSomewhere() {
        assertEquals(SettingsSearchRank.IN_WORDS, rank("wallpaper scrolls with pages", "slides with your pages", "slides pages"));
        assertEquals(SettingsSearchRank.NONE, rank("wallpaper scrolls with pages", "slides with your pages", "slides dock"));
    }

    @Test
    public void aPluralFindsItsSingularAsAWholeWord() {
        // "corners" reaches Corner radius at its start, ahead of a title holding "corners" later.
        assertEquals(SettingsSearchRank.TITLE_START, rank("corner radius", "", "corners"));
        assertTrue(rank("corner radius", "", "corners") < rank("key corners", "", "corners"));
        assertEquals(SettingsSearchRank.WORD_START, rank("custom corner", "", "corners"));
        // Not inside a longer word: "keys" is no reason to offer Keyboard.
        assertEquals(SettingsSearchRank.NONE, rank("keyboard", "", "keys"));
        assertEquals(SettingsSearchRank.NONE, rank("application drawer", "", "apps"));
    }

    @Test
    public void aTitleHoldingThePluralItselfKeepsItsRank() {
        assertEquals(SettingsSearchRank.TITLE, rank("gestures", "", "gestures"));
        assertEquals(SettingsSearchRank.TITLE_START, rank("corners and edges", "", "corners"));
    }

    @Test
    public void shortWordsAndDoubleSAreNoPlurals() {
        assertNull(SettingsSearchRank.singularOf("gps"));
        assertNull(SettingsSearchRank.singularOf("glass"));
        assertNull(SettingsSearchRank.singularOf("corner"));
        assertEquals("corner", SettingsSearchRank.singularOf("corners"));
        assertEquals("key corner", SettingsSearchRank.singularOf("key corners"));
        assertEquals(SettingsSearchRank.NONE, rank("glas door", "", "glass"));
    }
}
