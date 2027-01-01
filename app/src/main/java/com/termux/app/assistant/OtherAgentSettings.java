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
    private static final String FILE = "assistant_agents", ON = "on", PICKED = "picked", COMING = "coming", MODEL = "model", EFFORT = "effort";

    private final SharedPreferences store;

    public OtherAgentSettings(@NonNull Context context) {
        store = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public boolean isOn() {
        return store.getBoolean(ON, false);
    }

    public void setOn(boolean on) {
        SharedPreferences.Editor edit = store.edit().putBoolean(ON, on);
        // One that is still being installed must not switch it on again.
        if (!on) edit.remove(COMING);
        edit.apply();
    }

    /** Whether the launcher may show that there are others: unless the user switched them off. */
    boolean mayOffer() {
        return isOn() || !store.contains(ON);
    }

    /** The one that is to answer once it is installed; null for none. */
    @Nullable
    CodingAgent coming() {
        String name = store.getString(COMING, null);
        return name == null ? null : CodingAgent.of(name);
    }

    void setComing(@Nullable CodingAgent agent) {
        store.edit().putString(COMING, agent == null ? null : agent.program).apply();
    }

    /** {@code agent} is there. It answers from now on where the user asked for that, and chose no other meanwhile. */
    boolean arrives(@NonNull CodingAgent agent) {
        if (coming() != agent) return false;
        setOn(true);
        setPicked(new AgentPick(agent, null, null));
        return true;
    }

    /** What new chats are held with; null for the Assistant. */
    @Nullable
    AgentPick picked() {
        String name = isOn() ? store.getString(PICKED, null) : null;
        CodingAgent kind = name == null ? null : CodingAgent.of(name);
        return kind == null ? null : new AgentPick(kind, store.getString(MODEL, null), store.getString(EFFORT, null));
    }

    void setPicked(@Nullable AgentPick pick) {
        store.edit().remove(COMING).putString(PICKED, pick == null ? null : pick.kind.program).putString(MODEL, pick == null ? null : pick.model)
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
