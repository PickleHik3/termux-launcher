package com.termux.app.tiling.desktop;

import android.animation.ValueAnimator;
import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.app.AnimationSpeed;

/**
 * How much of something shows, 0 to 1: it goes to where it is sent, in {@link StackMotion#fadeMs} or
 * a time of its own, from where it stands, and runs nothing at rest. Main thread.
 */
public final class Fade {

    @NonNull private final Context mContext;
    @NonNull private final Runnable mMoved;
    private float mNow;
    private float mTo;
    private ValueAnimator mMotion;

    /** {@code moved} runs whenever {@link #now} changed: draw again. */
    public Fade(@NonNull Context context, @NonNull Runnable moved) {
        mContext = context;
        mMoved = moved;
    }

    public float now() {
        return mNow;
    }

    /** Goes to {@code target} from where it stands; nothing when it is there or on its way. */
    public void to(float target) {
        go(target, StackMotion.fadeMs(mContext));
    }

    /** {@link #to(float)} in {@code durationMs} at the chosen Animation speed, for a fade with a pace of its own. */
    public void to(float target, long durationMs) {
        go(target, AnimationSpeed.scale(mContext, durationMs));
    }

    private void go(float target, long ms) {
        if (mTo == target) return;
        if (ms <= 0L) {
            set(target);
            return;
        }
        stop();
        mTo = target;
        ValueAnimator motion = ValueAnimator.ofFloat(mNow, target);
        motion.setDuration(ms);
        motion.addUpdateListener(a -> {
            if (mMotion != a) return;
            mNow = (float) a.getAnimatedValue();
            mMoved.run();
        });
        mMotion = motion;
        motion.start();
    }

    /** Stands at {@code at}, now. */
    public void set(float at) {
        stop();
        mTo = at;
        if (mNow == at) return;
        mNow = at;
        mMoved.run();
    }

    private void stop() {
        ValueAnimator motion = mMotion;
        mMotion = null;
        if (motion != null) motion.cancel();
    }
}
