package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A chat written out: Markdown to read, or JSONL with one JSON object a line, the chat first and then
 * every message, an agent's answer as each thing it said, called and got back.
 */
public final class AssistantChatExport {
    public enum Format { MARKDOWN, JSONL }

    private AssistantChatExport() {
    }

    @NonNull
    static String write(@NonNull Format format, @NonNull AssistantChat chat, @Nullable String folder,
                        @NonNull List<AssistantMessage> messages, @NonNull Map<Long, List<String>> steps) {
        try {
            return format == Format.JSONL ? jsonl(chat, folder, messages, steps) : markdown(chat, messages, steps);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<JSONObject> read(@Nullable List<String> kept) {
        List<JSONObject> out = new ArrayList<>();
        if (kept == null) return out;
        for (String json : kept) {
            try {
                JSONObject step = new JSONObject(json);
                // A command is written out as it was typed.
                if (!AssistantAgentTurn.isExpansion(step)) out.add(step);
            } catch (JSONException ignored) {
                // A step that cannot be read is not written out.
            }
        }
        return out;
    }

    private static String jsonl(AssistantChat chat, String folder, List<AssistantMessage> messages, Map<Long, List<String>> steps)
        throws JSONException {
        StringBuilder out = new StringBuilder();
        line(out, new JSONObject().put("type", "chat").put("id", chat.id).put("title", chat.title).put("created_ms", chat.createdMs)
            .putOpt("folder", folder));
        for (AssistantMessage message : messages) {
            List<String> kept = steps.get(message.id);
            if (!AssistantAgentTurn.worked(kept)) {
                JSONObject each = new JSONObject().put("type", "message").put("id", message.id).put("role", message.role)
                    .put("content", message.text).put("state", message.state).put("created_ms", message.createdMs)
                    .putOpt("thinking", message.thinking);
                if (message.images != null) each.put("images", new JSONArray(message.images));
                line(out, each);
            }
            for (JSONObject step : read(kept)) {
                boolean mark = step.has("summary");
                JSONObject each = new JSONObject().put("type", mark ? "summary" : "message").put("id", message.id);
                for (java.util.Iterator<String> keys = step.keys(); keys.hasNext(); ) {
                    String key = keys.next();
                    if ("_tai_images".equals(key)) each.put("images", step.get(key));
                    else if ("_tai_model".equals(key)) each.put("model", step.get(key));
                    else if ("_tai_custom".equals(key)) each.put("extension", step.get(key));
                    else if (!key.startsWith("_tai") && !(mark && "role".equals(key))) each.put(key, step.get(key));
                }
                line(out, each);
            }
        }
        return out.toString();
    }

    private static void line(StringBuilder out, JSONObject object) {
        out.append(object.toString()).append('\n');
    }

    private static String markdown(AssistantChat chat, List<AssistantMessage> messages, Map<Long, List<String>> steps) {
        StringBuilder out = new StringBuilder("# ").append(chat.title).append('\n');
        for (AssistantMessage message : messages) {
            out.append(message.isUser() ? "\n## User\n" : "\n## Assistant\n");
            List<String> kept = steps.get(message.id);
            if (!AssistantAgentTurn.worked(kept)) {
                said(out, message.text);
                images(out, message.images);
            }
            for (JSONObject step : read(kept)) {
                String role = step.optString("role");
                String content = step.optString("content");
                JSONObject added = step.optJSONObject("_tai_custom");
                if (added != null) {
                    // Not the user's words; one the extension shows nobody is not written out.
                    if (added.optBoolean("display")) {
                        out.append("\n*Added by an extension:*\n");
                        said(out, content);
                    }
                } else if ("tool".equals(role)) {
                    fenced(out, content);
                } else if ("user".equals(role)) {
                    out.append("\n## User\n");
                    said(out, content);
                    images(out, step.optString("_tai_images"));
                    out.append("\n## Assistant\n");
                } else if (step.has("summary")) {
                    out.append("\n*The chat up to here, summed up:*\n");
                    said(out, step.optString("summary"));
                } else {
                    said(out, content);
                    JSONArray calls = step.optJSONArray("tool_calls");
                    for (int i = 0; calls != null && i < calls.length(); i++) {
                        JSONObject function = calls.optJSONObject(i) == null ? null : calls.optJSONObject(i).optJSONObject("function");
                        if (function == null) continue;
                        out.append("\n**").append(function.optString("name")).append("**\n");
                        fenced(out, function.optString("arguments"));
                    }
                }
            }
        }
        return out.toString();
    }

    private static void said(StringBuilder out, String text) {
        if (!text.trim().isEmpty()) out.append('\n').append(text.trim()).append('\n');
    }

    private static void images(StringBuilder out, @Nullable String json) {
        for (com.termux.app.assistant.agent.AgentImage image : com.termux.app.assistant.agent.AgentImage.read(json)) {
            if (image.asFile) out.append("\n[").append(new java.io.File(image.path).getName()).append("](<").append(image.path).append(">)\n");
            else out.append("\n![image](<").append(image.path).append(">)\n");
        }
    }

    /** In a fence longer than any the text holds. */
    private static void fenced(StringBuilder out, String text) {
        int most = 2;
        for (int i = 0, run = 0; i < text.length(); i++) {
            run = text.charAt(i) == '`' ? run + 1 : 0;
            most = Math.max(most, run);
        }
        StringBuilder fence = new StringBuilder();
        for (int i = 0; i <= most; i++) fence.append('`');
        out.append('\n').append(fence).append('\n').append(text).append(text.endsWith("\n") ? "" : "\n").append(fence).append('\n');
    }
}
