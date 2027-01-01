package com.termux.app.assistant.link;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * What one kind of agent says and is told, a JSON object a line. It is told of the agent's lines one at a time, on one
 * thread; {@link #interrupt} comes from any.
 */
abstract class AgentWire {
    /** What starts a conversation. */
    static final class Start {
        @NonNull final File folder;
        /** The user's own name for a model; null for the agent's choice. */
        @Nullable final String model;
        /** How hard it is to think, one of {@link AgentModel#efforts}; null for the agent's choice. */
        @Nullable final String effort;
        /** The conversation to go on with; null for a new one. */
        @Nullable final String session;
        /** The first number of its version; 0 where the kind is spoken with alike in all. */
        final int version;
        /** What it is to know of where it answers. It comes after the user's own instructions and takes the place of none. */
        @Nullable final String told;

        Start(@NonNull File folder, @Nullable String model, @Nullable String effort, @Nullable String session, int version, @Nullable String told) {
            this.folder = folder;
            this.model = model;
            this.effort = effort;
            this.session = session;
            this.version = version;
            this.told = told;
        }
    }

    interface Out {
        void send(@NonNull JSONObject message) throws IOException;
    }

    @NonNull final Start start;
    /** Set before anything is asked of it. */
    Out out;
    /** Why it will not open the conversation, by the first thing it refused; null while nothing says so. It may run on, and answers nothing any more. */
    @Nullable AgentEnd unopened;
    /** Something was said since the last step, and a new piece of text begins: a paragraph of its own. */
    private boolean spoke, fresh;

    AgentWire(@NonNull Start start) {
        this.start = start;
    }

    /** The words after the program's own name. */
    @NonNull abstract List<String> words();

    /** What it is started with besides Termux's environment. */
    @NonNull
    Map<String, String> environment() {
        return Collections.emptyMap();
    }

    /** The first thing said to it. */
    abstract void open() throws IOException;

    /** Begins a turn. */
    abstract void ask(@NonNull String text) throws IOException;

    /** Takes one line. How the turn ended, or null while it goes on. */
    @Nullable abstract AgentEnd read(@NonNull JSONObject message, @NonNull AgentHost host) throws IOException;

    /** Nothing came for {@code forMs}: how the turn ended after all, or null while something may come. */
    @Nullable
    AgentEnd silent(long forMs) {
        return null;
    }

    /** Asks it to stop the turn. */
    abstract void interrupt() throws IOException;

    /** Sends {@code text} into the running turn, for after the step at hand; false when this kind takes nothing then. */
    boolean steer(@NonNull String text) throws IOException {
        return false;
    }

    /** What was steered in and not taken: it is asked once the turn has ended. Told once. */
    @NonNull
    List<String> returned() {
        return Collections.emptyList();
    }

    // ---- for the kinds ----

    /** Another piece of text begins. */
    final void block() {
        fresh = true;
    }

    final void say(@NonNull AgentHost host, @NonNull String words) {
        if (words.isEmpty()) return;
        host.says(fresh && spoke ? "\n\n" + words : words);
        fresh = false;
        spoke = true;
    }

    final void begin(@NonNull AgentHost host, @NonNull String id, @NonNull AgentCall call) {
        spoke = false;
        host.begins(id, call.from(start.folder));
    }

    /** Why it may not do that, null when it may; see {@link AgentHost#refuses}. */
    @Nullable
    final String refused(@NonNull AgentHost host, @NonNull String id, @NonNull AgentCall call) {
        return host.refuses(id, call.from(start.folder));
    }

    /** Whether anything was said since the last step. */
    final boolean spoke() {
        return spoke;
    }

    final void turnBegins() {
        spoke = false;
        fresh = false;
    }

    @NonNull
    static JSONObject json(@NonNull Object... pairs) {
        JSONObject out = new JSONObject();
        for (int i = 0; i + 1 < pairs.length; i += 2) AgentCall.put(out, (String) pairs[i], pairs[i + 1]);
        return out;
    }

    /** {@code name} of {@code from}; empty when there is no such object. */
    @NonNull
    static JSONObject in(@NonNull JSONObject from, @NonNull String name) {
        JSONObject found = from.optJSONObject(name);
        return found == null ? new JSONObject() : found;
    }

    /** A text, "" for none: a JSON null is none. */
    @NonNull
    static String text(@NonNull JSONObject from, @NonNull String name) {
        Object value = from.opt(name);
        return value == null || value == JSONObject.NULL ? "" : value.toString();
    }

    @NonNull
    static List<JSONObject> list(@Nullable JSONArray from) {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; from != null && i < from.length(); i++) if (from.optJSONObject(i) != null) out.add(from.optJSONObject(i));
        return out;
    }

    /** The texts of a list of {@code {type: text, text: …}}, or the text itself. */
    @NonNull
    static String words(@Nullable Object content) {
        if (content instanceof String) return (String) content;
        StringBuilder out = new StringBuilder();
        for (JSONObject each : list(content instanceof JSONArray ? (JSONArray) content : null)) {
            if (out.length() > 0 && each.has("text")) out.append('\n');
            out.append(text(each, "text"));
        }
        return out.toString();
    }
}
