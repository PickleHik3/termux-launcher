package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;

/**
 * Whether an online model answers the Assistant as an agent, and the words its prompt opens with:
 * what the Assistant and its page in Settings both have to know.
 */
public final class AgentAnswers {
    /** The Assistant page's own preferences. */
    public static final String PREFS = "assistant_page";
    /** The preference that turns agent answers on, while they are being built. */
    public static final String KEY_ENABLED = "agent";

    /** The opening the user may change in Settings; {@code %s} is the app's name. */
    private static final String OPENING =
        "You are an assistant running on the user's Android phone inside %s, a home screen built around a Termux terminal. "
            + "Help with what they ask: answer questions, look things up, read and change files, run commands.";

    private AgentAnswers() {
    }

    public static boolean enabled(@NonNull Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false);
    }

    /** Whether anything reads the agent's settings now: it is on, and there is an online model. */
    public static boolean configurable(@NonNull Context context) {
        return enabled(context) && new TaiRemoteSettings(context).isConfigured();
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
