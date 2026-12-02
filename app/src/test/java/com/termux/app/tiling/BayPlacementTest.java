package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Where a new window goes (ADR 0050): the focused window's longer side, the bay's cap, Auto tile. */
public class BayPlacementTest {

    private static final float GAP = 8f;

    @Test
    public void aTallWindowSplitsTopAndBottomAndAWideOneSideBySide() {
        assertEquals(BayPlacement.Kind.SPLIT_BELOW, BayPlacement.place(true, 1, false, 400f, 800f, GAP, 0f, 0f));
        assertEquals(BayPlacement.Kind.SPLIT_BESIDE, BayPlacement.place(true, 2, false, 400f, 396f, GAP, 0f, 0f));
        // A square one splits top and bottom (side by side only when strictly wider).
        assertEquals(BayPlacement.Kind.SPLIT_BELOW, BayPlacement.place(true, 1, false, 400f, 400f, GAP, 0f, 0f));
    }

    @Test
    public void aBayHoldsThreeInPortraitAndFourInLandscape() {
        assertEquals(3, BayPlacement.cap(false));
        assertEquals(4, BayPlacement.cap(true));
        assertEquals(BayPlacement.Kind.NEW_BAY, BayPlacement.place(true, 3, false, 196f, 396f, GAP, 0f, 0f));
        assertEquals(BayPlacement.Kind.SPLIT_BESIDE, BayPlacement.place(true, 3, true, 396f, 196f, GAP, 0f, 0f));
        assertEquals(BayPlacement.Kind.NEW_BAY, BayPlacement.place(true, 4, true, 196f, 196f, GAP, 0f, 0f));
    }

    @Test
    public void withAutoTileOffEveryNewWindowIsANewBay() {
        assertEquals(BayPlacement.Kind.NEW_BAY, BayPlacement.place(false, 1, false, 400f, 800f, GAP, 0f, 0f));
    }

    @Test
    public void aHalfUnderTheLeastPaneOpensANewBay() {
        // (400 - 8) / 2 = 196 wide: under 200, a new bay; at 196, the split.
        assertEquals(BayPlacement.Kind.NEW_BAY, BayPlacement.place(true, 1, false, 400f, 396f, GAP, 200f, 0f));
        assertEquals(BayPlacement.Kind.SPLIT_BESIDE, BayPlacement.place(true, 1, false, 400f, 396f, GAP, 196f, 0f));
    }

    @Test
    public void noBayOpensANewBayAndAnUnmeasuredRoomSplitsByTheCap() {
        assertEquals(BayPlacement.Kind.NEW_BAY, BayPlacement.place(true, 0, false, 400f, 800f, GAP, 0f, 0f));
        assertEquals(BayPlacement.Kind.SPLIT_BELOW, BayPlacement.place(true, 1, false, 0f, 0f, GAP, 0f, 0f));
        assertEquals(BayPlacement.Kind.SPLIT_BESIDE, BayPlacement.place(true, 1, true, 0f, 0f, GAP, 0f, 0f));
        assertEquals(BayPlacement.Kind.NEW_BAY, BayPlacement.place(true, 3, false, 0f, 0f, GAP, 0f, 0f));
    }
}
