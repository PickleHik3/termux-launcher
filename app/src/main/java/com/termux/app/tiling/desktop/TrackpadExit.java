package com.termux.app.tiling.desktop;

/**
 * Esc twice leaves Workspace Trackpad mode: a single Esc always goes to the app (terminals and
 * apps need it); a second within {@link #WINDOW_MS} of the first, with the cursor idle (no finger
 * on it), is the mode's and turns it off.
 */
public final class TrackpadExit {

    static final long WINDOW_MS = 400L;
    private static final long NEVER = Long.MIN_VALUE / 2;

    private long mLastEsc = NEVER;

    /** An Esc press at {@code now}; true when it is the second of a pair and the mode takes it. */
    boolean esc(long now, boolean cursorIdle) {
        if (cursorIdle && now - mLastEsc <= WINDOW_MS) {
            mLastEsc = NEVER;
            return true;
        }
        mLastEsc = cursorIdle ? now : NEVER;
        return false;
    }

    /** Any other key between the two breaks the pair. */
    void otherKey() {
        mLastEsc = NEVER;
    }
}
