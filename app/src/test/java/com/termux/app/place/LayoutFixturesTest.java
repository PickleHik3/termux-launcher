package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.wall.PageRef;

import org.junit.Test;

/** The layout fixtures are the five layouts they say they are, so a parity over them means it. */
public class LayoutFixturesTest {

    @Test
    public void pongStandsDockRowsUnderItsKeyboardAndTl16None() {
        assertTrue(LayoutFixtures.PONG.settle(PageRef.TERMINAL, true, false).bandsUnderKeyboard);
        assertFalse(LayoutFixtures.TL16.settle(PageRef.TERMINAL, true, false).bandsUnderKeyboard);
    }

    @Test
    public void theFloatingKeyboardIsLaidOutInItsOwnFrame() {
        assertEquals(0, LayoutFixtures.FLOATING_KEYBOARD.keyboardLaidOutPx());
        assertEquals(LayoutFixtures.KEYBOARD_PX, LayoutFixtures.PONG.keyboardLaidOutPx());
    }

    @Test
    public void theSplitPaneStandsTheFlushDown() {
        assertTrue(LayoutFixtures.PONG.pass(PageRef.TERMINAL, false, false).flushAllowed);
        assertFalse(LayoutFixtures.SPLIT_PANE.pass(PageRef.TERMINAL, false, false).flushAllowed);
    }

}
