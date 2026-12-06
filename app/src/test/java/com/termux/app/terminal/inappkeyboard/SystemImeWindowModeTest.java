package com.termux.app.terminal.inappkeyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.view.WindowManager;

import org.junit.Test;

/**
 * The window's IME attributes are written only when they differ: a window already in the mode a
 * call asks for is not relayouted, and a real hand-over still writes.
 */
public class SystemImeWindowModeTest {

    private static final int FORWARD = WindowManager.LayoutParams.SOFT_INPUT_IS_FORWARD_NAVIGATION;

    @Test
    public void suppressingASuppressedWindowAsksForNoWrite() {
        int once = SystemImeWindowMode.suppressed(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        assertEquals(once, SystemImeWindowMode.suppressed(once));
        assertFalse(SystemImeWindowMode.altFocusableNeedsWrite(
            WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM, true));
    }

    @Test
    public void handingTheImeToThePlaceAndBackStillWrites() {
        int suppressed = SystemImeWindowMode.suppressed(0);
        int released = SystemImeWindowMode.releasedToPlace(suppressed);
        assertNotEquals(suppressed, released);
        assertNotEquals(released, SystemImeWindowMode.suppressed(released));
        assertTrue(SystemImeWindowMode.altFocusableNeedsWrite(0, true));
        assertTrue(SystemImeWindowMode.altFocusableNeedsWrite(
            WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM, false));
        assertFalse(SystemImeWindowMode.altFocusableNeedsWrite(0, false));
    }

    @Test
    public void anExternalFieldResizesTheWindowAndLeavesTheStateAlone() {
        int mode = SystemImeWindowMode.externalInput(SystemImeWindowMode.suppressed(0));
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            mode & WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST);
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED,
            mode & WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE);
        assertNotEquals(mode, SystemImeWindowMode.suppressed(mode));
    }

    @Test
    public void bitsOutsideStateAndAdjustAreKept() {
        assertEquals(FORWARD, SystemImeWindowMode.suppressed(FORWARD) & FORWARD);
        assertEquals(FORWARD, SystemImeWindowMode.releasedToPlace(FORWARD) & FORWARD);
        assertEquals(FORWARD, SystemImeWindowMode.externalInput(FORWARD) & FORWARD);
    }
}
