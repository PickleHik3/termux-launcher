package com.termux.app.launcher.drawer;

import androidx.annotation.NonNull;

/**
 * Whose a drag on the open app drawer is: the pager's when it runs across, the drawer's own close
 * when it runs down.
 *
 * <p>Pure: no {@code View}, no touch objects. The surface under the finger feeds it the down point,
 * the current one and the platform's touch slop.
 *
 * <ul>
 *   <li><b>The latch is one-way.</b> Once a claim leaves {@link Claim#PENDING} it holds until
 *       {@link #begin} starts a new gesture, so a vertical drag that drifts sideways never fires
 *       both.
 *   <li><b>A diagonal is nobody's.</b> The dominance ratios are 1.2 for the drawer against 1.1 for
 *       the page, which leaves a neutral cone where the gesture simply stays pending.
 * </ul>
 */
public final class AppDrawerGestureArbiter {

    /** Who owns the touch stream. */
    public enum Claim { PENDING, PAGE_SWIPE, DRAWER_DRAG }

    /** Distance down, as a multiple of touch slop, before the drawer may claim. */
    public static final float DRAWER_SLOP_FACTOR = 1.15f;
    /** How far the drag must be dominated by its vertical component for the drawer to claim. */
    public static final float DRAWER_DOMINANCE = 1.2f;
    /** How far the drag must be dominated by its horizontal component for the page to claim. */
    public static final float PAGE_DOMINANCE = 1.1f;

    private Claim mClaim = Claim.PENDING;
    /** A gesture has begun; a stray move before one, or after {@link #reset}, claims nothing. */
    private boolean mBegun;
    private float mDownX;
    private float mDownY;

    /** Starts a fresh gesture at {@code ACTION_DOWN}, dropping any previous latch. */
    public void begin(float downX, float downY) {
        mClaim = Claim.PENDING;
        mBegun = true;
        mDownX = downX;
        mDownY = downY;
    }

    /** Clears the latch at {@code ACTION_UP}/{@code ACTION_CANCEL}. */
    public void reset() {
        mClaim = Claim.PENDING;
        mBegun = false;
    }

    /** @return the current claim without evaluating anything. */
    @NonNull
    public Claim claim() {
        return mClaim;
    }

    /** @return true when the drag currently belongs to the drawer. */
    public boolean isDrawerDrag() {
        return mClaim == Claim.DRAWER_DRAG;
    }

    /**
     * Evaluates the move point against the one {@link #begin} took.
     *
     * @param slopPx {@code ViewConfiguration.getScaledTouchSlop()}
     * @return the (possibly newly latched) claim
     */
    @NonNull
    public Claim evaluate(float x, float y, float slopPx) {
        if (mClaim != Claim.PENDING || !mBegun) return mClaim;
        float dy = y - mDownY;
        float across = Math.abs(x - mDownX);
        if (dy >= slopPx * DRAWER_SLOP_FACTOR && dy > across * DRAWER_DOMINANCE)
            mClaim = Claim.DRAWER_DRAG;
        else if (across >= slopPx && across > Math.abs(dy) * PAGE_DOMINANCE)
            mClaim = Claim.PAGE_SWIPE;
        return mClaim;
    }
}
