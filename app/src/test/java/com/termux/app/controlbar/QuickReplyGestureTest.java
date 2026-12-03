package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The quick reply's thresholds: the bar's slide up and the card's swipes. */
public class QuickReplyGestureTest {

    private static final float D = 2.75f; // pong

    @Test
    public void aSlideUpOpensOnlyPastItsTravelAndMostlyUp() {
        float open = QuickReplyGesture.OPEN_DP * D;
        assertFalse(QuickReplyGesture.opens(0f, -(open - 1f), D));
        assertTrue(QuickReplyGesture.opens(0f, -open, D));
        assertTrue(QuickReplyGesture.opens(open * 0.5f, -open, D));
        // Diagonal past 45 degrees is the marks' slide, not the reply.
        assertFalse(QuickReplyGesture.opens(open * 1.2f, -open, D));
        // Down never opens.
        assertFalse(QuickReplyGesture.opens(0f, open * 2f, D));
    }

    @Test
    public void aSlideStartsOnlyOnAnIconShowingADot() {
        java.util.Set<String> dotted = java.util.Collections.singleton("chat.pkg");
        assertTrue(QuickReplyGesture.startsOn("chat.pkg", dotted));
        assertFalse(QuickReplyGesture.startsOn("cam.pkg", dotted));
        assertFalse(QuickReplyGesture.startsOn(null, dotted));
        assertFalse(QuickReplyGesture.startsOn("chat.pkg", java.util.Collections.<String>emptySet()));
    }

    @Test
    public void sidewaysStepsConversationsAndDownCloses() {
        float least = QuickReplyGesture.SWIPE_DP * D;
        assertEquals(QuickReplyGesture.Swipe.NEXT, QuickReplyGesture.swipe(-least, 0f, D));
        assertEquals(QuickReplyGesture.Swipe.PREVIOUS, QuickReplyGesture.swipe(least, 10f, D));
        assertEquals(QuickReplyGesture.Swipe.CLOSE, QuickReplyGesture.swipe(10f, least, D));
        assertEquals(QuickReplyGesture.Swipe.NONE, QuickReplyGesture.swipe(least - 1f, 0f, D));
        // Up on the card is nothing: it is already open.
        assertEquals(QuickReplyGesture.Swipe.NONE, QuickReplyGesture.swipe(0f, -least * 2f, D));
    }

    @Test
    public void theOpeningTravelSitsBetweenATapAndACardSwipe() {
        assertTrue(QuickReplyGesture.OPEN_DP < QuickReplyGesture.SWIPE_DP);
        assertTrue(QuickReplyGesture.OPEN_DP > ThumbGesture.TAP_SLOP_DP);
    }
}
