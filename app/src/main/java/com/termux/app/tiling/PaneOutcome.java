package com.termux.app.tiling;

/** What Float, Pop out, Maximise or Full screen would do now, so what names or pictures it cannot disagree with it. */
public enum PaneOutcome {
    /** The pane in front floats, pops out, or fills the window or the screen. */
    DOES,
    /** It is that already, and goes back to what it was. */
    PUTS_BACK,
    /** The pane in front stays as it is: popped out already, or a Float, which has no maximised size. */
    NO_CHANGE,
    /** No pane in front takes it (Home, the Display place). */
    NO_PANE
}
