package com.termux.app.chrome.scene;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Which touches wake a shader wallpaper: Home, the Dock, and a long press anywhere (ADR 0066). */
public class TouchWakeTest {

    private static final long HOLD = 400L;
    private static final float SLOP = 10f;

    @Test
    public void aDownOnHomeOrTheDockWakesAtOnce() {
        TouchWake touch = new TouchWake(HOLD, SLOP);
        assertTrue(touch.down(0f, 0f, 0L, true, false));
        touch.up();
        assertTrue(touch.down(0f, 0f, 1000L, false, true));
    }

    @Test
    public void aTapOnAWorkspaceLeavesTheSceneAtRest() {
        TouchWake touch = new TouchWake(HOLD, SLOP);
        assertFalse(touch.down(50f, 50f, 0L, false, false));
        touch.up();
        assertFalse(touch.holdDue(HOLD));
    }

    @Test
    public void aLongPressOnAWorkspaceWakesOnce() {
        TouchWake touch = new TouchWake(HOLD, SLOP);
        assertFalse(touch.down(50f, 50f, 0L, false, false));
        touch.move(54f, 53f);
        assertFalse(touch.holdDue(HOLD - 1));
        assertTrue(touch.holdDue(HOLD));
        assertFalse(touch.holdDue(HOLD + 500));
    }

    @Test
    public void aHoldTheLauncherCancelsForItsOwnCardStillWakes() {
        TouchWake touch = new TouchWake(HOLD, SLOP);
        touch.down(50f, 50f, 0L, false, false);
        assertTrue("the card took the stream at the long-press time", touch.cancel(HOLD));
        touch.down(50f, 50f, 1000L, false, false);
        assertFalse("a stream taken before the hold is no long press", touch.cancel(1000L + HOLD - 1));
    }

    @Test
    public void aDragIsNotALongPress() {
        TouchWake touch = new TouchWake(HOLD, SLOP);
        touch.down(50f, 50f, 0L, false, false);
        touch.move(50f, 70f);
        touch.move(50f, 50f);
        assertFalse(touch.holdDue(HOLD));
    }
}
