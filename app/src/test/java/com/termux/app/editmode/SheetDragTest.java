package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Whose a drag on edit mode's sheet is, and where the sheet lands when it is let go. How the travel
 * is shared between the sheet and the rows is {@link SheetTouchFrameTest}'s, with real fingers.
 */
public class SheetDragTest {

    private static final float SLOP = 24f;

    private static SheetDrag.Verdict judge(float dx, float dy, float rise, boolean atTop) {
        return SheetDrag.judge(dx, dy, SLOP, true, rise, atTop);
    }

    @Test
    public void theSheetTakesADragItHasRoomForAndTheRowsTakeTheOthers() {
        assertEquals(SheetDrag.Verdict.SHEET, judge(5f, -40f, 0f, false));
        assertEquals(SheetDrag.Verdict.ROWS, judge(0f, -40f, 1f, true));
        assertEquals(SheetDrag.Verdict.SHEET, judge(0f, 40f, 1f, true));
        assertEquals("the rows scroll back first", SheetDrag.Verdict.ROWS, judge(0f, 40f, 1f, false));
        assertEquals("a low sheet goes no lower", SheetDrag.Verdict.ROWS, judge(0f, 40f, 0f, true));
    }

    @Test
    public void aSidewaysDragIsTheCardsSliderOrChipRow() {
        assertEquals(SheetDrag.Verdict.UNDECIDED, judge(10f, -20f, 0f, true));
        assertEquals(SheetDrag.Verdict.CARD, judge(60f, -10f, 0f, true));
        // Wandering: up a little, mostly across.
        assertEquals(SheetDrag.Verdict.CARD, judge(40f, -45f, 0f, true));
    }

    @Test
    public void aSheetWithOneHeightNeverMoves() {
        assertEquals(SheetDrag.Verdict.CARD, SheetDrag.judge(0f, -80f, SLOP, false, 0f, true));
    }

    @Test
    public void itLandsTheWayItWasThrownOrElseAtTheNearerHeight() {
        assertTrue(SheetDrag.landsRaised(0.6f, 0f));
        assertFalse(SheetDrag.landsRaised(0.4f, 0f));
        assertTrue("thrown up from low down", SheetDrag.landsRaised(0.1f, 900f));
        assertFalse("thrown down from high up", SheetDrag.landsRaised(0.9f, -900f));
    }

    @Test
    public void aHardFlickUpRunsOnIntoTheRowsWithTheSpeedItHasLeft() {
        float left = 100f;
        float after = SheetDrag.carriedVelocity(3000f, left);
        assertTrue("slower, never stopped", after > 0f && after < 3000f);
        assertEquals("the rows take over just as the sheet stands raised", left,
            SheetDrag.carried(3000f, SheetDrag.carrySeconds(3000f, after)), 0.5f);
        assertEquals("a soft one only raises it", 0f, SheetDrag.carriedVelocity(400f, left), 0f);
        assertEquals("nor does one down", 0f, SheetDrag.carriedVelocity(-3000f, left), 0f);
    }
}
