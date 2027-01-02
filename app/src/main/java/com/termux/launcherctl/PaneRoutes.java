package com.termux.launcherctl;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.models.LauncherToolRegistry;
import com.termux.app.terminal.TerminalActionDispatcher;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URLDecoder;
import java.util.Iterator;
import java.util.Map;

/**
 * The Workspaces, windows and panes over HTTP ({@code /v1/workspaces}, {@code /v1/windows}, {@code
 * /v1/panes}), for {@code launcherctl workspace}, {@code window} and {@code pane} and for programs that
 * call the API themselves. Each route is one tool of {@link TerminalActionDispatcher}, run on the UI
 * thread; what a caller may reach is decided there. They answer while another app is in front:
 * {@code activity_not_running} says the launcher is not running at all.
 *
 * <p>{@code POST /v1/panes/{id}/wait} is the exception: it waits on a thread of its own ({@link #wait}).
 */
final class PaneRoutes {

    private static final String PANES = "/v1/panes";
    private static final String WINDOWS = "/v1/windows";
    private static final String WORKSPACES = "/v1/workspaces";

    private PaneRoutes() {}

    static boolean handles(@NonNull String path) {
        for (String root : new String[] {PANES, WINDOWS, WORKSPACES}) {
            if (path.equals(root) || path.startsWith(root + "/")) return true;
        }
        return false;
    }

    /** The 403 every one of them answers while the setting is off; null while it is on. */
    @Nullable
    static JSONObject switchedOff(@NonNull Context context) throws JSONException {
        if (TermuxAppSharedPreferences.build(context).isAgentPanesEnabled()) return null;
        return error(403, "panes_api_disabled",
            "Programs may not control panes: Let programs and agents control panes is off in Settings");
    }

    @NonNull
    static JSONObject run(@NonNull String method, @NonNull String path, @NonNull Map<String, String> query,
                          @Nullable String body) throws JSONException {
        String tool = toolFor(method, path);
        if (tool == null) return error(404, "not_found", "Unknown endpoint: " + method + " " + path);
        String id = idFrom(path);
        return runTool(tool, query, body, id == null ? null : path.startsWith(WORKSPACES) ? "workspace" : "id", id);
    }

    /**
     * Runs {@code tool} with what the request carries: the fields of its JSON body, those of its query
     * the body leaves out, and {@code key} from its path.
     */
    @NonNull
    static JSONObject runTool(@NonNull String tool, @NonNull Map<String, String> query, @Nullable String body,
                              @Nullable String key, @Nullable String value) throws JSONException {
        JSONObject arguments = body(body);
        if (arguments == null) return badBody();
        if (key != null) arguments.put(key, value);
        for (Map.Entry<String, String> each : query.entrySet()) {
            if (!arguments.has(each.getKey())) arguments.put(each.getKey(), each.getValue());
        }
        TerminalActionDispatcher dispatcher = TerminalActionDispatcher.getInstance();
        return dispatcher.isAttached() ? dispatcher.execute(tool, arguments) : notRunning();
    }

    /** {@code POST /v1/panes/{id}/wait}, on the caller's thread until it is over: {@link PaneWait}. */
    @NonNull
    static JSONObject wait(@NonNull Context context, @NonNull String path, @Nullable String body) throws JSONException {
        JSONObject refusal = switchedOff(context);
        if (refusal != null) return refusal;
        JSONObject arguments = body(body);
        if (arguments == null) return badBody();
        JSONObject[] invalid = new JSONObject[1];
        PaneWait wait = PaneWait.parse(idFrom(path), arguments, invalid);
        if (wait == null) return invalid[0];
        TerminalActionDispatcher dispatcher = TerminalActionDispatcher.getInstance();
        if (!dispatcher.isAttached()) return notRunning();
        return wait.run(read -> dispatcher.execute(LauncherToolRegistry.TOOL_PANE_READ, read), PaneWait.SYSTEM_CLOCK);
    }

    /**
     * The answer as text, for a caller that asked for it; null for the usual JSON, refusals included.
     * An open with {@code "print":"id"} is the new pane's id; {@code format=text} on a pane's text or on
     * the Workspaces is the text itself, or a line for each.
     */
    @Nullable
    static String textAnswer(@NonNull String method, @NonNull String path, @NonNull Map<String, String> query,
                             @Nullable String body, @NonNull JSONObject result) {
        if (!result.optBoolean("ok", false)) return null;
        if ("POST".equals(method)) {
            JSONObject asked = PANES.equals(path) || WINDOWS.equals(path) ? body(body) : null;
            String id = result.optString("id", "");
            return asked != null && "id".equals(asked.opt("print")) && !id.isEmpty() ? id + "\n" : null;
        }
        if (!"text".equals(query.get("format"))) return null;
        if (path.endsWith("/text")) return result.optString("text", "") + "\n";
        return WORKSPACES.equals(path) ? workspaceLines(result) : null;
    }

