package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;


import org.junit.Test;

/** Apps per page stops at what fits (#501). */
public class AppDeckPerPageTest {

    @Test
    public void theStepperReadsTheCapacityForAsManyAsFitAndStopsThere() {
        assertEquals(6, AppDeckLayout.shownPerPage(0, 6));
        assertEquals(6, AppDeckLayout.shownPerPage(9, 6));
        assertEquals(6, AppDeckLayout.stepPerPage(0, 1, 6));
        assertEquals(5, AppDeckLayout.stepPerPage(0, -1, 6));
        assertEquals(1, AppDeckLayout.stepPerPage(1, -1, 6));
    }

    @Test
    public void aPlacedDeckHoldsTheChosenCountAndKnowsItsCapacity() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        float density = 2.75f;
        g.place(0f, 380f * density, 0f, 68f * density, 44f * density, 8f * density, 2, 20, density, 4);
        assertEquals(4, g.perPage);
        assertTrue(g.capacity >= 4);
        assertEquals(5, g.pages);
        AppDeckLayout.Geometry all = new AppDeckLayout.Geometry();
        all.place(0f, 380f * density, 0f, 68f * density, 44f * density, 8f * density, 2, 20, density);
        assertEquals(all.capacity, all.perPage);
        // The deck's bounds do not depend on the count chosen.
        assertEquals(all.deckLeft, g.deckLeft, 0f);
        assertEquals(all.deckRight, g.deckRight, 0f);
        assertEquals(all.deckBottom, g.deckBottom, 0f);
    }

    /**
     * A legal narrow block grown three lines tall (three cells of a 12-cell, 360 dp Dock, about
     * 87 dp) shows a pin at any size: the largest is one that fits.
     */
    @Test
    public void aNarrowTallBlockStillShowsAPin() {
        float density = 2.75f;
        for (float scale = AppDeckLayout.LEAST_ICON_SCALE; scale <= AppDeckLayout.MOST_ICON_SCALE; scale += 0.1f) {
            AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
            g.iconScale = scale;
            g.place(0f, 87f * density, 0f, 3f * 44f * density, 44f * density, 8f * density, 0, 0, 5, density, 0, 3);
            assertTrue("one pin at a time at least, at " + scale, g.shownOn(0) >= 1);
        }
    }
}
