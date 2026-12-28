package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;

import java.util.Locale;

/**
 * How many tokens an online model takes, told from its name: no server says it in a way all of them
 * share. A guess that is too small costs an early summary; one too large costs a refused request, so
 * a name nobody knows gets the small one.
 */
public final class AgentWindow {
    /** For a model nothing is known about: what the small models people serve themselves take. */
    public static final int UNKNOWN = 32_000;
    /** More is never sent, whatever the model takes: a request this long is already slow and dear. */
    public static final int MOST = 200_000;

    private AgentWindow() {
    }

    public static int of(@NonNull String modelId) {
        String id = modelId.toLowerCase(Locale.ROOT);
        if (has(id, "claude", "gemini", "gpt-4.1", "gpt-5", "o3", "o4", "grok-4", "grok-code")) return MOST;
        if (has(id, "gpt-4o", "gpt-4-turbo", "o1", "deepseek", "kimi", "glm", "qwen3", "qwen-max", "qwen-plus", "grok",
            "llama-3.3", "llama-4", "llama3.3", "mistral-large", "mistral-medium", "codestral", "devstral", "minimax", "gpt-oss")) return 128_000;
        return UNKNOWN;
    }

    private static boolean has(String id, String... names) {
        for (String name : names) if (id.contains(name)) return true;
        return false;
    }
}
