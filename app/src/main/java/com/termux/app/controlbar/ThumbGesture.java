package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * What a press on the bar's four-arrow button is (the thumb switcher, Terl spec B), pure. A press
 * still down {@link #HOLD_MS} after it landed is a hold, whatever it travelled: the joystick and
 * its pills come up, and a finger already pushed past the joystick's deflection steps at once.
 * Lifted before that, a press that stayed within {@link #TAP_SLOP_DP} is a tap (navigation mode),
 * one that travelled at least {@link #FLICK_DP} is a flick (one step its way, no UI), and anything
 * between is nothing, so a half-made flick never toggles navigation mode.
 */
public final class ThumbGesture {

    /** A tap's most travel, in dp. */
    public static final float TAP_SLOP_DP = 8f;
    /** A flick's least travel, in dp. */
    public static final float FLICK_DP = 24f;
    /** How long a press stays down before it is a hold, in ms; a flick lifts before it. */
    public static final long HOLD_MS = 250L;

    /** What a press lifted before the hold was. */
    public enum Kind { TAP, FLICK, NONE }

    private ThumbGesture() {
    }

    /** Whether a press that landed at {@code downMs} is a hold at {@code nowMs}, still down. */
    public static boolean holds(long downMs, long nowMs) {
        return nowMs - downMs >= HOLD_MS;
    }

    /**
     * What a press lifted before the hold, having travelled ({@code dx}, {@code dy}) px, was;
     * {@code slopPx} and {@code flickPx} are {@link #TAP_SLOP_DP} and {@link #FLICK_DP} in px.
     */
    @NonNull
    public static Kind onLift(float dx, float dy, float slopPx, float flickPx) {
        double travel = Math.hypot(dx, dy);
        if (travel <= slopPx) return Kind.TAP;
        if (travel >= flickPx) return Kind.FLICK;
        return Kind.NONE;
    }

    /**
     * Whether a finger that has travelled ({@code dx}, {@code dy}) px since it landed, still down,
     * has made a flick: it follows the finger, wherever it now is, not the button's bounds.
     */
    public static boolean flicks(float dx, float dy, float flickPx) {
        return Math.hypot(dx, dy) >= flickPx;
    }

    /** The way a flick of ({@code dx}, {@code dy}) steps: its longer axis. */
    @NonNull
    public static JoystickSteps.Dir direction(float dx, float dy) {
        return JoystickSteps.dirOf(dx, dy);
    }
}
