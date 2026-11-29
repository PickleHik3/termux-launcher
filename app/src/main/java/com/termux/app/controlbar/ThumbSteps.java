package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * Where one step of the thumb switcher lands (Terl spec B), pure: up is the place above, down the
 * place below (places top to bottom, Home first, as the stack orders them), left and right the
 * previous and next window in the place. Edges stop: nothing wraps.
 */
public final class ThumbSteps {

    private ThumbSteps() {
    }

    /** Each place's focused window index; -1 for none. */
    public interface Focus {
        int of(int place);
    }

    /** Where a step lands: the place, and the window in it (-1 for none). */
    public static final class Target {
        public final int place;
        public final int window;
        /** Whether the step moved anywhere: false at an edge. */
        public final boolean moved;
        /** Whether it moved to another place (the window is then that place's focused one). */
        public final boolean placeChanged;

        Target(int place, int window, boolean moved, boolean placeChanged) {
            this.place = place;
            this.window = window;
            this.moved = moved;
            this.placeChanged = placeChanged;
        }
    }

    /** The place {@code delta} steps from {@code current} among {@code count}; {@code current} at an edge. */
    public static int place(int current, int count, int delta) {
        if (count <= 0) return -1;
        int at = clamp(current, 0, count - 1);
        int next = at + delta;
        return next < 0 || next >= count ? at : next;
    }

    /**
     * The window {@code delta} steps from {@code current} among {@code count}; {@code current} at an
     * edge. From no window (-1), right enters at the first and left at the last.
     */
    public static int window(int current, int count, int delta) {
        if (count <= 0) return -1;
        if (current < 0 || current >= count) return delta > 0 ? 0 : delta < 0 ? count - 1 : -1;
        int next = current + delta;
        return next < 0 || next >= count ? current : next;
    }

    /**
     * Where step {@code dir} lands from place {@code place} of {@code places}, on window
     * {@code window} of its {@code windows}; a place step lands on the reached place's focused
     * window ({@code focus}).
     */
    @NonNull
    public static Target of(@NonNull JoystickSteps.Dir dir, int place, int places, int window, int windows,
                            @NonNull Focus focus) {
        switch (dir) {
            case UP:
            case DOWN: {
                int next = place(place, places, dir == JoystickSteps.Dir.UP ? -1 : 1);
                if (next < 0 || next == place) return new Target(place, window, false, false);
                return new Target(next, focus.of(next), true, true);
            }
            case LEFT:
            case RIGHT: {
                int next = window(window, windows, dir == JoystickSteps.Dir.LEFT ? -1 : 1);
                return new Target(place, next, next != window, false);
            }
            default:
                return new Target(place, window, false, false);
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : Math.min(v, hi);
    }
}
