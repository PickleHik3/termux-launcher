package com.termux.app.assistant.mood;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Whether a model is asked for a mood tag. Every model is, except the ones on {@link #GATED}: ids
 * measured on the phone not to take the tag (fewer than 16 of 20 plain prompts ending in a
 * well-formed tag, a tag before or inside the answer, or a worse or slower answer). A gated model
 * gets no tag line and the bot runs on app events alone. The list starts empty.
 */
public final class MoodTagGate {
    /** Model ids, as the request is served with them. */
    static final String[] GATED = {};

    private MoodTagGate() {
    }

    /** True when {@code modelId} is asked for a tag; a null or empty id is. */
    public static boolean asks(@Nullable String modelId) {
        return asks(modelId, GATED);
    }

    static boolean asks(@Nullable String modelId, @NonNull String[] gated) {
        if (modelId == null || modelId.isEmpty()) return true;
        for (String id : gated) {
            if (id.equals(modelId)) return false;
        }
        return true;
    }
}
