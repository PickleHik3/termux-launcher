package com.termux.app.memory;

import androidx.annotation.NonNull;

/**
 * Which {@link MemoryStep} a reading of the phone's free memory calls for (ADR 0065). Android 14
 * and later never tell a foreground app that memory is running short, so the launcher reads
 * {@code ActivityManager.MemoryInfo} at quiet moments and trims ahead of the system: at twice the
 * system's own low-memory threshold it starts, and the system calling memory low is the last
 * step. A step is let go of only once memory is back above the first line with room to spare, so
 * a reading near a line does not trim and restore over and over. Pure.
 */
public final class MemoryStepPolicy {

    private MemoryStepPolicy() {}

    /** {@code ComponentCallbacks2.TRIM_MEMORY_RUNNING_*}, copied so this stays pure. */
    static final int TRIM_RUNNING_MODERATE = 5;
    static final int TRIM_RUNNING_LOW = 10;
    static final int TRIM_RUNNING_CRITICAL = 15;

    /** Below this many thresholds of free memory, {@link MemoryStep#FAR}. */
    static final float FAR_BELOW = 2.0f;
    /** Below this many, {@link MemoryStep#NEIGHBOURS}. */
    static final float NEIGHBOURS_BELOW = 1.5f;
    /** Below this many (or the system calling memory low), {@link MemoryStep#FRONT_ONLY}. */
    static final float FRONT_ONLY_BELOW = 1.2f;
    /** A step in force is let go of only above this many: the room that stops a flutter. */
    static final float RELIEF_ABOVE = 2.4f;

    /**
     * The step a reading calls for on its own: {@code availBytes} free against the system's
     * {@code thresholdBytes}, and its {@code lowMemory} verdict. A reading with no threshold is
     * no evidence and calls for nothing.
     */
    @NonNull
    public static MemoryStep stepFor(long availBytes, long thresholdBytes, boolean lowMemory) {
        if (lowMemory) return MemoryStep.FRONT_ONLY;
        if (thresholdBytes <= 0L || availBytes < 0L) return MemoryStep.NONE;
        double ratio = availBytes / (double) thresholdBytes;
        if (ratio < FRONT_ONLY_BELOW) return MemoryStep.FRONT_ONLY;
        if (ratio < NEIGHBOURS_BELOW) return MemoryStep.NEIGHBOURS;
        if (ratio < FAR_BELOW) return MemoryStep.FAR;
        return MemoryStep.NONE;
    }

    /**
     * The step to be in after a reading, from the step in force: a deeper step at once, a
     * shallower one never (what was let go stays let go), and {@link MemoryStep#NONE} only once
     * the reading clears {@link #RELIEF_ABOVE}.
     */
    @NonNull
    public static MemoryStep next(@NonNull MemoryStep current, long availBytes, long thresholdBytes,
                                  boolean lowMemory) {
        MemoryStep called = stepFor(availBytes, thresholdBytes, lowMemory);
        if (called.ordinal() > current.ordinal()) return called;
        if (current == MemoryStep.NONE) return MemoryStep.NONE;
        boolean relieved = !lowMemory && thresholdBytes > 0L
            && availBytes / (double) thresholdBytes >= RELIEF_ABOVE;
        return relieved ? MemoryStep.NONE : current;
    }

    /** The step Android's own running level names (before Android 14); NONE for any other level. */
    @NonNull
    public static MemoryStep fromRunningLevel(int trimLevel) {
        switch (trimLevel) {
            case TRIM_RUNNING_MODERATE: return MemoryStep.FAR;
            case TRIM_RUNNING_LOW: return MemoryStep.NEIGHBOURS;
            case TRIM_RUNNING_CRITICAL: return MemoryStep.FRONT_ONLY;
            default: return MemoryStep.NONE;
        }
    }
}
