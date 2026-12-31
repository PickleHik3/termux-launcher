package com.termux.app.assistant;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.termux.app.assistant.link.CodingAgent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The models the user chose last, the newest first: the model list begins with them, wherever each comes from. */
final class UsedModels {
    /** The one in use, and five before it. */
    static final int MOST = 6;
    private static final String FILE = "assistant_models_used", USED = "used";

    private final SharedPreferences store;

    UsedModels(@NonNull Context context) {
        store = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    @NonNull
    static String online(@NonNull String id) {
        return "online " + id;
    }

    @NonNull
    static String local(@NonNull String id) {
        return "local " + id;
    }

    @NonNull
    static String of(@NonNull CodingAgent agent, @NonNull String model) {
        return agent.program + " " + model;
    }

    @NonNull
    List<String> all() {
        String kept = store.getString(USED, "");
        return kept.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(kept.split("\n")));
    }

    void use(@NonNull String one) {
        List<String> all = all();
        all.remove(one);
        all.add(0, one);
        store.edit().putString(USED, String.join("\n", all.subList(0, Math.min(MOST, all.size())))).apply();
    }
}
