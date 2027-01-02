package com.termux.launcherctl;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.R;
import com.termux.app.assistant.AssistantChanges;
import com.termux.app.assistant.LauncherStateWords;
import com.termux.app.state.LauncherStates;
import com.termux.app.state.SavedStates;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/** {@code launcherctl state}: the saved states of the launcher, listed, saved and put back (ADR 0107). */
final class StateRoutes {
    static final String PATH = "/v1/state", RESTORE = PATH + "/restore";
    /** So much of an id is enough to tell ten of them apart, and is what the list prints. */
    private static final int ID_CHARS = 8;
    private static final int NAME_MOST = 80;

    private StateRoutes() {
    }

    static boolean handles(@NonNull String method, @NonNull String path) {
        return path.equals(PATH) && ("GET".equals(method) || "POST".equals(method)) || path.equals(RESTORE) && "POST".equals(method);
    }

    /** The list as lines: an id, when, and what it is, tab separated. */
    @WorkerThread
    @NonNull
    static String text(@NonNull Context context) {
        StringBuilder lines = new StringBuilder();
        for (SavedStates.State each : AssistantChanges.of(context).saved()) {
            lines.append(id(each)).append('\t').append(time(each)).append('\t').append(LauncherStateWords.name(context, each).replaceAll("\\s+", " ")).append('\n');
        }
        return lines.toString();
    }

    @WorkerThread
    @NonNull
    static JSONObject handle(@NonNull Context context, @NonNull String method, @NonNull String path, @Nullable String body) throws JSONException {
        AssistantChanges changes = AssistantChanges.of(context);
        if (method.equals("GET")) {
            JSONArray all = new JSONArray();
            for (SavedStates.State each : changes.saved()) all.put(json(context, each));
            return new JSONObject().put("ok", true).put("states", all);
        }
        JSONObject asked;
        try {
            asked = new JSONObject(body == null || body.trim().isEmpty() ? "{}" : body);
        } catch (JSONException e) {
            return refused("invalid_json", "The request is not JSON.");
        }
        if (path.equals(PATH)) {
            String name = asked.optString("name").trim().replaceAll("\\s+", " ");
            if (name.isEmpty()) return refused("invalid_name", "A state needs a name.");
            if (name.length() > NAME_MOST) return refused("invalid_name", "A name has at most " + NAME_MOST + " characters.");
            return new JSONObject().put("ok", true).put("state", json(context, changes.save(name)));
        }
        String wanted = asked.optString("state").trim();
        SavedStates.State state = find(changes.saved(), wanted);
        if (state == null) return refused("not_found", "No saved state is called " + wanted + ". launcherctl state list prints them.");
        LauncherStates.Back back = changes.backTo(state, context.getString(R.string.launcher_state_before_back, LauncherStateWords.name(context, state)));
        return new JSONObject().put("ok", true).put("put_back", back.back.size()).put("changed_since", new JSONArray(back.kept)).put("failed", new JSONArray(back.failed));
    }

    /** By its id, as the list prints it, or by its name; of two with one name the newest. */
    @Nullable
    static SavedStates.State find(@NonNull List<SavedStates.State> all, @NonNull String wanted) {
        for (SavedStates.State each : all) if (each.id.equals(wanted) || id(each).equals(wanted)) return each;
        for (SavedStates.State each : all) if (each.chat == 0L && each.name.equalsIgnoreCase(wanted)) return each;
        return null;
    }

    @NonNull
    private static String id(@NonNull SavedStates.State state) {
        return state.id.substring(0, Math.min(ID_CHARS, state.id.length()));
    }

    @NonNull
    private static String time(@NonNull SavedStates.State state) {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(new java.util.Date(state.atMs));
    }

    @NonNull
    private static JSONObject json(@NonNull Context context, @NonNull SavedStates.State state) throws JSONException {
        JSONObject out = new JSONObject().put("id", id(state)).put("name", LauncherStateWords.name(context, state)).put("saved", time(state));
        if (state.chat != 0L) out.put("chat", state.chat).put("changes", new JSONArray(state.changes().keySet()));
        return out;
    }

    @NonNull
    private static JSONObject refused(@NonNull String code, @NonNull String why) throws JSONException {
        return new JSONObject().put("ok", false).put("error", code).put("message", why);
    }
}
