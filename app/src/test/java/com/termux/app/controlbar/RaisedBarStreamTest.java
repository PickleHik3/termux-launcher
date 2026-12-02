package com.termux.app.controlbar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.MotionEvent;

import org.junit.Test;

/** A stream that starts on the raised bar stays the bar's until its lift, whatever the move does. */
public class RaisedBarStreamTest {

    @Test public void aDownOnTheBarClaimsItsMovesAndLiftThenReleases() {
        RaisedBarStream stream = new RaisedBarStream();
        assertTrue(stream.claims(MotionEvent.ACTION_DOWN, true));
        assertTrue(stream.claims(MotionEvent.ACTION_MOVE, false));
        assertTrue(stream.claims(MotionEvent.ACTION_UP, false));
        assertFalse(stream.claims(MotionEvent.ACTION_MOVE, false));
    }

    @Test public void aDownOffTheBarClaimsNothingAndACancelEndsAClaim() {
        RaisedBarStream stream = new RaisedBarStream();
        assertFalse(stream.claims(MotionEvent.ACTION_DOWN, false));
        assertFalse(stream.claims(MotionEvent.ACTION_MOVE, false));
        stream.claims(MotionEvent.ACTION_DOWN, true);
        assertTrue(stream.claims(MotionEvent.ACTION_CANCEL, false));
        assertFalse(stream.claims(MotionEvent.ACTION_MOVE, false));
    }
}
