package com.termux.app.assistant.link;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Codex: {@code codex app-server}, the way its own editors drive it. It is told to trust no command, so it asks about
 * each one it does not know to be harmless.
 */
final class CodexWire extends AgentWire {
    private static final int HELLO = 1, THREAD = 2;
    /** Far from the numbers that are counted up. */
    private static final int SETTINGS = 1_000_000;

    /** What each item does, from its beginning: a question about a file names only the item. */
    private final Map<String, List<AgentCall>> items = new HashMap<>();
    private final Set<String> begun = new HashSet<>();
    /** What was sent into a turn, by the number of its request, until it is known to be taken. */
    private final Map<Integer, String> steered = new HashMap<>();
    private final List<String> back = new ArrayList<>();
    private int asked = THREAD;
    private String thread = "", turn = "", waits = null, trouble = "";
    private volatile boolean interrupted;
    /** What it takes in next is the question of the turn. */
    private boolean asks;

    CodexWire(@NonNull Start start) {
        super(start);
    }

    @NonNull @Override List<String> words() {
        // Helpers of its own and goals work on after the turn, when nobody answers what they ask. Without
        // unified_exec_tty nothing it starts has a keyboard: into one that runs on, Codex would type without asking.
        return Arrays.asList("app-server", "--disable", "multi_agent", "--disable", "multi_agent_v2", "--disable", "goals", "--disable", "unified_exec_tty");
    }

    @Override void open() throws IOException {
        out.send(json("id", HELLO, "method", "initialize", "params",
            json("clientInfo", client())));
        out.send(json("method", "initialized"));
        // What it is told here takes the place of what the user's settings tell it: those are read first.
        if (start.told != null) out.send(json("id", SETTINGS, "method", "config/read", "params", json("cwd", start.folder.getPath(), "includeLayers", false)));
        else thread(null);
    }

    /** What it is told of who starts it. */
    static JSONObject client() {
        return json("name", "termux_launcher", "title", "Termux Launcher", "version", "2");
    }

    /** Begins the conversation, or goes on with it. {@code told}: what it is told besides its own instructions; null for what the user's settings say. */
    private void thread(@Nullable String told) throws IOException {
        // Signed in with ChatGPT it would have a model of its own say yes in the user's place.
        JSONObject about = json("cwd", start.folder.getPath(), "approvalPolicy", "untrusted", "approvalsReviewer", "user", "sandbox", "workspace-write");
        if (start.model != null) AgentCall.put(about, "model", start.model);
        if (start.session != null) AgentCall.put(about, "threadId", start.session);
        if (told != null) AgentCall.put(about, "developerInstructions", told);
        out.send(json("id", THREAD, "method", start.session == null ? "thread/start" : "thread/resume", "params", about));
    }

    @Override synchronized void ask(@NonNull String text) throws IOException {
        interrupted = false;
        trouble = "";
        turn = "";
        asks = true;
        if (thread.isEmpty()) {
            waits = text;
            return;
        }
        JSONObject about = json("threadId", thread, "input", input(text));
        if (start.effort != null) AgentCall.put(about, "effort", start.effort);
        out.send(json("id", ++asked, "method", "turn/start", "params", about));
    }

    @NonNull
    private static JSONArray input(@NonNull String text) {
        return new JSONArray().put(json("type", "text", "text", text));
    }

    @Override synchronized void interrupt() throws IOException {
        interrupted = true;
        if (!turn.isEmpty()) out.send(json("id", ++asked, "method", "turn/interrupt", "params", json("threadId", thread, "turnId", turn)));
    }

    @Override synchronized boolean steer(@NonNull String text) throws IOException {
        if (turn.isEmpty()) return false;
        steered.put(++asked, text);
        out.send(json("id", asked, "method", "turn/steer", "params", json("threadId", thread, "expectedTurnId", turn, "input", input(text))));
        return true;
    }

    @NonNull @Override synchronized List<String> returned() {
        List<String> all = new ArrayList<>(back);
        back.clear();
        return all;
    }

