package com.termux.app.controlbar;

/**
 * The long press on the keyboard's handle, pure: armed by a down, disarmed by a finger that goes
 * past the touch slop or lets go, fired once when the platform's long-press time is up. A press
 * that fired is neither a tap nor a drag ({@link #fired}). The caller owns the timer
 * ({@code View.postDelayed} with {@code ViewConfiguration.getLongPressTimeout()}) and asks
 * {@link #fire} when it elapses.
 */
public final class HandleLongPress {

    private boolean mArmed;
    private boolean mFired;

    /** A finger went down: the press is under way and has not fired. */
    public void arm() {
        mArmed = true;
        mFired = false;
    }

    /** The finger stands {@code dxPx}, {@code dyPx} from where it went down: past the slop it is no long press. */
    public void moved(float dxPx, float dyPx, float slopPx) {
        if (mArmed && dxPx * dxPx + dyPx * dyPx > slopPx * slopPx) mArmed = false;
    }

    /** The finger let go or the touch was taken: nothing is due any more. A press that fired stays fired. */
    public void cancel() {
        mArmed = false;
    }

    /** The timer elapsed: true once, and only for a press that is still armed. */
    public boolean fire() {
        if (!mArmed) return false;
        mArmed = false;
        mFired = true;
        return true;
    }

    /** Whether this press fired: its release is then no tap and no drag. */
    public boolean fired() {
        return mFired;
    }

    /** Forgets the press, fired or not, for the next down. */
    public void reset() {
        mArmed = false;
        mFired = false;
    }
}
