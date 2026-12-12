package com.termux.app.chrome;

import static com.termux.app.chrome.TrmxBackPolicy.Surface.*;
import static org.junit.Assert.*;

import org.junit.Test;

import java.util.EnumSet;

public class TrmxBackPolicyTest {

    @Test public void nothingOpenHasNoTopmost() {
        assertNull(TrmxBackPolicy.topmost(EnumSet.noneOf(TrmxBackPolicy.Surface.class)));
    }

    @Test public void aSingleOpenSurfaceIsTheTopmost() {
        for (TrmxBackPolicy.Surface s : TrmxBackPolicy.Surface.values())
            assertEquals(s, TrmxBackPolicy.topmost(EnumSet.of(s)));
    }

    @Test public void everyCombinationClosesTheHighestOne() {
        TrmxBackPolicy.Surface[] all = TrmxBackPolicy.Surface.values();
        for (int mask = 1; mask < (1 << all.length); mask++) {
            EnumSet<TrmxBackPolicy.Surface> open = EnumSet.noneOf(TrmxBackPolicy.Surface.class);
            for (int i = 0; i < all.length; i++) if ((mask & (1 << i)) != 0) open.add(all[i]);
            TrmxBackPolicy.Surface expected = null;
            for (TrmxBackPolicy.Surface s : TrmxBackPolicy.ORDER) if (open.contains(s)) { expected = s; break; }
            assertEquals(expected, TrmxBackPolicy.topmost(open));
        }
    }

    @Test public void specificOrders() {
        assertEquals(SEARCH, TrmxBackPolicy.topmost(EnumSet.of(SEARCH, OVERVIEW, FULL_SCREEN)));
        // The hint card stands over everything, the search included.
        assertEquals(HINT_CARD, TrmxBackPolicy.topmost(EnumSet.of(SEARCH, HINT_CARD, NAVIGATION_MODE)));
        assertEquals(SHEET, TrmxBackPolicy.topmost(EnumSet.of(SHEET, OVERVIEW)));
        assertEquals(OVERVIEW, TrmxBackPolicy.topmost(EnumSet.of(OVERVIEW, FULL_SCREEN)));
        assertEquals(NAVIGATION_MODE, TrmxBackPolicy.topmost(EnumSet.of(FULL_SCREEN, NAVIGATION_MODE)));
    }

    // The developer's order (2026-12-02): the keyboard, then search, then the open sheet, then the page.

    @Test public void theKeyboardGoesBeforeASheetUnderIt() {
        assertEquals(KEYBOARD, TrmxBackPolicy.topmost(EnumSet.of(KEYBOARD, DRAWER_SHEET, PAGE)));
        assertEquals(KEYBOARD, TrmxBackPolicy.topmost(EnumSet.of(KEYBOARD, SHEET)));
        // Its next press reaches the sheet, alone.
        assertEquals(DRAWER_SHEET, TrmxBackPolicy.topmost(EnumSet.of(DRAWER_SHEET, PAGE)));
    }

    @Test public void theKeyboardGoesBeforeTheSearchItTypesInto() {
        assertEquals(KEYBOARD, TrmxBackPolicy.topmost(EnumSet.of(KEYBOARD, SEARCH)));
        assertEquals(SEARCH, TrmxBackPolicy.topmost(EnumSet.of(SEARCH)));
    }

    @Test public void thePaletteOverTheDrawerGoesFirst() {
        assertEquals(SEARCH, TrmxBackPolicy.topmost(EnumSet.of(SEARCH, DRAWER_SHEET)));
    }

    @Test public void aPopupOverTheDockWithTheKeyboardUpGoesAfterTheKeyboard() {
        assertEquals(KEYBOARD, TrmxBackPolicy.topmost(EnumSet.of(POPUP, KEYBOARD)));
        assertEquals(POPUP, TrmxBackPolicy.topmost(EnumSet.of(POPUP, PAGE)));
        // A popup opened from the palette or the drawer closes before them.
        assertEquals(POPUP, TrmxBackPolicy.topmost(EnumSet.of(POPUP, SEARCH, DRAWER_SHEET)));
    }

    @Test public void editModeWithTheKeyboardUpPutsTheKeyboardDownFirst() {
        assertEquals(KEYBOARD, TrmxBackPolicy.topmost(EnumSet.of(KEYBOARD, EDIT_MODE)));
        assertEquals(EDIT_MODE, TrmxBackPolicy.topmost(EnumSet.of(EDIT_MODE, PAGE)));
    }

    @Test public void navigationModeAndFullScreenGoBeforeTheWindowsOwnBack() {
        assertEquals(KEYBOARD, TrmxBackPolicy.topmost(EnumSet.of(KEYBOARD, NAVIGATION_MODE, PAGE)));
        assertEquals(NAVIGATION_MODE, TrmxBackPolicy.topmost(EnumSet.of(NAVIGATION_MODE, PAGE)));
        assertEquals(FULL_SCREEN, TrmxBackPolicy.topmost(EnumSet.of(FULL_SCREEN, PAGE)));
    }

    @Test public void theKeyboardIsFirstAndTheWindowLast() {
        assertEquals(KEYBOARD, TrmxBackPolicy.ORDER[0]);
        assertEquals(PAGE, TrmxBackPolicy.ORDER[TrmxBackPolicy.ORDER.length - 1]);
    }

    @Test public void backPutsTheKeyboardDownWheneverItIsUp() {
        // A terminal, a Linux window or the Display in front.
        assertTrue(TrmxBackPolicy.keyboardTakesBack(true, false, false));
        assertTrue(TrmxBackPolicy.keyboardTakesBack(true, false, true));
        // Home.
        assertTrue(TrmxBackPolicy.keyboardTakesBack(true, true, false));
    }

    @Test public void homesAlwaysOnKeyboardStaysUp() {
        assertFalse(TrmxBackPolicy.keyboardTakesBack(true, true, true));
    }

    @Test public void aKeyboardThatIsDownTakesNothing() {
        assertFalse(TrmxBackPolicy.keyboardTakesBack(false, false, false));
        assertFalse(TrmxBackPolicy.keyboardTakesBack(false, true, false));
    }
}
