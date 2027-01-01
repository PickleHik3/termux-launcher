package com.termux.app.assistant.link;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** OpenCode, by the Agent Client Protocol: {@code opencode acp}. The rules in its environment have it ask, whatever its settings allow. */
final class OpenCodeWire extends AgentWire {
    private static final int HELLO = 1, SESSION = 2;
    /**
     * Reading asks nothing, as with the Assistant; a question of its own has nobody at its screen. A helper of its own
     * works on after the turn, when nobody answers what it asks: it does the work itself.
     */
    private static final JSONObject RULES = json("*", "ask", "read", "allow", "glob", "allow", "grep", "allow", "list", "allow", "lsp", "allow",
        "skill", "allow", "todowrite", "allow", "todoread", "allow", "webfetch", "allow", "websearch", "allow", "codesearch", "allow",
        "external_directory", "allow", "question", "deny", "doom_loop", "deny", "task", "deny", "subagent", "deny");

    /** What a method nobody has is answered with. */
    private static final int NO_METHOD = -32601;
    private static final int NONE = -1;
    /** Its word for no effort, whatever the model has. */
    private static final String NO_EFFORT = "default";

    private final Map<String, AgentCall> calls = new HashMap<>();
    private final Set<String> begun = new HashSet<>(), allowed = new HashSet<>();
    private int asked = SESSION, prompt;
    private String session = "", waits, piece = "";
    private volatile boolean interrupted;
    /** The conversation while it is still told what to answer with, what that is, and the message it was told so in. */
    private String opened = "";
    private final java.util.Deque<String[]> options = new java.util.ArrayDeque<>();
    private int option = NONE;
    /** The turn had a no, which ends it. */
    private boolean refused;

    /** The file with what it is told. */
    static final String TELLS = "tell.md";
    private final File telling;

    /** {@code telling}: where {@link #TELLS} lies. */
    OpenCodeWire(@NonNull Start start, @NonNull File telling) {
        super(start);
        this.telling = telling;
    }

    @NonNull @Override List<String> words() {
        return Collections.singletonList("acp");
    }

    /** The first number of {@code said}, a version. One nobody has tried may do all of it unasked, so it is not started. */
    static int known(@NonNull String said) throws IOException {
        java.util.regex.Matcher number = java.util.regex.Pattern.compile("([0-9]+)\\.[0-9]").matcher(said);
        int first = number.find() && number.group(1).length() < 4 ? Integer.parseInt(number.group(1)) : 0;
        if (first == 1 || first == 2) return first;
        throw new IOException(first == 0 ? "OpenCode does not tell its version." : "OpenCode " + first + " is newer than this launcher knows. Update the launcher.");
    }

    @NonNull @Override Map<String, String> environment() {
        Map<String, String> out = new HashMap<>();
        JSONObject config = start.model == null ? new JSONObject() : json("model", start.model);
        // The user may have given it rules of its own, which come after everybody's.
        JSONObject build = json("build", start.version == 1 ? json("permission", RULES) : json("permissions", rules()));
        if (start.version == 1) {
            out.put("OPENCODE_PERMISSION", RULES.toString());
            AgentCall.put(config, "agent", build);
        } else {
            AgentCall.put(config, "permissions", rules());
            AgentCall.put(config, "agents", build);
            // What the user once allowed for good is asked here all the same.
            AgentCall.put(config, "policies", new JSONArray().put(json("action", "experimental.permission.save", "resource", "*", "effect", "deny")));
        }
        AgentCall.put(config, "default_agent", "build");
        // Added to those the user's own settings name.
        if (start.told != null) AgentCall.put(config, "instructions", new JSONArray().put(telling.getPath()));
        // Read after the user's own settings and the project's.
        out.put("OPENCODE_CONFIG_CONTENT", config.toString());
        return out;
    }

    /** {@link #RULES} as version 2 has them: the last that fits counts. */
    private static JSONArray rules() {
        JSONArray out = new JSONArray().put(rule("*", "ask"));
        for (java.util.Iterator<String> each = RULES.keys(); each.hasNext(); ) {
            String of = each.next();
            if (!of.equals("*")) out.put(rule(of, RULES.optString(of)));
        }
        return out;
    }

    private static JSONObject rule(String action, String effect) {
        return json("action", action, "resource", "*", "effect", effect);
    }

