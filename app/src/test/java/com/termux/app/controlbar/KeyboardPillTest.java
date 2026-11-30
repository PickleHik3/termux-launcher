package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The keyboard pill and kept down (spec "The tiling wall", The keyboard): a swipe down on the pill
 * hides the keyboard and keeps it down, so taps on a terminal no longer raise it; a swipe up shows
 * it and ends kept down. Only the person's own drag starts it.
 */
public class KeyboardPillTest {

    private static final float D = 2f;

    @Test
    public void aSwipeThatTravelsFarEnoughOpensOrCloses() {
        assertEquals(KeyboardPill.Swipe.DOWN, KeyboardPill.release(40f * D, 0f, D));
        assertEquals(KeyboardPill.Swipe.UP, KeyboardPill.release(-40f * D, 0f, D));
        assertEquals(KeyboardPill.Swipe.NONE, KeyboardPill.release(10f * D, 0f, D));
    }

    @Test
    public void aShortFlickCountsAndAFlickBackCancels() {
        assertEquals(KeyboardPill.Swipe.DOWN, KeyboardPill.release(12f * D, 900f * D, D));
        assertEquals(KeyboardPill.Swipe.UP, KeyboardPill.release(-12f * D, -900f * D, D));
        assertEquals(KeyboardPill.Swipe.NONE, KeyboardPill.release(40f * D, -900f * D, D));
    }

    @Test
    public void draggingItDownKeepsItDownAndTapsNoLongerRaiseIt() {
        KeyboardPill pill = new KeyboardPill();
        assertTrue(pill.tapRaises());
        pill.swiped(KeyboardPill.Swipe.DOWN);
        assertTrue(pill.keptDown());
        assertFalse(pill.tapRaises());
    }

    @Test
    public void aSwipeUpEndsKeptDown() {
        KeyboardPill pill = new KeyboardPill();
        pill.swiped(KeyboardPill.Swipe.DOWN);
        pill.swiped(KeyboardPill.Swipe.UP);
        assertFalse(pill.keptDown());
        assertTrue(pill.tapRaises());
    }

    @Test
    public void aSwipeThatCountsForNothingChangesNothing() {
        KeyboardPill pill = new KeyboardPill();
        pill.swiped(KeyboardPill.Swipe.DOWN);
        pill.swiped(KeyboardPill.Swipe.NONE);
        assertTrue(pill.keptDown());
    }

    @Test
    public void aRestartStartsWithTheKeyboardFree() {
        // Kept down is held in memory only: a new launcher starts without it.
        assertFalse(new KeyboardPill().keptDown());
    }
}
