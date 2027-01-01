package com.termux.app.assistant.link;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Claude Code, run as published: {@code claude -p} with JSON lines both ways. Its own settings may let it do anything
 * unasked; the rules it is started with here have it ask for every step, whatever those say.
 */
final class ClaudeWire extends AgentWire {
    /** What it asks about, all that comes from an MCP server too. The rest of its tools only look, or ask by themselves. */
    private static final JSONArray ASKS = new JSONArray(Arrays.asList("Bash", "Write", "Edit", "MultiEdit", "NotebookEdit", "mcp__*"));
    /** What needs somebody at its own screen. */
    private static final String NOT_HERE = "AskUserQuestion,EnterPlanMode,ExitPlanMode,EnterWorktree,ExitWorktree";
    private static final Pattern EXIT = Pattern.compile("^(?:Error: )?Exit code (\\d+)\\n?");

    /** So long after a turn's end nothing more comes of what was sent into it: a hook of the user's held it back. */
    private static final long FOLLOWS_MS = 5_000L;

    private final Set<String> begun = new HashSet<>();
    /** The names of what was sent into the turn and that no turn has taken in yet. */
    private final Set<String> late = new HashSet<>();
    /** What was sent into the turn and it has not begun on, by those names. */
    private final Map<String, String> sent = new HashMap<>();
    /** A turn ended that way, and another one is to come. */
    private AgentEnd before;
    private int asked;
    private volatile boolean interrupted;

    ClaudeWire(@NonNull Start start) {
        super(start);
    }

    @NonNull @Override List<String> words() {
        List<String> out = new ArrayList<>(Arrays.asList("-p", "--input-format", "stream-json", "--output-format", "stream-json", "--verbose",
            "--include-partial-messages", "--permission-prompt-tool", "stdio", "--permission-mode", "default",
            "--settings", json("permissions", json("ask", ASKS)).toString(), "--disallowedTools", NOT_HERE));
        if (start.model != null) Collections.addAll(out, "--model", start.model);
        if (start.effort != null) Collections.addAll(out, "--effort", start.effort);
        if (start.session != null) Collections.addAll(out, "--resume", start.session);
        if (start.told != null) Collections.addAll(out, "--append-system-prompt", start.told);
        return out;
    }

    @NonNull @Override Map<String, String> environment() {
        Map<String, String> out = new HashMap<>();
        // Each command begins in the folder it is judged in.
        out.put("CLAUDE_BASH_MAINTAIN_PROJECT_WORKING_DIR", "1");
        // A helper of its own, or a command, would work on after the turn, when nobody answers what it asks.
        out.put("CLAUDE_CODE_DISABLE_BACKGROUND_TASKS", "1");
        return out;
    }

    @Override void open() throws IOException {
        out.send(json("type", "control_request", "request_id", "launcher-0", "request", json("subtype", "initialize")));
    }

    @Override void ask(@NonNull String text) throws IOException {
        interrupted = false;
        late.clear();
        sent.clear();
        before = null;
        out.send(said(text));
    }

    /** Every message has a name, by which a turn's end tells whether it was part of that turn. */
    private static JSONObject said(String text) {
        return json("type", "user", "message", json("role", "user", "content", text), "parent_tool_use_id", JSONObject.NULL, "session_id", "",
            "uuid", UUID.randomUUID().toString());
    }

    @Override void interrupt() throws IOException {
        interrupted = true;
        out.send(json("type", "control_request", "request_id", "launcher-" + ++asked, "request", json("subtype", "interrupt", "cancel_queued", true)));
    }

    @Override boolean steer(@NonNull String text) throws IOException {
        JSONObject said = said(text);
        late.add(said.optString("uuid"));
        sent.put(said.optString("uuid"), text);
        out.send(said);
        return true;
    }

    @Nullable @Override AgentEnd silent(long forMs) {
        return before == null || forMs < FOLLOWS_MS && !interrupted ? null : interrupted ? AgentEnd.STOPPED : before;
    }

    @Nullable @Override AgentEnd read(@NonNull JSONObject message, @NonNull AgentHost host) throws IOException {
        // An agent of its own works for it: that one's steps are asked about, and not told one by one.
        boolean own = text(message, "parent_tool_use_id").isEmpty();
        switch (message.optString("type")) {
            case "system":
                if ("init".equals(message.optString("subtype"))) {
                    // It goes on with what came too late all the same; that the turn before it failed is told where it did.
                    if (before != null && before.how == AgentEnd.How.FAILED) {
                        block();
                        say(host, before.why);
                    }
                    before = null;
                    host.session(text(message, "session_id"));
                }
                return null;
            case "command_lifecycle":
                if ("started".equals(message.optString("state"))) {
                    String taken = sent.remove(text(message, "command_uuid"));
                    host.taken(taken == null ? "" : taken);
                }
                return null;
            case "stream_event":
                if (own) streamed(in(message, "event"), host);
                return null;
            case "assistant":
                for (JSONObject each : list(in(message, "message").optJSONArray("content"))) {
                    if (own && "tool_use".equals(each.optString("type"))) begins(each.optString("id"), each.optString("name"), in(each, "input"), host);
                }
                return null;
            case "user":
                for (JSONObject each : list(in(message, "message").optJSONArray("content"))) {
                    if ("tool_result".equals(each.optString("type")) && begun.remove(each.optString("tool_use_id"))) ended(each, host);
                }
                return null;
            case "control_request":
                requested(message, host);
                return null;
            case "result":
                return ends(message, result(message, host));
            default:
                return null;
        }
    }

