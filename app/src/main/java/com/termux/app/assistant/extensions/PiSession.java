package com.termux.app.assistant.extensions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.AssistantChatStore;
import com.termux.app.assistant.AssistantMessage;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import static com.termux.app.assistant.extensions.PiMessages.object;
import static com.termux.app.assistant.extensions.PiMessages.put;

/**
 * A stored chat as a pi session: its questions, answers, calls and results as message entries in one
 * line, and between them what the extensions themselves kept. This is what {@code ctx.sessionManager}
 * reads, so an extension finds its state again after a restart.
 */
final class PiSession {
    private PiSession() {
    }

    @NonNull
    static String time(long ms) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(ms));
    }

    @NonNull
    static JSONObject header(long chatId, @NonNull File cwd, long createdMs) {
        return object("type", "session", "version", 3, "id", "assistant-chat-" + chatId, "timestamp", time(createdMs), "cwd", cwd.getPath());
    }

    /** What is kept of one call of an extension's tool, for its entry. */
    @NonNull
    static String details(@NonNull String callId, @Nullable Object details, boolean error) {
        return object("kind", "details", "callId", callId, "details", details, "isError", error).toString();
    }

    @NonNull
    static JSONArray entries(@NonNull List<AssistantMessage> history, @NonNull Map<Long, List<String>> steps,
                             @NonNull List<AssistantChatStore.ExtensionEntry> kept, @NonNull String title) {
        Map<String, JSONObject> details = new HashMap<>();
        Map<Long, List<JSONObject>> own = new HashMap<>();
        for (AssistantChatStore.ExtensionEntry row : kept) {
            JSONObject json = read(row.json);
            if (json == null) continue;
            if ("details".equals(json.optString("kind"))) details.put(json.optString("callId"), json);
            else own.computeIfAbsent(row.messageId, id -> new ArrayList<>()).add(json);
        }
        Line line = new Line();
        if (!title.isEmpty()) line.add("name", 0, object("type", "session_info", "name", title));
        line.own(own.remove(0L));
        Map<String, String> names = new HashMap<>();
        for (AssistantMessage message : history) {
            List<String> made = message.isUser() ? null : steps.get(message.id);
            if (message.isUser()) {
                line.message("m" + message.id, message.createdMs,
                    object("role", "user", "content", message.text, "timestamp", message.createdMs));
            } else if (made != null && !made.isEmpty()) {
                int step = 0;
                for (String json : made) {
                    JSONObject chat = read(json);
                    if (chat == null) continue;
                    String id = "m" + message.id + "-" + step++;
                    if ("compaction".equals(chat.optString("role"))) {
                        line.compaction(id, message.createdMs, chat);
                        continue;
                    }
                    JSONObject custom = chat.optJSONObject("_tai_custom");
                    if (custom != null && !custom.optString("type").isEmpty()) {
                        line.add(id, message.createdMs, object("type", "custom_message", "customType", custom.optString("type"),
                            "content", chat.optString("content"), "display", custom.optBoolean("display"), "details", custom.opt("details")));
                        continue;
                    }
                    JSONObject written = PiMessages.toPi(chat, names, "");
                    put(written, "timestamp", message.createdMs);
                    JSONObject more = details.get(chat.optString("tool_call_id"));
                    if (more != null) {
                        put(written, "details", more.opt("details"));
                        put(written, "isError", more.optBoolean("isError"));
                    }
                    line.message(id, message.createdMs, written);
                }
            } else if (!message.text.trim().isEmpty()) {
                line.message("m" + message.id, message.createdMs, put(PiMessages.toPi(
                    object("role", "assistant", "content", message.text), names, ""), "timestamp", message.createdMs));
            }
            line.own(own.remove(message.id));
        }
        // Kept at a message that is gone.
        for (List<JSONObject> rest : own.values()) line.own(rest);
        return line.entries;
    }

    @Nullable
    private static JSONObject read(String json) {
        try {
            return new JSONObject(json);
        } catch (JSONException e) {
            return null;
        }
    }

    /** The entries in order, each the child of the one before. */
    private static final class Line {
        final JSONArray entries = new JSONArray();
        private final List<String> messages = new ArrayList<>();
        private String leaf;

        void add(String id, long ms, JSONObject entry) {
            put(entry, "id", id);
            put(entry, "parentId", leaf == null ? JSONObject.NULL : leaf);
            if (!entry.has("timestamp")) put(entry, "timestamp", time(ms));
            entries.put(entry);
            leaf = id;
        }

        void message(String id, long ms, JSONObject message) {
            add(id, ms, object("type", "message", "message", message));
            messages.add(id);
        }

        void compaction(String id, long ms, JSONObject mark) {
            int first = messages.size() - mark.optInt("keep");
            add(id, ms, object("type", "compaction", "summary", mark.optString("summary"), "tokensBefore", 0,
                "firstKeptEntryId", first >= 0 && first < messages.size() ? messages.get(first) : id));
        }

        /** What extensions appended, under the ids the host gave it; a message not yet delivered among them. */
        void own(List<JSONObject> rows) {
            if (rows == null) return;
            for (JSONObject row : rows) {
                JSONObject entry = row.optJSONObject("entry");
                if (entry != null) {
                    add(entry.optString("id"), 0, entry);
                    continue;
                }
                JSONObject message = row.optJSONObject("message");
                if (message != null) add("p" + entries.length(), 0, object("type", "custom_message",
                    "customType", message.optString("customType"), "content", message.optString("content"),
                    "display", message.optBoolean("display"), "details", message.opt("details")));
            }
        }
    }
}
