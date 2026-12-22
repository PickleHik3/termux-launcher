package com.termux.launcherctl;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.terminal.TerminalActionDispatcher;
import com.termux.launcherctl.LauncherToolRegistry.ToolMetadata;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The routes {@code launcherctl action list} and {@code launcherctl action run} sit on: the
 * command palette's actions by id, run through {@link TerminalActionDispatcher} as a pick in the
 * palette is, so a script or an agent can go to a place or open a screen without a gesture.
 *
 * <p>A script runs what the palette runs on one tap. What the palette asks about first (closing a
 * pane, pasting into a shell, sharing its text, restarting the phone) stays with the person at the
 * screen, and so do the few in {@link #needsThePerson}: the pane routes keep a script out of
 * shells it did not open, and an action must not be a way around that.
 */
final class ActionRoutes {

    private ActionRoutes() {
    }

    static boolean handles(@NonNull String method, @NonNull String path) {
        if ("/v1/actions".equals(path)) return "GET".equals(method);
        return "/v1/actions/run".equals(path) && "POST".equals(method);
    }

    @NonNull
    static JSONObject run(@Nullable String body) throws JSONException {
        JSONObject request;
        try {
            request = new JSONObject(body == null ? "" : body);
        } catch (JSONException e) {
            return error(400, "bad_request", "Request body must be a JSON object");
        }
        String id = request.optString("id", "").trim();
        ToolMetadata tool = LauncherToolRegistry.getInstance().getTool(id);
        JSONObject refusal = refusalOf(id, tool);
        if (refusal != null) return refusal;
        JSONObject arguments = request.optJSONObject("arguments");
        JSONObject result = TerminalActionDispatcher.getInstance().execute(tool.name,
            arguments == null ? new JSONObject() : arguments);
        return result.optBoolean("ok", false) ? result.put("action", tool.name) : result;
    }

    /** Why a script may not run {@code tool}, or null when it may. */
    @Nullable
    @VisibleForTesting
    static JSONObject refusalOf(@NonNull String id, @Nullable ToolMetadata tool) throws JSONException {
        if (tool == null || !inPalette(tool)) {
            return error(404, "no_action", "No action has the id '" + id
                + "'; launcherctl action list prints them");
        }
        if (needsThePerson(tool)) {
            return error(403, "needs_user", "'" + tool.name
                + "' is for the person at the screen: ask them to pick it in the command palette");
        }
        return null;
    }

    /** The actions a script may run, in the palette's order. */
    @NonNull
    static List<ToolMetadata> actions() {
        List<ToolMetadata> out = new ArrayList<>();
        for (ToolMetadata tool : LauncherToolRegistry.getInstance().getTools()) {
            if (inPalette(tool) && !needsThePerson(tool)) out.add(tool);
        }
        return out;
    }

    private static boolean inPalette(@NonNull ToolMetadata tool) {
        return tool.category != null && tool.titleRes != 0;
    }

    private static boolean needsThePerson(@NonNull ToolMetadata tool) {
        return tool.requiresConfirmation
            // Text out of a shell the script may not read, and the microphone.
            || LauncherToolRegistry.TOOL_CLIPBOARD_COPY_SELECTED.equals(tool.name)
            || LauncherToolRegistry.TOOL_VOICE_DICTATE.equals(tool.name);
    }

    /** One line per action: {@code id TAB title}, and {@code TAB name=} for each argument it takes. */
    @NonNull
    static String listText(@NonNull Context context) {
        StringBuilder out = new StringBuilder();
        for (ToolMetadata tool : actions()) {
            out.append(tool.name).append('\t')
                .append(LinuxAppsRoutes.oneLine(context.getString(tool.titleRes)));
            JSONObject properties = tool.schema.optJSONObject("properties");
            if (properties != null) {
                for (Iterator<String> names = properties.keys(); names.hasNext(); ) {
                    out.append('\t').append(names.next()).append('=');
                }
            }
            out.append('\n');
        }
        return out.toString();
    }

    @NonNull
    static JSONObject listJson(@NonNull Context context) throws JSONException {
        JSONArray array = new JSONArray();
        for (ToolMetadata tool : actions()) {
            array.put(new JSONObject().put("id", tool.name)
                .put("title", context.getString(tool.titleRes))
                .put("description", tool.description).put("arguments", tool.schema));
        }
        return new JSONObject().put("ok", true).put("actions", array);
    }

    @NonNull
    private static JSONObject error(int status, @NonNull String code, @NonNull String message)
            throws JSONException {
        return new JSONObject().put("ok", false).put("error", code).put("message", message)
            .put("_statusCode", status);
    }
}
