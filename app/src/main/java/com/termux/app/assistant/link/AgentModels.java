package com.termux.app.assistant.link;

import static com.termux.app.assistant.link.AgentWire.json;
import static com.termux.app.assistant.link.AgentWire.list;
import static com.termux.app.assistant.link.AgentWire.text;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * How a coding agent is asked which models its user can have it answer with, and what it says to that (ADR 0097). No model is
 * asked anything. Claude Code starts none of the user's hooks and servers for it; pi keeps their extensions, which may bring models.
 */
public final class AgentModels {
    private static final int ASKED = 2;
    private static final String ASKED_AS = "models";
    /** OpenCode's {@code service/model}, on a line of its own over what it says of that model. */
    private static final Pattern OPENCODE_ID = Pattern.compile("[^\\s/{}\"]+/[^\\s{}\"]+");
    /** What pi has for every model that thinks, and what only for one that names it. */
    private static final List<String> PI_LEVELS = Arrays.asList("off", "minimal", "low", "medium", "high", "xhigh", "max");
    private static final List<String> PI_NAMED = Arrays.asList("xhigh", "max");

    private AgentModels() {
    }

    /** The program and its words. */
    @NonNull
    public static List<String> words(@NonNull CodingAgent agent) {
        switch (agent) {
            case CLAUDE:
                return Arrays.asList(agent.program, "-p", "--input-format", "stream-json", "--output-format", "stream-json", "--verbose",
                    "--settings", json("disableAllHooks", true).toString(), "--strict-mcp-config");
            case CODEX:
                return Arrays.asList(agent.program, "app-server");
            case OPENCODE:
                return Arrays.asList(agent.program, "models", "--verbose");
            default:
                return Arrays.asList(agent.program, "--mode", "rpc", "--no-session");
        }
    }

    /** The lines said to it once it runs. */
    @NonNull
    public static List<String> says(@NonNull CodingAgent agent) {
        switch (agent) {
            case CLAUDE:
                return Collections.singletonList(json("type", "control_request", "request_id", ASKED_AS,
                    "request", json("subtype", "initialize")).toString());
            case CODEX:
                return Arrays.asList(
                    json("id", 1, "method", "initialize", "params", json("clientInfo", CodexWire.client())).toString(),
                    json("method", "initialized").toString(),
                    json("id", ASKED, "method", "model/list", "params", json("limit", 200)).toString());
            case OPENCODE:
                return Collections.emptyList();
            default:
                return Collections.singletonList(json("id", ASKED_AS, "type", "get_available_models").toString());
        }
    }

    /** Whether {@code line} is its answer. One that is asked by its words alone has answered when it ends. */
    public static boolean answers(@NonNull CodingAgent agent, @NonNull String line) {
        return answer(agent, line) != null;
    }

    @Nullable
    private static JSONObject answer(@NonNull CodingAgent agent, @NonNull String line) {
        if (agent == CodingAgent.OPENCODE || !line.startsWith("{")) return null;
        JSONObject message;
        try {
            message = new JSONObject(line);
        } catch (JSONException e) {
            return null;
        }
        switch (agent) {
            case CLAUDE:
                return "control_response".equals(message.optString("type")) ? AgentWire.in(message, "response") : null;
            case CODEX:
                return message.optInt("id") == ASKED && !message.has("method") ? message : null;
            default:
                return "response".equals(message.optString("type")) && ASKED_AS.equals(message.optString("id")) ? message : null;
        }
    }

    /** The models in {@code said}, all it said, in its own order; null when that is no answer. */
    @Nullable
    public static List<AgentModel> read(@NonNull CodingAgent agent, @NonNull List<String> said) {
        if (agent == CodingAgent.OPENCODE) return openCode(said);
        for (String line : said) {
            JSONObject answer = answer(agent, line);
            if (answer == null) continue;
            switch (agent) {
                case CLAUDE:
                    return claude(AgentWire.in(answer, "response").optJSONArray("models"));
                case CODEX:
                    return codex(AgentWire.in(answer, "result").optJSONArray("data"));
                default:
                    return pi(AgentWire.in(answer, "data").optJSONArray("models"));
            }
        }
        return null;
    }

    @Nullable
    private static List<AgentModel> claude(@Nullable JSONArray models) {
        if (models == null) return null;
        List<AgentModel> out = new ArrayList<>();
        for (JSONObject each : list(models)) {
            String id = text(each, "value");
            // One of the others under a second name: what is taken when nothing is chosen.
            if (id.isEmpty() || id.equals("default")) continue;
            out.add(new AgentModel(id, text(each, "displayName"), words(each.optJSONArray("supportedEffortLevels"))));
        }
        return out;
    }

    @Nullable
    private static List<AgentModel> codex(@Nullable JSONArray models) {
        if (models == null) return null;
        List<AgentModel> out = new ArrayList<>();
        for (JSONObject each : list(models)) {
            String id = text(each, "model");
            if (id.isEmpty() || each.optBoolean("hidden")) continue;
            List<String> efforts = new ArrayList<>();
            for (JSONObject effort : list(each.optJSONArray("supportedReasoningEfforts"))) efforts.add(text(effort, "reasoningEffort"));
            out.add(new AgentModel(id, text(each, "displayName"), efforts));
        }
        return out;
    }

    @Nullable
    private static List<AgentModel> pi(@Nullable JSONArray models) {
        if (models == null) return null;
        List<AgentModel> out = new ArrayList<>();
        for (JSONObject each : list(models)) {
            String id = text(each, "id"), service = text(each, "provider");
            if (id.isEmpty() || service.isEmpty()) continue;
            List<String> efforts = new ArrayList<>();
            JSONObject levels = AgentWire.in(each, "thinkingLevelMap");
            // As pi has it: a level that is null is none, and the two highest are there only by name.
            for (String level : PI_LEVELS) {
                if (each.optBoolean("reasoning") && (levels.has(level) ? !levels.isNull(level) : !PI_NAMED.contains(level))) efforts.add(level);
            }
            out.add(new AgentModel(service + "/" + id, text(each, "name"), efforts));
        }
        return out;
    }

    @Nullable
    private static List<AgentModel> openCode(@NonNull List<String> said) {
        List<AgentModel> out = new ArrayList<>();
        String id = null;
        StringBuilder about = new StringBuilder();
        for (String line : said) {
            if (!OPENCODE_ID.matcher(line).matches()) {
                about.append(line).append('\n');
                continue;
            }
            if (id != null) out.add(openCode(id, about.toString()));
            id = line;
            about.setLength(0);
        }
        if (id == null) return null;
        out.add(openCode(id, about.toString()));
        return out;
    }

    @NonNull
    private static AgentModel openCode(@NonNull String id, @NonNull String about) {
        try {
            JSONObject said = new JSONObject(about);
            List<String> efforts = new ArrayList<>();
            for (java.util.Iterator<String> each = AgentWire.in(said, "variants").keys(); each.hasNext(); ) efforts.add(each.next());
            return new AgentModel(id, text(said, "name"), efforts);
        } catch (JSONException e) {
            // An older one says its name alone.
            return new AgentModel(id, "", Collections.emptyList());
        }
    }

    @NonNull
    private static List<String> words(@Nullable JSONArray from) {
        List<String> out = new ArrayList<>();
        for (int i = 0; from != null && i < from.length(); i++) out.add(from.optString(i));
        return out;
    }
}
