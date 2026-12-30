package com.termux.app.assistant.link;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * One step of an agent's, said as a call of the Assistant's own tool that does the same. So it is judged, asked about and
 * shown as if the Assistant had made it. What none of them does has {@link #tool} "", and a line of its own.
 */
public final class AgentCall {
    @NonNull public final String tool;
    @NonNull public final JSONObject args;
    /** For what no tool of the Assistant's does: what it is, in the agent's words. */
    @NonNull public final String line;
    /** Whether that only looks. */
    public final boolean looks;

    private AgentCall(@NonNull String tool, @NonNull JSONObject args, @NonNull String line, boolean looks) {
        this.tool = tool;
        this.args = args;
        this.line = line;
        this.looks = looks;
    }

    /** {@code folder}: where it runs, null for where the agent works. */
    @NonNull
    static AgentCall command(@NonNull String command, @Nullable String folder) {
        return of("bash", args("command", folder == null ? command : "cd " + quoted(folder) + " && " + command));
    }

    @NonNull
    static AgentCall write(@NonNull String path, @NonNull String content) {
        return of("write", put(args("path", path), "content", content));
    }

    /** {@code changes}: what goes and what comes, pairs. */
    @NonNull
    static AgentCall edit(@NonNull String path, @NonNull String... changes) {
        JSONArray edits = new JSONArray();
        for (int i = 0; i + 1 < changes.length; i += 2) edits.put(put(args("oldText", changes[i]), "newText", changes[i + 1]));
        return of("edit", put(args("path", path), "edits", edits));
    }

    /** Reads or searches with {@code tool}; what it was given that is missing is left out. */
    @NonNull
    static AgentCall look(@NonNull String tool, @NonNull String path, @NonNull String pattern) {
        JSONObject args = new JSONObject();
        if (!path.isEmpty()) put(args, "path", path);
        if (!pattern.isEmpty()) put(args, "pattern", pattern);
        return of(tool, args);
    }

    /** What the Assistant has no tool for. */
    @NonNull
    static AgentCall other(@NonNull String name, @NonNull JSONObject input, boolean looks) {
        StringBuilder line = new StringBuilder(name);
        for (java.util.Iterator<String> keys = input.keys(); keys.hasNext(); ) {
            Object value = input.opt(keys.next());
            if (value == null || value == JSONObject.NULL || value.toString().trim().isEmpty()) continue;
            line.append(line.length() == name.length() ? ": " : ", ").append(value.toString().trim());
        }
        return new AgentCall("", input, line.toString(), looks);
    }

    @NonNull
    static AgentCall of(@NonNull String tool, @NonNull JSONObject args) {
        return new AgentCall(tool, args, "", false);
    }

    /** The same, with a file in {@code folder} named as from there. */
    @NonNull
    AgentCall from(@NonNull java.io.File folder) {
        String path = args.optString("path"), within = folder.getPath() + "/";
        if (tool.isEmpty() || !path.startsWith(within) || path.length() == within.length()) return this;
        JSONObject shorter = new JSONObject();
        for (java.util.Iterator<String> keys = args.keys(); keys.hasNext(); ) {
            String key = keys.next();
            put(shorter, key, args.opt(key));
        }
        return of(tool, put(shorter, "path", path.substring(within.length())));
    }

    /** {@code word} as a shell takes it for one. */
    @NonNull
    static String quoted(@NonNull String word) {
        return word.matches("[A-Za-z0-9_@%+=:,./-]+") ? word : "'" + word.replace("'", "'\\''") + "'";
    }

    @NonNull
    private static JSONObject args(@NonNull String name, @NonNull String value) {
        return put(new JSONObject(), name, value);
    }

    @NonNull
    static JSONObject put(@NonNull JSONObject into, @NonNull String name, @Nullable Object value) {
        try {
            return into.put(name, value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
