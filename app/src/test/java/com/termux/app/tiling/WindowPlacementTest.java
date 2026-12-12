package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Where a new window goes (ADR 0050): the focused pane's longer side, the window's cap, Auto tile. */
public class WindowPlacementTest {

    private static final float GAP = 8f;

    @Test
    public void aTallPaneSplitsTopAndBottomAndAWideOneSideBySide() {
        assertEquals(WindowPlacement.Kind.SPLIT_BELOW, WindowPlacement.place(true, 1, false, 400f, 800f, GAP, 0f, 0f));
        assertEquals(WindowPlacement.Kind.SPLIT_BESIDE, WindowPlacement.place(true, 2, false, 400f, 396f, GAP, 0f, 0f));
        // A square one splits top and bottom (side by side only when strictly wider).
        assertEquals(WindowPlacement.Kind.SPLIT_BELOW, WindowPlacement.place(true, 1, false, 400f, 400f, GAP, 0f, 0f));
    }

    @Test
    public void aWindowHoldsThreeInPortraitAndFourInLandscape() {
        assertEquals(3, WindowPlacement.cap(false));
        assertEquals(4, WindowPlacement.cap(true));
        assertEquals(WindowPlacement.Kind.NEW_WINDOW, WindowPlacement.place(true, 3, false, 196f, 396f, GAP, 0f, 0f));
        assertEquals(WindowPlacement.Kind.SPLIT_BESIDE, WindowPlacement.place(true, 3, true, 396f, 196f, GAP, 0f, 0f));
        assertEquals(WindowPlacement.Kind.NEW_WINDOW, WindowPlacement.place(true, 4, true, 196f, 196f, GAP, 0f, 0f));
    }

    @Test
    public void withAutoTileOffEveryNewPaneIsANewWindow() {
        assertEquals(WindowPlacement.Kind.NEW_WINDOW, WindowPlacement.place(false, 1, false, 400f, 800f, GAP, 0f, 0f));
    }

    @Test
    public void aHalfUnderTheLeastPaneOpensANewWindow() {
        // (400 - 8) / 2 = 196 wide: under 200, a new window; at 196, the split.
        assertEquals(WindowPlacement.Kind.NEW_WINDOW, WindowPlacement.place(true, 1, false, 400f, 396f, GAP, 200f, 0f));
        assertEquals(WindowPlacement.Kind.SPLIT_BESIDE, WindowPlacement.place(true, 1, false, 400f, 396f, GAP, 196f, 0f));
    }

    @Test
    public void noWindowOpensANewWindowAndAnUnmeasuredRoomSplitsByTheCap() {
        assertEquals(WindowPlacement.Kind.NEW_WINDOW, WindowPlacement.place(true, 0, false, 400f, 800f, GAP, 0f, 0f));
        assertEquals(WindowPlacement.Kind.SPLIT_BELOW, WindowPlacement.place(true, 1, false, 0f, 0f, GAP, 0f, 0f));
        assertEquals(WindowPlacement.Kind.SPLIT_BESIDE, WindowPlacement.place(true, 1, true, 0f, 0f, GAP, 0f, 0f));
        assertEquals(WindowPlacement.Kind.NEW_WINDOW, WindowPlacement.place(true, 3, false, 0f, 0f, GAP, 0f, 0f));
    }
}
