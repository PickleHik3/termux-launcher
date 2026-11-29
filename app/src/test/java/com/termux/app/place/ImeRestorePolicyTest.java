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

    @Test public void aFocusedFieldKeepsItsKeyboard() {
        assertFalse(ImeRestorePolicy.shouldHide(true, true, SystemImeRide.NONE, true));
    }

    @Test public void nothingToHideWhenUnarmedOrHidden() {
        assertFalse(ImeRestorePolicy.shouldHide(false, true, SystemImeRide.NONE, false));
        assertFalse(ImeRestorePolicy.shouldHide(true, false, SystemImeRide.NONE, false));
    }
}
