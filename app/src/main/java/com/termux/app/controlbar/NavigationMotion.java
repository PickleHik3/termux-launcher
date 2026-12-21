package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * How far the navigation glyph leans, and which way: towards where the user is heading, never merely
 * where the finger points (a swipe on the Dock may move the other way, {@link DockSwipePolicy#step}).
 * It follows a swipe up to {@link #DRAG_MOST}, goes the whole way when the step is taken, stands
 * there for {@link #HOLD_MS} and comes back to rest. Pure: {@link #advance} moves it by a frame's
 * real length, so it takes the same time at any refresh rate, and says when it is at rest.
 */
final class NavigationMotion {

    /** How far a swipe that has not stepped yet leans it; the step takes it to 1. */
    static final float DRAG_MOST = 0.65f;
    /** How long it stands where a step took it, ms. */
    static final long HOLD_MS = 160L;
    /** The springs' frequency, per second, and damping: following a finger, taking a step, coming back. */
    private static final float FOLLOW = 45f;
    private static final float STEP = 38f;
    private static final float STEP_DAMPING = 0.6f;
    private static final float BACK = 20f;
    /** A spring is worked out in steps this long at most, ms. */
    private static final float SLICE_MS = 4f;
    private static final float REST = 0.004f;

    private float mX;
    private float mY;
    private float mSpeedX;
    private float mSpeedY;
    private float mToX;
    private float mToY;
    /** What is left of the stand after a step, ms; 0 when no step is showing. */
    private float mHoldMs;
    @NonNull private JoystickSteps.Dir mHeading = JoystickSteps.Dir.NONE;

    /** A swipe that would step {@code way} has gone {@code share} (0 to 1) of the travel that takes it. */
    void lean(@NonNull JoystickSteps.Dir way, float share) {
        mHoldMs = 0f;
        aim(way, DRAG_MOST * Math.max(0f, Math.min(1f, share)));
    }

    /** The step {@code way} was taken. */
    void went(@NonNull JoystickSteps.Dir way) {
        aim(way, 1f);
        mHoldMs = way == JoystickSteps.Dir.NONE ? 0f : HOLD_MS;
    }

    /** The finger let go or its swipe steps nowhere: back to rest, once a step showing has stood its time. */
    void release() {
        if (mHoldMs <= 0f) aim(JoystickSteps.Dir.NONE, 0f);
    }

    /** At rest at once. */
    void reset() {
        mHoldMs = 0f;
        aim(JoystickSteps.Dir.NONE, 0f);
        land();
    }

    /** Where it is going, at once: what reduced motion shows in place of the travel. */
    void land() {
        mX = mToX;
        mY = mToY;
        mSpeedX = 0f;
        mSpeedY = 0f;
    }

    private void aim(@NonNull JoystickSteps.Dir way, float amount) {
        mHeading = amount > 0f ? way : JoystickSteps.Dir.NONE;
        mToX = way == JoystickSteps.Dir.RIGHT ? amount : way == JoystickSteps.Dir.LEFT ? -amount : 0f;
        mToY = way == JoystickSteps.Dir.DOWN ? amount : way == JoystickSteps.Dir.UP ? -amount : 0f;
    }

    /** Moves it on by {@code ms}; false once it is at rest and needs no more frames. */
    boolean advance(float ms) {
        for (float left = ms; left > 0f; left -= SLICE_MS) slice(Math.min(SLICE_MS, left));
        if (mHoldMs > 0f) return true;
        if (Math.abs(mX - mToX) + Math.abs(mY - mToY) < REST && Math.abs(mSpeedX) + Math.abs(mSpeedY) < REST * BACK) {
            land();
            return false;
        }
        return true;
    }

    private void slice(float ms) {
        float s = ms / 1000f;
        boolean stepping = mHoldMs > 0f;
        // Only a step may overshoot, and only outwards: coming back past rest would point the wrong way.
        float rate = stepping ? STEP : mHeading == JoystickSteps.Dir.NONE ? BACK : FOLLOW;
        float damping = stepping ? STEP_DAMPING : 1f;
        mSpeedX += (rate * rate * (mToX - mX) - 2f * damping * rate * mSpeedX) * s;
        mSpeedY += (rate * rate * (mToY - mY) - 2f * damping * rate * mSpeedY) * s;
        float x = mX;
        float y = mY;
        mX += mSpeedX * s;
        mY += mSpeedY * s;
        if (mToX == 0f && x * mX < 0f) {
            mX = 0f;
            mSpeedX = 0f;
        }
        if (mToY == 0f && y * mY < 0f) {
            mY = 0f;
            mSpeedY = 0f;
        }
        if (stepping) {
            mHoldMs -= ms;
            if (mHoldMs <= 0f) {
                mHoldMs = 0f;
                release();
            }
        }
    }

    /** The lean across, -1 (left) to 1 (right); a step passes 1 a little as it lands. */
    float x() {
        return mX;
    }

    /** The lean up (-1) or down (1). */
    float y() {
        return mY;
    }

    /** How far it leans {@code way}, 0 for not at all. */
    float amount(@NonNull JoystickSteps.Dir way) {
        switch (way) {
            case LEFT: return Math.max(0f, -mX);
            case RIGHT: return Math.max(0f, mX);
            case UP: return Math.max(0f, -mY);
            case DOWN: return Math.max(0f, mY);
            default: return 0f;
        }
    }

    /** The way it is pointing now, NONE at rest or on its way back. */
    @NonNull
    JoystickSteps.Dir heading() {
        return mHeading;
    }

    /** Whether a step is standing. */
    boolean holding() {
        return mHoldMs > 0f;
    }
}
