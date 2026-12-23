package com.termux.app.tiling;

/** What Float, Pop out, Maximise or Full screen would do now, so what names or pictures it cannot disagree with it. */
public enum PaneOutcome {
    /** The pane in front floats, pops out, or fills the window or the screen. */
    DOES,
    /** It is that already, and goes back to what it was. */
    PUTS_BACK,
    /** The pane in front stays as it is: it is popped out already. */
    NO_CHANGE,
    /** The pane in front cannot be that: a Float has no maximised size, and the Display's pane does not float. */
    REFUSED,
    /** No pane is in front (Home). */
    NO_PANE
}
