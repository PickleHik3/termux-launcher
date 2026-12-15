package com.termux.app.terminal.inappkeyboard;

import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.Nullable;

/**
 * The window's system-IME attributes as the in-app keyboard sets them: the soft-input mode and
 * the flag that keeps the IME off the window. Every write of either goes to the window manager
 * and relayouts the whole window on the next traversal, even when it writes the value already
 * set, so each is written only when it differs. Every keyboard show and every return to the
 * launcher asks for the suppressed window again.
 */
final class SystemImeWindowMode {

    private static final int STATE_AND_ADJUST = WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE
        | WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST;

    private SystemImeWindowMode() {
    }

    /** The in-app keyboard types: the IME stays hidden and the window is never resized for it. */
    static int suppressed(int mode) {
        return with(mode, WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN,
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
    }

    /** The place on screen holds the IME: its state is left alone, and nothing is resized for it. */
    static int releasedToPlace(int mode) {
        return with(mode, WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED,
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
    }

    /** A launcher text field types with the IME: the window is resized for it. */
    static int externalInput(int mode) {
        return with(mode, WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED,
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private static int with(int mode, int state, int adjust) {
        return (mode & ~STATE_AND_ADJUST) | state | adjust;
    }

    /** Whether flags {@code flags} need a write to hold the IME off the window or let it in. */
    static boolean altFocusableNeedsWrite(int flags, boolean keepImeOff) {
        boolean set = (flags & WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM) != 0;
        return set != keepImeOff;
    }

    /** Sets the soft-input mode {@code target} of {@code window}'s current one, if it differs. */
    static void applyMode(@Nullable Window window, int target) {
        if (window == null) return;
        if (window.getAttributes().softInputMode != target) window.setSoftInputMode(target);
    }

    /** Holds the IME off {@code window} or lets it in, if the flag says otherwise now. */
    static void applyAltFocusable(@Nullable Window window, boolean keepImeOff) {
        if (window == null || !altFocusableNeedsWrite(window.getAttributes().flags, keepImeOff))
            return;
        if (keepImeOff) {
            window.setFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        }
    }
}
