package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.chrome.LazyCadence;

import java.util.Locale;

/**
 * The Media tab's seek bar, pure: where playback stands now, the time under a point of the track
 * and back, and how a time is written.
 */
public final class MediaSeek {

    /** How often the times move on while shown and playing. */
    static final long TICK_MS = 1000L;
    /** How much slower they move in lazy mode: {@link LazyCadence}, the stretch the stats sampler uses too. */
    static final long LAZY_MULTIPLIER = LazyCadence.MULTIPLIER;
    /** What {@link #positionAt} returns while the position is not known. */
    static final long UNKNOWN = -1L;
    /** How far past the track's ends a touch still counts as on it, dp. */
    static final float TRACK_SLOP_X_DP = 8f;
    /** How far above and below the track line a touch still counts as on it, dp. */
    static final float TRACK_SLOP_Y_DP = 14f;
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
     * {@code updatedAtElapsedMs}, counted forward at the reported {@code speed} (0 while paused or
     * buffering, so it holds; when the report time is known), and never past {@code durationMs} when
     * that is known. A position the session did not report ({@code known} false) stays
     * {@link #UNKNOWN}: it is not counted up from 0.
     */
    public static long positionAt(long positionMs, boolean known, long updatedAtElapsedMs, float speed,
                                  long durationMs, long nowElapsedMs) {
        if (!known) return UNKNOWN;
        long at = Math.max(0L, positionMs);
        if (speed > 0f && updatedAtElapsedMs > 0L && nowElapsedMs > updatedAtElapsedMs) {
            at += Math.round((nowElapsedMs - updatedAtElapsedMs) * (double) speed);
        }
        return durationMs > 0L ? Math.min(at, durationMs) : at;
    }

    /**
     * Whether a touch at ({@code x}, {@code y}) is on the drawn track from {@code left} to
     * {@code right} on the line {@code cy}, with {@code slopX} past its ends and {@code slopY} above
     * and below. A collapsed track ({@code right <= left}) takes no touch, and neither do the times
     * either side of it.
     */
    public static boolean onTrack(float x, float y, float left, float right, float cy, float slopX, float slopY) {
        if (right <= left) return false;
        return x >= left - slopX && x <= right + slopX && Math.abs(y - cy) <= slopY;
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
