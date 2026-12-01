package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.terminal.inappkeyboard.TypingClaim;
import com.termux.app.tiling.WindowKind;
import com.termux.app.x11.DisplayKeyboardRoute.Target;

import org.junit.Test;

/** The Display is the typing target on the wall's page and on Terl's window alike. */
public class DisplayTypingTargetTest {

    @Test
    public void theWallsDisplayPageIsTheTarget() {
        assertTrue(DisplayTypingTarget.inFront(true, null));
    }

    @Test
    public void terlsDisplayWindowInFrontIsTheTarget() {
        assertTrue(DisplayTypingTarget.inFront(false, WindowKind.DISPLAY));
    }

    @Test
    public void aTerminalOrNoWindowInFrontIsNot() {
        assertFalse(DisplayTypingTarget.inFront(false, WindowKind.SHELL));
        assertFalse(DisplayTypingTarget.inFront(false, null));
    }

    /** Item 2: with "Use Android keyboard" on, Terl's Display takes the phone's keyboard. */
    @Test
    public void theRouteAimsAtThePhonesKeyboardOverTerlsDisplay() {
        boolean front = DisplayTypingTarget.inFront(false, WindowKind.DISPLAY);
        assertEquals(Target.SYSTEM_IME, DisplayKeyboardRoute.decide(true, front, true, true));
        // Focus moving to a terminal window beside it moves the target with it.
        boolean shellFront = DisplayTypingTarget.inFront(false, WindowKind.SHELL);
        assertEquals(Target.BUILT_IN, DisplayKeyboardRoute.decide(true, shellFront, true, true));
    }

    /** Items 1 and 5: the in-app keyboard types into the Display over Terl's window. */
    @Test
    public void theTypingClaimGivesTheDisplayOverTerlsDisplayWindow() {
        boolean typing = DisplayTypingTarget.inFront(false, WindowKind.DISPLAY);
        assertEquals(TypingClaim.Owner.DISPLAY,
            TypingClaim.owner(false, false, false, false, false, typing, false));
        boolean shell = DisplayTypingTarget.inFront(false, WindowKind.SHELL);
        assertEquals(TypingClaim.Owner.NONE,
            TypingClaim.owner(false, false, false, false, false, shell, false));
    }
}