    @Nullable @Override AgentEnd read(@NonNull JSONObject message, @NonNull AgentHost host) throws IOException {
        String method = message.optString("method");
        if (method.isEmpty()) return answered(message, host);
        JSONObject about = in(message, "params");
        if (message.has("id")) {
            out.send(json("id", message.opt("id"), "result", requested(method, about, host)));
            return null;
        }
        // An agent of its own has a thread of its own: its steps are asked about, and not told one by one.
        boolean own = thread.equals(text(about, "threadId"));
        JSONObject item = in(about, "item");
        switch (method) {
            case "turn/started":
                if (own) begins(text(in(about, "turn"), "id"));
                return null;
            case "item/started":
                if ("agentMessage".equals(item.optString("type"))) {
                    if (own) block();
                    return null;
                }
                if (own && "userMessage".equals(item.optString("type"))) {
                    host.taken(asks ? "" : words(item.opt("content")));
                    asks = false;
                }
                List<AgentCall> calls = calls(item, start.folder.getPath());
                if (calls.isEmpty()) return null;
                items.put(text(item, "id"), calls);
                if (own) begins(text(item, "id"), calls, host);
                return null;
            case "item/agentMessage/delta":
                if (own) say(host, text(about, "delta"));
                return null;
            case "item/reasoning/summaryTextDelta":
                if (own) host.thinks(text(about, "delta"));
                return null;
            case "item/completed":
                ended(item, host);
                return null;
            case "error":
                if (own) trouble = text(in(about, "error"), "message");
                return null;
            case "turn/completed":
                return own ? completed(in(about, "turn")) : null;
            default:
                return null;
        }
    }

    /** The turn has its name. One that was to stop before it had one stops now. */
    private synchronized void begins(String id) throws IOException {
        turn = id;
        if (interrupted) interrupt();
    }

    @Nullable
    private AgentEnd answered(JSONObject message, AgentHost host) throws IOException {
        int id = message.optInt("id");
        JSONObject error = message.optJSONObject("error");
        if (id == SETTINGS) {
            String users = text(in(in(message, "result"), "config"), "developer_instructions");
            // Not known, and so not replaced.
            thread(error != null ? null : users.isEmpty() ? start.told : users + "\n\n" + start.told);
            return null;
        }
        synchronized (this) {
            String sent = steered.remove(id);
            if (sent != null) {
                if (error != null) back.add(sent);
                return null;
            }
        }
        if (error != null) {
            AgentEnd failed = AgentEnd.failed(text(error, "message"));
            if (unopened == null && (id == HELLO || id == THREAD)) unopened = failed;
            return interrupted ? AgentEnd.STOPPED : failed;
        }
        JSONObject result = in(message, "result");
        if (id == THREAD) {
            String text;
            synchronized (this) {
                thread = text(in(result, "thread"), "id");
                text = waits;
                waits = null;
            }
            host.session(thread);
            if (interrupted) return AgentEnd.STOPPED;
            if (text != null) ask(text);
        } else if (result.has("turn")) {
            begins(text(in(result, "turn"), "id"));
        }
        return null;
    }

    @NonNull
    private JSONObject requested(String method, JSONObject about, AgentHost host) {
        String id = text(about, "itemId");
        switch (method) {
            case "item/commandExecution/requestApproval":
            case "item/fileChange/requestApproval":
                // Something else than the item's own command, such as keys for one that runs: what it names is not what it asks.
                if (!about.optString("kind", "command").equals("command")) return json("decision", "decline");
                List<AgentCall> calls = items.get(id);
                if (calls == null) {
                    // Nothing says what it would do, unless the question itself does.
                    if (text(about, "command").isEmpty()) return json("decision", "decline");
                    calls = java.util.Collections.singletonList(command(about, start.folder.getPath()));
                    items.put(id, calls);
                }
                begins(id, calls, host);
                for (int i = 0; i < calls.size(); i++) if (refused(host, id + "#" + i, calls.get(i)) != null) return json("decision", "decline");
                return json("decision", "accept");
            case "item/permissions/requestApproval":
                return json("permissions", new JSONObject(), "scope", "turn");
            case "item/tool/requestUserInput":
                return json("answers", new JSONObject());
            case "mcpServer/elicitation/request":
                return json("action", "decline");
            default:
                return json("decision", "denied");
        }
    }

    private void begins(String id, List<AgentCall> calls, AgentHost host) {
        if (!begun.add(id)) return;
        for (int i = 0; i < calls.size(); i++) begin(host, id + "#" + i, calls.get(i));
    }

