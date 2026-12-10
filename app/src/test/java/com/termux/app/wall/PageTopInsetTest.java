package com.termux.app.wall;

import static org.junit.Assert.assertEquals;

import com.termux.app.page.PageKind;

import org.junit.Test;

public class PageTopInsetTest {
    private static final PageKind HOME = PageKind.HOME;
    private static final PageKind WINDOW = PageKind.TERMINAL;
    private static final int BAR = 120;

    @Test
    public void aHomePageStartsAtItsOwnInsetAndAWindowAtTheTerminals() {
        assertEquals(0, PageTopInset.pageTopInsetPx(HOME, BAR, 0));
        assertEquals(BAR, PageTopInset.pageTopInsetPx(HOME, 0, BAR));
        assertEquals(BAR, PageTopInset.pageTopInsetPx(WINDOW, BAR, 0));
        assertEquals("the display window's frame is a Terminal page", BAR,
            PageTopInset.pageTopInsetPx(null, BAR, 0));
        assertEquals(0, PageTopInset.pageTopInsetPx(WINDOW, -5, 0));
        assertEquals(0, PageTopInset.pageTopInsetPx(HOME, 0, -5));
    }

    @Test
    public void theAiPageClearsTheTopStatusBarAndKeepsTheTerminalsInset() {
        PageKind ai = PageKind.ASSISTANT;
        assertEquals("under the top bar the AI page starts at its band", BAR,
            PageTopInset.pageTopInsetPx(ai, 0, 0, BAR));
        assertEquals("never above the Terminal's inset", BAR,
            PageTopInset.pageTopInsetPx(ai, BAR, 0, 30));
        assertEquals("with status not on top it is as before", 0,
            PageTopInset.pageTopInsetPx(ai, 0, 0, 0));
        assertEquals("a window page ignores the bar's clearance", 0,
            PageTopInset.pageTopInsetPx(WINDOW, 0, 0, BAR));
        assertEquals(0, PageTopInset.pageTopInsetPx(ai, 0, 0, -5));
    }

    @Test
    public void aWorkspacesWindowsClearItsOwnTopBarAndHomeKeepsItsOwn() {
        assertEquals("under its own bar a window starts at the bar's foot", BAR,
            PageTopInset.pageTopInsetPx(WINDOW, 0, 0, 0, BAR));
        assertEquals("never above the Terminal's inset", BAR,
            PageTopInset.pageTopInsetPx(WINDOW, BAR, 0, 0, 30));
        assertEquals("Home reads only its own inset", 0,
            PageTopInset.pageTopInsetPx(HOME, 0, 0, 0, BAR));
        assertEquals("no bar while typing: the Terminal's inset", 0,
            PageTopInset.pageTopInsetPx(WINDOW, 0, 0, 0, 0));
    }

    @Test
    public void aSavedTopPlaceWithTerlOffLeavesTheAiPageAtTheTerminalsInset() {
        int clear = PageTopInset.assistantBarClearPx(false, BAR);
        assertEquals(0, clear);
        assertEquals(0, PageTopInset.pageTopInsetPx(PageKind.ASSISTANT, 0, 0, clear));
        assertEquals(BAR, PageTopInset.assistantBarClearPx(true, BAR));
    }
}
