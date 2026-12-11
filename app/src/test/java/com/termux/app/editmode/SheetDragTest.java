package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * Edit mode's sheet moves as a bottom sheet (2026-12-11): a drag up on its card raises it before
 * anything scrolls, a drag down with the content at its top lowers it, and every other drag stays
 * the card's own.
 */
public class SheetDragTest {

    private static final float SLOP = 24f;

    private static SheetDrag.Verdict judge(float dx, float dy, boolean raised, boolean atTop) {
        return SheetDrag.judge(dx, dy, SLOP, true, raised, atTop);
    }

    @Test
    public void aDragUpOnALoweredSheetRaisesItEvenWhereTheCardCouldScroll() {
        assertEquals(SheetDrag.Verdict.RAISE, judge(0f, -40f, false, true));
        assertEquals(SheetDrag.Verdict.RAISE, judge(5f, -40f, false, false));
    }

    @Test
    public void aDragDownOnARaisedSheetLowersItOnlyWithTheContentAtItsTop() {
        assertEquals(SheetDrag.Verdict.LOWER, judge(0f, 40f, true, true));
        assertEquals("the card scrolls back first", SheetDrag.Verdict.IGNORE, judge(0f, 40f, true, false));
    }

    @Test
    public void aRaisedSheetScrollsItsCardOnADragUpAndALoweredOneIgnoresADragDown() {
        assertEquals(SheetDrag.Verdict.IGNORE, judge(0f, -40f, true, true));
        assertEquals(SheetDrag.Verdict.IGNORE, judge(0f, 40f, false, true));
    }

    @Test
    public void inTheSlopNothingIsDecided() {
        assertEquals(SheetDrag.Verdict.UNDECIDED, judge(10f, -20f, false, true));
    }

    @Test
    public void aSidewaysDragIsTheCardsSliderOrChipRow() {
        assertEquals(SheetDrag.Verdict.IGNORE, judge(60f, -10f, false, true));
        // Wandering: up a little, mostly across.
        assertEquals(SheetDrag.Verdict.IGNORE, judge(40f, -45f, false, true));
    }

    @Test
    public void aSheetWithOneHeightNeverMoves() {
        assertEquals(SheetDrag.Verdict.IGNORE, SheetDrag.judge(0f, -80f, SLOP, false, false, true));
        assertEquals(SheetDrag.Verdict.IGNORE, SheetDrag.judge(0f, 80f, SLOP, false, true, true));
    }
}
