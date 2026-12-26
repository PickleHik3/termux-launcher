package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.dock.DockStyle;
import com.termux.app.page.PageKind;
import com.termux.app.wall.PageRef;

import org.junit.Test;

public class HomeKeyboardCoverTest {

    @Test
    public void onlyHomeStandsStill() {
        assertFalse(HomeKeyboardCover.liftsRows(PageKind.HOME));
        for (PageKind page : PageKind.values()) {
            if (page != PageKind.HOME) assertTrue(page.name(), HomeKeyboardCover.liftsRows(page));
        }
    }

    @Test
    public void anAlwaysOnHomeKeepsRidingTheKeyboard() {
        assertTrue(HomeKeyboardCover.liftsRows(PageKind.HOME, true));
        assertFalse(HomeKeyboardCover.liftsRows(PageKind.HOME, false));
        for (PageKind page : PageKind.values()) {
            if (page != PageKind.HOME) {
                assertTrue(page.name(), HomeKeyboardCover.liftsRows(page, true));
                assertTrue(page.name(), HomeKeyboardCover.liftsRows(page, false));
            }
        }
    }

    @Test
    public void aLiftingSideIsNeverDropped() {
        assertEquals(0f, HomeKeyboardCover.imeStandPx(true, 300, 40, 10f), 0f);
    }

    @Test
    public void theRailEndsAboveAKeyboardThatLiftsAndUnderOneThatCovers() {
        assertEquals(700, HomeKeyboardCover.sideRailKeyboardPx(true, 700));
        assertEquals(0, HomeKeyboardCover.sideRailKeyboardPx(false, 700));
        assertEquals(0, HomeKeyboardCover.sideRailKeyboardPx(true, -3));
    }

    @Test
    public void imeStandIsEverythingThatRaisesTheContainer() {
        assertEquals(350f, HomeKeyboardCover.imeStandPx(false, 300, 40, 10f), 0f);
        assertEquals(0f, HomeKeyboardCover.imeStandPx(false, 0, 0, 0f), 0f);
        assertEquals(0f, HomeKeyboardCover.imeStandPx(false, 0, 0, -20f), 0f);
    }
}
