package com.termux.app.tiling.desktop;

import android.animation.ValueAnimator;

import androidx.annotation.NonNull;

/**
 * How much of something shows, 0 to 1: it goes to where it is sent in {@link StackMotion#FADE_MS}
 * from where it stands, and runs nothing at rest. Main thread.
 */
final class Fade {

    @NonNull private final Runnable mMoved;
    private float mNow;
    private float mTo;
    private ValueAnimator mMotion;

    /** {@code moved} runs whenever {@link #now} changed: draw again. */
    Fade(@NonNull Runnable moved) {
        mMoved = moved;
    }

    float now() {
        return mNow;
    }

    /** Goes to {@code target} from where it stands; nothing when it is there or on its way. */
    void to(float target) {
        if (mTo == target) return;
        stop();
        mTo = target;
        ValueAnimator motion = ValueAnimator.ofFloat(mNow, target);
        motion.setDuration(StackMotion.FADE_MS);
        motion.addUpdateListener(a -> {
            if (mMotion != a) return;
            mNow = (float) a.getAnimatedValue();
            mMoved.run();
        });
        mMotion = motion;
        motion.start();
    }

    /** Stands at {@code at}, now. */
    void set(float at) {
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
