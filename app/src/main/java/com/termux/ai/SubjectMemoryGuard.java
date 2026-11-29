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
        if (runEnded) return Action.NONE;
        if (availableBytes >= 0L && availableBytes < hardFloorBytes) return Action.KILL;
        if (msSinceSoftBreach >= 0L && msSinceSoftBreach >= graceMs) return Action.KILL;
        return shouldStop(availableBytes, lowMemory, floorBytes) ? Action.CANCEL : Action.NONE;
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
        Action action = decide(available, low, since, stopped, floorBytes, hardFloorBytes, graceMs);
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
