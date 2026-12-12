package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * What a press on the bar's four-arrow button is (the thumb switcher, Trmx spec B), pure. Lifted,
 * a press that stayed within {@link #TAP_SLOP_DP} is a tap (navigation mode), one that travelled
 * at least {@link #FLICK_DP} is a flick (one step its way, no UI), and anything between is nothing,
 * so a half-made flick never toggles navigation mode. A press that stays down is the bar's hold
 * (Overview), on the bar's own long-press delay.
 */
public final class ThumbGesture {

    /** A tap's most travel, in dp. */
    public static final float TAP_SLOP_DP = 8f;
    /** A flick's least travel, in dp. */
    public static final float FLICK_DP = 24f;
    /** What a lifted press was. */
    public enum Kind { TAP, FLICK, NONE }

    private ThumbGesture() {
    }

    /**
     * What a lifted press, having travelled ({@code dx}, {@code dy}) px, was;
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