    private void streamed(JSONObject event, AgentHost host) {
        if ("content_block_start".equals(event.optString("type"))) block();
        JSONObject delta = in(event, "delta");
        if ("text_delta".equals(delta.optString("type"))) say(host, text(delta, "text"));
        else if ("thinking_delta".equals(delta.optString("type"))) host.thinks(text(delta, "thinking"));
    }

    private void begins(String id, String tool, JSONObject input, AgentHost host) {
        if (begun.add(id)) begin(host, id, call(tool, input));
    }

    private static void ended(JSONObject result, AgentHost host) {
        String printed = words(result.opt("content"));
        boolean failed = result.optBoolean("is_error");
        Matcher exit = EXIT.matcher(printed);
        boolean told = failed && exit.find();
        host.ends(result.optString("tool_use_id"), told ? printed.substring(exit.end()) : printed,
            told ? Integer.valueOf(exit.group(1)) : null, failed);
    }

    private void requested(JSONObject message, AgentHost host) throws IOException {
        JSONObject request = in(message, "request");
        String id = message.optString("request_id");
        if (!"can_use_tool".equals(request.optString("subtype"))) {
            out.send(json("type", "control_response", "response", json("subtype", "error", "request_id", id, "error", "Not supported here")));
            return;
        }
        JSONObject input = in(request, "input");
        String step = request.optString("tool_use_id"), tool = request.optString("tool_name");
        begins(step, tool, input, host);
        String refused = refused(host, step, call(tool, input));
        JSONObject answer = refused == null ? json("behavior", "allow", "updatedInput", input) : json("behavior", "deny", "message", refused);
        out.send(json("type", "control_response", "response", json("subtype", "success", "request_id", id, "response", answer)));
    }

    /** What came too late for the turn gets one of its own right after, which is part of the same answer. */
    @Nullable
    private AgentEnd ends(JSONObject message, AgentEnd end) {
        JSONArray took = message.optJSONArray("user_message_uuids");
        for (int i = 0; took != null && i < took.length(); i++) late.remove(took.optString(i));
        if (took == null || interrupted || late.isEmpty()) return end;
        before = end;
        return null;
    }

    private AgentEnd result(JSONObject message, AgentHost host) {
        for (String each : begun) host.ends(each, "", null, true);
        begun.clear();
        if (interrupted) return AgentEnd.STOPPED;
        String said = text(message, "result");
        if (message.optBoolean("is_error") || !"success".equals(message.optString("subtype"))) {
            JSONArray errors = message.optJSONArray("errors");
            return AgentEnd.failed(!said.isEmpty() ? said : errors != null && errors.length() > 0 ? errors.optString(0) : message.optString("subtype"));
        }
        // What it says itself, as an answer to a command of its own, comes only here.
        if (!spoke()) say(host, said);
        return AgentEnd.DONE;
    }

    @NonNull
    static AgentCall call(@NonNull String tool, @NonNull JSONObject input) {
        String path = text(input, "file_path");
        switch (tool) {
            case "Bash":
                return AgentCall.command(text(input, "command"), null);
            case "Write":
                return AgentCall.write(path, text(input, "content"));
            case "Edit":
                return AgentCall.edit(path, text(input, "old_string"), text(input, "new_string"));
            case "MultiEdit":
                List<String> changes = new ArrayList<>();
                for (JSONObject each : list(input.optJSONArray("edits"))) Collections.addAll(changes, text(each, "old_string"), text(each, "new_string"));
                return AgentCall.edit(path, changes.toArray(new String[0]));
            case "NotebookEdit":
                return AgentCall.edit(text(input, "notebook_path"), "", text(input, "new_source"));
            case "Read":
                return AgentCall.look("read", path, "");
            case "Grep":
                return AgentCall.look("grep", text(input, "path"), text(input, "pattern"));
            case "Glob":
                return AgentCall.look("find", text(input, "path"), text(input, "pattern"));
            // An agent of its own asks for each step itself.
            case "Agent": case "Task": case "Skill": case "TaskOutput": case "TaskStop": case "TodoWrite": case "ToolSearch": case "WebFetch": case "WebSearch":
                return AgentCall.other(tool, input, true);
            default:
                return AgentCall.other(tool, input, false);
        }
    }
}
