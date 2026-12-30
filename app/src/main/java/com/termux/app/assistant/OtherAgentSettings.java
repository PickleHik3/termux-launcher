package com.termux.app.assistant;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.termux.app.assistant.link.CodingAgent;

import java.util.ArrayList;
import java.util.List;

/**
 * Whether work may be given to other coding agents. In a file of its own and no launcher setting: what can change those,
 * {@code launcherctl} and the Assistant's own tool among them, must not switch this on.
 */
public final class OtherAgentSettings {
    private static final String FILE = "assistant_agents", ON = "on";

    private final SharedPreferences store;

    public OtherAgentSettings(@NonNull Context context) {
        store = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public boolean isOn() {
        return store.getBoolean(ON, false);
    }

    public void setOn(boolean on) {
        store.edit().putBoolean(ON, on).apply();
    }

    /** The names of those the user has. */
    @NonNull
    public static List<String> installed() {
        List<String> out = new ArrayList<>();
        for (CodingAgent each : CodingAgent.values()) if (AssistantBash.program(each.program) != null) out.add(each.title);
        return out;
    }
}
