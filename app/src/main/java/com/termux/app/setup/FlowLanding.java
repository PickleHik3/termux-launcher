package com.termux.app.setup;

import androidx.annotation.NonNull;

import com.termux.app.wall.UseAs;

/** Where the first launch's last button leads, by the layout and the terminal's state. Pure. */
enum FlowLanding {
    /** Home comes up; it works with or without a terminal. */
    HOME,
    /** Workspace 1 comes up. */
    TERMINAL,
    /** There is no Home in this layout and no terminal yet: the button waits for it. */
    WAIT,
    /** There is no Home in this layout and the terminal's setup failed: the button tries again. */
    RETRY;

    @NonNull
    static FlowLanding of(@NonNull UseAs useAs, @NonNull TerminalState terminal) {
        if (useAs == UseAs.HOME) return HOME;
        if (terminal == TerminalState.READY) return TERMINAL;
        // Terminal first still has its Home, which is the better place to wait.
        if (useAs == UseAs.TERMINAL_HOME) return HOME;
        return terminal == TerminalState.FAILED ? RETRY : WAIT;
    }

    /** The flow can end here. */
    boolean ends() {
        return this == HOME || this == TERMINAL;
    }
}
