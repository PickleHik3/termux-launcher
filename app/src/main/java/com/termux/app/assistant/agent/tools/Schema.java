package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Builds a tool's argument schema, and reads arguments as models really send them. */
final class Schema {
    private final JSONObject properties = new JSONObject();
    private final JSONArray required = new JSONArray();

    @NonNull
    Schema string(@NonNull String name, @NonNull String description, boolean needed) throws JSONException {
        return put(name, "string", description, needed);
    }

    @NonNull
    Schema integer(@NonNull String name, @NonNull String description) throws JSONException {
        return put(name, "integer", description, false);
    }

    @NonNull
    Schema bool(@NonNull String name, @NonNull String description) throws JSONException {
        return put(name, "boolean", description, false);
    }

    @NonNull
    Schema property(@NonNull String name, @NonNull JSONObject schema, boolean needed) throws JSONException {
        properties.put(name, schema);
        if (needed) required.put(name);
        return this;
    }

    private Schema put(String name, String type, String description, boolean needed) throws JSONException {
        return property(name, new JSONObject().put("type", type).put("description", description), needed);
    }

    @NonNull
    JSONObject build() throws JSONException {
        return new JSONObject().put("type", "object").put("properties", properties).put("required", required);
    }

    /** A needed string argument; the throw's message is what the model reads. */
    @NonNull
    static String need(@NonNull JSONObject args, @NonNull String name) {
        Object value = args.opt(name);
        if (!(value instanceof String)) throw new IllegalArgumentException("Missing argument: " + name);
        return (String) value;
    }

    /** A whole number, also when it came as text; {@code fallback} when absent or unreadable. */
    static int integer(@NonNull JSONObject args, @NonNull String name, int fallback) {
        Object value = args.opt(name);
        if (value instanceof Number) return ((Number) value).intValue();
        if (value instanceof String) {
            try {
                return Integer.parseInt(((String) value).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    static boolean bool(@NonNull JSONObject args, @NonNull String name) {
        Object value = args.opt(name);
        return Boolean.TRUE.equals(value) || "true".equals(value);
    }
}
