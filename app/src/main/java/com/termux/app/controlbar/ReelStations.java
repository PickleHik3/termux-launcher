package com.termux.app.controlbar;

/**
 * The places the Workspaces reel lists, as last placed: the first and last level and the Display
 * place's (ADR 0055). On Home the bar's rows hold none of them, so a Workspace or the Display place
 * added, moved or gone there changes the rows not at all; this says when the reel must be placed
 * again anyway. Pure.
 */
final class ReelStations {

    private int mFirst = -1;
    private int mLast = -1;
    private int mDisplay = -1;

    /** Whether the stations differ from those last told; remembers these. True the first time. */
    boolean moved(int first, int last, int displayLevel) {
        boolean moved = first != mFirst || last != mLast || displayLevel != mDisplay;
        mFirst = first;
        mLast = last;
        mDisplay = displayLevel;
        return moved;
    }
}
