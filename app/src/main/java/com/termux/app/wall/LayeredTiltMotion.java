package com.termux.app.wall;

/**
 * The weight of a Layered photo's parallax: the layers follow the phone's tilt as a mass on a
 * damped spring, so they lag a moment behind a quick turn, carry on a touch past where the phone
 * stopped, and settle, rather than sliding stiffly with every sensor reading. Pure: the caller
 * sets where the tilt points ({@link #setTarget}) and steps the motion once a display frame
 * ({@link #step}) only while it is not at rest; at rest nothing is stepped and nothing draws.
 *
 * <p>The spring is a little under critical damping ({@link #DAMPING}), so a turn overshoots by a
 * few percent of its travel and settles in about half a second ({@link #OMEGA}). Positions are in
 * the tilt's own units, -1..1 each way, so the motion is the same at every parallax strength and
 * screen size.</p>
 */
public final class LayeredTiltMotion {
    /** The spring's natural frequency, rad/s: about 1.3 swings a second. */
    static final float OMEGA = 8f;
    /** Its damping ratio: under 1, so a turn carries on a little past its end and comes back. */
    static final float DAMPING = 0.62f;
    /**
     * At rest when this close to the target (in tilt units; a hundredth of a pixel at full
     * strength on a phone)...
     */
    static final float REST_DISTANCE = 0.0005f;
    /** ...and slower than this, tilt units a second. */
    static final float REST_SPEED = 0.005f;
    /** The longest step integrated at once, ms: a longer gap is several of these. */
    static final float SUBSTEP_MS = 4f;
    /** A gap longer than this (the first frame after a pause) counts as one ordinary frame, ms. */
    static final float MAX_GAP_MS = 50f;

    private float mX;
    private float mY;
    private float mSpeedX;
    private float mSpeedY;
    private float mTargetX;
    private float mTargetY;

    /** Where the tilt points now, -1..1 each way; a value that is not a number is 0. */
    public void setTarget(float x, float y) {
        mTargetX = clamp(x);
        mTargetY = clamp(y);
    }

    /** Puts the layers at {@code (x, y)} at once, still: the motion is at rest there. */
    public void snapTo(float x, float y) {
        mX = mTargetX = clamp(x);
        mY = mTargetY = clamp(y);
        mSpeedX = 0f;
        mSpeedY = 0f;
    }

    /**
     * Moves the layers on by {@code elapsedMs} toward the target. Returns true while they are still
     * moving (step again next frame), false once they have come to rest on it (they are put there
     * exactly).
     */
    public boolean step(float elapsedMs) {
        if (atRest()) {
            settle();
            return false;
        }
        float left = Float.isNaN(elapsedMs) || elapsedMs <= 0f ? 0f : Math.min(elapsedMs, MAX_GAP_MS);
        while (left > 0f) {
            float dt = Math.min(SUBSTEP_MS, left) / 1000f;
            left -= SUBSTEP_MS;
            // Semi-implicit Euler: the speed first, then the position with the new speed.
            mSpeedX += (OMEGA * OMEGA * (mTargetX - mX) - 2f * DAMPING * OMEGA * mSpeedX) * dt;
            mSpeedY += (OMEGA * OMEGA * (mTargetY - mY) - 2f * DAMPING * OMEGA * mSpeedY) * dt;
            mX += mSpeedX * dt;
            mY += mSpeedY * dt;
        }
        if (atRest()) {
            settle();
            return false;
        }
        return true;
    }

    /** True when the layers stand on the target and are still. */
    public boolean atRest() {
        return Math.abs(mTargetX - mX) < REST_DISTANCE && Math.abs(mTargetY - mY) < REST_DISTANCE
            && Math.abs(mSpeedX) < REST_SPEED && Math.abs(mSpeedY) < REST_SPEED;
    }

    /** Where the layers stand now, -1..1 across... */
    public float x() {
        return mX;
    }

    /** ...and down. */
    public float y() {
        return mY;
    }

    private void settle() {
        mX = mTargetX;
        mY = mTargetY;
        mSpeedX = 0f;
        mSpeedY = 0f;
    }

    private static float clamp(float v) {
        return Float.isNaN(v) ? 0f : Math.max(-1f, Math.min(1f, v));
    }
}
