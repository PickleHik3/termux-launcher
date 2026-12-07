package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The deck's pages with the Most-used apps page after the pins' pages. */
public class DeckMostUsedPageTest {

    private static final float DENSITY = 2.75f;

    private static AppDeckLayout.Geometry placed(int pins, int mostUsed) {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(0f, 380f * DENSITY, 0f, 68f * DENSITY, 44f * DENSITY, 8f * DENSITY, 2, 0, pins,
            DENSITY, 4, mostUsed);
        return g;
    }

    @Test public void withoutMostUsedAppsThePagesAreTheOldOnes() {
        AppDeckLayout.Geometry g = placed(9, 0);
        assertEquals(AppDeckLayout.pageCount(9, 4), g.pages);
        assertEquals(3, g.pages);
        assertEquals(0, g.trailing);
        AppDeckLayout.Geometry old = new AppDeckLayout.Geometry();
        old.place(0f, 380f * DENSITY, 0f, 68f * DENSITY, 44f * DENSITY, 8f * DENSITY, 2, 9, DENSITY, 4);
        assertTrue(old.samePlace(g));
    }

    @Test public void mostUsedAppsTakeOneMorePageAfterAFullOrPartPinPage() {
        assertEquals(4, placed(9, 3).pages);
        assertEquals(3, placed(8, 3).pages);
        assertEquals(2, placed(1, 2).pages);
        // None of them share a page with a pin.
        AppDeckLayout.Geometry g = placed(9, 3);
        assertEquals(3, g.pinnedPages());
        assertEquals(9, g.firstOf(3));
        assertEquals(3, g.shownOn(3));
        assertEquals(1, g.shownOn(2));
        assertEquals(2, g.pageOf(8));
        assertEquals(3, g.pageOf(9));
        assertEquals(0, g.slotOf(9));
        assertEquals(2, g.slotOf(11));
        assertFalse(g.isMostUsed(8));
        assertTrue(g.isMostUsed(9));
    }

    @Test public void thePageHoldsOnlyAsManyAsFitAPage() {
        AppDeckLayout.Geometry g = placed(4, 12);
        assertEquals(g.perPage, g.trailing);
        assertEquals(2, g.pages);
    }

    @Test public void noPinsMakeTheMostUsedAppsTheOnlyPageAndNoDots() {
        AppDeckLayout.Geometry g = placed(0, 3);
        assertEquals(1, g.pages);
        assertEquals(3, g.shownOn(0));
        assertEquals(0f, g.railWidth(DENSITY), 0f);
        assertEquals(1, placed(0, 0).pages);
    }

    @Test public void theRailGainsOneSegmentForThePage() {
        assertTrue(placed(9, 3).railWidth(DENSITY) > placed(9, 0).railWidth(DENSITY));
    }

    /** One line, then the block made taller while the Most-used page is open: the Most-used page stays in front. */
    @Test public void theMostUsedPageStaysInFrontWhenTheBlockGrowsTaller() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(0f, 380f * DENSITY, 0f, 68f * DENSITY, 44f * DENSITY, 8f * DENSITY, 0, 0, 9, DENSITY, 0, 3, 1f);
        int page = g.pinnedPages();
        assertTrue(g.isMostUsedPage(page));
        boolean onMostUsed = g.isMostUsedPage(page);
        g.place(0f, 380f * DENSITY, 0f, 2f * 68f * DENSITY, 44f * DENSITY, 8f * DENSITY, 0, 0, 9, DENSITY, 0, 3, 2f);
        assertTrue("the taller block holds fewer a page, so the pins take more pages", g.pinnedPages() > page);
        int next = g.followPage(page, onMostUsed);
        assertEquals(g.pinnedPages(), next);
        assertTrue(g.isMostUsedPage(next));
        // Any other page keeps its number.
        assertEquals(1, g.followPage(1, false));
    }
}
