package com.termux.app.tiling;

/** What Split would do now, so what names or pictures it cannot disagree with it. */
public enum SplitOutcome {
    /** The pane splits, the new terminal on its right. */
    BESIDE,
    /** The pane splits, the new terminal below it. */
    BELOW,
    /** Nothing here splits (Home, the Display place): a new terminal opens in a window of its own. */
    NEW_WINDOW,
    /** The pane in front floats: a new terminal opens where the Workspace has room for it. */
    NEW_TERMINAL,
    /** Neither half would be large enough: nothing opens. */
    NO_ROOM
}
