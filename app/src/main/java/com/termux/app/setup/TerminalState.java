package com.termux.app.setup;

/** Whether there is a terminal to use: what its installer says, for the first launch to show. */
public enum TerminalState {
    READY,
    /** Being set up now, or about to be. */
    PREPARING,
    /** Its setup stopped; only a retry goes on. */
    FAILED
}
