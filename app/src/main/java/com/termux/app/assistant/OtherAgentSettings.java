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
    private static final String FILE = "assistant_agents", ON = "on", PICKED = "picked", MODEL = "model", EFFORT = "effort";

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

    /** What new chats are held with; null for the Assistant. */
    @Nullable
    AgentPick picked() {
        String name = isOn() ? store.getString(PICKED, null) : null;
        CodingAgent kind = name == null ? null : CodingAgent.of(name);
        return kind == null ? null : new AgentPick(kind, store.getString(MODEL, null), store.getString(EFFORT, null));
    }

    void setPicked(@Nullable AgentPick pick) {
        store.edit().putString(PICKED, pick == null ? null : pick.kind.program).putString(MODEL, pick == null ? null : pick.model)
            .putString(EFFORT, pick == null ? null : pick.effort).apply();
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
