package com.termux.app.setup;

/** Whether there is a terminal to use: what its installer says, for the first launch to show. */
public enum TerminalState {
    READY,
    /** Being set up now, or about to be. */
    PREPARING,
    /** Its setup stopped; only a retry goes on. */
    FAILED,
    /** This phone or user cannot run it, and another try changes nothing. */
    UNSUPPORTED;

    /**
     * What the installer's facts come to. The login binary stands before the setup's last part has
     * run, and can stay after it failed, so its being there alone is not a terminal.
     */
    @androidx.annotation.NonNull
    public static TerminalState of(boolean loginThere, boolean installing, boolean failed, boolean canRetry) {
        if (installing) return PREPARING;
        if (failed) return canRetry ? FAILED : UNSUPPORTED;
        return loginThere ? READY : PREPARING;
    }
}
