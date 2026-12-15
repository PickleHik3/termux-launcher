package com.termux.app.editmode;

/**
 * When a drag's costly effect runs: the decisions of {@link SliderSettle}, with no clock and no
 * view. Each tick of a drag leaves its value; the value is applied once no tick has come for
 * {@link #DELAY_MS}, or at once on {@link #flush()} (the finger lifts, a key step, the card is left);
 * a value is never applied twice in one drag, and the last value of a burst is the only one applied.
 *
 * <p>90 ms is a pause a finger makes when it means to look (about five frames at 60 Hz, so a
 * steady drag never settles and a held one does before the eye asks where the preview is); longer
 * reads as lag, shorter lets a slow drag apply on every few ticks.
 */
public final class SliderSettlePolicy {

    /** How long a drag must be still before its costly effect runs. */
    static final long DELAY_MS = 90;

    /** "No value": what {@link #poll} and {@link #flush} return when nothing is to be applied. */
    public static final int NONE = Integer.MIN_VALUE;

    private boolean mPending;
    private int mValue;
    private long mLastTickAt;
    /** What this drag last applied; {@link #NONE} before its first apply. */
    private int mApplied = NONE;

    /** A drag starts: nothing has been applied for it. */
    void begin() {
        mPending = false;
        mApplied = NONE;
    }

    /** A tick of the drag at {@code now} (ms) holds {@code value}. */
    void tick(long now, int value) {
        mPending = true;
        mValue = value;
        mLastTickAt = now;
    }

    boolean hasPending() {
        return mPending;
    }

    /** The value a pending tick holds, or {@link #NONE}. */
    int pendingValue() {
        return mPending ? mValue : NONE;
    }

    /** The time (ms) the pending tick settles at; -1 when nothing is pending. */
    long dueAt() {
        return mPending ? mLastTickAt + DELAY_MS : -1;
    }

    /** The value to apply at {@code now}: the pending one once its pause has passed, else {@link #NONE}. */
    int poll(long now) {
        if (!mPending || now < mLastTickAt + DELAY_MS) return NONE;
        return take();
    }

    /** The pending value now, whatever the time: the finger lifted, a step, the card was left. */
    int flush() {
        return mPending ? take() : NONE;
    }

    /** Drops what is pending (the visit was reverted, the activity is going). */
    void cancel() {
        mPending = false;
    }

    private int take() {
        mPending = false;
        if (mValue == mApplied) return NONE;
        mApplied = mValue;
        return mValue;
    }
}
