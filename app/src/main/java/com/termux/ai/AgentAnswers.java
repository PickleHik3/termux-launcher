package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;

/**
 * Whether an online model may answer the Assistant as an agent, and the words its prompt opens with:
 * what the Assistant and its page in Settings both have to know.
 */
public final class AgentAnswers {
    /** The Assistant page's own preferences. */
    public static final String PREFS = "assistant_page";

    /** The opening the user may change in Settings; {@code %s} is the app's name. */
    private static final String OPENING =
        "You are an assistant running on the user's Android phone inside %s, a home screen built around a Termux terminal. "
            + "Help with what they ask: answer questions, look things up, read and change files, run commands.";

    /**
     * What Moods on the face adds to the prompt: the line an answer ends with, which {@code MoodTag} reads and the
     * page's face wears. English for every user, as all the model is told.
     */
    public static final String MOODS = "<mood>\n"
        + "The face on the screen wears your mood. End every answer, the sad and serious ones too, with one last line "
        + "that says how the conversation felt to you, exactly like this:\n"
        + "[[mood: happiness 0.6, bonding 0.3]]\n"
        + "Use one or two of these words: happiness, excitement, anger, calm, bonding, anxiety, sadness, euphoria. "
        + "The strength goes from 0.1, barely felt, to 1, overwhelming; a plain answer is calm 0.2. "
        + "The app hides this line, so never mention it.\n"
        + "</mood>";

    private AgentAnswers() {
    }

    /** Whether anything reads the agent's settings now: there is an online model. */
    public static boolean configurable(@NonNull Context context) {
        return new TaiRemoteSettings(context).isConfigured();
    }

    /** What the app calls itself, to the model as on the phone. */
    @NonNull
    public static String appName(@NonNull Context context) {
        return String.valueOf(context.getApplicationInfo().loadLabel(context.getPackageManager()));
    }

    /** The app's own opening of the prompt. */
    @NonNull
    public static String opening(@NonNull String appName) {
        return OPENING.replace("%s", appName);
    }
}
