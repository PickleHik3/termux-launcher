package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * How many tokens an online model takes. No server says it in a way all of them share, so it is
 * looked up by the model's name in a list taken from pi's catalog ({@code model-windows.json},
 * written by {@code scripts/update-model-windows.py}). A model the list does not know gets what pi
 * gives one: {@link #UNKNOWN}. A guess that is too large costs one refused request, after which the
 * chat is summed up and sent again; the user can also say the window themselves.
 */
public final class AgentWindow {
    /** For a model nothing is known about, as pi has it. */
    public static final int UNKNOWN = 128_000;

    private final Map<String, Integer> windows;

    public AgentWindow(@NonNull Map<String, Integer> windows) {
        this.windows = windows;
    }

    /** The list as the script writes it; what cannot be read is an empty list. */
    @NonNull
    public static AgentWindow parse(@NonNull String json) {
        Map<String, Integer> windows = new HashMap<>();
        try {
            JSONObject listed = new JSONObject(json).getJSONObject("windows");
            for (Iterator<String> names = listed.keys(); names.hasNext(); ) {
                String name = names.next();
                int window = listed.optInt(name, 0);
                if (window > 0) windows.put(name, window);
            }
        } catch (JSONException e) {
            windows.clear();
        }
        return new AgentWindow(windows);
    }

    /**
     * The window of {@code modelId} as a service names it: {@code z-ai/glm-5.4},
     * {@code claude-sonnet-5-5-20260101}, {@code qwen3.8-27b:thinking}. The provider before the last
     * slash and a variant after a colon say nothing of the window; a name that goes on after a
     * listed one (a date, a flavour) is that model.
     */
    public int of(@NonNull String modelId) {
        String name = modelId.toLowerCase(Locale.ROOT).trim();
        while (name.startsWith("~")) name = name.substring(1);
        int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        int colon = name.indexOf(':');
        if (colon >= 0) name = name.substring(0, colon);
        Integer exact = windows.get(name);
        if (exact != null) return exact;
        // The longest listed name it begins with, ended at a break: "gpt-5.5-pro" is not "gpt-5.5".
        for (int end = name.length() - 1; end > 0; end--) {
            char c = name.charAt(end);
            if (c != '-' && c != '.' && c != '_' && c != '@') continue;
            Integer known = windows.get(name.substring(0, end));
            if (known != null) return known;
        }
        return UNKNOWN;
    }
}
