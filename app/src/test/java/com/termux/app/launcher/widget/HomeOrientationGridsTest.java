package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Home's grid per orientation (ADR 0020 §13), drawn and capped. */
public class HomeOrientationGridsTest {

    /** Pong's portrait caps at the seeded Margin, and a landscape wall's: wide and short. */
    private static final WidgetGridCaps PORTRAIT = WidgetGridCaps.forWall(386f, 600f, 12f);
    private static final WidgetGridCaps LANDSCAPE = WidgetGridCaps.forWall(760f, 360f, 12f);

    @Test
    public void theCapsUsedHereAreAPhonesUprightAndTurned() {
        assertEquals(5, PORTRAIT.maxColumns);
        assertEquals(9, PORTRAIT.maxRows);
        assertEquals(11, LANDSCAPE.maxColumns);
        assertEquals(5, LANDSCAPE.maxRows);
    }

    @Test
    public void aLandscapeThatNeverSetItsOwnDrawsWhatItDrewWhenOneGridServedBoth() {
        // Before §13 landscape drew portrait's stored count held to portrait's caps.
        HomeOrientationGrids grids = new HomeOrientationGrids(8, 7, 0, 0);
        assertEquals(PORTRAIT.clampColumns(8), grids.drawnColumns(true, PORTRAIT, LANDSCAPE));
        assertEquals(PORTRAIT.clampRows(7), grids.drawnRows(true, PORTRAIT, LANDSCAPE));
        assertSame(PORTRAIT, grids.drawCaps(true, PORTRAIT, LANDSCAPE));
        assertTrue(grids.landscapeSharesPortrait(PORTRAIT, LANDSCAPE));
    }

    @Test
    public void eachOrientationDrawsItsOwnCountHeldToItsOwnCaps() {
        HomeOrientationGrids grids = new HomeOrientationGrids(4, 6, 7, 3);
        assertEquals(4, grids.drawnColumns(false, PORTRAIT, LANDSCAPE));
        assertEquals(6, grids.drawnRows(false, PORTRAIT, LANDSCAPE));
        // Seven columns fit a landscape wall though portrait's caps stop at five.
        assertEquals(7, grids.drawnColumns(true, PORTRAIT, LANDSCAPE));
        assertEquals(3, grids.drawnRows(true, PORTRAIT, LANDSCAPE));
        assertFalse(grids.landscapeSharesPortrait(PORTRAIT, LANDSCAPE));
        // Upright, landscape's own counts change nothing.
        assertEquals(new HomeOrientationGrids(4, 6, 0, 0).drawnColumns(false, PORTRAIT, LANDSCAPE),
            grids.drawnColumns(false, PORTRAIT, LANDSCAPE));
    }

    @Test
    public void aLandscapeCountBeyondItsWallIsHeldToItsCaps() {
        HomeOrientationGrids grids = new HomeOrientationGrids(4, 6, 12, 9);
        assertEquals(11, grids.drawnColumns(true, PORTRAIT, LANDSCAPE));
        assertEquals(5, grids.drawnRows(true, PORTRAIT, LANDSCAPE));
    }

    @Test
    public void anAxisLandscapeHoldsUsesItsCapsAndTheOtherFollowsPortrait() {
        HomeOrientationGrids grids = new HomeOrientationGrids(4, 7, 8, 0);
        WidgetGridCaps caps = grids.drawCaps(true, PORTRAIT, LANDSCAPE);
        assertEquals(LANDSCAPE.maxColumns, caps.maxColumns);
        assertEquals(PORTRAIT.maxRows, caps.maxRows);
        assertEquals(8, grids.drawnColumns(true, PORTRAIT, LANDSCAPE));
        assertEquals(7, grids.drawnRows(true, PORTRAIT, LANDSCAPE));
        assertEquals(8, grids.wantedColumns(true));
        assertEquals(7, grids.wantedRows(true));
    }

    @Test
    public void landscapeSetToPortraitsGridSharesPortraitsLayout() {
        HomeOrientationGrids grids = new HomeOrientationGrids(4, 5, 4, 5);
        assertTrue(grids.landscapeSharesPortrait(PORTRAIT, LANDSCAPE));
    }

    @Test
    public void uprightTheCapsArePortraitsWhateverLandscapeHolds() {
        HomeOrientationGrids grids = new HomeOrientationGrids(4, 5, 9, 3);
        assertSame(PORTRAIT, grids.drawCaps(false, PORTRAIT, LANDSCAPE));
        assertEquals(4, grids.wantedColumns(false));
        assertEquals(5, grids.wantedRows(false));
    }
}
