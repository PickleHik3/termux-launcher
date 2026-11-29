package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * The bar's navigation button as a joystick (Terl spec B, decided 2026-11-29), pure. Deflecting
 * the finger {@link #DEFLECT_DP} past the button's centre takes one step that way; holding it
 * there repeats a step after {@link #REPEAT_DELAY_MS}, then every {@link #REPEAT_MS}; returning
 * within {@link #REARM_DP} of the centre re-arms. Swinging to another direction while deflected
 * steps that way at once and starts its own beat.
 */
public final class JoystickSteps {

    public static final float DEFLECT_DP = 16f;
    public static final float REARM_DP = 8f;
    public static final long REPEAT_DELAY_MS = 400L;
    public static final long REPEAT_MS = 300L;

    /** A step's way. */
    public enum Dir { NONE, UP, DOWN, LEFT, RIGHT }

    private final float mDeflect;
    private final float mRearm;
    private float mCenterX;
    private float mCenterY;
    @NonNull private Dir mHeld = Dir.NONE;
    private long mNextAt = -1L;

    public JoystickSteps(float deflectPx, float rearmPx) {
        mDeflect = Math.max(1f, deflectPx);
        mRearm = Math.max(0f, Math.min(rearmPx, mDeflect));
    }

    /** The finger pressed with the button's centre at ({@code x}, {@code y}). */
    public void down(float x, float y) {
        mCenterX = x;
        mCenterY = y;
        mHeld = Dir.NONE;
        mNextAt = -1L;
    }

    /** The finger is at ({@code x}, {@code y}) at {@code nowMs}: the step it takes, or NONE. */
    @NonNull
    public Dir move(float x, float y, long nowMs) {
        float dx = x - mCenterX;
        float dy = y - mCenterY;
        if (Math.hypot(dx, dy) <= mRearm) {
            mHeld = Dir.NONE;
            mNextAt = -1L;
            return Dir.NONE;
        }
        Dir way = dirOf(dx, dy);
        float along = Math.max(Math.abs(dx), Math.abs(dy));
        if (along < mDeflect || way == mHeld) return Dir.NONE;
        mHeld = way;
        mNextAt = nowMs + REPEAT_DELAY_MS;
        return way;
    }

    /** The way a travel of ({@code dx}, {@code dy}) points: its longer axis; NONE for no travel. */
    @NonNull
    public static Dir dirOf(float dx, float dy) {
        if (dx == 0f && dy == 0f) return Dir.NONE;
        return Math.abs(dx) >= Math.abs(dy) ? (dx < 0 ? Dir.LEFT : Dir.RIGHT)
            : (dy < 0 ? Dir.UP : Dir.DOWN);
    }

    /** The held step repeating at {@code nowMs}: the way when it is due, else NONE. */
    @NonNull
    public Dir repeat(long nowMs) {
        if (mHeld == Dir.NONE || mNextAt < 0L || nowMs < mNextAt) return Dir.NONE;
        mNextAt = nowMs + REPEAT_MS;
        return mHeld;
    }

    /** When the next repeat is due, in ms; -1 when nothing is held. */
    public long nextRepeatAt() {
        return mNextAt;
    }

    /** The way held now. */
    @NonNull
    public Dir held() {
        return mHeld;
    }
}
