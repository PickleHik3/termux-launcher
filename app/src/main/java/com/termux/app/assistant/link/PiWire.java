package com.termux.app.assistant.link;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * pi, by its RPC mode. It never asks before a step of its own, so it is started with an extension of the launcher's that
 * does: without a yes a step is blocked.
 */
final class PiWire extends AgentWire {
    /** What the extension puts over its question, to tell it from another extension's. */
    private static final String OURS = "termux-launcher";
    /** The extension. A question that cannot be asked throws, and pi blocks the step then too. */
    static final String EXTENSION = "// Written by Termux Launcher: it is asked before each step of an agent it started.\n"
        + "export default function (pi) {\n"
        + "  pi.on(\"tool_call\", async (event, ctx) => {\n"
        + "    const step = JSON.stringify({ id: event.toolCallId, tool: event.toolName, input: event.input });\n"
        + "    if (!(await ctx.ui.confirm(\"" + OURS + "\", step))) return { block: true, reason: \"The user did not allow this.\" };\n"
        + "  });\n"
        + "}\n";

    /** Another one, for what it is told: its flag for that would take the place of the user's APPEND_SYSTEM.md. */
    @NonNull
    static String telling(@NonNull String told) {
        return "// Written by Termux Launcher: what an agent it started is to know of where it answers.\n"
            + "export default function (pi) {\n"
            + "  pi.on(\"before_agent_start\", (event) => ({ systemPrompt: event.systemPrompt + \"\\n\\n\" + " + JSONObject.quote(told) + " }));\n"
            + "}\n";
    }

    /** How hard it thinks where its settings do not say. */
    private static final String USUAL = "medium";

    private final File extension, telling;
    @Nullable private final File home;
    private final Set<String> begun = new HashSet<>();
    private volatile boolean interrupted;
    /** What it takes in next is the question of the turn. */
    private boolean asks;
    private String trouble = "";
    private int asked;

    /** {@code extension}: where {@link #EXTENSION} lies; {@code telling}: where {@link #telling} does; {@code home}: where its settings are, null for unknown. */
    PiWire(@NonNull Start start, @NonNull File extension, @NonNull File telling, @Nullable File home) {
        super(start);
        this.extension = extension;
        this.telling = telling;
        this.home = home;
    }

    @NonNull @Override List<String> words() {
        List<String> out = new ArrayList<>(Arrays.asList("--mode", "rpc", "--extension", extension.getPath()));
        if (start.told != null) Collections.addAll(out, "--extension", telling.getPath());
        if (start.model != null) Collections.addAll(out, "--model", start.model);
        String effort = start.effort != null || start.session == null || start.model == null || home == null ? start.effort : ownEffort(home, start.model);
        if (effort != null) Collections.addAll(out, "--thinking", effort);
        if (start.session != null) Collections.addAll(out, "--session", start.session);
        return out;
    }

