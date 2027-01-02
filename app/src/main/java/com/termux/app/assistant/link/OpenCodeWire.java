package com.termux.app.assistant.link;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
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

    /** What each step does: one call, or one for each file of a patch. */
    private final Map<String, List<AgentCall>> calls = new HashMap<>();
    /** The patches that have yet to ask, each as the model wrote it. */
    private final Map<String, AgentCall> patches = new HashMap<>();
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
        int first = first(said);
        if (first == 1 || first == 2) return first;
        throw new IOException(first == 0 ? "OpenCode does not tell its version." : "OpenCode " + first + " is newer than this launcher knows. Update the launcher.");
    }

    /** 0 where there is none. */
    static int first(@NonNull String said) {
        java.util.regex.Matcher number = java.util.regex.Pattern.compile("([0-9]+)\\.[0-9]").matcher(said);
        return number.find() && number.group(1).length() < 4 ? Integer.parseInt(number.group(1)) : 0;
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
        for (String each : begun) ends(each, calls.get(each), "", null, true, host);
        begun.clear();
        calls.clear();
        patches.clear();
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
        if (kind.equals("tool_call")) {
            calls.put(id, Collections.singletonList(AgentCall.other(text(update, "title"), new JSONObject(), "read".equals(text(update, "kind")))));
        }
        JSONObject input = in(update, "rawInput");
        // Which files a patch changes is known when it asks.
        if (patches(update) && !begun.contains(id)) patches.put(id, AgentCall.other(text(update, "title"), input, false));
        else if (status.equals("in_progress") && !begun.contains(id)) begins(id, one(update), host);
        if (!status.equals("completed") && !status.equals("failed")) return null;
        AgentCall patch = patches.remove(id);
        if (patch != null && !begun.contains(id)) begins(id, Collections.singletonList(patch), host);
        if (!begun.remove(id)) return null;
        List<AgentCall> did = calls.remove(id);
        StringBuilder printed = new StringBuilder();
        for (JSONObject each : list(update.optJSONArray("content"))) printed.append(text(in(each, "content"), "text"));
        JSONObject about = in(in(update, "rawOutput"), "metadata");
        Integer exit = about.opt("exit") instanceof Number ? Integer.valueOf(about.optInt("exit")) : null;
        ends(id, did, printed.toString(), exit, status.equals("failed") || exit != null && exit != 0, host);
        boolean asked = allowed.remove(id) || status.equals("failed");
        if (asked) return null;
        if (patch != null) return text(patch.args, "patchText");
        for (AgentCall each : did) {
            if (Arrays.asList("bash", "write", "edit").contains(each.tool)) return text(each.args, each.tool.equals("bash") ? "command" : "path");
        }
        return null;
    }

    private List<AgentCall> one(JSONObject step) {
        return Collections.singletonList(call(text(step, "kind"), text(step, "title"), in(step, "rawInput")));
    }

    private void begins(String id, List<AgentCall> does, AgentHost host) {
        calls.put(id, does);
        if (!begun.add(id)) return;
        for (int i = 0; i < does.size(); i++) begin(host, of(id, i), does.get(i));
    }

    private static void ends(String id, List<AgentCall> did, String printed, @Nullable Integer exit, boolean failed, AgentHost host) {
        for (int i = 0; i < did.size(); i++) host.ends(of(id, i), printed, exit, failed);
    }

    /** What the {@code i}th call of step {@code id} is called. */
    private static String of(String id, int i) {
        return i == 0 ? id : id + "#" + i;
    }

    @NonNull
    private JSONObject permission(JSONObject about, AgentHost host) {
        JSONObject of = in(about, "toolCall");
        String id = text(of, "toolCallId");
        List<AgentCall> files = patches(of) ? patch(of) : Collections.emptyList();
        if (!begun.contains(id)) begins(id, files.isEmpty() ? one(of) : files, host);
        List<AgentCall> does = calls.get(id);
        boolean yes = true;
        for (int i = 0; yes && i < does.size(); i++) yes = refused(host, of(id, i), does.get(i)) == null;
        if (yes) allowed.add(id);
        else refused = true;
        if (interrupted) return json("outcome", "cancelled");
        for (JSONObject each : list(about.optJSONArray("options"))) {
            if ((yes ? "allow_once" : "reject_once").equals(text(each, "kind"))) return json("outcome", "selected", "optionId", text(each, "optionId"));
        }
        return json("outcome", "cancelled");
    }

    /** Whether the step is a patch: all that a model of OpenAI's has for files, and one changes several. Another tool may be given "files" too. */
    private static boolean patches(JSONObject step) {
        return text(step, "kind").equals("edit") && (in(step, "rawInput").has("patchText") || in(step, "rawInput").optJSONArray("files") != null);
    }

    /**
     * What a patch does, by what OpenCode says of it when it asks: a call for each file. The text the model wrote is never read
     * for it: OpenCode reads that its own way, and a file only it saw would be changed without a question.
     */
    @NonNull
    static List<AgentCall> patch(@NonNull JSONObject asks) {
        List<String> places = new ArrayList<>();
        for (JSONObject each : list(asks.optJSONArray("locations"))) places.add(text(each, "path"));
        List<JSONObject> files = list(in(asks, "rawInput").optJSONArray("files")), diffs = new ArrayList<>(list(asks.optJSONArray("content")));
        java.util.Set<String> left = new java.util.LinkedHashSet<>(places);
        for (JSONObject each : diffs) left.add(text(each, "path"));
        List<AgentCall> out = new ArrayList<>();
        // Version 1 says of each file what is done to it. It takes the indentation all lines of a patch share off that, and has
        // no diff of one that does not fit the file any more: of most changes within a block.
        for (JSONObject each : files) {
            String from = text(each, "filePath"), moved = text(each, "movePath"), type = text(each, "type");
            JSONObject diff = null;
            for (JSONObject its : diffs) if (diff == null && text(its, "path").equals(moved.isEmpty() ? from : moved)) diff = its;
            diffs.remove(diff);
            left.removeAll(Arrays.asList(from, moved));
            if (type.equals("add")) out.add(AgentCall.write(from, added(text(each, "patch"))));
            else if (type.equals("delete")) out.add(AgentCall.command("rm -- " + AgentCall.quoted(from), null));
            else changes(from, moved, diff, text(each, "patch"), out);
        }
        int at = 0;
        for (JSONObject diff : files.isEmpty() ? diffs : Collections.<JSONObject>emptyList()) {
            String path = text(diff, "path"), from = "";
            // The place a file is moved from comes before where it goes, and has no diff.
            if (at + 1 < places.size() && !places.get(at).equals(path) && places.get(at + 1).equals(path)) from = places.get(at++);
            if (at < places.size() && places.get(at).equals(path)) at++;
            left.removeAll(Arrays.asList(path, from));
            if (!from.isEmpty()) changes(from, path, diff, "", out);
            else if (diff.isNull("oldText")) out.add(AgentCall.write(path, text(diff, "newText")));
            else if (text(diff, "newText").isEmpty()) out.add(AgentCall.command("rm -- " + AgentCall.quoted(path), null));
            else changes(path, "", diff, "", out);
        }
        // What it does to these is not said, and they are asked about.
        left.remove("");
        for (String path : left) out.add(AgentCall.edit(path, "", ""));
        return out;
    }

    /** The change of the file at {@code path}, and where it goes, "" for nowhere. {@code patch} is asked where there is no {@code diff}. */
    private static void changes(String path, String moved, @Nullable JSONObject diff, String patch, List<AgentCall> into) {
        String before = diff == null ? "" : text(diff, "oldText"), after = diff == null ? "" : text(diff, "newText");
        if (diff == null) into.add(AgentCall.edit(path, pieces(patch)));
        else if (moved.isEmpty() || !before.equals(after)) into.add(AgentCall.edit(path, changed(before, after)));
        if (!moved.isEmpty()) into.add(AgentCall.command("mv -- " + AgentCall.quoted(path) + " " + AgentCall.quoted(moved), null));
    }

    /** What goes and what comes in each piece of {@code patch}; two times nothing where it has none. */
    private static String[] pieces(String patch) {
        List<String> out = new ArrayList<>();
        StringBuilder goes = new StringBuilder(), comes = new StringBuilder();
        boolean in = false;
        for (String line : (patch + "\n@@").split("\n")) {
            if (line.startsWith("@@")) {
                if (!goes.toString().contentEquals(comes)) Collections.addAll(out, changed(goes.toString(), comes.toString()));
                goes.setLength(0);
                comes.setLength(0);
                in = true;
            } else if (in && !line.isEmpty() && !line.startsWith("\\")) {
                if (!line.startsWith("+")) goes.append(line, 1, line.length()).append('\n');
                if (!line.startsWith("-")) comes.append(line, 1, line.length()).append('\n');
            }
        }
        return out.isEmpty() ? new String[] {"", ""} : out.toArray(new String[0]);
    }

    /** What a new file has, by its {@code patch}, less the indentation all its lines share: a diff is made of what stands there, which goes. */
    private static String added(String patch) {
        StringBuilder out = new StringBuilder();
        boolean text = false;
        for (String line : patch.split("\n", -1)) {
            text |= line.startsWith("@@");
            if (text && line.startsWith("+")) out.append(line, 1, line.length()).append('\n');
            else if (text && line.startsWith("\\") && out.length() > 0) out.setLength(out.length() - 1);
        }
        return out.toString();
    }

    /** Of two whole texts, the lines from the first that differs to the last. */
    private static String[] changed(String before, String after) {
        String[] was = before.split("(?<=\n)"), now = after.split("(?<=\n)");
        int first = 0, a = was.length, b = now.length;
        while (first < a && first < b && was[first].equals(now[first])) first++;
        while (a > first && b > first && was[a - 1].equals(now[b - 1])) {
            a--;
            b--;
        }
        return new String[] {String.join("", Arrays.copyOfRange(was, first, a)), String.join("", Arrays.copyOfRange(now, first, b))};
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
