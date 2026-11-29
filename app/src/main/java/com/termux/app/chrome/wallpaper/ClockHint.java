package com.termux.app.chrome.wallpaper;

/**
 * When the making screen's preview shows the wallpaper clock's whole outline over the subject: a
 * clock mostly hidden behind the subject cannot be placed by its few visible fragments, so while
 * the user drags its size or height, and for a moment after they change any of its choices, the
 * whole clock shows at {@link #STRENGTH} over the front, then fades back to the true cut. At rest
 * nothing shows and nothing repaints.
 */
final class ClockHint {
    /** How strongly the hidden part of the clock shows (0..1 of the clock's own ink). */
    static final float STRENGTH = 0.45f;
    /** How long the outline stays after a change or the end of a drag. */
    static final long HOLD_MS = 900L;
    /** How long it then takes to fade away. */
    static final long FADE_MS = 400L;
    /** No change yet. */
    static final long NEVER = Long.MIN_VALUE;

    private ClockHint() {}

    /** The outline's strength at {@code nowMs}: full while dragging or held, then fading, else 0. */
    static float strength(long nowMs, long changedMs, boolean dragging) {
        if (dragging) return STRENGTH;
        if (changedMs == NEVER) return 0f;
        long since = nowMs - changedMs;
        if (since <= HOLD_MS) return STRENGTH;
        if (since >= HOLD_MS + FADE_MS) return 0f;
        return STRENGTH * (1f - (float) (since - HOLD_MS) / FADE_MS);
    }

    /**
     * When the preview must draw again for the outline to move on: 0 for the next frame (fading),
     * the wait until the fade starts (held), or -1 for never (dragging redraws on each change; at
     * rest nothing changes).
     */
    static long nextDrawInMs(long nowMs, long changedMs, boolean dragging) {
        if (dragging || changedMs == NEVER) return -1L;
        long since = nowMs - changedMs;
        if (since < HOLD_MS) return HOLD_MS - since;
        if (since < HOLD_MS + FADE_MS) return 0L;
        return -1L;
    }
}
