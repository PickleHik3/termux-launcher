package com.termux.app.chrome.scene;

/**
 * When a shader wallpaper moves (ADR 0066). Pure; scene thread.
 *
 * <p>A shader rests: its clock stands still and nothing is drawn. A wake ({@link #wake}) runs the
 * clock for {@link #AWAKE_MS} after the last wake, then eases it to a stop over {@link #EASE_OUT_MS}
 * and the frame it reached stays. A wake starts the clock with a short ease ({@link #EASE_IN_MS}),
 * from wherever the clock's rate stood, so a frozen scene does not lurch into motion and a wake in
 * the middle of an ease picks the motion back up without a jump. Keep moving runs the clock at
 * full rate always.</p>
 */
public final class SceneWake {

    /** How long a wake keeps the clock at full rate after the last one. */
    public static final long AWAKE_MS = 4000L;
    /** The ease from full rate to a stop after {@link #AWAKE_MS}. */
    public static final long EASE_OUT_MS = 600L;
    /** The ease from the rate at the wake up to full rate. */
    public static final long EASE_IN_MS = 300L;

    private static final long NONE = Long.MIN_VALUE;

    private boolean mKeepMoving;
    private long mLastWakeMs = NONE;
    private long mRampStartMs = NONE;
    private float mRampFrom = 1f;

    public void setKeepMoving(boolean keepMoving) {
        mKeepMoving = keepMoving;
    }

    public boolean keepMoving() {
        return mKeepMoving;
    }

    /** Something woke the scene at {@code nowMs}. */
    public void wake(long nowMs) {
        if (mLastWakeMs != NONE && nowMs < mLastWakeMs) return;
        float rate = clockRate(nowMs);
        if (rate < 1f) {
            mRampStartMs = nowMs;
            mRampFrom = rate;
        }
        mLastWakeMs = nowMs;
    }

    /**
     * How fast the shader's clock runs at {@code nowMs}, 0..1: the share of each wall step it
     * adds. 0 at rest and before the first wake.
     */
    public float clockRate(long nowMs) {
        if (mKeepMoving) return 1f;
        if (mLastWakeMs == NONE) return 0f;
        long since = nowMs - mLastWakeMs;
        float out;
        if (since < AWAKE_MS) {
            out = 1f;
        } else if (since >= AWAKE_MS + EASE_OUT_MS) {
            return 0f;
        } else {
            out = 1f - smooth((since - AWAKE_MS) / (float) EASE_OUT_MS);
        }
        float in = 1f;
        if (mRampStartMs != NONE) {
            long ramp = nowMs - mRampStartMs;
            if (ramp < EASE_IN_MS) {
                in = mRampFrom + (1f - mRampFrom) * smooth(Math.max(0L, ramp) / (float) EASE_IN_MS);
            }
        }
        return Math.min(in, out);
    }

    /**
     * Whether frames are needed at {@code nowMs}: while the clock runs. The frame where the ease
     * ends is the last; after it the scene rests until the next wake.
     */
    public boolean needsFrames(long nowMs) {
        if (mKeepMoving) return true;
        return mLastWakeMs != NONE && nowMs - mLastWakeMs < AWAKE_MS + EASE_OUT_MS;
    }

    private static float smooth(float x) {
        float t = Math.max(0f, Math.min(1f, x));
        return t * t * (3f - 2f * t);
    }
}
