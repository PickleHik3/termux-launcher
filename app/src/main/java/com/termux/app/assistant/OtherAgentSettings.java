package com.termux.app.assistant;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.link.CodingAgent;

import java.util.ArrayList;
import java.util.List;

/**
 * Whether other coding agents may be used, and which the user talks with. In a file of its own and no launcher setting: what can change those,
 * {@code launcherctl} and the Assistant's own tool among them, must not switch this on.
 */
public final class OtherAgentSettings {
    private static final String FILE = "assistant_agents", ON = "on", PICKED = "picked";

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

    /** The one new chats are held with; null for the Assistant. */
    @Nullable
    public CodingAgent picked() {
        String name = isOn() ? store.getString(PICKED, null) : null;
        return name == null ? null : CodingAgent.of(name);
    }

    public void setPicked(@Nullable CodingAgent agent) {
        store.edit().putString(PICKED, agent == null ? null : agent.program).apply();
    }

    /** The names of those the user has. */
    @NonNull
    public static List<String> installed() {
        List<String> out = new ArrayList<>();
        for (CodingAgent each : present()) out.add(each.title);
        return out;
    }

    /** Those the user has. Off the main thread. */
    @NonNull
    static List<CodingAgent> present() {
        List<CodingAgent> out = new ArrayList<>();
        for (CodingAgent each : CodingAgent.values()) if (AssistantBash.program(each.program) != null) out.add(each);
        return out;
    }
}