    /** {@code number TAB name TAB windows TAB panes}, and {@code TAB current} for the one in front. */
    @NonNull
    private static String workspaceLines(@NonNull JSONObject result) {
        StringBuilder out = new StringBuilder();
        JSONArray all = result.optJSONArray("workspaces");
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject each = all.optJSONObject(i);
            out.append(each.optInt("number")).append('\t')
                .append(each.isNull("name") ? "" : LinuxAppsRoutes.oneLine(each.optString("name"))).append('\t')
                .append(each.optInt("windows")).append('\t').append(each.optInt("panes"))
                .append(each.optBoolean("current") ? "\tcurrent\n" : "\n");
        }
        return out.toString();
    }

    /** The tool a route runs, or null for a route there is not. */
    @Nullable
    static String toolFor(@NonNull String method, @NonNull String path) {
        // "", "v1", what, "<id>", "<action>"
        String[] parts = path.split("/", -1);
        if (parts.length < 3 || parts.length > 5 || parts.length > 3 && parts[3].isEmpty()) return null;
        String action = parts.length == 3 ? "" : parts.length == 4 ? "*" : "*/" + parts[4];
        switch (method + " " + parts[2] + " " + action) {
            case "GET panes ": return LauncherToolRegistry.TOOL_PANE_LIST;
            case "POST panes ": return LauncherToolRegistry.TOOL_PANE_OPEN;
            case "GET panes *": return TerminalActionDispatcher.TOOL_PANE_INFO;
            case "POST panes */focus": return LauncherToolRegistry.TOOL_PANE_FOCUS;
            case "POST panes */close": return LauncherToolRegistry.TOOL_PANE_CLOSE;
            case "POST panes */write": return LauncherToolRegistry.TOOL_PANE_WRITE;
            case "GET panes */text": return LauncherToolRegistry.TOOL_PANE_READ;
            case "POST panes */resize": return TerminalActionDispatcher.TOOL_PANE_SET_SIZE;
            case "POST panes */agent": return TerminalActionDispatcher.TOOL_AGENT_STATUS;
            case "POST panes */agent-session": return TerminalActionDispatcher.TOOL_AGENT_SESSION;
            case "POST panes */text-field": return TerminalActionDispatcher.TOOL_PANE_TEXT_FIELD;
            // The windows are listed with their panes, by either name.
            case "GET windows ": return LauncherToolRegistry.TOOL_PANE_LIST;
            case "POST windows ": return TerminalActionDispatcher.TOOL_WINDOW_OPEN;
            case "POST windows */focus": return TerminalActionDispatcher.TOOL_WINDOW_FOCUS;
            case "POST windows */close": return TerminalActionDispatcher.TOOL_WINDOW_CLOSE_BY_ID;
            case "GET workspaces ": return TerminalActionDispatcher.TOOL_WORKSPACES;
            case "POST workspaces */focus": return TerminalActionDispatcher.TOOL_WORKSPACE_FOCUS;
            case "POST workspaces */name": return TerminalActionDispatcher.TOOL_WORKSPACE_NAME;
            default: return null;
        }
    }

    static boolean isWait(@NonNull String method, @NonNull String path) {
        return "POST".equals(method) && path.startsWith(PANES + "/") && path.endsWith("/wait")
            && path.split("/", -1).length == 5 && idFrom(path) != null;
    }

    /** The id, number or name in {@code /v1/panes/{id}[/action]} and the others' paths, or null. */
    @Nullable
    static String idFrom(@NonNull String path) {
        String[] parts = path.split("/", -1);
        if (parts.length < 4 || parts.length > 5 || parts[3].isEmpty()) return null;
        try {
            return URLDecoder.decode(parts[3], "UTF-8");
        } catch (java.io.UnsupportedEncodingException | IllegalArgumentException notEncoded) {
            return parts[3];
        }
    }

    /** Rate-limit key for a request: one bucket per action, whichever pane it names. */
    @NonNull
    static String rateLimitKey(@NonNull String method, @NonNull String path) {
        String[] parts = path.split("/", -1);
        if (handles(path) && parts.length > 3) {
            parts[3] = "*";
            path = String.join("/", parts);
        }
        return method + ":" + path;
    }

    // ---- bodies ----

    /** The body's fields, none for an empty one; null when it is no JSON object. */
    @Nullable
    private static JSONObject body(@Nullable String body) {
        if (body == null || body.trim().isEmpty()) return new JSONObject();
        try {
            return new JSONObject(body);
        } catch (JSONException e) {
            return null;
        }
    }

    @NonNull
    private static JSONObject badBody() throws JSONException {
        return error(400, "bad_request", "Request body must be a JSON object");
    }

    @NonNull
    static JSONObject notRunning() throws JSONException {
        return error(409, "activity_not_running", "The launcher is not running right now: open it and try again");
    }

    @NonNull
    static JSONObject error(int status, @NonNull String code, @NonNull String message) throws JSONException {
        return new JSONObject().put("ok", false).put("error", code).put("message", message).put("_statusCode", status);
    }

    /**
     * A refusal as the launcher's own routes send it: {@code ok}, {@code code} and {@code message}, the two
     * also under {@code error} as OpenAI's clients read them, and whatever else the route said of it.
     */
    @NonNull
    static JSONObject refusal(@NonNull JSONObject result) throws JSONException {
        Object raw = result.opt("error");
        JSONObject nested = raw instanceof JSONObject ? (JSONObject) raw : null;
        String code = nested != null ? nested.optString("code", "failed") : raw == null ? "failed" : String.valueOf(raw);
        String message = result.optString("message", nested == null ? "" : nested.optString("message", ""));
        JSONObject out = new JSONObject().put("ok", false).put("code", code).put("message", message);
        for (Iterator<String> keys = result.keys(); keys.hasNext(); ) {
            String key = keys.next();
            // The model routes' own fields, which a shared helper adds: they say the same again.
            if (key.equals("error") || key.equals("tai") || key.equals("error_code") || key.equals("type")) continue;
            if (!out.has(key)) out.put(key, result.get(key));
        }
        return out.put("error", new JSONObject().put("code", code).put("message", message));
    }
}
