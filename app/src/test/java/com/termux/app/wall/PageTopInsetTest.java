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

    /** Under Terl the AI page is a page of Home: it starts where Home 1 does, for every inset. */
    @Test
    public void underTerlTheAiPageStartsWhereHomeDoes() {
        int[][] insets = { {0, 0}, {BAR, 0}, {0, BAR}, {BAR, 30}, {30, BAR}, {-5, -5} };
        for (int[] in : insets) {
            assertEquals("terminal " + in[0] + ", home " + in[1],
                PageTopInset.pageTopInsetPx(HOME, in[0], in[1], true),
                PageTopInset.pageTopInsetPx(PageKind.ASSISTANT, in[0], in[1], true));
        }
    }

    /** With Terl off v1's Assistant page is a Workspace page (ADR 0025): the Terminal's inset. */
    @Test
    public void withTerlOffTheAssistantPageStartsWhereTheTerminalDoes() {
        assertEquals(BAR, PageTopInset.pageTopInsetPx(PageKind.ASSISTANT, BAR, 0, false));
        assertEquals(0, PageTopInset.pageTopInsetPx(PageKind.ASSISTANT, 0, BAR, false));
        assertEquals("a window page never follows Home", BAR,
            PageTopInset.pageTopInsetPx(WINDOW, BAR, 0, true));
    }
}
