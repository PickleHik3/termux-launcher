package com.termux.app.chrome;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FrameGlassPolicyTest {

    @Test
    public void standDownOnlyWhenAllThreeHold() {
        assertTrue(FrameGlassPolicy.sheetsStandDown(true, true, false, true));
    }

    @Test
    public void opaqueModeKeepsEverySheet() {
        assertFalse(FrameGlassPolicy.sheetsStandDown(false, true, false, true));
    }

    @Test
    public void glassOffKeepsEverySheet() {
        assertFalse(FrameGlassPolicy.sheetsStandDown(true, false, false, true));
    }

    @Test
    public void floatingOrEdgeCardsKeepEverySheet() {
        assertFalse(FrameGlassPolicy.sheetsStandDown(true, true, false, false));
    }

    /**
     * The developer, 11-28: under Trmx v1's Docked frame glass is not drawn at all (the wall's dim
     * is the page's Wallpaper dim, ADR 0031 section 4), keyboard up or down, joined card or not;
     * nothing stands down on it, so the keyboard keeps its own glass. Round 5's Trmx and Docked
     * gate drew it.
     */
    @Test
    public void underTrmxTheFrameGlassIsNeverDrawnAndTheKeyboardKeepsItsOwn() {
        for (boolean joined : new boolean[] {true, false}) {
            assertFalse("joined " + joined, FrameGlassPolicy.glassShows(true, true, joined));
            assertFalse("the keyboard keeps its own glass, joined " + joined,
                FrameGlassPolicy.sheetsStandDown(true, true, true, joined));
        }
    }

    @Test
    public void withoutTrmxTheShapeModelDecides() {
        assertTrue(FrameGlassPolicy.glassShows(true, false, true));
        assertFalse(FrameGlassPolicy.glassShows(true, false, false));
        assertFalse("no pane glass, no frame glass", FrameGlassPolicy.glassShows(false, false, true));
    }
}
