package com.termux.app.assistant.face;

/**
 * The face's controls at one instant, ported from the generator's {@code Params}. Mutable and
 * reused: the timeline and morph write into a caller-owned instance, the raster reads it. Fields
 * are public because they are read per frame; nothing here allocates after construction.
 */
public final class FaceParams {
    public static final int HERO = 17;
    public static final int MINI = 9;
    public static final int BAR_COUNT = 7;

    /** Grid width in cells: {@link #HERO} (17 x 13) or {@link #MINI} (9 x 7). */
    public int width = HERO;
    public double energy = .8;
    public double mood = .6;
    /** Attention in -1..1; follow is the same vector delayed, for the eye sockets. */
    public double gazeX, gazeY, followX, followY;
    /** 0 unobstructed, 1 closed. */
    public double lidL, lidR;
    public double mouthWidth = 4.2;
    public double mouthX = 8;
    public double skew;
    public double jaw;
    public double voice;
    public double meter;
    public final double[] bars = {1, 3, 2, 5, 3, 4, 1};
    public double happy;
    public double cheek;
    public double brow;
    public double spark;
    public double sleep;
    /** Time at which the destination loop is at its frame zero. */
    public double sparkEpoch, sleepEpoch;

    public static int heightOf(int width) {
        return width == MINI ? 7 : 13;
    }

    public FaceParams reset() {
        width = HERO;
        energy = .8;
        mood = .6;
        gazeX = gazeY = followX = followY = 0;
        lidL = lidR = 0;
        mouthWidth = 4.2;
        mouthX = 8;
        skew = jaw = voice = meter = 0;
        bars[0] = 1; bars[1] = 3; bars[2] = 2; bars[3] = 5; bars[4] = 3; bars[5] = 4; bars[6] = 1;
        happy = cheek = brow = spark = sleep = 0;
        sparkEpoch = sleepEpoch = 0;
        return this;
    }

    public FaceParams set(FaceParams o) {
        width = o.width;
        energy = o.energy;
        mood = o.mood;
        gazeX = o.gazeX;
        gazeY = o.gazeY;
        followX = o.followX;
        followY = o.followY;
        lidL = o.lidL;
        lidR = o.lidR;
        mouthWidth = o.mouthWidth;
        mouthX = o.mouthX;
        skew = o.skew;
        jaw = o.jaw;
        voice = o.voice;
        meter = o.meter;
        System.arraycopy(o.bars, 0, bars, 0, BAR_COUNT);
        happy = o.happy;
        cheek = o.cheek;
        brow = o.brow;
        spark = o.spark;
        sleep = o.sleep;
        sparkEpoch = o.sparkEpoch;
        sleepEpoch = o.sleepEpoch;
        return this;
    }

    /**
     * Linear blend of every control, {@code out = a + (b - a) * w}; epochs and width come from
     * {@code a}. {@code out} may be {@code a} or {@code b}. For shaped transitions use
     * {@link FaceMorph#morph}.
     */
    public static void mix(FaceParams a, FaceParams b, double w, FaceParams out) {
        out.energy = a.energy + (b.energy - a.energy) * w;
        out.mood = a.mood + (b.mood - a.mood) * w;
        out.gazeX = a.gazeX + (b.gazeX - a.gazeX) * w;
        out.gazeY = a.gazeY + (b.gazeY - a.gazeY) * w;
        out.followX = a.followX + (b.followX - a.followX) * w;
        out.followY = a.followY + (b.followY - a.followY) * w;
        out.lidL = a.lidL + (b.lidL - a.lidL) * w;
        out.lidR = a.lidR + (b.lidR - a.lidR) * w;
        out.mouthWidth = a.mouthWidth + (b.mouthWidth - a.mouthWidth) * w;
        out.mouthX = a.mouthX + (b.mouthX - a.mouthX) * w;
        out.skew = a.skew + (b.skew - a.skew) * w;
        out.jaw = a.jaw + (b.jaw - a.jaw) * w;
        out.voice = a.voice + (b.voice - a.voice) * w;
        out.meter = a.meter + (b.meter - a.meter) * w;
        for (int i = 0; i < BAR_COUNT; i++) out.bars[i] = a.bars[i] + (b.bars[i] - a.bars[i]) * w;
        out.happy = a.happy + (b.happy - a.happy) * w;
        out.cheek = a.cheek + (b.cheek - a.cheek) * w;
        out.brow = a.brow + (b.brow - a.brow) * w;
        out.spark = a.spark + (b.spark - a.spark) * w;
        out.sleep = a.sleep + (b.sleep - a.sleep) * w;
        out.width = a.width;
        out.sparkEpoch = a.sparkEpoch;
        out.sleepEpoch = a.sleepEpoch;
    }
}
