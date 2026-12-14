package com.termux.app.x11;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The keyboard stays as it was across a focus change to and from a Display window. */
public class DisplayKeyboardCarryTest {

    @Test public void anUpKeyboardBecomesThePhonesOnTheDisplay() {
        assertTrue(DisplayKeyboardCarry.phoneTakesOver(true, true));
    }

    @Test public void aDownKeyboardStaysDownOnTheDisplay() {
        assertFalse(DisplayKeyboardCarry.phoneTakesOver(false, true));
    }

    @Test public void theLaunchersKeyboardStaysWhenTheDisplayTypesWithIt() {
        assertFalse(DisplayKeyboardCarry.phoneTakesOver(true, false));
    }

    @Test public void thePhonesKeyboardBecomesTheLaunchersOnTheNextWindow() {
        assertTrue(DisplayKeyboardCarry.launcherTakesOver(true, true, true));
    }

    @Test public void nothingComesUpWhenThePhonesKeyboardWasDown() {
        assertFalse(DisplayKeyboardCarry.launcherTakesOver(false, true, true));
    }

    @Test public void goingHomeCarriesNothing() {
        assertFalse(DisplayKeyboardCarry.launcherTakesOver(true, false, true));
    }

    @Test public void aWindowTypingWithThePhonesKeyboardKeepsIt() {
        assertFalse(DisplayKeyboardCarry.launcherTakesOver(true, true, false));
    }
}
