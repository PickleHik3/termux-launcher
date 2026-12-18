package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.AgentResume;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What runs in a terminal pane (#366): the program as the system last read it, and for an agent in
 * {@link AgentResume} the conversation it reported (#367). A pane keeps it in the stack's saved
 * form, so a saved Workspace or a launcher restart that finds the pane's shell gone starts it again
 * ({@code WorkspaceRestore}). Immutable; a command the saved form could not carry safely is no
 * program at all.
 */
public final class PaneProgram {

    /** The most words a kept command has. */
    public static final int MAX_ARGUMENTS = 64;
    /** The most characters a kept command has, all its words together. */
    public static final int MAX_LENGTH = 8192;

    /** The program and its arguments, as read; never empty. */
    @NonNull public final List<String> command;
    /** The agent whose conversation {@link #agentSession} is, or null. */
    @Nullable public final String agent;
    /** The conversation the agent reported, a plain id; null when none was. */
    @Nullable public final String agentSession;

    private PaneProgram(@NonNull List<String> command, @Nullable String agent, @Nullable String agentSession) {
        this.command = Collections.unmodifiableList(new ArrayList<>(command));
        this.agent = agent;
        this.agentSession = agentSession;
    }

    /**
     * The program a shell runs, {@code command} as read (empty: the shell itself, no program), with
     * the conversation agent {@code agent} last reported in it, kept only while that agent is what
     * runs. Null for no program or one the saved form will not carry.
     */
    @Nullable
    public static PaneProgram of(@NonNull List<String> command, @Nullable String agent,
                                 @Nullable String agentSession) {
        if (!carries(command)) return null;
        String session = AgentResume.sessionToSave(command, agent, agentSession);
        return new PaneProgram(command, session == null ? null : agent, session);
    }

    private static boolean carries(@NonNull List<String> command) {
        if (command.isEmpty() || command.size() > MAX_ARGUMENTS) return false;
        int length = 0;
        for (String word : command) {
            if (word == null || word.indexOf('\0') >= 0) return false;
            length += word.length();
        }
        return !command.get(0).isEmpty() && length <= MAX_LENGTH;
    }

    @NonNull
    JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject();
        JSONArray argv = new JSONArray();
        for (String word : command) argv.put(word);
        json.put("argv", argv);
        if (agent != null) json.put("agent", agent);
        if (agentSession != null) json.put("session", agentSession);
        return json;
    }

    /** {@link #toJson}'s form read back through {@link #of}; null for none or anything unreadable. */
    @Nullable
    static PaneProgram fromJson(@Nullable JSONObject json) {
        JSONArray argv = json == null ? null : json.optJSONArray("argv");
        if (argv == null) return null;
        List<String> command = new ArrayList<>(argv.length());
        for (int i = 0; i < argv.length(); i++) {
            Object word = argv.opt(i);
            if (!(word instanceof String)) return null;
            command.add((String) word);
        }
        return of(command, json.has("agent") ? json.optString("agent", null) : null,
            json.has("session") ? json.optString("session", null) : null);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof PaneProgram)) return false;
        PaneProgram that = (PaneProgram) other;
        return command.equals(that.command) && equal(agent, that.agent)
            && equal(agentSession, that.agentSession);
    }

    private static boolean equal(@Nullable String a, @Nullable String b) {
        return a == null ? b == null : a.equals(b);
    }

    @Override
    public int hashCode() {
        int hash = command.hashCode();
        hash = 31 * hash + (agent == null ? 0 : agent.hashCode());
        return 31 * hash + (agentSession == null ? 0 : agentSession.hashCode());
    }

    @NonNull
    @Override
    public String toString() {
        return "PaneProgram" + command + (agent == null ? "" : " " + agent + ":" + agentSession);
    }
}
