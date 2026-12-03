/*
 * Adapted from Kindalive (https://github.com/smithandrewjohn/kindalive), engine/chemicals.py.
 * Copyright (c) 2026 Andrew Smith. MIT License.
 */
package com.termux.app.assistant.mood;

/**
 * The eight chemicals of the mood model, in Kindalive's order, with their species-default
 * baselines and half-lives (seconds, before the page's scale). Index order is fixed: the
 * projections and the tag recipes read it.
 */
public final class MoodChemicals {

    public static final int DOPAMINE = 0;
    public static final int SEROTONIN = 1;
    public static final int OXYTOCIN = 2;
    public static final int TESTOSTERONE = 3;
    public static final int CORTISOL = 4;
    public static final int ADRENALINE = 5;
    public static final int ENDORPHINS = 6;
    public static final int GABA = 7;
    public static final int COUNT = 8;

    private static final String[] NAMES = {
        "dopamine", "serotonin", "oxytocin", "testosterone",
        "cortisol", "adrenaline", "endorphins", "gaba"
    };

    private static final float[] BASELINES = {
        0.3f, 0.5f, 0.2f, 0.3f, 0.2f, 0.1f, 0.2f, 0.4f
    };

    private static final float[] HALF_LIVES_S = {
        1200f, 14400f, 1800f, 7200f, 3600f, 180f, 1800f, 3600f
    };

    private MoodChemicals() {
    }

    public static String name(int chemical) {
        return NAMES[chemical];
    }

    public static float baseline(int chemical) {
        return BASELINES[chemical];
    }

    public static float halfLifeSeconds(int chemical) {
        return HALF_LIVES_S[chemical];
    }

    /** Case-insensitive lookup by name; -1 for null or unknown. Allocates nothing. */
    public static int parse(String name) {
        if (name == null) {
            return -1;
        }
        for (int i = 0; i < COUNT; i++) {
            if (NAMES[i].equalsIgnoreCase(name)) {
                return i;
            }
        }
        return -1;
    }
}
