/*
 * Adapted from Kindalive (https://github.com/smithandrewjohn/kindalive),
 * emotions/projection.py and expression/face.py.
 * Copyright (c) 2026 Andrew Smith. MIT License.
 */
package com.termux.app.assistant.mood;

import static com.termux.app.assistant.mood.MoodChemicals.ADRENALINE;
import static com.termux.app.assistant.mood.MoodChemicals.CORTISOL;
import static com.termux.app.assistant.mood.MoodChemicals.DOPAMINE;
import static com.termux.app.assistant.mood.MoodChemicals.ENDORPHINS;
import static com.termux.app.assistant.mood.MoodChemicals.GABA;
import static com.termux.app.assistant.mood.MoodChemicals.OXYTOCIN;
import static com.termux.app.assistant.mood.MoodChemicals.SEROTONIN;
import static com.termux.app.assistant.mood.MoodChemicals.TESTOSTERONE;

/**
 * Weighted sums of the chemicals: twelve face muscles, each clamped to [0, 1].
 * A term is {@code weight * level}, or, when inverted, {@code weight * max(0, baseline - level)}.
 * The index order below is fixed; the face raster reads it.
 */
public final class MoodProjection {

    public static final int BROW_INNER_RAISE = 0;
    public static final int BROW_OUTER_RAISE = 1;
    public static final int BROW_LOWER = 2;
    public static final int EYELID_UPPER_RAISE = 3;
    public static final int EYELID_LOWER_TIGHTEN = 4;
    public static final int CHEEK_RAISE = 5;
    public static final int NOSE_WRINKLE = 6;
    public static final int LIP_CORNER_PULL = 7;
    public static final int LIP_CORNER_DEPRESS = 8;
    public static final int JAW_OPEN = 9;
    public static final int LIP_PUCKER = 10;
    public static final int LIP_PRESS = 11;
    public static final int MUSCLE_COUNT = 12;

    // Dense [output][chemical] weights; a zero weight is no term. Inverted terms are flagged.
    private static final float[][] MUSCLE_W = new float[MUSCLE_COUNT][MoodChemicals.COUNT];
    private static final boolean[][] MUSCLE_INV = new boolean[MUSCLE_COUNT][MoodChemicals.COUNT];

