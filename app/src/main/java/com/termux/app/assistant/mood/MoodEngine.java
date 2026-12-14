/*
 * Adapted from Kindalive (https://github.com/smithandrewjohn/kindalive),
 * engine/neurochemical_engine.py, engine/interactions.py and engine/impulse.py.
 * Copyright (c) 2026 Andrew Smith. MIT License.
 */
package com.termux.app.assistant.mood;

import java.util.Arrays;

/**
 * The mood chemistry: eight levels in [0, 1] that decay to baselines by half-life, interact, and
 * take instant or sustained impulses. A pure state with no clock of its own: time passes only in
 * {@link #advance}. Allocates nothing after construction.
 */
public final class MoodEngine {

    /** Every half-life divided by 24 on the page, so a mood fades in minutes, not hours. */
    public static final float PAGE_HALF_LIFE_SCALE = 1f / 24f;

    /** Impulse source meaning "never saturates". */
    public static final int NO_SOURCE = -1;
    public static final int SOURCES = 8;
    public static final int DRIP_POOL = 16;

    /** Longest sub-step, seconds (neurochemical_engine.py MAX_SUB_STEP). */
    static final double MAX_SUB_STEP_S = 0.5;
    /** Past this much time at once, decay is applied in closed form and interactions are skipped. */
    static final double CATCH_UP_S = 600.0;
    static final double SATURATION_WINDOW_S = 300.0;
    static final double SATURATION_DAMPENING = 0.3;
    private static final int RING = 8;

    private static final double K_CORTISOL_SEROTONIN = 0.03;
    private static final double K_GABA_ADRENALINE = 0.15;
    private static final double K_TESTOSTERONE_ADRENALINE = 0.015;
    private static final double K_ADRENALINE_GABA = 0.30;
    private static final double K_OXYTOCIN_CORTISOL = 0.30;
    private static final double GABA_FLOOR_FRAC = 0.5;
    private static final double CORTISOL_DRIFT_UP_ABOVE = 0.7;
    private static final double CORTISOL_DRIFT_DOWN_BELOW = 0.15;
    private static final double BASELINE_MIN = 0.1;
    private static final double BASELINE_MAX = 0.5;

    private final float[] levels = new float[MoodChemicals.COUNT];
    private final float[] baselines = new float[MoodChemicals.COUNT];
    private final double[] halfLives = new double[MoodChemicals.COUNT];

    private final int[] dripChemical = new int[DRIP_POOL];
    private final float[] dripRate = new float[DRIP_POOL];
    private final float[] dripLeft = new float[DRIP_POOL];
    private int dripCount;

    private final double[] satTimes = new double[SOURCES * RING];
    private final int[] satHead = new int[SOURCES];

    private double timeS;

    public MoodEngine() {
        this(1f);
    }

    public MoodEngine(float halfLifeScale) {
        for (int i = 0; i < MoodChemicals.COUNT; i++) {
            baselines[i] = MoodChemicals.baseline(i);
            levels[i] = baselines[i];
            halfLives[i] = (double) MoodChemicals.halfLifeSeconds(i) * halfLifeScale;
        }
        Arrays.fill(satTimes, Double.NEGATIVE_INFINITY);
    }

    public float level(int chemical) {
        return levels[chemical];
    }

    public float baseline(int chemical) {
        return baselines[chemical];
    }

    /** Seconds advanced since construction; the clock saturation reads. */
    public double timeSeconds() {
        return timeS;
    }

    public int activeDrips() {
        return dripCount;
    }

    /**
     * Applies an impulse. {@code durationS} 0 or less adds {@code delta} at once; more drips
     * {@code delta / durationS} per second. A {@code source} in [0, SOURCES) is saturated:
     * scaled by 1 / (1 + 0.3 n), n its count in the last 300 s. Unknown chemicals are ignored.
     */
    public void impulse(int chemical, float delta, float durationS, int source) {
        if (chemical < 0 || chemical >= MoodChemicals.COUNT) {
            return;
        }
        double effective = delta * saturate(source);
        if (durationS > 0f) {
            addDrip(chemical, (float) effective, durationS);
        } else {
            levels[chemical] = clamp01(levels[chemical] + effective);
        }
    }

    /**
     * Records one event of {@code source} and returns its factor, 1 / (1 + 0.3 n). For an event
     * with several impulses: call once, scale each delta, and pass {@link #NO_SOURCE}, so the
     * event does not saturate against itself. 1 for no source.
     */
    public double saturate(int source) {
        if (source < 0 || source >= SOURCES) {
            return 1.0;
        }
        int base = source * RING;
        int count = 0;
        for (int i = 0; i < RING; i++) {
            if (timeS - satTimes[base + i] < SATURATION_WINDOW_S) {
                count++;
            }
        }
        satTimes[base + satHead[source]] = timeS;
        satHead[source] = (satHead[source] + 1) % RING;
        return 1.0 / (1.0 + count * SATURATION_DAMPENING);
    }

