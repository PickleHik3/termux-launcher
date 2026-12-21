package com.termux.app.terminal;

/**
 * A launch's request for a failsafe shell (the "New failsafe session" app shortcut), held until
 * the shell it opens is started: the launch opens a terminal window first and the window's shell
 * starts later, so the request rides to the next plain shell and is spent there.
 */
public final class FailsafeRequest {

    private boolean mAsked;

    /** Notes what a launch asked for; a launch that did not ask leaves an earlier request alone. */
    public void note(boolean askedForFailsafe) {
        if (askedForFailsafe) mAsked = true;
    }

    /** Whether a failsafe shell is asked for and not started yet. */
    public boolean isAsked() {
        return mAsked;
    }

    /** Whether the shell being started now is the failsafe one; true once per request. */
    public boolean take() {
        boolean asked = mAsked;
        mAsked = false;
        return asked;
    }
}
