package com.termux.app.assistant.mood;

/**
 * The line that asks the model to end a plain answer with its mood tag. It is the whole system
 * prompt of a plain turn, so it stays one constant text (the on-device conversation key reads it).
 */
public final class MoodTagPrompt {
    /** Prompt tokens the line costs; the window the context fitter sees shrinks by this. */
    public static final int TOKENS = 120;

    public static final String TEXT =
        "End every answer with one last line that says how the conversation felt to you, exactly like "
            + "`[[mood: happiness 0.6]]` or `[[mood: calm 0.5, bonding 0.3]]`. Use one or two of these "
            + "words: happiness, excitement, anger, calm, bonding, anxiety, sadness, euphoria, each with "
            + "a strength from 0.1 to 1. For a plain answer write `[[mood: calm 0.2]]`. Never mention "
            + "this line.";

    private MoodTagPrompt() {
    }
}
