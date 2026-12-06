package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import java.util.Locale;

/**
 * The Media tab's seek bar, pure: where playback stands now, the time under a point of the track
 * and back, and how a time is written.
 */
public final class MediaSeek {

    /** How often the times move on while shown and playing. */
    static final long TICK_MS = 1000L;
    /**
     * How much slower they move in lazy mode: the stats sampler's stretch ({@code
     * TermuxActivity.STATS_LAZY_MULTIPLIER}), the one docs/agents/performance.md names.
     */
    static final long LAZY_MULTIPLIER = 3L;
    /** The smallest step a key or an accessibility scroll moves playback by. */
    static final long MIN_STEP_MS = 5_000L;
    /** How many steps span a track: as a SeekBar's keys step a twentieth. */
    static final int STEPS = 20;

    private MediaSeek() {}

    /** The ticker's interval: {@link #TICK_MS}, stretched in lazy mode. */
    public static long tickMs(boolean lazy) {
        return lazy ? TICK_MS * LAZY_MULTIPLIER : TICK_MS;
    }

    /** How far one key press or accessibility scroll moves playback in a track of {@code durationMs}. */
    public static long stepMs(long durationMs) {
        return Math.max(MIN_STEP_MS, durationMs / STEPS);
    }

    /** {@code positionMs} moved by {@code deltaMs}, kept within the track. */
    public static long stepped(long positionMs, long deltaMs, long durationMs) {
        long at = Math.max(0L, positionMs + deltaMs);
        return durationMs > 0L ? Math.min(at, durationMs) : at;
    }

    /**
     * Where playback stands at {@code nowElapsedMs}: {@code positionMs} as reported at
     * {@code updatedAtElapsedMs}, counted forward while {@code playing} (when that time is known),
     * and never past {@code durationMs} when that is known.
     */
    public static long positionAt(long positionMs, long updatedAtElapsedMs, boolean playing, long durationMs,
                                  long nowElapsedMs) {
        long at = Math.max(0L, positionMs);
        if (playing && updatedAtElapsedMs > 0L && nowElapsedMs > updatedAtElapsedMs) {
            at += nowElapsedMs - updatedAtElapsedMs;
        }
        return durationMs > 0L ? Math.min(at, durationMs) : at;
    }

    /** How far along {@code positionMs} is, 0 to 1; 0 with no known duration. */
    public static float fractionOf(long positionMs, long durationMs) {
        if (durationMs <= 0L) return 0f;
        return Math.max(0f, Math.min(1f, positionMs / (float) durationMs));
    }

    /** How far along the track from {@code left} to {@code right} the point {@code x} is, 0 to 1. */
    public static float fractionAt(float x, float left, float right) {
        if (right <= left) return 0f;
        return Math.max(0f, Math.min(1f, (x - left) / (right - left)));
    }

    /** The time at {@code fraction} of {@code durationMs}, to the millisecond. */
    public static long timeAt(float fraction, long durationMs) {
        if (durationMs <= 0L) return 0L;
        return Math.round(Math.max(0f, Math.min(1f, fraction)) * (double) durationMs);
    }

    /** {@code ms} as a clock, whole seconds down: {@code 3:07}, or {@code 1:02:07} from an hour. */
    @NonNull
    public static String clock(long ms) {
        long seconds = Math.max(0L, ms) / 1000L;
        long hours = seconds / 3600L;
        long minutes = (seconds / 60L) % 60L;
        long rest = seconds % 60L;
        if (hours > 0L) return String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, rest);
        return String.format(Locale.ROOT, "%d:%02d", minutes, rest);
    }

    /**
     * What is left from {@code positionMs} to {@code durationMs}, as {@code -1:23}, whole seconds up,
     * so the elapsed and remaining clocks always add up to the length.
     */
    @NonNull
    public static String remaining(long positionMs, long durationMs) {
        long left = Math.max(0L, durationMs - Math.max(0L, positionMs));
        return "-" + clock((left + 999L) / 1000L * 1000L);
    }
}
