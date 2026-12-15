package com.termux.app.leader;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Which strokes reach the launcher while an app window (the Display, a Linux window) has the keys. */
public class AppWindowStrokesTest {

    @Test public void aLeaderStrokeIsOfferedOverAnAppWindowAndElsewhere() {
        assertTrue(AppWindowStrokes.offeredToLauncher(true, true, false));
        assertTrue(AppWindowStrokes.offeredToLauncher(true, false, false));
    }

    @Test public void aStrokeTheUserBoundIsTheLaunchersOverAnAppWindow() {
        assertTrue(AppWindowStrokes.offeredToLauncher(false, true, true));
    }

    @Test public void aDefaultOrUnboundStrokeGoesToTheApp() {
        assertFalse(AppWindowStrokes.offeredToLauncher(false, true, false));
    }

    @Test public void awayFromAnAppWindowOnlyTheLeaderAsks() {
        // The terminal and the fields keep their own handling of the user's other bindings.
        assertFalse(AppWindowStrokes.offeredToLauncher(false, false, true));
    }
}
