package com.termux.app.memory;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * Whether the launcher starts a {@link MemoryTier} lower (ADR 0065): the system killed the
 * launcher's own process for low memory within the last {@link #RECOVERY_MS}. A kill of the AI
 * runtime or the Linux windows' process is theirs, never the launcher's, and a kill while an AI
 * model was resident is put down to the model, which keeps its own budget. Pure.
 */
public final class LowMemoryKills {

    private LowMemoryKills() {}

    /** {@code ApplicationExitInfo.REASON_LOW_MEMORY}, copied so this stays pure. */
    static final int REASON_LOW_MEMORY = 3;

    /**
     * The longest a span the runtime never closed is taken to last when no runtime exit is on
     * record (Android keeps only a short history) and the runtime is not running now.
     */
    static final long OPEN_SPAN_MAX_MS = 12L * 60L * 60L * 1000L;

    /** How long a counted kill keeps the launcher a tier lower. */
    public static final long RECOVERY_MS = 3L * 24L * 60L * 60L * 1000L;

    /** One of Android's exit records, as much of it as counting needs. */
    public static final class Exit {
        @NonNull final String processName;
        final int reason;
        final long timestampMs;

        public Exit(@NonNull String processName, int reason, long timestampMs) {
            this.processName = processName;
            this.reason = reason;
            this.timestampMs = timestampMs;
        }
    }

    /** A span an AI model was resident; {@code untilMs} is -1 while it was still open. */
    public static final class Resident {
        final long sinceMs;
        final long untilMs;

        public Resident(long sinceMs, long untilMs) {
            this.sinceMs = sinceMs;
            this.untilMs = untilMs;
        }
    }

    /**
     * The newest kill that counts, or {@code knownMs} (the newest counted before, 0 for none) when
     * that is newer. A kill counts when it is {@code mainProcess}'s, for low memory, and no model
     * was resident then. A span left open (the runtime died holding the model) is closed by the
     * runtime process's next exit, {@code runtimeProcess}; with none recorded, after
     * {@link #OPEN_SPAN_MAX_MS}.
     */
    public static long newestCounted(@NonNull List<Exit> exits, @NonNull String mainProcess,
                                     @NonNull String runtimeProcess,
                                     @NonNull List<Resident> residents, long knownMs) {
        return newestCounted(exits, mainProcess, runtimeProcess, residents, knownMs, false);
    }

    /**
     * {@link #newestCounted(List, String, String, List, long)}, knowing whether the runtime process
     * is {@code runtimeRunning} now: then a span it never closed is still open, however old (a
     * model kept loaded with idle unload off writes nothing more).
     */
    public static long newestCounted(@NonNull List<Exit> exits, @NonNull String mainProcess,
                                     @NonNull String runtimeProcess,
                                     @NonNull List<Resident> residents, long knownMs,
                                     boolean runtimeRunning) {
        long newest = Math.max(0L, knownMs);
        for (Exit exit : exits) {
            if (exit.reason != REASON_LOW_MEMORY || !mainProcess.equals(exit.processName)) continue;
            if (exit.timestampMs <= newest) continue;
            if (modelResidentAt(exit.timestampMs, exits, runtimeProcess, residents, runtimeRunning)) continue;
            newest = exit.timestampMs;
        }
        return newest;
    }

    /** Whether a counted kill at {@code killMs} (0 for none) still steps the tier down at {@code nowMs}. */
    public static boolean steppedDown(long killMs, long nowMs) {
        return killMs > 0L && nowMs >= killMs && nowMs - killMs < RECOVERY_MS;
    }

    private static boolean modelResidentAt(long atMs, @NonNull List<Exit> exits,
                                           @NonNull String runtimeProcess,
                                           @NonNull List<Resident> residents,
                                           boolean runtimeRunning) {
        for (Resident resident : residents) {
            if (resident.sinceMs > atMs) continue;
            long until = resident.untilMs >= 0L ? resident.untilMs
                : runtimeExitAfter(resident.sinceMs, exits, runtimeProcess);
            if (until < 0L) {
                // Never closed, and no exit since: open while the runtime still runs.
                if (runtimeRunning) return true;
                until = resident.sinceMs + OPEN_SPAN_MAX_MS;
            }
            if (until >= atMs) return true;
        }
        return false;
    }

    /** The runtime process's first exit at or after {@code sinceMs}, or -1. */
    private static long runtimeExitAfter(long sinceMs, @NonNull List<Exit> exits,
                                         @NonNull String runtimeProcess) {
        long first = -1L;
        for (Exit exit : exits) {
            if (!runtimeProcess.equals(exit.processName) || exit.timestampMs < sinceMs) continue;
            if (first < 0L || exit.timestampMs < first) first = exit.timestampMs;
        }
        return first;
    }
}
