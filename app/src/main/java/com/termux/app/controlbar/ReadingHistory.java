package com.termux.app.controlbar;

/**
 * A reading's short history for the status popover's line (#494): the last {@link #CAPACITY} samples
 * in a fixed ring, oldest overwritten first. At the popover's two-second cadence that is the last
 * minute. Two arrays and two ints, made once: {@code 30 * (4 + 8)} = 360 bytes of samples per
 * reading. Nothing is stored on disk; a source that stops {@link #clear}s it, so the line never
 * joins two runs across a gap. Pure.
 */
public final class ReadingHistory {

    /** How many samples the ring keeps. */
    public static final int CAPACITY = 30;

    private final int[] mValues = new int[CAPACITY];
    private final long[] mTimes = new long[CAPACITY];
    /** Where the next sample goes. */
    private int mNext;
    private int mSize;

    /** Adds a sample taken at {@code nowMs}; an unknown one (below zero) is left out. */
    public void add(int value, long nowMs) {
        if (value < 0) return;
        mValues[mNext] = value;
        mTimes[mNext] = nowMs;
        mNext = (mNext + 1) % CAPACITY;
        if (mSize < CAPACITY) mSize++;
    }

    /** Forgets every sample. */
    public void clear() {
        mNext = 0;
        mSize = 0;
    }

    public int size() {
        return mSize;
    }

    /** Sample {@code i}, oldest first. */
    public int value(int i) {
        return mValues[slot(i)];
    }

    /** When sample {@code i} was taken, oldest first. */
    public long time(int i) {
        return mTimes[slot(i)];
    }

    /** How long ago the oldest sample was taken, ms; 0 with none. */
    public long spanMs(long nowMs) {
        return mSize == 0 ? 0L : Math.max(0L, nowMs - time(0));
    }

    /** Copies the samples, oldest first, into {@code out} (at least {@link #CAPACITY} long); the count. */
    public int copyTo(float[] out) {
        for (int i = 0; i < mSize; i++) out[i] = value(i);
        return mSize;
    }

    private int slot(int i) {
        if (i < 0 || i >= mSize) throw new IndexOutOfBoundsException(i + " of " + mSize);
        return (mNext - mSize + i + CAPACITY) % CAPACITY;
    }
}
