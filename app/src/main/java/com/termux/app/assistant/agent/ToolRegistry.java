package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The tools an agent has, in the order they are sent. Filled once, then only read. */
public final class ToolRegistry {
    private final Map<String, AgentTool> tools = new LinkedHashMap<>();

    @NonNull
    public ToolRegistry add(@NonNull AgentTool tool) {
        if (tools.put(tool.name(), tool) != null) throw new IllegalArgumentException("Two tools named " + tool.name());
        return this;
    }

    /** A chat's own list: these tools, and {@code more} after them. One whose name is taken is left out. */
    @NonNull
    public ToolRegistry view(@NonNull List<? extends AgentTool> more, @NonNull java.util.function.Predicate<String> kept) {
        ToolRegistry view = new ToolRegistry();
        for (AgentTool tool : tools.values()) if (kept.test(tool.name())) view.tools.put(tool.name(), tool);
        for (AgentTool tool : more) if (!tools.containsKey(tool.name()) && kept.test(tool.name())) view.tools.put(tool.name(), tool);
        return view;
    }

    /** All of them, in order. */
    @NonNull
    public List<AgentTool> all() {
        return new ArrayList<>(tools.values());
    }

    @Nullable
    public AgentTool find(@Nullable String name) {
        AgentTool tool = name == null ? null : tools.get(name);
        return tool == null || !tool.switchedOn() ? null : tool;
    }

    /** Whether a request offers {@code tool}: always, or once the chat brought it in. */
    public static boolean offered(@NonNull AgentTool tool, @NonNull Set<String> activated) {
        return tool.switchedOn() && (!tool.deferred() || activated.contains(tool.name()));
    }

    /** The tools of a request, as chat completions take them. */
    @NonNull
    public JSONArray schemas(@NonNull Set<String> activated) throws JSONException {
        JSONArray out = new JSONArray();
        for (AgentTool tool : tools.values()) {
            if (!offered(tool, activated)) continue;
            out.put(new JSONObject().put("type", "function").put("function", new JSONObject()
                .put("name", tool.name()).put("description", tool.description()).put("parameters", tool.parameters())));
        }
        return out;
    }

    @NonNull
    public List<String> offeredNames(@NonNull Set<String> activated) {
        List<String> names = new ArrayList<>();
        for (AgentTool tool : tools.values()) if (offered(tool, activated)) names.add(tool.name());
        return names;
    }

    /**
     * The deferred tools whose name, description or keywords hold a word of {@code query}, best
     * first, {@code most} at most; all of them for an empty query.
     */
    @NonNull
    public List<AgentTool> search(@NonNull String query, int most) {
        String[] words = query.toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        List<AgentTool> found = new ArrayList<>();
        List<Integer> scores = new ArrayList<>();
        for (AgentTool tool : tools.values()) {
            if (!tool.deferred() || !tool.switchedOn()) continue;
            String name = tool.name().toLowerCase(Locale.ROOT);
            String rest = (tool.description() + " " + tool.keywords()).toLowerCase(Locale.ROOT);
            int score = 0;
            boolean asked = false;
            for (String word : words) {
                // "a" and "to" are in every description.
                if (word.length() < 3) continue;
                asked = true;
                if (name.contains(word)) score += 3;
                else if (rest.contains(word)) score += 1;
            }
            if (asked && score == 0) continue;
            int at = found.size();
            while (at > 0 && scores.get(at - 1) < score) at--;
            found.add(at, tool);
            scores.add(at, score);
        }
        return found.size() > most ? new ArrayList<>(found.subList(0, most)) : found;
    }
}
