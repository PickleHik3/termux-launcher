package com.termux.app.fragments.settings.trmx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Trmx's search ranks as v1's does, and Trmx's own rows come before rows of v1's pages. */
public class TrmxSettingsSearchTest {

    private static TrmxSettingsSearch.Entry setting(String title, String words, String id) {
        return new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.SETTING, title, words,
            "Workspace", TrmxSettingsTree.Group.WORKSPACE, id, null, null);
    }

    private static TrmxSettingsSearch.Entry v1Row(String title, String key) {
        return new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.PAGE_ROW, title, null,
            "Workspace › Clipboard", TrmxSettingsTree.Group.WORKSPACE, null,
            "com.termux.app.fragments.settings.termux.TerminalClipboardPreferencesFragment", key);
    }

    private final TrmxSettingsSearch search = new TrmxSettingsSearch(Arrays.asList(
        setting("Scrollback", "How many lines a terminal keeps for scrolling back. I can't scroll back far enough",
            "terminal.scrollback"),
        setting("Bell", "What a terminal does when a program rings its bell. stop the terminal beeping",
            "terminal.bell"),
        v1Row("Terminal engine", "terminal_engine"),
        setting("Terminal core", "Which engine new terminals run on.", "terminal.core"),
        new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.GROUP, "Workspace",
            "Scrollback, bell, clipboard and terminal core", "Settings",
            TrmxSettingsTree.Group.WORKSPACE, null, null, null)));

    private List<String> titles(String query) {
        List<String> titles = new ArrayList<>();
        for (TrmxSettingsSearch.Entry entry : search.search(query, 10)) titles.add(entry.title);
        return titles;
    }

    @Test
    public void aTitleThatIsTheQueryComesFirst() {
        assertEquals("Bell", titles("bell").get(0));
    }

    @Test
    public void theWordsPeopleUseFindASetting() {
        assertEquals(Arrays.asList("Bell"), titles("beeping"));
        assertEquals(Arrays.asList("Scrollback"), titles("scroll far"));
    }

    @Test
    public void terlsOwnRowsComeBeforeV1PageRowsOfTheSameRank() {
        assertEquals(Arrays.asList("Terminal core", "Terminal engine"), titles("terminal").subList(0, 2));
    }

    @Test
    public void anEmptyOrUnmatchedQueryFindsNothing() {
        assertTrue(titles("  ").isEmpty());
        assertTrue(titles("page transition").isEmpty());
    }

    @Test
    public void theLimitHolds() {
        assertEquals(1, search.search("e", 1).size());
    }
}
