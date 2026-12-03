package com.termux.app.controlbar;

/**
 * The keyboard's one move ({@link KeyboardMove}) as a channel a frame loop ticks: the reveal
 * (0 down, 1 up) a surface that owns the stack reads while it does, so the keyboard comes and goes
 * on the same curve and in the same time (300 ms up, 250 ms down) wherever it is moved. The open
 * app drawer drives its search keyboard's reveal with it: the drawer owns the stack's transforms
 * then, so its frame loop, not the activity's travel, writes the keyboard's band, and this is the
 * one owner of that number.
 *
 * <p>Read and written as a spring channel is: {@link #target} is where it goes, {@link #value}
 * where it stands. A new target, or a value set from outside (a finger holding it, an open that
 * starts it elsewhere), starts the move again from the value drawn now over the share of the way
 * left ({@link KeyboardMove#durationMs(float, boolean)}), so a move turned round never jumps. Pure,
 * allocates nothing.</p>
 */
public final class KeyboardMoveChannel {

    /** Where the reveal stands, 0 to 1. */
    public float value;
    /** Where it is going. */
    public float target;

    private float mFrom;
    private float mTo;
    private float mElapsedMs;
    private long mDurationMs;
    private long mStartNanos;
    /** The value this channel last wrote: a different one was set from outside. */
    private float mWritten;

    public KeyboardMoveChannel(float init) {
        reset(init);
    }

    /** Stands at {@code reveal}, going nowhere. */
    public void reset(float reveal) {
        value = reveal;
        target = reveal;
        mFrom = reveal;
        mTo = reveal;
        mElapsedMs = 0f;
        mDurationMs = 0L;
        mWritten = reveal;
    }

    /**
     * Advances the move by {@code dtSeconds}. With {@code reduced} (reduced motion, animations
     * off) it lands at once.
     *
     * @return whether it is still moving and needs another frame
     */
    public boolean tick(boolean reduced, float dtSeconds) {
        return step(reduced, false, 0L, dtSeconds);
    }

    /**
     * Like {@link #tick(boolean, float)} but by the clock: a move's elapsed time is {@code
     * nowNanos} less the frame it started on, so a frame that arrives late (dropped frames) still
     * lands where the activity's timed move ({@link KeyboardMove.Run}) would be.
     */
    public boolean tickAt(boolean reduced, long nowNanos) {
        return step(reduced, true, nowNanos, 0f);
    }

    private boolean step(boolean reduced, boolean clocked, long nowNanos, float dtSeconds) {
        if (reduced) {
            reset(target);
            return false;
        }
        if (value != mWritten || target != mTo) {
            mFrom = value;
            mTo = target;
            mElapsedMs = 0f;
            mStartNanos = nowNanos;
            mDurationMs = durationMs(mFrom, mTo);
        }
        if (mDurationMs <= 0L) {
            value = mTo;
            mWritten = value;
            return false;
        }
        if (clocked) mElapsedMs = Math.max(0L, nowNanos - mStartNanos) / 1_000_000f;
        else mElapsedMs += Math.max(0f, dtSeconds) * 1000f;
        if (mElapsedMs >= mDurationMs) {
            value = mTo;
            mWritten = value;
            mDurationMs = 0L;
            return false;
        }
        value = mFrom + (mTo - mFrom) * KeyboardMove.CURVE.at(mElapsedMs / mDurationMs);
        mWritten = value;
        return true;
    }

    /**
     * The time from {@code from} to {@code to}: the whole move's time, opening or closing, for the
     * share of the way between them; {@link KeyboardMove.Run}'s for a move to 0 or 1.
     */
    static long durationMs(float from, float to) {
        float left = Math.abs(to - from);
        if (!(left > 0f)) return 0L;
        return Math.max(1L, Math.round(KeyboardMove.durationMs(to > from) * Math.min(1f, left)));
    }
}
