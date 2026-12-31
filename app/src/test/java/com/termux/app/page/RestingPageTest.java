package com.termux.app.page;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Random;

public class RestingPageTest {

    private final RestingPage page = new RestingPage();

    @Test public void beforeTheFirstRestItIsThePageTheWallOpensOn() {
        assertEquals(PageKind.TERMINAL, page.kind());
        page.opensOn(PageKind.HOME);
        assertTrue(page.is(PageKind.HOME));
        assertFalse(page.rested());
        assertEquals("not asked for yet", RestingPage.NO_HOME_PAGE, page.homePage());
        assertFalse("where it opened", page.rest(PageKind.HOME, 7));
        assertTrue(page.rested());
        assertEquals(7, page.homePage());
        page.opensOn(PageKind.TERMINAL);
        assertEquals("a rest is not taken back", PageKind.HOME, page.kind());
    }

    @Test public void onlyHomeHasAHomePage() {
        assertTrue(page.rest(PageKind.ASSISTANT, 7));
        assertEquals(RestingPage.NO_HOME_PAGE, page.homePage());
        page.turnTo(8);
        assertEquals("Home's pages turned out of sight", RestingPage.NO_HOME_PAGE, page.homePage());
        assertTrue(page.rest(PageKind.HOME, 8));
        page.turnTo(9);
        assertEquals(9, page.homePage());
    }

    /** Rests and turns in any order: it says the last rest, and the page last turned to since then. */
    @Test public void inAnyOrderItSaysTheLastRest() {
        for (int seed = 0; seed < 200; seed++) {
            Random random = new Random(seed);
            RestingPage mixed = new RestingPage();
            PageKind kind = PageKind.TERMINAL;
            int home = RestingPage.NO_HOME_PAGE;
            for (int step = 0; step < 40; step++) {
                int id = random.nextInt(4);
                if (random.nextBoolean()) {
                    PageKind to = PageKind.values()[random.nextInt(PageKind.values().length)];
                    assertEquals("seed " + seed, to != kind, mixed.rest(to, id));
                    kind = to;
                    home = to == PageKind.HOME ? id : RestingPage.NO_HOME_PAGE;
                } else {
                    mixed.turnTo(id);
                    if (kind == PageKind.HOME) home = id;
                }
                assertEquals("seed " + seed, kind, mixed.kind());
                assertEquals("seed " + seed, home, mixed.homePage());
            }
        }
    }
}
