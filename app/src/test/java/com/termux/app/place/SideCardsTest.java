package com.termux.app.place;

import static org.junit.Assert.assertEquals;


import org.junit.Test;

public class SideCardsTest {

    @Test public void theMarginIsTheTerminalsWhileApartAndTheFrontsOtherwise() {
        // Peek stands flush on Home; the Floating capsule keeps a 6dp gap (16 px at 2.625).
        assertEquals(16, SideCards.containerMarginPx(0, 16, true, true));
        assertEquals(16, SideCards.containerMarginPx(0, 16, true, false));
        assertEquals(0, SideCards.containerMarginPx(0, 16, false, true));
        assertEquals(16, SideCards.containerMarginPx(0, 16, false, false));
    }

    @Test public void homesSideStandsLowerByTheDifferenceWhileApart() {
        assertEquals(16, SideCards.homeSideDropPx(0, 16, true));
        assertEquals(0, SideCards.homeSideDropPx(16, 16, true));
        assertEquals(0, SideCards.homeSideDropPx(0, 16, false));
    }

    @Test public void theHostIsDressedAsHomeWhileApartWhicheverPageIsInFront() {
        for (com.termux.app.page.PageKind front : com.termux.app.page.PageKind.values()) {
            assertEquals(com.termux.app.page.PageKind.HOME, SideCards.hostDressPage(true, front));
            assertEquals(front, SideCards.hostDressPage(false, front));
        }
    }
}
