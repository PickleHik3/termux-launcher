package com.termux.app.chrome.wallpaper;

import android.animation.TimeInterpolator;

import androidx.annotation.NonNull;

/**
 * The wallpaper picker's two moves, each an M3 Expressive spring of mass 1. A move runs for its
 * spring's 2% settle time and its curve is the spring's own step response, so a property animator
 * plays the spring exactly. Under reduced motion the caller runs neither.
 */
enum PickerMotion {
    /** The first launch's picker rising over the page, or falling away. */
    PAGE_RISE(0.8, 380),
    /** A sub-page (the Live grid, a scene's page) cross-fading with its parent. */
    PAGE_FADE(1.0, 1600);

    /** The 2% settle of a critically damped spring, in units of 1/ω. */
    private static final double CRITICAL_SETTLE = 5.83;

    private final double mDamping;
    private final double mFrequency;

    PickerMotion(double dampingRatio, double stiffness) {
        mDamping = dampingRatio;
        mFrequency = Math.sqrt(stiffness);
    }

    /** How long the move runs: the envelope's settle when underdamped, 5.83/ω when critical. */
    long durationMs() {
        double seconds = mDamping < 1.0 ? Math.log(1 / 0.02) / (mDamping * mFrequency)
            : CRITICAL_SETTLE / mFrequency;
        return Math.round(seconds * 1000.0);
    }

    /** The curve for a property animator over {@link #durationMs}. */
    @NonNull
    TimeInterpolator curve() {
        long settle = durationMs();
        return fraction -> fraction >= 1f ? 1f : (float) (1.0 - left(fraction * settle / 1000.0));
    }

    /** What is left of the way {@code seconds} into a move that started at rest. */
    private double left(double seconds) {
        if (mDamping < 1.0) {
            double damped = mFrequency * Math.sqrt(1 - mDamping * mDamping);
            return Math.exp(-mDamping * mFrequency * seconds)
                * (Math.cos(damped * seconds)
                    + mDamping * mFrequency / damped * Math.sin(damped * seconds));
        }
        return (1 + mFrequency * seconds) * Math.exp(-mFrequency * seconds);
    }
}
