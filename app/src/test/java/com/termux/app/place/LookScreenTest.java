package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import com.termux.app.page.PageKind;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Test;

/** Which page's look a page wears, and which one the Appearance editor shows over it. */
public class LookScreenTest {

    /** L1: each surface reads the page it stands on, not the wall or the Terminal's for all. */
    @Test
    public void theLookIsReadUnderThePageTheSurfaceStandsOn() {
        int wall = TermuxAppSharedPreferences.PAGE_WALL;
        assertEquals(7, LookScreen.idOf(PageKind.HOME, 7, -1, 2));
        assertEquals(wall, LookScreen.idOf(PageKind.HOME, -1, -1, 2));
        assertEquals(5, LookScreen.idOf(PageKind.TERMINAL, 7, 5, 2));
        assertEquals(2, LookScreen.idOf(PageKind.TERMINAL, 7, -1, 2));
    }

    @Test
    public void editorShowsHomesLookOverTheAiPageAndTheWorkspacesLayout() {
        // (look screen, layout screen) per page.
        assertSame(PageKind.HOME, LookScreen.editorLookScreenOf(PageKind.ASSISTANT, true));
        assertSame(PageKind.TERMINAL, LookScreen.screenOf(PageKind.ASSISTANT));
        assertSame(PageKind.HOME, LookScreen.editorLookScreenOf(PageKind.HOME, true));
        assertSame(PageKind.HOME, LookScreen.screenOf(PageKind.HOME));
        assertSame(PageKind.TERMINAL, LookScreen.editorLookScreenOf(PageKind.TERMINAL, true));
        assertSame(PageKind.TERMINAL, LookScreen.screenOf(PageKind.TERMINAL));
        // Terminal only has no Home page: the AI page keeps its own look (the Global one), and the
        // editor's screen for it is the Terminal's.
        assertSame(PageKind.ASSISTANT, LookScreen.editorLookScreenOf(PageKind.ASSISTANT, false));
        assertSame(PageKind.TERMINAL, LookScreen.screenOf(
            LookScreen.editorLookScreenOf(PageKind.ASSISTANT, false)));
        assertSame(PageKind.TERMINAL, LookScreen.editorLookScreenOf(PageKind.TERMINAL, false));
    }
}
