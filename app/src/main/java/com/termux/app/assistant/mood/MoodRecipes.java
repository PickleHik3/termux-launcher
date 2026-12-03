/*
 * Adapted from Kindalive (https://github.com/smithandrewjohn/kindalive), emotions/projection.py
 * (the emotion weights) and engine/validator.py (the 0.5 delta limit).
 * Copyright (c) 2026 Andrew Smith. MIT License.
 */
package com.termux.app.assistant.mood;

import androidx.annotation.NonNull;

/**
 * What each emotion word of a {@link MoodTag} does to the chemistry: one recipe of instant impulses
 * at strength 1, derived from Kindalive's emotion weights as
 * {@code 0.5 * weight / largest |weight|} rounded to 0.05, deltas under 0.1 dropped. A tag applies
 * {@code delta * strength}, summed per chemical across its pairs and clamped to [-0.5, 0.5].
 * Chemical indices are {@link MoodChemicals}'; no import of the engine.
 */
public final class MoodRecipes {
    public static final float MAX_DELTA = 0.5f;
    public static final int CHEMICALS = 8;

    /** Row per emotion ({@link MoodTag#EMOTIONS}), column per chemical ({@link MoodChemicals}). */
    private static final float[][] RECIPES = new float[MoodTag.EMOTIONS.length][CHEMICALS];

    static {
        float[] happiness = RECIPES[MoodTag.HAPPINESS];
        happiness[MoodChemicals.DOPAMINE] = 0.5f;
        happiness[MoodChemicals.SEROTONIN] = 0.5f;
        happiness[MoodChemicals.OXYTOCIN] = 0.2f;
        happiness[MoodChemicals.CORTISOL] = -0.3f;
        happiness[MoodChemicals.ENDORPHINS] = 0.2f;

        float[] excitement = RECIPES[MoodTag.EXCITEMENT];
        excitement[MoodChemicals.DOPAMINE] = 0.4f;
        excitement[MoodChemicals.TESTOSTERONE] = 0.2f;
        excitement[MoodChemicals.ADRENALINE] = 0.5f;

        float[] anger = RECIPES[MoodTag.ANGER];
        anger[MoodChemicals.TESTOSTERONE] = 0.5f;
        anger[MoodChemicals.CORTISOL] = 0.5f;
        anger[MoodChemicals.ADRENALINE] = 0.45f;
        anger[MoodChemicals.GABA] = -0.45f;

        float[] calm = RECIPES[MoodTag.CALM];
        calm[MoodChemicals.SEROTONIN] = 0.4f;
        calm[MoodChemicals.OXYTOCIN] = 0.2f;
        calm[MoodChemicals.CORTISOL] = -0.15f;
        calm[MoodChemicals.ADRENALINE] = -0.3f;
        calm[MoodChemicals.GABA] = 0.5f;

        float[] bonding = RECIPES[MoodTag.BONDING];
        bonding[MoodChemicals.SEROTONIN] = 0.3f;
        bonding[MoodChemicals.OXYTOCIN] = 0.5f;
        bonding[MoodChemicals.ENDORPHINS] = 0.2f;

        float[] anxiety = RECIPES[MoodTag.ANXIETY];
        anxiety[MoodChemicals.SEROTONIN] = -0.2f;
        anxiety[MoodChemicals.TESTOSTERONE] = 0.3f;
        anxiety[MoodChemicals.CORTISOL] = 0.5f;
        anxiety[MoodChemicals.ADRENALINE] = 0.45f;
        anxiety[MoodChemicals.GABA] = -0.45f;

        float[] sadness = RECIPES[MoodTag.SADNESS];
        sadness[MoodChemicals.DOPAMINE] = -0.4f;
        sadness[MoodChemicals.SEROTONIN] = -0.35f;
        sadness[MoodChemicals.OXYTOCIN] = -0.35f;
        sadness[MoodChemicals.CORTISOL] = 0.5f;

        float[] euphoria = RECIPES[MoodTag.EUPHORIA];
        euphoria[MoodChemicals.DOPAMINE] = 0.5f;
        euphoria[MoodChemicals.OXYTOCIN] = 0.35f;
        euphoria[MoodChemicals.ADRENALINE] = 0.35f;
        euphoria[MoodChemicals.ENDORPHINS] = 0.5f;
    }

    private MoodRecipes() {
    }

    /** The recipe delta of {@code chemical} for {@code emotion} at strength 1. */
    public static float delta(int emotion, int chemical) {
        return RECIPES[emotion][chemical];
    }

    /**
     * Fills {@code deltas} (length {@link #CHEMICALS}, {@link MoodChemicals} order) with the tag's
     * impulses: zero for a chemical it does not touch. Allocation free.
     */
    public static void expand(@NonNull MoodTag tag, @NonNull float[] deltas) {
        for (int c = 0; c < deltas.length; c++) deltas[c] = 0f;
        for (int p = 0; p < tag.count; p++) {
            float[] recipe = RECIPES[tag.emotion(p)];
            float strength = tag.strength(p);
            for (int c = 0; c < recipe.length && c < deltas.length; c++) deltas[c] += recipe[c] * strength;
        }
        for (int c = 0; c < deltas.length; c++) {
            if (deltas[c] > MAX_DELTA) deltas[c] = MAX_DELTA;
            else if (deltas[c] < -MAX_DELTA) deltas[c] = -MAX_DELTA;
        }
    }
}