    static {
        float[][] w = MUSCLE_W;
        boolean[][] inv = MUSCLE_INV;
        term(w, inv, BROW_INNER_RAISE, CORTISOL, 0.40f, false);
        term(w, inv, BROW_INNER_RAISE, DOPAMINE, 0.35f, true);
        term(w, inv, BROW_INNER_RAISE, SEROTONIN, 0.25f, true);
        term(w, inv, BROW_INNER_RAISE, GABA, -0.10f, false);

        term(w, inv, BROW_OUTER_RAISE, ADRENALINE, 0.50f, false);
        term(w, inv, BROW_OUTER_RAISE, DOPAMINE, 0.20f, false);
        term(w, inv, BROW_OUTER_RAISE, GABA, -0.10f, false);

        term(w, inv, BROW_LOWER, TESTOSTERONE, 0.35f, false);
        term(w, inv, BROW_LOWER, CORTISOL, 0.30f, false);
        term(w, inv, BROW_LOWER, ADRENALINE, 0.20f, false);
        term(w, inv, BROW_LOWER, GABA, -0.20f, false);
        term(w, inv, BROW_LOWER, SEROTONIN, -0.10f, false);

        term(w, inv, EYELID_UPPER_RAISE, ADRENALINE, 0.55f, false);
        term(w, inv, EYELID_UPPER_RAISE, CORTISOL, 0.25f, false);
        term(w, inv, EYELID_UPPER_RAISE, DOPAMINE, 0.15f, false);
        term(w, inv, EYELID_UPPER_RAISE, GABA, -0.20f, false);

        term(w, inv, EYELID_LOWER_TIGHTEN, CORTISOL, 0.35f, false);
        term(w, inv, EYELID_LOWER_TIGHTEN, TESTOSTERONE, 0.25f, false);
        term(w, inv, EYELID_LOWER_TIGHTEN, ADRENALINE, 0.20f, false);
        term(w, inv, EYELID_LOWER_TIGHTEN, GABA, -0.15f, false);

        term(w, inv, CHEEK_RAISE, DOPAMINE, 0.45f, false);
        term(w, inv, CHEEK_RAISE, ENDORPHINS, 0.30f, false);
        term(w, inv, CHEEK_RAISE, OXYTOCIN, 0.20f, false);
        term(w, inv, CHEEK_RAISE, CORTISOL, -0.20f, false);

        term(w, inv, NOSE_WRINKLE, TESTOSTERONE, 0.30f, false);
        term(w, inv, NOSE_WRINKLE, CORTISOL, 0.30f, false);
        term(w, inv, NOSE_WRINKLE, ADRENALINE, 0.15f, false);
        term(w, inv, NOSE_WRINKLE, GABA, -0.20f, false);

        term(w, inv, LIP_CORNER_PULL, DOPAMINE, 0.40f, false);
        term(w, inv, LIP_CORNER_PULL, ENDORPHINS, 0.30f, false);
        term(w, inv, LIP_CORNER_PULL, SEROTONIN, 0.20f, false);
        term(w, inv, LIP_CORNER_PULL, OXYTOCIN, 0.15f, false);
        term(w, inv, LIP_CORNER_PULL, CORTISOL, -0.25f, false);

        term(w, inv, LIP_CORNER_DEPRESS, CORTISOL, 0.45f, false);
        term(w, inv, LIP_CORNER_DEPRESS, DOPAMINE, 0.35f, true);
        term(w, inv, LIP_CORNER_DEPRESS, SEROTONIN, 0.25f, true);
        term(w, inv, LIP_CORNER_DEPRESS, ENDORPHINS, -0.15f, false);

        term(w, inv, JAW_OPEN, ADRENALINE, 0.40f, false);
        term(w, inv, JAW_OPEN, DOPAMINE, 0.25f, false);
        term(w, inv, JAW_OPEN, ENDORPHINS, 0.15f, false);
        term(w, inv, JAW_OPEN, GABA, -0.15f, false);
        term(w, inv, JAW_OPEN, CORTISOL, -0.10f, false);

        term(w, inv, LIP_PUCKER, OXYTOCIN, 0.50f, false);
        term(w, inv, LIP_PUCKER, ENDORPHINS, 0.20f, false);
        term(w, inv, LIP_PUCKER, CORTISOL, -0.10f, false);

        term(w, inv, LIP_PRESS, TESTOSTERONE, 0.35f, false);
        term(w, inv, LIP_PRESS, CORTISOL, 0.25f, false);
        term(w, inv, LIP_PRESS, GABA, 0.15f, false);
        term(w, inv, LIP_PRESS, ENDORPHINS, -0.10f, false);
    }

    private MoodProjection() {
    }

    private static void term(float[][] w, boolean[][] inv, int out, int chemical, float weight,
        boolean inverted) {
        w[out][chemical] = weight;
        inv[out][chemical] = inverted;
    }

    /** Twelve muscles into {@code out} (length at least {@link #MUSCLE_COUNT}). */
    public static void muscles(MoodEngine engine, float[] out) {
        project(engine, MUSCLE_W, MUSCLE_INV, MUSCLE_COUNT, out);
    }

    private static void project(MoodEngine engine, float[][] w, boolean[][] inv, int count,
        float[] out) {
        for (int o = 0; o < count; o++) {
            double sum = 0.0;
            for (int c = 0; c < MoodChemicals.COUNT; c++) {
                float weight = w[o][c];
                if (weight == 0f) {
                    continue;
                }
                if (inv[o][c]) {
                    sum += weight * Math.max(0f, engine.baseline(c) - engine.level(c));
                } else {
                    sum += weight * engine.level(c);
                }
            }
            out[o] = (float) Math.max(0.0, Math.min(1.0, sum));
        }
    }
}
