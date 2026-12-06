package com.termux.app.tiling;

import android.view.KeyEvent;

/**
 * Enter on a Workspace that holds no windows opens the first terminal there. The press decides;
 * its repeats and its release are swallowed after it, so nothing else sees half a key. Pure:
 * the caller gathers the values and opens the terminal when {@link #onKey} answers
 * {@link Step#OPEN}.
 */
public final class EmptyWorkspaceEnter {

    public enum Step { PASS, OPEN, SWALLOW }

    /** The key code of the press that opened a terminal and is still down, else 0. */
    private int mTaken;
    /** The device of that press. */
    private int mTakenDevice;

    /** Whether a repeat or the release of the claimed press is this one (a fresh press never is). */
    public boolean owns(int deviceId, int action, int keyCode, int repeatCount) {
        return mTaken != 0 && mTaken == keyCode && mTakenDevice == deviceId
            && (action == KeyEvent.ACTION_UP
            || (action == KeyEvent.ACTION_DOWN && repeatCount > 0));
    }

    /**
     * @param terl         the Terl desktop is on
     * @param emptyWorkspaceInFront the place in front is a Workspace with no windows
     * @param layerOpen    an overlay, sheet, drawer or palette is open
     * @param textFocus    focus is in a text field
     */
    public Step onKey(int deviceId, int action, int keyCode, int repeatCount, int metaState, boolean terl,
                      boolean emptyWorkspaceInFront, boolean layerOpen, boolean textFocus) {
        if (keyCode != KeyEvent.KEYCODE_ENTER && keyCode != KeyEvent.KEYCODE_NUMPAD_ENTER)
            return Step.PASS;
        if (action == KeyEvent.ACTION_UP || (action == KeyEvent.ACTION_DOWN && repeatCount > 0)) {
            if (mTaken != keyCode || mTakenDevice != deviceId) return Step.PASS;
            if (action == KeyEvent.ACTION_UP) mTaken = 0;
            return Step.SWALLOW;
        }
        if (action != KeyEvent.ACTION_DOWN) return Step.PASS;
        // A fresh press of the claimed key on the claimed device: its release was lost.
        if (mTaken == keyCode && mTakenDevice == deviceId) mTaken = 0;
        int blocking = KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON | KeyEvent.META_META_ON
            | KeyEvent.META_SHIFT_ON;
        if (!terl || !emptyWorkspaceInFront || layerOpen || textFocus
            || (metaState & blocking) != 0) return Step.PASS;
        mTaken = keyCode;
        mTakenDevice = deviceId;
        return Step.OPEN;
    }
}
