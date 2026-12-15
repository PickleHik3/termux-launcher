package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Trmx's Margin sets the drawer's and the palette's side gap, never below the Dock's air. */
public class SheetSideGapTest {

    @Test public void theMarginIsTheGap() {
        assertEquals(16f, SheetSideGap.px(16f, 0f), 0f);
        assertEquals(48f, SheetSideGap.px(48f, 16f), 0f);
        assertEquals("Margin 0 and a flush Dock: flush", 0f, SheetSideGap.px(0f, 0f), 0f);
    }

    @Test public void neverBelowTheDocksAir() {
        assertEquals(30f, SheetSideGap.px(16f, 30f), 0f);
        assertEquals(30f, SheetSideGap.px(-5f, 30f), 0f);
    }

    @Test public void noneGivenIsNothing() {
        assertEquals(0f, SheetSideGap.px(Float.NaN, Float.NaN), 0f);
        assertEquals(16f, SheetSideGap.px(16f, Float.NaN), 0f);
    }

    @Test public void theDocksAirIsARowsNearerSide() {
        assertEquals(16f, SheetSideGap.dockAirPx(1080f, 16f, 1064f), 0f);
        // A row standing off-centre (a cutout on one side) keeps the nearer side's air.
        assertEquals(10f, SheetSideGap.dockAirPx(1080f, 40f, 1070f), 0f);
        assertEquals("flush", 0f, SheetSideGap.dockAirPx(1080f, 0f, 1080f), 0f);
    }

    @Test public void aRailOrNoDockHasNoSideAir() {
        assertEquals(0f, SheetSideGap.dockAirPx(1080f, 16f, 200f), 0f);
        assertEquals(0f, SheetSideGap.dockAirPx(1080f, Float.NaN, Float.NaN), 0f);
    }
}
