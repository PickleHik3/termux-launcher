package com.termux.app.terminal.shellwatch;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * The shells whose foreground the {@link WindowForegroundResolver} reads: every shell whose command
 * the phase marks judge. A shell the resolver never reads has no CPU reading, so a silent command
 * (a build writing to a file) is never seen working and never finishes with a tick.
 */
public final class ResolverPids {

    private ResolverPids() {
    }

    /** Adds {@code pid} once; false for no process or one already listed. */
    public static boolean add(@NonNull List<Integer> pids, int pid) {
        if (pid <= 0 || pids.contains(pid)) return false;
        pids.add(pid);
        return true;
    }
}
