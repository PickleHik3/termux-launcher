package com.termux.app.assistant.extensions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/** A chat's messages between the form the model is sent ({@code chat completions}) and pi's, which extensions read. */
final class PiMessages {
    /** On a pi message: where the one it was made from stands, so an untouched one goes back as it was. */
    private static final String AT = "_i";

    private PiMessages() {
    }

    @NonNull
    static JSONObject put(@NonNull JSONObject into, @NonNull String key, @Nullable Object value) {
        try {
            return into.put(key, value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    @NonNull
    static JSONObject object(Object... pairs) {
        JSONObject out = new JSONObject();
        for (int i = 0; i < pairs.length; i += 2) put(out, (String) pairs[i], pairs[i + 1]);
        return out;
    }

    @NonNull
    static JSONArray text(@NonNull String text) {
        return new JSONArray().put(object("type", "text", "text", text));
    }

    /** The words of pi content: a string, or its text blocks; an image is only named. */
    @NonNull
    static String words(@Nullable Object content) {
        if (content instanceof String) return (String) content;
        if (!(content instanceof JSONArray)) return "";
        StringBuilder out = new StringBuilder();
        JSONArray blocks = (JSONArray) content;
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject block = blocks.optJSONObject(i);
            if (block == null) continue;
            String piece = "text".equals(block.optString("type")) ? block.optString("text")
                // Images reach the model once the loop carries them: this is where they would go.
                : "image".equals(block.optString("type")) ? "[image " + block.optString("mimeType") + ": not passed to the model]" : "";
            if (piece.isEmpty()) continue;
            if (out.length() > 0) out.append('\n');
            out.append(piece);
        }
        return out.toString();
    }

    @NonNull
    private static JSONObject usage() {
        return object("input", 0, "output", 0, "cacheRead", 0, "cacheWrite", 0, "totalTokens", 0,
            "cost", object("input", 0, "output", 0, "cacheRead", 0, "cacheWrite", 0, "total", 0));
    }

    /** One message as pi writes it. {@code names}: the tool of each call made before, filled as they are met. */
    @NonNull
    static JSONObject toPi(@NonNull JSONObject message, @NonNull Map<String, String> names, @NonNull String model) {
        String role = message.optString("role");
        String content = message.optString("content");
        if ("tool".equals(role)) {
            String id = message.optString("tool_call_id");
            String name = names.get(id);
            return object("role", "toolResult", "toolCallId", id, "toolName", name == null ? "" : name,
                "content", text(content), "isError", false, "timestamp", 0);
        }
        if (!"assistant".equals(role)) return object("role", role.equals("system") ? "system" : "user", "content", content, "timestamp", 0);
        JSONArray blocks = new JSONArray();
        if (!content.isEmpty()) blocks.put(object("type", "text", "text", content));
        JSONArray calls = message.optJSONArray("tool_calls");
        for (int i = 0; calls != null && i < calls.length(); i++) {
            JSONObject call = calls.optJSONObject(i);
            JSONObject function = call == null ? null : call.optJSONObject("function");
            if (function == null) continue;
            JSONObject arguments;
            try {
                arguments = new JSONObject(function.optString("arguments", "{}"));
            } catch (JSONException e) {
                arguments = new JSONObject();
            }
            names.put(call.optString("id"), function.optString("name"));
            blocks.put(object("type", "toolCall", "id", call.optString("id"), "name", function.optString("name"), "arguments", arguments));
        }
        return object("role", "assistant", "content", blocks, "api", "openai-completions", "provider", "launcher",
            "model", model, "usage", usage(), "stopReason", calls != null && calls.length() > 0 ? "toolUse" : "stop", "timestamp", 0);
    }

    /** A request's messages, without its system message, for the {@code context} event. */
    @NonNull
    static JSONArray toPi(@NonNull JSONArray messages, @NonNull String model) {
        Map<String, String> names = new HashMap<>();
        JSONArray out = new JSONArray();
        for (int i = 0; i < messages.length(); i++) {
            JSONObject message = messages.optJSONObject(i);
            if (message != null) out.put(put(toPi(message, names, model), AT, i));
        }
        return out;
    }

    /**
     * What the handlers returned, to be sent. An untouched message goes back as it was, with what only
     * its model reads; and the rule of a chat is kept: each call has its result, or neither is sent.
     */
    @NonNull
    static JSONArray toChat(@NonNull JSONArray returned, @NonNull JSONArray originals, @NonNull String model) {
        JSONArray sent = toPi(originals, model);
        JSONArray out = new JSONArray();
        for (int i = 0; i < returned.length(); i++) {
            JSONObject message = returned.optJSONObject(i);
            if (message == null) continue;
            int at = message.optInt(AT, -1);
            if (at >= 0 && at < originals.length() && same(message, sent.opt(at))) out.put(originals.opt(at));
            else {
                JSONObject made = fromPi(message);
                if (made == null) continue;
                // A rewritten message keeps its pictures: pi's form here names none.
                JSONObject was = at < 0 ? null : originals.optJSONObject(at);
                if (was != null && was.has("_tai_images") && was.optString("role").equals(made.optString("role"))) {
                    put(made, "_tai_images", was.opt("_tai_images"));
                }
                out.put(made);
            }
        }
        return paired(out);
    }

    @Nullable
    private static JSONObject fromPi(JSONObject message) {
        switch (message.optString("role")) {
            case "system":
                return null;
            case "toolResult":
                return object("role", "tool", "tool_call_id", message.optString("toolCallId"), "content", words(message.opt("content")));
            case "assistant": {
                JSONObject out = object("role", "assistant", "content", words(message.opt("content")));
                JSONArray blocks = message.optJSONArray("content");
                JSONArray calls = new JSONArray();
                for (int i = 0; blocks != null && i < blocks.length(); i++) {
                    JSONObject block = blocks.optJSONObject(i);
                    if (block == null || !"toolCall".equals(block.optString("type"))) continue;
                    JSONObject arguments = block.optJSONObject("arguments");
                    calls.put(object("id", block.optString("id"), "type", "function", "function",
                        object("name", block.optString("name"), "arguments", arguments == null ? "{}" : arguments.toString())));
                }
                if (calls.length() > 0) put(out, "tool_calls", calls);
                return out;
            }
            case "compactionSummary":
            case "branchSummary":
                return object("role", "user", "content", message.optString("summary"));
            default:
                return object("role", "user", "content", words(message.opt("content")));
        }
    }

    @NonNull
    private static JSONArray paired(JSONArray messages) {
        JSONArray out = new JSONArray();
        Set<String> open = new LinkedHashSet<>();
        for (int i = 0; i < messages.length(); i++) {
            JSONObject message = messages.optJSONObject(i);
            if ("tool".equals(message.optString("role"))) {
                if (open.remove(message.optString("tool_call_id"))) out.put(message);
                continue;
            }
            close(open, out);
            out.put(message);
            JSONArray calls = message.optJSONArray("tool_calls");
            for (int c = 0; calls != null && c < calls.length(); c++) open.add(calls.optJSONObject(c).optString("id"));
        }
        close(open, out);
        return out;
    }

    private static void close(Set<String> open, JSONArray out) {
        for (String id : open) out.put(object("role", "tool", "tool_call_id", id, "content", "(left out)"));
        open.clear();
    }

    /** Stands where a picture's bytes were, with its number. */
    private static final String PICTURE = "launcher-picture:";

    /** A request's body with a short name where each picture's bytes are, which {@code pictures} takes; the body is left as it is. */
    @NonNull
    static JSONObject withoutPictures(@NonNull JSONObject body, @NonNull List<String> pictures) {
        return swapped(body, url -> {
            if (!url.startsWith("data:")) return url;
            pictures.add(url);
            return PICTURE + (pictures.size() - 1);
        });
    }

    /** Puts them back where their names still stand. */
    @NonNull
    static JSONObject withPictures(@NonNull JSONObject body, @NonNull List<String> pictures) {
        return swapped(body, url -> {
            for (int i = 0; i < pictures.size(); i++) if (url.equals(PICTURE + i)) return pictures.get(i);
            return url;
        });
    }

    /** {@code body} with the address of each picture part changed: what holds one is copied, the rest is shared. */
    private static JSONObject swapped(JSONObject body, UnaryOperator<String> change) {
        JSONArray messages = body.optJSONArray("messages");
        if (messages == null) return body;
        JSONArray out = new JSONArray();
        boolean any = false;
        for (int i = 0; i < messages.length(); i++) {
            JSONObject message = messages.optJSONObject(i);
            JSONArray parts = message == null ? null : message.optJSONArray("content");
            if (parts == null) {
                out.put(messages.opt(i));
                continue;
            }
            JSONArray content = new JSONArray();
            boolean swappedOne = false;
            for (int p = 0; p < parts.length(); p++) {
                JSONObject part = parts.optJSONObject(p);
                JSONObject image = part == null ? null : part.optJSONObject("image_url");
                String url = image == null ? "" : image.optString("url");
                String to = image == null ? "" : change.apply(url);
                if (to.equals(url)) {
                    content.put(parts.opt(p));
                    continue;
                }
                content.put(with(part, "image_url", with(image, "url", to)));
                swappedOne = true;
            }
            any |= swappedOne;
            out.put(swappedOne ? with(message, "content", content) : message);
        }
        return any ? with(body, "messages", out) : body;
    }

    /** A copy of {@code of} with {@code key} set, sharing every other value. */
    private static JSONObject with(JSONObject of, String key, Object value) {
        JSONObject out = new JSONObject();
        for (Iterator<String> keys = of.keys(); keys.hasNext(); ) {
            String each = keys.next();
            put(out, each, of.opt(each));
        }
        return put(out, key, value);
    }

    /** Equal as JSON; Android's classes have no such test of their own. */
    static boolean same(@Nullable Object a, @Nullable Object b) {
        if (a instanceof JSONObject && b instanceof JSONObject) {
            JSONObject x = (JSONObject) a;
            JSONObject y = (JSONObject) b;
            if (x.length() != y.length()) return false;
            Set<String> keys = new HashSet<>();
            for (Iterator<String> it = x.keys(); it.hasNext(); ) keys.add(it.next());
            for (String key : keys) if (!y.has(key) || !same(x.opt(key), y.opt(key))) return false;
            return true;
        }
        if (a instanceof JSONArray && b instanceof JSONArray) {
            JSONArray x = (JSONArray) a;
            JSONArray y = (JSONArray) b;
            if (x.length() != y.length()) return false;
            for (int i = 0; i < x.length(); i++) if (!same(x.opt(i), y.opt(i))) return false;
            return true;
        }
        if (a instanceof Number && b instanceof Number) return ((Number) a).doubleValue() == ((Number) b).doubleValue();
        return a == null ? b == null : a.equals(b);
    }
}
