package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * The keyboard pill's rules (spec "The tiling wall", The keyboard; ADR 0048 §6), pure. A swipe on
 * the pill shows or hides the launcher keyboard, whatever the number of windows. A swipe down is
 * the person putting the keyboard away on purpose: it is then <b>kept down</b>, and taps on a
 * terminal no longer raise it, across every window, bay and Workspace, until a swipe up on the
 * pill or the launcher restarts (the state is held in memory only). The keyboard going down for any
 * other reason (the drawer scrolling, Home coming to the front) never starts it: only
 * {@link #swiped} does.
 */
public final class KeyboardPill {

    /** What a released swipe on the pill asks for. */
    public enum Swipe { UP, DOWN, NONE }

    /** How far a swipe travels to count, in dp (as the wall's keyboard swipe). */
    public static final float COMMIT_DP = 32f;
    /** How fast a shorter swipe is flicked to count, in dp per second. */
    public static final float FLING_DP_PER_SEC = 500f;

    private boolean mKeptDown;

    /**
     * The swipe a release asks for, {@code dy} px travelled (positive down) at {@code vy} px per
     * second: one that went far enough, or was flicked on the same way; a flick back cancels.
     */
    @NonNull
    public static Swipe release(float dy, float vy, float density) {
        if (dy == 0f) return Swipe.NONE;
        boolean up = dy < 0f;
        float along = up ? -vy : vy;
        float fling = FLING_DP_PER_SEC * density;
        if (along <= -fling) return Swipe.NONE;
        if (Math.abs(dy) >= COMMIT_DP * density || along >= fling) return up ? Swipe.UP : Swipe.DOWN;
        return Swipe.NONE;
    }

    /** The person swiped the pill: down keeps the keyboard down, up frees it. */
    public void swiped(@NonNull Swipe swipe) {
        if (swipe == Swipe.DOWN) mKeptDown = true;
        else if (swipe == Swipe.UP) mKeptDown = false;
    }

    public boolean keptDown() {
        return mKeptDown;
    }

    /** Whether a tap on a terminal raises the keyboard. */
    public boolean tapRaises() {
        return !mKeptDown;
    }
}