    /**
     * How hard it thinks with {@code model} by its own settings, as a new conversation of it does. One that goes on would
     * keep the level it had last, and pi has no word for going back.
     */
    @NonNull
    private static String ownEffort(@NonNull File home, @NonNull String model) {
        JSONObject settings;
        try {
            settings = new JSONObject(new String(Files.readAllBytes(new File(home, ".pi/agent/settings.json").toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            settings = new JSONObject();
        }
        String own = text(in(settings, "modelThinkingLevels"), model);
        if (own.isEmpty()) own = text(settings, "defaultThinkingLevel");
        return AgentModels.PI_LEVELS.contains(own) ? own : USUAL;
    }

    @Override void open() throws IOException {
        out.send(json("id", "state", "type", "get_state"));
    }

    @Override void ask(@NonNull String text) throws IOException {
        interrupted = false;
        trouble = "";
        asks = true;
        out.send(json("id", "ask-" + ++asked, "type", "prompt", "message", text));
    }

    @Override void interrupt() throws IOException {
        interrupted = true;
        out.send(json("type", "abort"));
    }

    @Override boolean steer(@NonNull String text) throws IOException {
        out.send(json("type", "steer", "message", text));
        return true;
    }

    @Nullable @Override AgentEnd read(@NonNull JSONObject message, @NonNull AgentHost host) throws IOException {
        switch (message.optString("type")) {
            case "response":
                return answered(message, host);
            case "message_update":
                JSONObject event = in(message, "assistantMessageEvent");
                if ("text_start".equals(event.optString("type"))) block();
                else if ("text_delta".equals(event.optString("type"))) say(host, text(event, "delta"));
                else if ("thinking_delta".equals(event.optString("type"))) host.thinks(text(event, "delta"));
                return null;
            case "message_start":
                block();
                JSONObject begins = in(message, "message");
                if (!"user".equals(text(begins, "role"))) return null;
                host.taken(asks ? "" : words(begins.opt("content")));
                asks = false;
                // What was sent in meanwhile comes even after a reply that failed: that it did is told where it was.
                if (!trouble.isEmpty()) {
                    say(host, trouble);
                    trouble = "";
                    block();
                }
                return null;
            case "message_end":
                JSONObject whole = in(message, "message");
                // A reply of one piece may come with no update for it.
                if ("assistant".equals(whole.optString("role"))) trouble = "error".equals(whole.optString("stopReason")) ? text(whole, "errorMessage") : "";
                return null;
            case "auto_retry_start":
                // It asks again by itself: no failure yet. The last try tells it anew.
                trouble = "";
                return null;
            case "tool_execution_start":
                // Steps that a step takes are asked about, and not told one by one.
                if (text(message, "parentToolCallId").isEmpty()) begins(text(message, "toolCallId"), text(message, "toolName"), in(message, "args"), host);
                return null;
            case "tool_execution_end":
                String id = text(message, "toolCallId");
                if (!begun.remove(id)) return null;
                JSONObject result = in(message, "result"), more = in(result, "structuredContent");
                Integer exit = more.opt("exit_code") instanceof Number ? Integer.valueOf(more.optInt("exit_code")) : null;
                host.ends(id, words(result.opt("content")), exit, message.optBoolean("isError"));
                return null;
            case "extension_ui_request":
                requested(message, host);
                return null;
            case "agent_settled":
                for (String each : begun) host.ends(each, "", null, true);
                begun.clear();
                return interrupted ? AgentEnd.STOPPED : trouble.isEmpty() ? AgentEnd.DONE : AgentEnd.failed(trouble);
            default:
                return null;
        }
    }

    @Nullable
    private AgentEnd answered(JSONObject message, AgentHost host) {
        if ("state".equals(message.optString("id"))) {
            host.session(text(in(message, "data"), "sessionId"));
            return null;
        }
        if (!("ask-" + asked).equals(message.optString("id"))) return null;
        if (!message.optBoolean("success")) return AgentEnd.failed(text(message, "error"));
        // A command of its own: no turn follows.
        return "handled".equals(text(in(message, "data"), "disposition")) ? AgentEnd.DONE : null;
    }

    private void begins(String id, String tool, JSONObject input, AgentHost host) {
        if (begun.add(id)) begin(host, id, call(tool, input));
    }

    private void requested(JSONObject message, AgentHost host) throws IOException {
        String method = message.optString("method");
        if (!Arrays.asList("select", "confirm", "input", "editor").contains(method)) return;
        JSONObject answer = json("type", "extension_ui_response", "id", message.opt("id"));
        if (!method.equals("confirm") || !OURS.equals(message.optString("title"))) {
            // An extension of the user's own asks, and nobody is at its screen.
            out.send(AgentCall.put(answer, "cancelled", true));
            return;
        }
        boolean yes = false;
        try {
            JSONObject step = new JSONObject(message.optString("message"));
            String id = text(step, "id"), tool = text(step, "tool");
            JSONObject input = in(step, "input");
            begins(id, tool, input, host);
            yes = refused(host, id, call(tool, input)) == null;
        } catch (JSONException e) {
            // What cannot be read is not allowed.
        }
        out.send(AgentCall.put(answer, "confirmed", yes));
    }

    /** Its tools have the names and the arguments of the Assistant's, which were made after them. */
    @NonNull
    static AgentCall call(@NonNull String tool, @NonNull JSONObject input) {
        switch (tool) {
            case "bash": case "read": case "write": case "edit": case "grep": case "find": case "ls":
                return AgentCall.of(tool, input);
            default:
                return AgentCall.other(tool, input, false);
        }
    }
}
