package com.termux.launcherctl;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.LauncherctlCheck;
import com.termux.app.assistant.NamedTerminals;
import com.termux.app.terminal.TerminalActionDispatcher;
import com.termux.app.terminal.WorkspaceRestore;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * The terminals a program names, over HTTP ({@code /v1/terminals}), for {@code launcherctl run}, {@code start},
 * {@code status}, {@code read}, {@code send}, {@code wait}, {@code stop} and {@code show}: {@link NamedTerminals}
 * with a caller and words from a request. Each may take as long as the program in the terminal does, so they
 * are answered on threads of their own.
 *
 * <p>With {@code "format":"text"} the answer is what a program printed, and one line more: the exit code for the
 * caller, a space, and how it stands.
 */
final class TerminalRoutes {

    private static final String ROOT = "/v1/terminals";
    /** Where launcherctl says what it is about to do for a chat of the Assistant's ({@link LauncherctlCheck}). */
    static final String ASK = "/v1/ask";
    /** How many may be answered at once, those that wait among them. */
    static final int MAX_CONCURRENT = 12;

    private TerminalRoutes() {}

    static boolean handles(@NonNull String path) {
        return path.equals(ROOT) || path.startsWith(ROOT + "/");
    }

    /** What the answer is: the fields, or {@link #text} when it was asked for as text. */
    static final class Reply {
        @NonNull final JSONObject fields;
        @Nullable final String text;

        private Reply(@NonNull JSONObject fields, @Nullable String text) {
            this.fields = fields;
            this.text = text;
        }
    }

    /** {@code GET /v1/terminals} looks at them all, {@code POST /v1/terminals/{name}/{verb}} works with one. */
    @NonNull
    static Reply run(@NonNull String method, @NonNull String path, @NonNull Map<String, String> query, @Nullable String body,
                     @NonNull BooleanSupplier gone) throws JSONException {
        JSONObject asked;
        try {
            asked = body == null || body.trim().isEmpty() ? new JSONObject() : new JSONObject(body);
        } catch (JSONException e) {
            return new Reply(PaneRoutes.error(400, "bad_request", "Request body must be a JSON object"), null);
        }
        for (Map.Entry<String, String> each : query.entrySet()) if (!asked.has(each.getKey())) asked.put(each.getKey(), each.getValue());
        boolean text = "text".equals(asked.optString("format"));
        String[] parts = path.split("/", -1);
        if (!(parts.length == 3 ? "GET" : parts.length == 5 ? "POST" : "").equals(method)) {
            return new Reply(PaneRoutes.error(404, "not_found", "Unknown endpoint: " + method + " " + path), null);
        }
        if (!TerminalActionDispatcher.getInstance().isAttached()) return new Reply(PaneRoutes.notRunning(), null);
        String caller = asked.optString("caller");
        String name = parts.length == 3 ? null : PaneRoutes.idFrom(path);
        NamedTerminals.Answer answer = name == null ? NamedTerminals.shared().status(caller, front())
            : verb(parts[4], caller, name, asked, gone);
        if (answer == null) return new Reply(PaneRoutes.error(404, "not_found", "Unknown endpoint: " + method + " " + path), null);
        return new Reply(answer.fields, text ? answer.lines() : null);
    }

    /** {@code POST /v1/ask}: the words launcherctl was given, each with a NUL behind it. Answers once it may go on, or may not. */
    @NonNull
    static JSONObject ask(@NonNull Context context, @NonNull Map<String, String> query, @Nullable String body,
                          @NonNull BooleanSupplier gone) throws JSONException {
        List<String> words = new ArrayList<>(Arrays.asList((body == null ? "" : body).split("\0", -1)));
        words.remove(words.size() - 1);
        String caller = query.get("caller");
        String refusal = LauncherctlCheck.refusal(context, caller == null ? "" : caller, words, query.get("cwd"), gone);
        return refusal == null ? new JSONObject().put("ok", true) : PaneRoutes.error(403, "not_allowed", refusal);
    }

    @Nullable
    private static NamedTerminals.Answer verb(@NonNull String verb, @NonNull String caller, @NonNull String name, @NonNull JSONObject asked,
                                              @NonNull BooleanSupplier gone) throws JSONException {
        NamedTerminals terminals = NamedTerminals.shared();
        long wait = Math.max(0L, Math.min(NamedTerminals.WAIT_MOST_MS, asked.optLong("timeout_ms", NamedTerminals.WAIT_MS)));
        switch (verb) {
            case "run":
            case "start":
                return terminals.run(caller, name, commandLine(asked.opt("command")), text(asked, "cwd"), wait, verb.equals("start"), gone);
            case "wait": return terminals.await(caller, name, text(asked, "for"), wait, gone);
            case "read": return terminals.read(caller, name, asked.optInt("lines", 0));
            case "send": return terminals.send(caller, name, asked.has("text") ? asked.optString("text") : null, text(asked, "key"), gone);
            case "stop": return terminals.stop(caller, name);
            case "show": {
                NamedTerminals.Answer shown = terminals.show(caller, name);
                if (shown != null) return shown;
                JSONObject went = PaneRoutes.runTool(TerminalActionDispatcher.TOOL_WORKSPACE_FOCUS, Collections.emptyMap(), null, "workspace", name);
                return terminals.wentTo(name, went.optBoolean("ok"));
            }
            default: return null;
        }
    }

    /** One word is a line for the shell, pipes and all; several are a program and its arguments, each as it stands. */
    @NonNull
    static String commandLine(@Nullable Object command) {
        if (command instanceof String) return (String) command;
        if (!(command instanceof JSONArray)) return "";
        JSONArray words = (JSONArray) command;
        if (words.length() == 1) return words.optString(0);
        List<String> argv = new ArrayList<>();
        for (int i = 0; i < words.length(); i++) argv.add(words.optString(i));
        StringBuilder line = new StringBuilder();
        // Quoted only where it has to be: the line stands in the terminal, and in what status tells.
        for (String word : argv) {
            line.append(line.length() == 0 ? "" : " ").append(WorkspaceRestore.quoted(word));
        }
        return line.toString();
    }

    /** What the person looks at, as {@code launcherctl workspace list --json} says it. */
    @NonNull
    private static String front() throws JSONException {
        return PaneRoutes.runTool(TerminalActionDispatcher.TOOL_WORKSPACES, Collections.emptyMap(), null, null, null).optString("front");
    }

    @Nullable
    private static String text(@NonNull JSONObject asked, @NonNull String key) {
        String value = asked.optString(key, "");
        return value.isEmpty() ? null : value;
    }

    /** One bucket for each verb, whichever terminal it names. */
    @NonNull
    static String rateLimitKey(@NonNull String method, @NonNull String path) {
        String[] parts = path.split("/", -1);
        return method + ":" + ROOT + (parts.length > 4 ? "/*/" + parts[4] : "");
    }
}
