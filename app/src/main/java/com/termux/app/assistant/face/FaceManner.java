package com.termux.app.assistant.face;

import com.termux.app.assistant.mood.MoodProjection;

/**
 * How the assistant wears a mood: Kindalive's muscles, held back to what suits someone at work.
 * The mouth opens only to speak, a smile stays small, and a brow says one thing: concern (its inner
 * end up) where the mood has the inner brow raised, a slight frown otherwise. Pure.
 */
public final class FaceManner {

    /** A smile up to here is worn as it is; the rest adds at most {@link #SMILE_MORE}. */
    static final float SMILE_FREE = 0.30f;
    static final float SMILE_MORE = 0.22f;

    private FaceManner() {
    }

    /** Writes how {@code mood} is worn into {@code out}; both in {@link MoodProjection} order. */
    public static void wear(float[] mood, float[] out) {
        System.arraycopy(mood, 0, out, 0, MoodProjection.MUSCLE_COUNT);
        float smile = mood[MoodProjection.LIP_CORNER_PULL];
        if (smile > SMILE_FREE) {
            smile = SMILE_FREE + SMILE_MORE * (float) (1 - Math.exp(-(smile - SMILE_FREE) / 0.2f));
        }
        out[MoodProjection.LIP_CORNER_PULL] = smile;
        out[MoodProjection.LIP_CORNER_DEPRESS] = Math.min(0.30f, mood[MoodProjection.LIP_CORNER_DEPRESS]);
        out[MoodProjection.JAW_OPEN] = 0f;
        out[MoodProjection.EYELID_UPPER_RAISE] = Math.min(0.24f, 0.6f * mood[MoodProjection.EYELID_UPPER_RAISE]);
        out[MoodProjection.EYELID_LOWER_TIGHTEN] = Math.min(0.24f, 0.8f * mood[MoodProjection.EYELID_LOWER_TIGHTEN]);
        float inner = mood[MoodProjection.BROW_INNER_RAISE];
        float lower = mood[MoodProjection.BROW_LOWER];
        out[MoodProjection.BROW_INNER_RAISE] = Math.max(0f, Math.min(0.55f, 1.7f * inner - 0.35f * lower));
        out[MoodProjection.BROW_LOWER] = Math.max(0f, 0.8f * (lower - 1.4f * inner));
        out[MoodProjection.BROW_OUTER_RAISE] = 0.6f * mood[MoodProjection.BROW_OUTER_RAISE];
    }
}
