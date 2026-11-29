package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Watches the phone's free memory while a subject run loads and runs, and calls {@code onBreach}
 * once when it falls below {@link #FLOOR_BYTES} or the system reports low memory. The file-size
 * estimate the load gate uses is far too low for the subject graph, so the run itself carries
 * this. The polling thread is a daemon that ends on {@link #close} (by any path of the run), on
 * the first breach, and {@link #close} never waits on it for longer than a second.
 */
final class SubjectMemoryGuard implements AutoCloseable {
    /** The run is cancelled when the phone's available memory is below this. */
    static final long FLOOR_BYTES = 1536L * 1024L * 1024L;
    static final long POLL_MS = 250L;
    private static final long JOIN_MS = 1000L;

    /** One reading of the phone's memory; {@code availableBytes} is negative when unknown. */
    interface Probe {
        long availableBytes();

        boolean lowMemory();
    }

    private final Probe probe;
    private final long floorBytes;
    private final long pollMs;
    private final Runnable onBreach;
    @Nullable private Thread thread;
    private volatile boolean stopped;
    private volatile boolean breached;
    private volatile long lowest = -1L;

    SubjectMemoryGuard(@NonNull Probe probe, long floorBytes, long pollMs, @NonNull Runnable onBreach) {
        this.probe = probe;
        this.floorBytes = floorBytes;
        this.pollMs = Math.max(1L, pollMs);
        this.onBreach = onBreach;
    }

    /** True when a reading is below the floor, or the system says memory is low. An unknown reading never stops a run. */
    static boolean shouldStop(long availableBytes, boolean lowMemory, long floorBytes) {
        if (lowMemory) return true;
        return availableBytes >= 0L && availableBytes < floorBytes;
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
        if (shouldStop(available, low, floorBytes)) {
            breached = true;
            stopped = true;
            onBreach.run();
        }
    }

    /** The lowest available memory any reading saw, or -1 when none was readable. */
    long lowestAvailableBytes() {
        return lowest;
    }

    boolean breached() {
        return breached;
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