    private void addDrip(int chemical, float delta, float durationS) {
        int slot = dripCount;
        if (slot == DRIP_POOL) {
            slot = 0;
            for (int i = 1; i < DRIP_POOL; i++) {
                if (dripLeft[i] < dripLeft[slot]) {
                    slot = i;
                }
            }
        } else {
            dripCount++;
        }
        dripChemical[slot] = chemical;
        dripRate[slot] = delta / durationS;
        dripLeft[slot] = durationS;
    }

    /** Moves time forward by {@code dtS} seconds; zero, negative or NaN does nothing. */
    public void advance(double dtS) {
        if (!(dtS > 0.0)) {
            return;
        }
        timeS += dtS;
        if (dtS > CATCH_UP_S) {
            catchUp(dtS);
            return;
        }
        double remaining = dtS;
        while (remaining > 1e-9) {
            double step = Math.min(remaining, MAX_SUB_STEP_S);
            subStep(step);
            remaining -= step;
        }
    }

    /** Drips what is left, then closed-form decay per chemical; interactions are skipped. */
    private void catchUp(double dtS) {
        drip(dtS);
        for (int i = 0; i < MoodChemicals.COUNT; i++) {
            double b = baselines[i];
            levels[i] = clamp01(b + (levels[i] - b) * Math.pow(2.0, -dtS / halfLives[i]));
        }
    }

    private void drip(double dt) {
        int kept = 0;
        for (int i = 0; i < dripCount; i++) {
            double dripDt = Math.min(dt, dripLeft[i]);
            if (dripDt > 0) {
                int c = dripChemical[i];
                levels[c] = clamp01(levels[c] + dripRate[i] * dripDt);
                dripLeft[i] -= (float) dripDt;
            }
            if (dripLeft[i] > 1e-6f) {
                if (kept != i) {
                    dripChemical[kept] = dripChemical[i];
                    dripRate[kept] = dripRate[i];
                    dripLeft[kept] = dripLeft[i];
                }
                kept++;
            }
        }
        dripCount = kept;
    }

    private void subStep(double dt) {
        drip(dt);
        for (int i = 0; i < MoodChemicals.COUNT; i++) {
            double b = baselines[i];
            double factor = 1.0 - Math.pow(2.0, -dt / halfLives[i]);
            levels[i] = (float) (levels[i] + (b - levels[i]) * factor);
        }
        interact(dt);
        for (int i = 0; i < MoodChemicals.COUNT; i++) {
            levels[i] = clamp01(levels[i]);
        }
    }

    /** interactions.py: every rule reads the snapshot taken after decay. */
    private void interact(double dt) {
        double cortisol = levels[MoodChemicals.CORTISOL];
        double serotonin = levels[MoodChemicals.SEROTONIN];
        double gaba = levels[MoodChemicals.GABA];
        double adrenaline = levels[MoodChemicals.ADRENALINE];
        double testosterone = levels[MoodChemicals.TESTOSTERONE];
        double oxytocin = levels[MoodChemicals.OXYTOCIN];

        double cortisolExcess = Math.max(0.0, cortisol - baselines[MoodChemicals.CORTISOL]);
        double adrenalineExcess = Math.max(0.0, adrenaline - baselines[MoodChemicals.ADRENALINE]);
        double testosteroneExcess =
            Math.max(0.0, testosterone - baselines[MoodChemicals.TESTOSTERONE]);
        double gabaFloor = GABA_FLOOR_FRAC * baselines[MoodChemicals.GABA];

        double dSerotonin = -cortisolExcess * K_CORTISOL_SEROTONIN * dt;
        double dAdrenaline = -gaba * K_GABA_ADRENALINE * adrenalineExcess * dt
            + testosteroneExcess * K_TESTOSTERONE_ADRENALINE * dt;
        double dGaba = -adrenalineExcess * K_ADRENALINE_GABA * Math.max(0.0, gaba - gabaFloor) * dt;
        double dCortisol = -oxytocin * K_OXYTOCIN_CORTISOL * cortisolExcess * dt;

        levels[MoodChemicals.SEROTONIN] = clamp01(serotonin + dSerotonin);
        levels[MoodChemicals.ADRENALINE] = clamp01(adrenaline + dAdrenaline);
        levels[MoodChemicals.GABA] = clamp01(gaba + dGaba);
        levels[MoodChemicals.CORTISOL] = clamp01(cortisol + dCortisol);

        // Rules 6 and 7: chronic stress raises the cortisol baseline, recovery lowers it.
        double b = baselines[MoodChemicals.CORTISOL];
        if (cortisol > CORTISOL_DRIFT_UP_ABOVE) {
            b += 0.001 * dt;
        }
        if (cortisol < CORTISOL_DRIFT_DOWN_BELOW) {
            b -= 0.0005 * dt;
        }
        baselines[MoodChemicals.CORTISOL] =
            (float) Math.max(BASELINE_MIN, Math.min(BASELINE_MAX, b));
    }

    private static float clamp01(double v) {
        return (float) Math.max(0.0, Math.min(1.0, v));
    }
}
