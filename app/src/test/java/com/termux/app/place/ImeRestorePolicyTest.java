package com.termux.app.place;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ImeRestorePolicyTest {

    @Test public void restoredKeyboardWithNoHoldIsHidden() {
        assertTrue(ImeRestorePolicy.shouldHide(true, true, SystemImeRide.NONE, false));
    }

    @Test public void aRequestedOrOwnedKeyboardStays() {
        assertFalse(ImeRestorePolicy.shouldHide(true, true, SystemImeRide.WAITING, false));
        assertFalse(ImeRestorePolicy.shouldHide(true, true, SystemImeRide.OWNED, false));
    }

    @Test public void aFieldFocusedSinceTheReturnKeepsItsKeyboard() {
        assertFalse(ImeRestorePolicy.shouldHide(true, true, SystemImeRide.NONE, true));
    }

    @Test public void nothingToHideWhenUnarmedOrHidden() {
        assertFalse(ImeRestorePolicy.shouldHide(false, true, SystemImeRide.NONE, false));
        assertFalse(ImeRestorePolicy.shouldHide(true, false, SystemImeRide.NONE, false));
    }

    @Test public void searchsPaletteOrASheetFieldLowersItsKeyboardOnLeave() {
        assertTrue(ImeRestorePolicy.lowersOnLeave(true, false));
        assertTrue(ImeRestorePolicy.lowersOnLeave(false, true));
        assertFalse(ImeRestorePolicy.lowersOnLeave(false, false));
    }

    /**
     * Round 15: Search raised the keyboard, Home put it away, and the terminal's resume showed it
     * again. A keyboard the leave lowered, or none at all, is not shown on return.
     */
    @Test public void theTerminalShowsItsKeyboardOnReturnOnlyWhenTheUserLeftTypingInIt() {
        assertTrue(ImeRestorePolicy.showsOnReturn(true, false));
        assertFalse(ImeRestorePolicy.showsOnReturn(true,
            ImeRestorePolicy.lowersOnLeave(true, false)));
        assertFalse(ImeRestorePolicy.showsOnReturn(false, false));
    }
}
