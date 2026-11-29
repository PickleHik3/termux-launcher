package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Watches the phone's free memory while a subject run loads and runs, in two levels. The soft
 * floor ({@link #FLOOR_BYTES}, or the system's low-memory flag) asks the run to cancel through
 * {@code onBreach}. A cancel cannot reach a model load in flight or a GPU run, so the hard stop
 * ends the process the run is in when free memory falls under {@link #HARD_FLOOR_BYTES}, or when a
 * soft breach has stood for {@link #GRACE_MS} and the run has still not ended. The file-size
 * estimate the load gate uses is far too low for the subject graph, so the run carries this itself.
 *
 * <p>The polling thread is a daemon that ends on {@link #close} (by any path of the run) and
 * after a hard stop; {@link #close} never waits on it for longer than a second.
 */
final class SubjectMemoryGuard implements AutoCloseable {
    /** The run is asked to cancel when the phone's available memory is below this. */
    static final long FLOOR_BYTES = 1536L * 1024L * 1024L;
    /** Below this the process the run is in is ended at once. */
    static final long HARD_FLOOR_BYTES = 1024L * 1024L * 1024L;
    /** How long a soft breach may stand, with the run still going, before the process is ended. */
    static final long GRACE_MS = 2000L;
    static final long POLL_MS = 250L;
    private static final long JOIN_MS = 1000L;

    /** One reading of the phone's memory; {@code availableBytes} is negative when unknown. */
    interface Probe {
        long availableBytes();

        boolean lowMemory();
    }

    /** Ends the process the run is in. Injected so tests never kill anything. */
    interface Killer {
        void kill();
    }

    enum Action { NONE, CANCEL, KILL }

    private final Probe probe;
    private final long floorBytes;
    private final long hardFloorBytes;
    private final long graceMs;
    private final long pollMs;
    private final Runnable onBreach;
    private final Killer killer;
    private final boolean lowMemoryCancels;
    @Nullable private Thread thread;
    private volatile boolean stopped;
    private volatile boolean breached;
    private volatile boolean killed;
    private volatile long lowest = -1L;
    /** {@code System.nanoTime()} of the first soft breach, 0 when none. Written by the sampling code only. */
    private volatile long softSinceNs;

    SubjectMemoryGuard(@NonNull Probe probe, long floorBytes, long pollMs, @NonNull Runnable onBreach) {
        this(probe, floorBytes, HARD_FLOOR_BYTES, GRACE_MS, pollMs, onBreach, () -> { });
    }

    SubjectMemoryGuard(@NonNull Probe probe, long floorBytes, long hardFloorBytes, long graceMs, long pollMs,
                       @NonNull Runnable onBreach, @NonNull Killer killer) {
        this(probe, floorBytes, hardFloorBytes, graceMs, pollMs, onBreach, killer, true);
    }

    SubjectMemoryGuard(@NonNull Probe probe, long floorBytes, long hardFloorBytes, long graceMs, long pollMs,
                       @NonNull Runnable onBreach, @NonNull Killer killer, boolean lowMemoryCancels) {
        this.lowMemoryCancels = lowMemoryCancels;
        this.probe = probe;
        this.floorBytes = floorBytes;
        this.hardFloorBytes = hardFloorBytes;
        this.graceMs = graceMs;
        this.pollMs = Math.max(1L, pollMs);
        this.onBreach = onBreach;
        this.killer = killer;
    }

    /** True when a reading is below the soft floor, or the system says memory is low. An unknown reading never stops a run. */
    static boolean shouldStop(long availableBytes, boolean lowMemory, long floorBytes) {
        if (lowMemory) return true;
        return availableBytes >= 0L && availableBytes < floorBytes;
    }

    /**
     * What a reading calls for. Nothing once the run has ended. Kill when memory is under the hard
     * floor, or when a soft breach ({@code msSinceSoftBreach} is negative when there is none) has
     * stood for the grace period; otherwise cancel while the soft condition holds.
     */
    @NonNull
    static Action decide(long availableBytes, boolean lowMemory, long msSinceSoftBreach, boolean runEnded,
                         long floorBytes, long hardFloorBytes, long graceMs) {
        return decide(availableBytes, lowMemory, msSinceSoftBreach, runEnded, floorBytes, hardFloorBytes, graceMs, true);
    }

    /**
     * As above; {@code lowMemoryCancels} false ignores the system's low-memory flag (a run under a
     * lowered floor, which the flag would stop long before): only the numeric floors and the grace
     * period apply.
     */
    @NonNull
    static Action decide(long availableBytes, boolean lowMemory, long msSinceSoftBreach, boolean runEnded,
                         long floorBytes, long hardFloorBytes, long graceMs, boolean lowMemoryCancels) {
        if (runEnded) return Action.NONE;
        if (availableBytes >= 0L && availableBytes < hardFloorBytes) return Action.KILL;
        if (msSinceSoftBreach >= 0L && msSinceSoftBreach >= graceMs) return Action.KILL;
        return shouldStop(availableBytes, lowMemory && lowMemoryCancels, floorBytes) ? Action.CANCEL : Action.NONE;
    }

    /** The lowest soft floor a measurement run may ask for, in MB. */
    static final long MIN_FLOOR_MB = 256L;
    /** What {@link #floorMbOf} answers for no value, and {@link #INVALID_FLOOR} for a value that is not a number. */
    static final long NO_FLOOR = -1L;
    static final long INVALID_FLOOR = -2L;

    /** The floors one run is guarded by: soft, hard, and whether the low-memory flag alone cancels. */
    static final class Floors {
        final long softBytes;
        final long hardBytes;
        final boolean lowMemoryCancels;

        Floors(long softBytes, long hardBytes, boolean lowMemoryCancels) {
            this.softBytes = softBytes;
            this.hardBytes = hardBytes;
            this.lowMemoryCancels = lowMemoryCancels;
        }
    }

    /**
     * A measurement option's floor in MB made safe: below {@link #MIN_FLOOR_MB} is raised to it, above
     * the default soft floor is lowered to it, so the option can only loosen the guard, and never past 256 MB.
     */
    static long clampFloorMb(long mb) {
        return Math.max(MIN_FLOOR_MB, Math.min(FLOOR_BYTES / (1024L * 1024L), mb));
    }

    /** {@code value} as a floor in MB (clamped); {@link #NO_FLOOR} when blank, {@link #INVALID_FLOOR} when not a whole number. */
    static long floorMbOf(@Nullable String value) {
        if (value == null || value.trim().isEmpty()) return NO_FLOOR;
        try {
            return clampFloorMb(Long.parseLong(value.trim()));
        } catch (NumberFormatException e) {
            return INVALID_FLOOR;
        }
    }

    /**
     * The floors for a run: the given defaults when no floor was asked for ({@code floorMb} negative);
     * otherwise the clamped floor, half of it as the hard floor, and the low-memory flag ignored.
     */
    @NonNull
    static Floors floorsFor(long floorMb, long defaultSoftBytes, long defaultHardBytes) {
        if (floorMb < 0L) return new Floors(defaultSoftBytes, defaultHardBytes, true);
        long soft = clampFloorMb(floorMb) * 1024L * 1024L;
        return new Floors(soft, soft / 2L, false);
    }

    /**
     * The kill that only ever ends the runtime process: a no-op in the main process, where the
     * guard can only cancel.
     */
    @NonNull
    static Killer killerFor(boolean runtimeProcess, @NonNull Runnable endProcess) {
        return () -> {
            if (runtimeProcess) endProcess.run();
        };
    }

    /** Takes one reading now, then every poll interval until {@link #close}. Call once. */
    void start() {
        if (thread != null) return;
        sample();
        if (stopped) return;
        Thread t = new Thread(this::loop, "tai-subject-guard");
        t.setDaemon(true);
        thread = t;
        t.start();
    }

    private void loop() {
        while (!stopped) {
            try {
                Thread.sleep(pollMs);
            } catch (InterruptedException e) {
                return;
            }
            if (stopped) return;
            sample();
        }
    }

    private void sample() {
        long available;
        boolean low;
        try {
            available = probe.availableBytes();
            low = probe.lowMemory();
        } catch (RuntimeException e) {
            return;
        }
        if (available >= 0L && (lowest < 0L || available < lowest)) lowest = available;
        long now = System.nanoTime();
        long since = softSinceNs == 0L ? -1L : (now - softSinceNs) / 1_000_000L;
        Action action = decide(available, low, since, stopped, floorBytes, hardFloorBytes, graceMs,
            lowMemoryCancels);
        if (action == Action.NONE) return;
        if (!breached) {
            breached = true;
            softSinceNs = now == 0L ? 1L : now;
            onBreach.run();
        }
        if (action == Action.KILL) {
            killed = true;
            stopped = true;
            killer.kill();
        }
    }

    /** The lowest available memory any reading saw, or -1 when none was readable. */
    long lowestAvailableBytes() {
        return lowest;
    }

    boolean breached() {
        return breached;
    }

    /** True when the hard stop fired. */
    boolean killed() {
        return killed;
    }

    boolean isRunning() {
        Thread t = thread;
        return t != null && t.isAlive();
    }

    @Override
    public void close() {
        stopped = true;
        Thread t = thread;
        if (t == null || t == Thread.currentThread()) return;
        t.interrupt();
        try {
            t.join(JOIN_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
