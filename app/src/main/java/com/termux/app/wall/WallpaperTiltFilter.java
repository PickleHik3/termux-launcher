package com.termux.app.wall;

/**
 * Turns the phone's raw tilt into the -1..1 the layer policy takes ({@link LayeredPhotoLayers}):
 * pure, allocation-free, one instance per sensor session.
 *
 * <p>Input is the gravity share along each screen axis (-1..1, the accelerometer divided by g).
 * It is low-passed so a steady hand does not jitter the picture, and a second, slow low-pass is
 * the resting angle: the output is the fast value minus that baseline, so a phone held at an angle
 * drifts back to zero. A dead zone swallows what is left of tremor, and what is beyond it is
 * counted from the dead zone's edge, so the output starts from zero without a step. The result is
 * held to -1..1, which {@link LayeredPhotoLayers} turns into at most its stated offsets.</p>
 *
 * <p>Stillness is the smoothed tilt not moving beyond {@link #STILL_THRESHOLD} for
 * {@link #STILL_AFTER_MS}; the owner then lets the sensor go.</p>
 */
public final class WallpaperTiltFilter {

    /** The fast low-pass's time constant, ms: smooth in a steady hand, still quick to follow. */
    static final float SMOOTH_TAU_MS = 100f;
    /** The resting angle's time constant, ms: a held angle is the new zero after a few of these. */
    static final float CENTRE_TAU_MS = 2000f;
    /** Deviation (gravity share) the picture ignores, about one degree. */
    static final float DEAD_ZONE = 0.015f;
    /** Deviation at which the output reaches 1, about twenty degrees. */
    static final float FULL_TILT = 0.35f;
    /** The smoothed tilt moving less than this (gravity share) counts as still. */
    static final float STILL_THRESHOLD = 0.015f;
    /** How long the tilt must stay within {@link #STILL_THRESHOLD} before the sensor is let go. */
    public static final long STILL_AFTER_MS = 5000L;
    /** A gap longer than this between events counts as this much, not the whole gap. */
    private static final long MAX_STEP_MS = 100L;

    private float mSmoothX;
    private float mSmoothY;
    private float mCentreX;
    private float mCentreY;
    private float mAnchorX;
    private float mAnchorY;
    private long mLastEventMs;
    private long mLastMovedMs;
    private boolean mPrimed;
    private float mX;
    private float mY;

    /** Forgets everything: the next event starts from where the phone is held. */
    public void reset() {
        mPrimed = false;
        mX = 0f;
        mY = 0f;
    }

    /** The smoothed tilt along x, -1..1. */
    public float x() {
        return mX;
    }

    /** The smoothed tilt along y, -1..1. */
    public float y() {
        return mY;
    }

    /** True once the tilt has stayed put for {@link #STILL_AFTER_MS} as of {@code nowMs}. */
    public boolean still(long nowMs) {
        return mPrimed && nowMs - mLastMovedMs >= STILL_AFTER_MS;
    }

    /**
     * One sensor reading.
     *
     * @param rawX  gravity share along the screen's x, -1..1 (outside it is held there)
     * @param rawY  likewise along y
     * @param nowMs a monotonic clock, ms
     */
    public void update(float rawX, float rawY, long nowMs) {
        float x = finite(rawX);
        float y = finite(rawY);
        if (!mPrimed) {
            mPrimed = true;
            mSmoothX = mCentreX = mAnchorX = x;
            mSmoothY = mCentreY = mAnchorY = y;
            mLastEventMs = nowMs;
            mLastMovedMs = nowMs;
            mX = 0f;
            mY = 0f;
            return;
        }
        long step = Math.max(1L, Math.min(MAX_STEP_MS, nowMs - mLastEventMs));
        mLastEventMs = nowMs;
        float fast = 1f - (float) Math.exp(-step / SMOOTH_TAU_MS);
        float slow = 1f - (float) Math.exp(-step / CENTRE_TAU_MS);
        mSmoothX += (x - mSmoothX) * fast;
        mSmoothY += (y - mSmoothY) * fast;
        mCentreX += (mSmoothX - mCentreX) * slow;
        mCentreY += (mSmoothY - mCentreY) * slow;
        if (Math.abs(mSmoothX - mAnchorX) > STILL_THRESHOLD
            || Math.abs(mSmoothY - mAnchorY) > STILL_THRESHOLD) {
            mAnchorX = mSmoothX;
            mAnchorY = mSmoothY;
            mLastMovedMs = nowMs;
        }
        mX = shape(mSmoothX - mCentreX);
        mY = shape(mSmoothY - mCentreY);
    }

    /** The deviation past the dead zone, scaled so {@link #FULL_TILT} is 1, held to -1..1. */
    static float shape(float deviation) {
        float magnitude = Math.abs(deviation) - DEAD_ZONE;
        if (magnitude <= 0f) return 0f;
        float out = Math.min(1f, magnitude / (FULL_TILT - DEAD_ZONE));
        return deviation < 0f ? -out : out;
    }

    private static float finite(float v) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return 0f;
        return Math.max(-1f, Math.min(1f, v));
    }
}
