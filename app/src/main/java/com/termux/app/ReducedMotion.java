package com.termux.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.provider.Settings;

import androidx.annotation.NonNull;

/**
 * Whether the phone has been told to calm its animations.
 *
 * <p>One reading of the system's animator scale, shared by everything that has to answer the
 * question: the launcher's own chrome, and the help overlay's gesture demonstration, which draws a
 * static cue instead of a moving finger when it is on.
 */
public final class ReducedMotion {

    private ReducedMotion() {}

    /**
     * True when the phone's animator duration scale is turned down (below 1) or off (0): the
     * launcher then swaps big moves for simple fades. The one rule; every reduced-motion check
     * asks it. The in-app Animation speed setting is separate.
     */
    public static boolean isEnabled(@NonNull Context context) {
        if (com.termux.app.window.AtOnce.on()) return true;
        try {
            return isReduced(Settings.Global.getFloat(context.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Whether anything moves by itself now: animations are on and at full speed on the phone, and on in the app. */
    public static boolean mayMove(@NonNull Context context) {
        return ValueAnimator.areAnimatorsEnabled() && !AnimationSpeed.isOff(context) && !isEnabled(context);
    }

    /** The rule on a scale: anything below normal speed is reduced (a bad number is not). */
    static boolean isReduced(float animatorDurationScale) {
        return animatorDurationScale < 1f;
    }
}
