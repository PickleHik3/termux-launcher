package com.termux.app.terminal;

import androidx.annotation.NonNull;

/**
 * A terminal whose own shell could not start: a login shell that ended with an error moments after
 * it was opened, with nothing typed. {@code ~/.termux/shell} left without its libraries, by a
 * restored backup or a package half removed, did that to every new terminal, and each pane closed
 * with the reason in it (reported 2026-12-27). Such a pane stays, with what the shell said, and Enter
 * opens Bash in its place.
 */
public final class FailedShellStart {

    /** A shell that ends later than this had started; a slow phone's linker answers well inside it. */
    static final long START_MS = 5_000L;

    private FailedShellStart() {}

    /**
     * Whether the shell never started.
     *
     * @param loginShell      it was the user's own shell, not a command or a failsafe one
     * @param exitStatus      the session's: above 0 for an error, negative for a signal
     * @param finishRequested the launcher ended it (its pane or window closed)
     * @param typed           something was typed into it, so it did run
     */
    public static boolean failed(boolean loginShell, int exitStatus, boolean finishRequested,
                                 boolean typed, long lifetimeMs) {
        return loginShell && exitStatus > 0 && !finishRequested && !typed && lifetimeMs < START_MS;
    }

    /**
     * What {@code /system/bin/sh} is given to open Bash as a normal pane's shell, for Termux's
     * {@code login} and the user's {@code home}. Login takes the shell {@code ~/.termux/shell} names,
     * so it is given a home that names none and the real one is put back inside. Where Bash cannot
     * start either, what it said stays above Android's own shell.
     */
    @NonNull
    public static String[] bashArguments(@NonNull String bash, @NonNull String login, @NonNull String home) {
        return new String[] {"-c", "'" + bash + "' -c : && HOME=/nonexistent exec '" + login
            + "' -c \"export HOME='" + home + "'; exec '" + bash + "' -l\"; exec /system/bin/sh"};
    }
}
