package com.termux.app.editmode;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.AnimationSpeed;
import com.termux.app.wall.SettleSpring;

/**
 * How far edit mode's sheet stands raised, 0 (low) to 1 (raised), and the one owner of it: a finger
 * moves it by its own travel ({@link #drag}), a release lets it settle at one of the two heights
 * with the finger's speed ({@link #settle}), or run on into the rows ({@link #carry}). The screen
 * hears each step through {@link Listener} and stands itself there.
 */
final class SheetRise {

    /** Per second: how quickly the sheet settles, and the most a throw at its rest may stiffen it. */
    private static final float OMEGA = 22f;
    private static final float MAX_OMEGA = 60f;

    interface Listener {
        /** The sheet left its rest: {@link #moved} follows, then one {@link #landed}. */
        void lifted();

        /** The sheet moved to {@link #at()}. */
        void moved();

        /** The sheet stands at one of its two heights ({@link #raised()}). */
        void landed();
    }

    @NonNull private final Context mContext;
    @NonNull private final Listener mListener;
    private float mAt;
    private boolean mRaised;
    private boolean mMoving;
    @Nullable private ValueAnimator mSettle;

    SheetRise(@NonNull Context context, @NonNull Listener listener) {
        mContext = context;
        mListener = listener;
    }

    /** Where the sheet stands, 0 to 1. */
    float at() {
        return mAt;
    }

    /** The height the sheet rests at, or the one it last rested at or settles to while it moves. */
    boolean raised() {
        return mRaised;
    }

    /** Whether the sheet is off its rest: under a finger, or settling. */
    boolean moving() {
        return mMoving;
    }

    /** Whether the sheet settles by itself now. */
    boolean settling() {
        return mSettle != null;
    }

    /** Stands at a height at once, telling nobody: a screen built, or taken down. */
    void set(boolean raised) {
        stop();
        mMoving = false;
        mRaised = raised;
        mAt = raised ? 1f : 0f;
    }

    /** Stops a settle where it is, for a finger that caught it. */
    void hold() {
        stop();
    }

    /** Moves the sheet up by {@code px} of the {@code travel} px between its heights. */
    void drag(float px, float travel) {
        stop();
        if (travel <= 0f || px == 0f) return;
        to(mAt + px / travel);
    }

    /**
     * Lets the sheet settle at a height from where it stands, moving up at {@code velocity} px per
     * second, with {@code travel} px between the heights.
     */
    void settle(boolean raised, float velocity, float travel) {
        stop();
        mRaised = raised;
        float end = raised ? 1f : 0f;
        float from = (mAt - end) * travel;
        if (travel <= 0f || Math.abs(from) <= SettleSpring.PAGE_REST_PX) {
            land();
            return;
        }
        float time = AnimationSpeed.springTime(mContext);
        SettleSpring spring = SettleSpring.of(from, velocity, OMEGA / time, MAX_OMEGA / time);
        run(spring.durationMs(SettleSpring.PAGE_REST_PX),
            seconds -> end + spring.displacementAt(seconds) / travel, null);
    }

    /**
     * Raises the sheet on a flick up at {@code velocity} px per second that leaves {@code after} px
     * per second when it stands raised; {@code then} takes that on, with no stop in between.
     */
    void carry(float velocity, float after, float travel, @NonNull Runnable then) {
        stop();
        mRaised = true;
        float from = mAt;
        long duration = AnimationSpeed.isOff(mContext) ? 1L
            : Math.round(1000d * SheetDrag.carrySeconds(velocity, after));
        run(Math.max(1L, duration), seconds -> from + SheetDrag.carried(velocity, seconds) / travel, then);
    }

    private interface Curve {
        float at(float seconds);
    }

    private void run(long durationMs, @NonNull Curve curve, @Nullable Runnable then) {
        // The animator is the clock only; the curve says where the sheet stands.
        ValueAnimator settle = ValueAnimator.ofFloat(0f, 1f);
        settle.setDuration(durationMs);
        settle.setInterpolator(null);
        settle.addUpdateListener(animation -> {
            if (mSettle != animation) return;
            float fraction = animation.getAnimatedFraction();
            if (fraction < 1f) to(curve.at(fraction * durationMs / 1000f));
        });
        settle.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (mSettle != animation) return;
                mSettle = null;
                land();
                if (then != null) then.run();
            }
        });
        mSettle = settle;
        // Off its rest from now, not from the first frame: the screen placed in between stays here.
        lift();
        settle.start();
    }

    private void to(float at) {
        float next = Math.max(0f, Math.min(1f, at));
        if (next == mAt) return;
        mAt = next;
        lift();
        mListener.moved();
    }

    private void lift() {
        if (mMoving) return;
        mMoving = true;
        mListener.lifted();
    }

    private void land() {
        boolean moved = mMoving || mAt != (mRaised ? 1f : 0f);
        mMoving = false;
        mAt = mRaised ? 1f : 0f;
        if (moved) mListener.landed();
    }

    private void stop() {
        ValueAnimator settle = mSettle;
        mSettle = null;
        if (settle != null) settle.cancel();
    }
}