    @Override void open() throws IOException {
        send("id", HELLO, "method", "initialize", "params", json("protocolVersion", 1,
            "clientCapabilities", json("fs", json("readTextFile", false, "writeTextFile", false), "terminal", false)));
        JSONObject about = json("cwd", start.folder.getPath(), "mcpServers", new JSONArray());
        if (start.session != null) AgentCall.put(about, "sessionId", start.session);
        send("id", SESSION, "method", start.session == null ? "session/new" : "session/resume", "params", about);
    }

    private void send(Object... pairs) throws IOException {
        out.send(AgentCall.put(json(pairs), "jsonrpc", "2.0"));
    }

    @Override synchronized void ask(@NonNull String text) throws IOException {
        interrupted = false;
        if (session.isEmpty()) {
            waits = text;
            // Stopped before all was said to it: the rest is said now.
            if (!opened.isEmpty() && option == NONE) ready();
            return;
        }
        prompt = ++asked;
        refused = false;
        send("id", prompt, "method", "session/prompt", "params",
            json("sessionId", session, "prompt", new JSONArray().put(json("type", "text", "text", text))));
    }

    @Override synchronized void interrupt() throws IOException {
        interrupted = true;
        if (!session.isEmpty()) send("method", "session/cancel", "params", json("sessionId", session));
    }

    @Nullable @Override AgentEnd read(@NonNull JSONObject message, @NonNull AgentHost host) throws IOException {
        String method = message.optString("method");
        JSONObject about = in(message, "params");
        if (method.isEmpty()) return answered(message, host);
        if ("session/request_permission".equals(method)) {
            send("id", message.opt("id"), "result", json("outcome", permission(about, host)));
        } else if (message.has("id")) {
            // It reads and writes files itself, and runs its own commands.
            send("id", message.opt("id"), "error", json("code", NO_METHOD, "message", "Method not found"));
        } else if ("session/update".equals(method) && session.equals(text(about, "sessionId"))) {
            String unasked = updated(in(about, "update"), host);
            if (unasked == null) return null;
            interrupt();
            return AgentEnd.failed("OpenCode did this without asking, so it was stopped: " + unasked);
        }
        return null;
    }

    @Nullable
    private AgentEnd answered(JSONObject message, AgentHost host) throws IOException {
        int id = message.optInt("id");
        JSONObject error = message.optJSONObject("error"), result = in(message, "result");
        if (error != null) {
            String more = text(in(error, "data"), "message");
            // Without an effort of that name, and in a version that takes no options, it answers all the same.
            boolean fine = id == option && (!"model".equals(options.element()[0]) || error.optInt("code") == NO_METHOD);
            if (!fine && id == option) option = NONE;
            if (!fine) {
                AgentEnd failed = AgentEnd.failed(more.isEmpty() ? text(error, "message") : more);
                if (unopened == null && (id == HELLO || id == SESSION)) unopened = failed;
                return interrupted ? AgentEnd.STOPPED : failed;
            }
        }
        if (id == SESSION) {
            String named = text(result, "sessionId");
            opened = named.isEmpty() && start.session != null ? start.session : named;
            host.session(opened);
            // A conversation that goes on has the model it had; and an effort is no setting, but said to each. Without a word
            // of it, a new one begins at the model's lowest, and one that goes on keeps the last.
            if (start.session != null && start.model != null) options.add(new String[] {"model", start.model});
            String effort = start.effort != null ? start.effort : start.model != null ? NO_EFFORT : null;
            if (effort != null) options.add(new String[] {"effort", effort});
            return ready();
        }
        if (id == option) {
            options.remove();
            return ready();
        }
        if (id != prompt) return null;
        for (String each : begun) host.ends(each, "", null, true);
        begun.clear();
        calls.clear();
        allowed.clear();
        return interrupted || !refused && "cancelled".equals(text(result, "stopReason")) ? AgentEnd.STOPPED : AgentEnd.DONE;
    }

    /** Says the next of {@link #options}, or asks what waits once all are said. */
    @Nullable
    private AgentEnd ready() throws IOException {
        option = NONE;
        if (interrupted) return AgentEnd.STOPPED;
        String[] next = options.peek();
        if (next != null) {
            option = ++asked;
            send("id", option, "method", "session/set_config_option", "params", json("sessionId", opened, "configId", next[0], "value", next[1]));
            return null;
        }
        String text;
        synchronized (this) {
            session = opened;
            text = waits;
            waits = null;
        }
        if (text != null) ask(text);
        return null;
    }

