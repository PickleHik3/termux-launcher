package com.termux.app.controlbar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** When the launcher's keyboard goes down under Trmx (pong, 11-28). */
public class TrmxKeyboardRestTest {

    @Test
    public void theDrawersScrollPutsTheKeyboardDownOnlyUnderTheBar() {
        assertTrue(TrmxKeyboardRest.downOnDrawerScroll(true, true));
        assertFalse("v1 keeps it as it was", TrmxKeyboardRest.downOnDrawerScroll(false, true));
        assertFalse("already down", TrmxKeyboardRest.downOnDrawerScroll(true, false));
    }

    @Test
    public void homeCommittedPutsTheKeyboardDownUnlessItAsksForIt() {
        assertTrue("Home committed from a Workspace", TrmxKeyboardRest.downOnHomeCommitted(false, true, true, false));
        assertFalse("Home asks for it (always on, or the page left with it up)",
            TrmxKeyboardRest.downOnHomeCommitted(false, true, true, true));
        assertFalse("already down", TrmxKeyboardRest.downOnHomeCommitted(false, true, false, false));
        assertFalse("Home again: nothing arrived", TrmxKeyboardRest.downOnHomeCommitted(true, true, true, false));
        assertFalse("a Workspace committed keeps it", TrmxKeyboardRest.downOnHomeCommitted(true, false, true, false));
    }
}
