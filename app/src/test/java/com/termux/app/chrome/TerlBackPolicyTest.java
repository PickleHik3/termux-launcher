package com.termux.app.chrome;

import static com.termux.app.chrome.TerlBackPolicy.Surface.*;
import static org.junit.Assert.*;

import org.junit.Test;

import java.util.EnumSet;

public class TerlBackPolicyTest {

    @Test public void nothingOpenHasNoTopmostAndBackIsSpentUnderTerl() {
        assertNull(TerlBackPolicy.topmost(EnumSet.noneOf(TerlBackPolicy.Surface.class)));
        assertTrue(TerlBackPolicy.spendsBackWhenNothingOpen(true));
        assertFalse(TerlBackPolicy.spendsBackWhenNothingOpen(false));
    }

    @Test public void aSingleOpenSurfaceIsTheTopmost() {
        for (TerlBackPolicy.Surface s : TerlBackPolicy.Surface.values())
            assertEquals(s, TerlBackPolicy.topmost(EnumSet.of(s)));
    }

    @Test public void everyCombinationClosesTheHighestOne() {
        TerlBackPolicy.Surface[] all = TerlBackPolicy.Surface.values();
        for (int mask = 1; mask < (1 << all.length); mask++) {
            EnumSet<TerlBackPolicy.Surface> open = EnumSet.noneOf(TerlBackPolicy.Surface.class);
            for (int i = 0; i < all.length; i++) if ((mask & (1 << i)) != 0) open.add(all[i]);
            TerlBackPolicy.Surface expected = null;
            for (TerlBackPolicy.Surface s : TerlBackPolicy.ORDER) if (open.contains(s)) { expected = s; break; }
            assertEquals(expected, TerlBackPolicy.topmost(open));
        }
    }

    @Test public void specificOrders() {
        assertEquals(SEARCH, TerlBackPolicy.topmost(EnumSet.of(SEARCH, OVERVIEW, FULL_SCREEN)));
        // The hint card stands over everything, the search included.
        assertEquals(HINT_CARD, TerlBackPolicy.topmost(EnumSet.of(SEARCH, HINT_CARD, NAVIGATION_MODE)));
        assertEquals(SHEET, TerlBackPolicy.topmost(EnumSet.of(SHEET, OVERVIEW)));
        assertEquals(OVERVIEW, TerlBackPolicy.topmost(EnumSet.of(OVERVIEW, FULL_SCREEN)));
        assertEquals(NAVIGATION_MODE, TerlBackPolicy.topmost(EnumSet.of(FULL_SCREEN, NAVIGATION_MODE)));
    }

    // The developer's order (2026-12-02): the keyboard, then search, then the open sheet, then the page.

    @Test public void theKeyboardGoesBeforeASheetUnderIt() {
        assertEquals(KEYBOARD, TerlBackPolicy.topmost(EnumSet.of(KEYBOARD, DRAWER_SHEET, PAGE)));
        assertEquals(KEYBOARD, TerlBackPolicy.topmost(EnumSet.of(KEYBOARD, SHEET)));
        // Its next press reaches the sheet, alone.
        assertEquals(DRAWER_SHEET, TerlBackPolicy.topmost(EnumSet.of(DRAWER_SHEET, PAGE)));
    }

    @Test public void theKeyboardGoesBeforeTheSearchItTypesInto() {
        assertEquals(KEYBOARD, TerlBackPolicy.topmost(EnumSet.of(KEYBOARD, SEARCH)));
        assertEquals(SEARCH, TerlBackPolicy.topmost(EnumSet.of(SEARCH)));
    }

    @Test public void thePaletteOverTheDrawerGoesFirst() {
        assertEquals(SEARCH, TerlBackPolicy.topmost(EnumSet.of(SEARCH, DRAWER_SHEET)));
    }

    @Test public void aPopupOverTheDockWithTheKeyboardUpGoesAfterTheKeyboard() {
        assertEquals(KEYBOARD, TerlBackPolicy.topmost(EnumSet.of(POPUP, KEYBOARD)));
        assertEquals(POPUP, TerlBackPolicy.topmost(EnumSet.of(POPUP, PAGE)));
        // A popup opened from the palette or the drawer closes before them.
        assertEquals(POPUP, TerlBackPolicy.topmost(EnumSet.of(POPUP, SEARCH, DRAWER_SHEET)));
    }

    @Test public void editModeWithTheKeyboardUpPutsTheKeyboardDownFirst() {
        assertEquals(KEYBOARD, TerlBackPolicy.topmost(EnumSet.of(KEYBOARD, EDIT_MODE)));
        assertEquals(EDIT_MODE, TerlBackPolicy.topmost(EnumSet.of(EDIT_MODE, PAGE)));
    }

    @Test public void navigationModeAndFullScreenGoBeforeTheWindowsOwnBack() {
        assertEquals(KEYBOARD, TerlBackPolicy.topmost(EnumSet.of(KEYBOARD, NAVIGATION_MODE, PAGE)));
        assertEquals(NAVIGATION_MODE, TerlBackPolicy.topmost(EnumSet.of(NAVIGATION_MODE, PAGE)));
        assertEquals(FULL_SCREEN, TerlBackPolicy.topmost(EnumSet.of(FULL_SCREEN, PAGE)));
    }

    @Test public void theKeyboardIsFirstAndTheWindowLast() {
        assertEquals(KEYBOARD, TerlBackPolicy.ORDER[0]);
        assertEquals(PAGE, TerlBackPolicy.ORDER[TerlBackPolicy.ORDER.length - 1]);
    }

    @Test public void backPutsTheKeyboardDownWheneverItIsUpUnderTerl() {
        // A terminal, a Linux window or the Display in front.
        assertTrue(TerlBackPolicy.keyboardTakesBack(true, true, false, false));
        assertTrue(TerlBackPolicy.keyboardTakesBack(true, true, false, true));
        // Home.
        assertTrue(TerlBackPolicy.keyboardTakesBack(true, true, true, false));
    }

    @Test public void homesAlwaysOnKeyboardStaysUp() {
        assertFalse(TerlBackPolicy.keyboardTakesBack(true, true, true, true));
    }

    @Test public void aKeyboardThatIsDownTakesNothing() {
        assertFalse(TerlBackPolicy.keyboardTakesBack(true, false, false, false));
        assertFalse(TerlBackPolicy.keyboardTakesBack(true, false, true, false));
    }

    @Test public void withTerlOffV1sRuleStands() {
        assertFalse(TerlBackPolicy.keyboardTakesBack(false, true, false, false));
        assertFalse(TerlBackPolicy.keyboardTakesBack(false, true, true, false));
    }
}
