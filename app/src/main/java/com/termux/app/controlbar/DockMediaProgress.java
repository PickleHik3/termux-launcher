package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.statusbar.TopPaneMediaState;

/**
 * How far a track has played, for Now playing's progress line, and when the line next moves a
 * pixel. Pure: the line is redrawn only when it would look different, never every frame.
 */
final class DockMediaProgress {

    /** The line is never redrawn more often than this, ms. */
    static final long LEAST_TICK_MS = 500L;
    /** Nor less often than this while it plays, ms. */
    static final long MOST_TICK_MS = 5000L;

    private DockMediaProgress() {}

    /** The share played at {@code nowElapsedMs} (the elapsed-realtime clock), 0 to 1; 0 when the length is not known. */
    static float fraction(@NonNull TopPaneMediaState state, long nowElapsedMs) {
        if (state.durationMs <= 0L || !state.positionKnown) return 0f;
        long position = state.positionMs;
        if (moving(state) && state.positionUpdatedAtElapsedMs > 0L) {
            position += (long) ((nowElapsedMs - state.positionUpdatedAtElapsedMs) * state.speed);
        }
        return Math.max(0f, Math.min(1f, position / (float) state.durationMs));
    }

    /** Whether the position moves on its own now: playing, not waiting, at a known speed. */
    static boolean moving(@NonNull TopPaneMediaState state) {
        return state.playing && !state.waiting && state.speed > 0f && state.positionKnown && state.durationMs > 0L;
    }

    /**
     * How long until a line {@code widthPx} long moves by a pixel at {@code nowElapsedMs}; -1 when
     * it does not move. Kept
     * between {@link #LEAST_TICK_MS} and {@link #MOST_TICK_MS}.
     */
    static long nextTickMs(@NonNull TopPaneMediaState state, float widthPx, long nowElapsedMs) {
        // Without the report's time the line cannot count on; at the end it has nowhere to go.
        if (!moving(state) || widthPx <= 0f || state.positionUpdatedAtElapsedMs <= 0L
            || fraction(state, nowElapsedMs) >= 1f) return -1L;
        long perPixel = (long) (state.durationMs / (widthPx * state.speed));
        return Math.max(LEAST_TICK_MS, Math.min(MOST_TICK_MS, perPixel));
    }
}
