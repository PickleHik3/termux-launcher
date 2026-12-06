package com.termux.app.launcher.items.carry;

/**
 * Whether an icon is being carried out of its own surface (the dock, the drawer), so a surface it
 * is carried across can tell a finger that is not the carrier's. Counts the carries; a carry that
 * never reports its end stops counting {@link #BACKSTOP_MS} after the last sign of life (it began,
 * or its finger moved), so a lost end can never leave Home deaf to taps while a live carry never
 * expires. Nothing here allocates.
 */
public final class CarryLedger {

    /** The longest a carry counts in silence: no beginning and no move. */
    public static final long BACKSTOP_MS = 10_000L;

    private int open;
    private long lastBeganMs;

    /** A carry began at {@code nowMs}. */
    public synchronized void begin(long nowMs) {
        open++;
        lastBeganMs = nowMs;
    }

    /** The carrier's finger moved at {@code nowMs}: the carry is alive. */
    public synchronized void touch(long nowMs) {
        if (open > 0) lastBeganMs = nowMs;
    }

    /** A carry ended; one that never began is not counted. */
    public synchronized void end() {
        if (open > 0) open--;
    }

    /** Whether a carry is under way at {@code nowMs}. */
    public synchronized boolean active(long nowMs) {
        return open > 0 && nowMs - lastBeganMs < BACKSTOP_MS;
    }
}
