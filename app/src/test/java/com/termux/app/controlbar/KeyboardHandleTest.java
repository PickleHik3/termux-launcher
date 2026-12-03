package com.termux.app.controlbar;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The keyboard handle and kept down (spec "The tiling wall", The keyboard): a swipe down on the handle
 * hides the keyboard and keeps it down, so taps on a terminal no longer raise it; a swipe up shows
 * it and ends kept down. Only the person's own drag starts it.
 */
public class KeyboardHandleTest {

    private static final float D = 2f;

    @Test
    public void aSwipeThatTravelsFarEnoughOpensOrCloses() {
        assertEquals(KeyboardHandle.Swipe.DOWN, KeyboardHandle.release(40f * D, 0f, D));
        assertEquals(KeyboardHandle.Swipe.UP, KeyboardHandle.release(-40f * D, 0f, D));
        assertEquals(KeyboardHandle.Swipe.NONE, KeyboardHandle.release(10f * D, 0f, D));
    }

    @Test
    public void aShortFlickCountsAndAFlickBackCancels() {
        assertEquals(KeyboardHandle.Swipe.DOWN, KeyboardHandle.release(12f * D, 900f * D, D));
        assertEquals(KeyboardHandle.Swipe.UP, KeyboardHandle.release(-12f * D, -900f * D, D));
        assertEquals(KeyboardHandle.Swipe.NONE, KeyboardHandle.release(40f * D, -900f * D, D));
    }

    @Test
    public void draggingItDownKeepsItDownAndTapsNoLongerRaiseIt() {
        KeyboardHandle handle = new KeyboardHandle();
        assertTrue(handle.tapRaises());
        handle.swiped(KeyboardHandle.Swipe.DOWN);
        assertTrue(handle.keptDown());
        assertFalse(handle.tapRaises());
    }

    @Test
    public void aSwipeUpEndsKeptDown() {
        KeyboardHandle handle = new KeyboardHandle();
        handle.swiped(KeyboardHandle.Swipe.DOWN);
        handle.swiped(KeyboardHandle.Swipe.UP);
        assertFalse(handle.keptDown());
        assertTrue(handle.tapRaises());
    }

    @Test
    public void aSwipeThatCountsForNothingChangesNothing() {
        KeyboardHandle handle = new KeyboardHandle();
        handle.swiped(KeyboardHandle.Swipe.DOWN);
        handle.swiped(KeyboardHandle.Swipe.NONE);
        assertTrue(handle.keptDown());
    }

    @Test
    public void aRestartStartsWithTheKeyboardFree() {
        // Kept down is held in memory only: a new launcher starts without it.
        assertFalse(new KeyboardHandle().keptDown());
    }
    @Test
    public void aTurnedOffKeyboardStillGetsItsPeekCard() {
        assertTrue(KeyboardHandle.applies(true, true, false, false));
        assertFalse(KeyboardHandle.applies(true, true, true, false));
        assertFalse(KeyboardHandle.applies(true, true, false, true));
        assertFalse(KeyboardHandle.applies(false, true, false, false));
    }

    @Test
    public void thePopupOffersCloseAndTheOtherStyleOnly() {
        assertArrayEquals(new KeyboardHandle.Action[] {KeyboardHandle.Action.CLOSE, KeyboardHandle.Action.FLOATING},
            KeyboardHandle.popupActions(false, false));
        assertArrayEquals(new KeyboardHandle.Action[] {KeyboardHandle.Action.CLOSE, KeyboardHandle.Action.DOCKED},
            KeyboardHandle.popupActions(true, false));
    }

    @Test
    public void withTheDrawerOpenOnTheKeyboardThePopupOffersOnlyClose() {
        assertArrayEquals(new KeyboardHandle.Action[] {KeyboardHandle.Action.CLOSE},
            KeyboardHandle.popupActions(false, true));
        assertArrayEquals(new KeyboardHandle.Action[] {KeyboardHandle.Action.CLOSE},
            KeyboardHandle.popupActions(true, true));
    }

    @Test
    public void aTapOnThePeekCardShowsAndOnTheHandleHides() {
        assertEquals(KeyboardHandle.Swipe.UP, KeyboardHandle.tap(true));
        assertEquals(KeyboardHandle.Swipe.DOWN, KeyboardHandle.tap(false));
    }

    @Test
    public void onlyATouchStartingOnTheHandleBandBelongsToIt() {
        int band = (int) (KeyboardHandle.BAND_DP * D);
        int width = 400 * (int) D;
        assertTrue("centre of the band", KeyboardHandle.onHandle(width / 2f, band / 2f, width, band, D));
        assertFalse("on the top row's keys, below the band",
            KeyboardHandle.onHandle(width / 2f, band + 1f, width, band, D));
        assertFalse("in the band, far from the handle: a corner of the glass",
            KeyboardHandle.onHandle(4f, band / 2f, width, band, D));
        assertFalse("above the keyboard", KeyboardHandle.onHandle(width / 2f, -1f, width, band, D));
    }

    @Test
    public void theBandReusesATallerTopRimAndElseAddsItsOwnRoom() {
        assertEquals(32, KeyboardHandle.keyboardTopPaddingPx(12, 32));
        assertEquals(40, KeyboardHandle.keyboardTopPaddingPx(40, 32));
        assertEquals(32, KeyboardHandle.keyboardTopPaddingPx(0, 32));
    }

    @Test
    public void thePeekCardStandsAboveTheHomeGestureAndOnTheNavigation() {
        assertEquals("buttons: on the navigation", 96, KeyboardHandle.peekBottomPx(96, 0));
        assertEquals("gestures: above the mandatory inset", 60, KeyboardHandle.peekBottomPx(40, 60));
        assertEquals(60 + 32, KeyboardHandle.peekTopPx(40, 60, 32));
    }

    @Test
    public void thePeekCardRidesOnTheKeyboardsTopOnceItPassesTheCard() {
        int top = 100;
        assertEquals("no keyboard drawn", 0f, KeyboardHandle.peekRideTyPx(-1f, top), 0f);
        assertEquals("keyboard still below the card", 0f, KeyboardHandle.peekRideTyPx(60f, top), 0f);
        assertEquals("keyboard's top 150 px up: the card's top on it", -50f,
            KeyboardHandle.peekRideTyPx(150f, top), 0f);
    }

    @Test
    public void thePeekCardShowsWhileTheKeyboardIsDownOrMovingAndOnlyWhereTheHandleStands() {
        assertTrue("down", KeyboardHandle.peekShown(true, false, 600f));
        assertTrue("rising: up but still below its rest", KeyboardHandle.peekShown(true, true, 200f));
        assertFalse("up at rest: the keyboard's own band", KeyboardHandle.peekShown(true, true, 0f));
        assertFalse("Home: no handle", KeyboardHandle.peekShown(false, false, 600f));
    }
}