    /** What it says it did that changes something and was not asked about: its rules do not hold in this version. */
    @Nullable
    private String updated(JSONObject update, AgentHost host) {
        String kind = update.optString("sessionUpdate");
        if (kind.equals("agent_message_chunk") || kind.equals("agent_thought_chunk")) {
            String words = text(in(update, "content"), "text"), of = text(update, "messageId");
            if (kind.equals("agent_thought_chunk")) {
                host.thinks(words);
                return null;
            }
            if (!of.equals(piece)) block();
            piece = of;
            say(host, words);
            return null;
        }
        if (!kind.equals("tool_call") && !kind.equals("tool_call_update")) return null;
        String id = text(update, "toolCallId"), status = text(update, "status");
        // At first it has a name, and what it is given comes later.
        if (kind.equals("tool_call")) calls.put(id, AgentCall.other(text(update, "title"), new JSONObject(), "read".equals(text(update, "kind"))));
        JSONObject input = in(update, "rawInput");
        if (status.equals("in_progress") && !begun.contains(id)) begins(id, call(text(update, "kind"), text(update, "title"), input), host);
        if (!status.equals("completed") && !status.equals("failed") || !begun.remove(id)) return null;
        AgentCall did = calls.remove(id);
        StringBuilder printed = new StringBuilder();
        for (JSONObject each : list(update.optJSONArray("content"))) printed.append(text(in(each, "content"), "text"));
        JSONObject about = in(in(update, "rawOutput"), "metadata");
        Integer exit = about.opt("exit") instanceof Number ? Integer.valueOf(about.optInt("exit")) : null;
        host.ends(id, printed.toString(), exit, status.equals("failed") || exit != null && exit != 0);
        boolean asked = allowed.remove(id) || status.equals("failed");
        return asked || !Arrays.asList("bash", "write", "edit").contains(did.tool) ? null : text(did.args, did.tool.equals("bash") ? "command" : "path");
    }

    private void begins(String id, AgentCall call, AgentHost host) {
        calls.put(id, call);
        if (begun.add(id)) begin(host, id, call);
    }

    @NonNull
    private JSONObject permission(JSONObject about, AgentHost host) {
        JSONObject of = in(about, "toolCall");
        String id = text(of, "toolCallId");
        if (!begun.contains(id)) begins(id, call(text(of, "kind"), text(of, "title"), in(of, "rawInput")), host);
        boolean yes = refused(host, id, calls.get(id)) == null;
        if (yes) allowed.add(id);
        else refused = true;
        if (interrupted) return json("outcome", "cancelled");
        for (JSONObject each : list(about.optJSONArray("options"))) {
            if ((yes ? "allow_once" : "reject_once").equals(text(each, "kind"))) return json("outcome", "selected", "optionId", text(each, "optionId"));
        }
        return json("outcome", "cancelled");
    }

    /** {@code title}: the tool's name, or what it does with what. The kind and what it is given tell the tool. */
    @NonNull
    AgentCall call(@NonNull String kind, @NonNull String title, @NonNull JSONObject input) {
        String path = text(input, input.has("filePath") ? "filePath" : input.has("filepath") ? "filepath" : "path");
        if (kind.equals("execute") && input.has("command")) {
            String where = text(input, input.has("workdir") ? "workdir" : "cwd");
            return AgentCall.command(text(input, "command"), where.isEmpty() || where.equals(start.folder.getPath()) ? null : where);
        }
        if (kind.equals("edit") && !path.isEmpty()) {
            return input.has("content") ? AgentCall.write(path, text(input, "content"))
                : AgentCall.edit(path, text(input, "oldString"), input.has("newString") ? text(input, "newString") : text(input, "diff"));
        }
        if (kind.equals("read") && !path.isEmpty()) return AgentCall.look("read", path, "");
        if (kind.equals("search") && input.has("pattern")) return AgentCall.look("grep", path, text(input, "pattern"));
        return AgentCall.other(title, input, Arrays.asList("read", "search", "fetch", "think").contains(kind));
    }
}