    private void ended(JSONObject item, AgentHost host) {
        String id = text(item, "id");
        List<AgentCall> calls = items.remove(id);
        if (!begun.remove(id) || calls == null) return;
        String status = text(item, "status");
        Integer exit = item.isNull("exitCode") || !item.has("exitCode") ? null : Integer.valueOf(item.optInt("exitCode"));
        JSONObject error = in(item, "error");
        String printed = item.has("aggregatedOutput") ? text(item, "aggregatedOutput") : text(error, "message");
        for (int i = 0; i < calls.size(); i++) {
            host.ends(id + "#" + i, printed, exit, "failed".equals(status) || "declined".equals(status) || exit != null && exit != 0);
        }
    }

    private AgentEnd completed(JSONObject ended) {
        synchronized (this) {
            turn = "";
            // What came too late for the turn, or was never answered.
            back.addAll(steered.values());
            steered.clear();
        }
        items.clear();
        begun.clear();
        String status = text(ended, "status");
        if ("interrupted".equals(status)) return AgentEnd.STOPPED;
        if (!"failed".equals(status)) return AgentEnd.DONE;
        String why = text(in(ended, "error"), "message");
        return AgentEnd.failed(why.isEmpty() ? trouble : why);
    }

    // ---- what an item does ----

    @NonNull
    static List<AgentCall> calls(@NonNull JSONObject item, @NonNull String folder) {
        List<AgentCall> out = new ArrayList<>();
        switch (item.optString("type")) {
            case "commandExecution":
                out.add(command(item, folder));
                break;
            case "fileChange":
                for (JSONObject each : list(item.optJSONArray("changes"))) out.add(change(each));
                break;
            case "mcpToolCall":
                out.add(AgentCall.other(text(item, "server") + " " + text(item, "tool"), in(item, "arguments"), false));
                break;
            case "webSearch":
                out.add(AgentCall.other("Web search", json("query", text(item, "query")), true));
                break;
            default:
                break;
        }
        return out;
    }

    private static AgentCall command(JSONObject from, String folder) {
        String where = text(from, "cwd");
        return AgentCall.command(unwrapped(text(from, "command")), where.isEmpty() || where.equals(folder) ? null : where);
    }

    private static AgentCall change(JSONObject change) {
        String path = text(change, "path"), diff = text(change, "diff"), kind = text(in(change, "kind"), "type");
        String moved = text(in(change, "kind"), "move_path");
        if ("delete".equals(kind)) return AgentCall.command("rm -- " + AgentCall.quoted(path), null);
        if (!moved.isEmpty()) return AgentCall.command("mv -- " + AgentCall.quoted(path) + " " + AgentCall.quoted(moved), null);
        if ("add".equals(kind)) return AgentCall.write(path, diff);
        StringBuilder goes = new StringBuilder(), comes = new StringBuilder();
        for (String line : diff.split("\n")) {
            if (line.startsWith("-") && !line.startsWith("--- ")) goes.append(line.substring(1)).append('\n');
            else if (line.startsWith("+") && !line.startsWith("+++ ")) comes.append(line.substring(1)).append('\n');
        }
        return AgentCall.edit(path, goes.toString(), comes.toString());
    }

    /** What {@code bash -lc '…'} runs, where the rest is one plain word of the shell's; else {@code command} as it is. */
    @NonNull
    static String unwrapped(@NonNull String command) {
        java.util.regex.Matcher shell = java.util.regex.Pattern.compile("^\\S*\\b(?:bash|zsh|sh) -l?c ").matcher(command);
        if (!shell.find()) return command;
        StringBuilder out = new StringBuilder();
        for (int i = shell.end(); i < command.length(); i++) {
            char c = command.charAt(i);
            if (c == '\'') {
                int end = command.indexOf('\'', i + 1);
                if (end < 0) return command;
                out.append(command, i + 1, end);
                i = end;
            } else if (c == '"') {
                for (i++; ; i++) {
                    if (i >= command.length()) return command;
                    char q = command.charAt(i);
                    if (q == '"') break;
                    if (q == '$' || q == '`') return command;
                    if (q == '\\' && i + 1 < command.length() && "\\\"$`".indexOf(command.charAt(i + 1)) >= 0) q = command.charAt(++i);
                    out.append(q);
                }
            } else if (Character.isLetterOrDigit(c) || "_./:=@%+,-".indexOf(c) >= 0) {
                out.append(c);
            } else if (c == '\\' && i + 1 < command.length() && command.charAt(i + 1) != '\n') {
                out.append(command.charAt(++i));
            } else {
                return command;
            }
        }
        return out.length() == 0 ? command : out.toString();
    }
}
