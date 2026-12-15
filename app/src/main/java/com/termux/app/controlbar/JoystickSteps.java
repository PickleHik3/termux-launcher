package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/** The way a step goes: a flick on the bar's four-arrow button, a swipe on the Dock. Pure. */
public final class JoystickSteps {

    /** A step's way. */
    public enum Dir { NONE, UP, DOWN, LEFT, RIGHT }

    private JoystickSteps() {
    }

    /** The way a travel of ({@code dx}, {@code dy}) points: its longer axis; NONE for no travel. */
    @NonNull
    public static Dir dirOf(float dx, float dy) {
        if (dx == 0f && dy == 0f) return Dir.NONE;
        return Math.abs(dx) >= Math.abs(dy) ? (dx < 0 ? Dir.LEFT : Dir.RIGHT)
            : (dy < 0 ? Dir.UP : Dir.DOWN);
    }
}
