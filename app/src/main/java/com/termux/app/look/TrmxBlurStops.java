package com.termux.app.look;

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.preferences.FrostStops;

/**
 * Trmx's Blur moves in Frost's eight stops (ADR 0017 §4, {@link FrostStops}) and carries its grain
 * with it: every surface's Blur is one of eight radii, which is what the wallpaper blur cache holds,
 * and the grain the glass wears is that stop's, so there is no grain of its own to set.
 *
 * <p>Blur is still stored in dp under its old keys; a stored number between stops reads as the
 * nearest stop's radius ({@link #snap}), the lower one on a tie. The Blur rows of edit mode run a
 * track over Frost's curve (0 to 100) with a tick at each stop and read "n of 8".</p>
 */
public final class TrmxBlurStops {

    private TrmxBlurStops() { }

    /** How many stops Blur has. */
    public static final int COUNT = FrostStops.COUNT;

    /** The Blur slider's track: Frost's curve positions, 0 to 100. */
    public static final int TRACK_MAX = FrostStops.POSITION_MAX;

    /** The stop (0 to {@link #COUNT} - 1) whose radius is nearest {@code blurDp}, the lower on a tie. */
    public static int stopOf(int blurDp) {
        return FrostStops.nearestStopByBlur(blurDp);
    }

    /** A stop's radius in dp. */
    public static int blurDpOf(int stop) {
        return FrostStops.blurDpFor(stop);
    }

    /** The radius {@code blurDp} is kept as: its nearest stop's. */
    public static int snap(int blurDp) {
        return blurDpOf(stopOf(blurDp));
    }

    /** A Grain stop that follows Blur: the look store's while none is set. */
    public static final int GRAIN_FOLLOWS_BLUR = -1;

    /** The grain of {@code blurDp}'s own stop, in percent (none at no blur). */
    public static int grainPercent(int blurDp) {
        return FrostStops.grainPercentFor(stopOf(blurDp));
    }

    /**
     * The grain the glass wears at {@code blurDp}, in percent: {@code grainStop}'s when it is a
     * stop, else {@code blurDp}'s own ({@link #GRAIN_FOLLOWS_BLUR}).
     */
    public static int grainPercent(int blurDp, int grainStop) {
        return grainStop >= 0 && grainStop < COUNT ? FrostStops.grainPercentFor(grainStop)
            : grainPercent(blurDp);
    }

    /** The "n" of "n of 8": the stop counted from 1. */
    public static int number(int blurDp) {
        return stopOf(blurDp) + 1;
    }

    /** Where each stop's tick stands along the track, 0 to 1, in stop order. */
    @NonNull
    public static float[] tickFractions() {
        float[] ticks = new float[COUNT];
        for (int stop = 0; stop < COUNT; stop++) {
            ticks[stop] = FrostStops.positionOf(stop) / (float) TRACK_MAX;
        }
        return ticks;
    }

    /** The track position {@code blurDp} shows at: its stop's tick. */
    public static int progressOf(int blurDp) {
        return FrostStops.positionOf(stopOf(blurDp));
    }

    /** The radius a drag (or a tap) to track position {@code progress} lands on: the nearest tick's. */
    public static int dragged(int progress) {
        return blurDpOf(FrostStops.nearestStop(progress));
    }

    /**
     * The radius a key press lands on: one stop from {@code blurDp} toward the track position the
     * press asked for, whatever the slider's key increment; none past either end.
     */
    public static int stepped(int blurDp, int progress) {
        int stop = stopOf(blurDp);
        int at = FrostStops.positionOf(stop);
        if (progress > at) stop++;
        else if (progress < at) stop--;
        return blurDpOf(FrostStops.clampStop(stop));
    }
}
