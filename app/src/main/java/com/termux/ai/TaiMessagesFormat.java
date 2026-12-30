package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Anthropic's Messages format from and to the OpenAI shape the rest of the app keeps: a request
 * ({@link #request}), a whole reply ({@link #reply}) and a streamed one ({@link Stream}). Pure.
 *
 * <p>What differs, and is settled here:
 * <ul>
 *   <li>{@code max_tokens} must be there, and it counts the model's thinking too, so a cap made for
 *   the answer alone gets {@link #THINKING_ROOM} on top.</li>
 *   <li>{@code temperature}, {@code top_p} and {@code top_k} stay out: newer Claude models refuse them.</li>
 *   <li>With tools the model's thinking goes back as it came, in {@code reasoning_details} as OpenRouter
 *   writes it. It is signed for the conversation it came from, and one that has changed since (a tool more,
 *   its beginning made a summary) is refused whole; {@link #BETA} has the server leave the thought out instead.</li>
 *   <li>A call and its result only stand as such beside the tools they came from. A request that
 *   offers none has them as plain text.</li>
 * </ul>
 */
final class TaiMessagesFormat {
    /** The {@code anthropic-version} header. Other servers of this format were written to this one. */
    static final String VERSION = "2023-06-01";
    /** What a capped answer gets on top for the model's thinking. */
    static final int THINKING_ROOM = 4_096;
    /** The cap for a request that names none: what every Claude since 4 can write. */
    static final int DEFAULT_MAX_TOKENS = 32_000;
    /** The {@code anthropic-beta} that {@code block_binding} needs; see {@link #bindsThoughts}. */
    static final String BETA = "thinking-binding-controls-2026-08-01";
    private static final String DETAILS = "reasoning_details";
    private static final String THOUGHT = "reasoning.text";
    /** A thought the server gives in its own cipher only. */
    private static final String SEALED = "reasoning.encrypted";

    private static final String JSON_ONLY = "Answer with JSON only: no other words and no code fence.";

    private TaiMessagesFormat() {}

    // ---------------------------------------------------------------- request

    /** The Messages body for an OpenAI chat body that {@link TaiRemoteClient#sanitize} already cleaned. */
    @NonNull
    static JSONObject request(@NonNull JSONObject chat) throws JSONException {
        JSONArray tools = tools(chat.optJSONArray("tools"));
        boolean offersTools = tools.length() > 0;
        Turns turns = new Turns(offersTools);
        JSONArray messages = chat.optJSONArray("messages");
        for (int i = 0; messages != null && i < messages.length(); i++) {
            JSONObject message = messages.optJSONObject(i);
            if (message != null) turns.add(message);
        }
        turns.answerOpenCalls();
        if (chat.optJSONObject("response_format") != null
            && chat.getJSONObject("response_format").optString("type").startsWith("json")) turns.system(JSON_ONLY);

        JSONObject body = new JSONObject().put("model", chat.optString("model", ""));
        int cap = chat.optInt("max_completion_tokens", chat.optInt("max_tokens", 0));
        body.put("max_tokens", cap > 0 ? cap + THINKING_ROOM : DEFAULT_MAX_TOKENS);
        String system = turns.system.toString();
        if (offersTools) {
            // Rounds of calls send the same beginning again and again: the server may keep it.
            if (!system.isEmpty()) body.put("system", new JSONArray().put(kept(text(system))));
            JSONObject last = turns.lastBlock();
            if (last != null) kept(last);
            body.put("tools", tools);
            JSONObject choice = toolChoice(chat.opt("tool_choice"));
            if (choice != null) body.put("tool_choice", choice);
            // As pi asks: it thinks as long as it sees fit, and says what about.
            body.put("thinking", new JSONObject().put("type", "adaptive").put("display", "summarized")
                .put("block_binding", new JSONObject().put("prefix_mismatch_behavior", "drop_block")));
        } else if (!system.isEmpty()) {
            body.put("system", system);
        }
        body.put("messages", turns.turns);
        JSONArray stops = stops(chat.opt("stop"));
        if (stops.length() > 0) body.put("stop_sequences", stops);
        if (chat.optBoolean("stream", false)) body.put("stream", true);
        String effort = chat.optString("reasoning_effort", "");
        if (!effort.isEmpty()) body.put("output_config", new JSONObject().put("effort", effort));
        return body;
    }

    /** Whether {@code body}, as it is written out, needs {@link #BETA}. A quote inside a text is escaped, so only a key matches. */
    static boolean bindsThoughts(@NonNull String body) {
        return body.contains("\"block_binding\":");
    }

    /** Whether {@code body} gives the model thoughts of its own back. */
    static boolean sendsThoughts(@NonNull JSONObject body) {
        String text = body.toString();
        return text.contains("\"type\":\"thinking\"") || text.contains("\"type\":\"redacted_thinking\"");
    }

    /**
     * The body to ask again with, or {@code null}. A server with no room for {@code max_tokens} gets
     * the cap the caller named, without the room for thinking; one that does not take the effort or
     * the thinking, as models before 4.6, gets the body without.
     */
    @Nullable
    static JSONObject retryBody(@NonNull JSONObject sent, int status, @Nullable String errorBody) throws JSONException {
        if (status != 400 && status != 422 || errorBody == null) return null;
        String error = errorBody.toLowerCase(Locale.ROOT);
        int cap = sent.optInt("max_tokens", 0);
        if (cap > THINKING_ROOM && error.contains("max_tokens")) {
            return new JSONObject(sent.toString())
                .put("max_tokens", cap == DEFAULT_MAX_TOKENS ? THINKING_ROOM : cap - THINKING_ROOM);
        }
        if (sent.has("output_config") && (error.contains("effort") || error.contains("output_config"))) {
            JSONObject retry = new JSONObject(sent.toString());
            retry.remove("output_config");
            return retry;
        }
        return error.contains("thinking") || error.contains("signature") || error.contains("anthropic-beta")
            ? withoutThoughts(sent) : null;
    }

    /** {@code sent} with no word of thinking, or {@code null} when it has none. */
    @Nullable
    private static JSONObject withoutThoughts(@NonNull JSONObject sent) throws JSONException {
        JSONObject retry = new JSONObject(sent.toString());
        boolean had = retry.remove("thinking") != null;
        JSONArray turns = retry.optJSONArray("messages");
        for (int i = 0; turns != null && i < turns.length(); i++) {
            JSONArray content = turns.getJSONObject(i).optJSONArray("content");
            if (content == null) continue;
            JSONArray rest = new JSONArray();
            for (int j = 0; j < content.length(); j++) {
                if (!content.getJSONObject(j).optString("type").endsWith("thinking")) rest.put(content.get(j));
            }
            had |= rest.length() < content.length();
            turns.getJSONObject(i).put("content", rest);
        }
        return had ? retry : null;
    }

    /** The conversation as it grows: one turn a side, results of calls first in the turn after them. */
    private static final class Turns {
        final JSONArray turns = new JSONArray();
        final StringBuilder system = new StringBuilder();
        private final boolean offersTools;
        /** The calls of the last assistant turn that have no result yet. */
        private final Set<String> open = new LinkedHashSet<>();

        Turns(boolean offersTools) {
            this.offersTools = offersTools;
        }

        void system(@NonNull String text) {
            if (text.trim().isEmpty()) return;
            if (system.length() > 0) system.append("\n\n");
            system.append(text);
        }

        void add(@NonNull JSONObject message) throws JSONException {
            String role = message.optString("role", "user");
            JSONArray blocks = blocks(message.opt("content"));
            switch (role) {
                case "system":
                case "developer":
                    system(textOf(blocks));
                    return;
                case "tool":
                    addResult(message.optString("tool_call_id", ""), blocks);
                    return;
                case "assistant":
                    answerOpenCalls();
                    // A turn may not end with a thought, so one with nothing after it stays out.
                    if (offersTools && (blocks.length() > 0 || message.optJSONArray("tool_calls") != null)) {
                        put("assistant", thoughts(message.optJSONArray(DETAILS)));
                    }
                    put("assistant", blocks);
                    addCalls(message.optJSONArray("tool_calls"));
                    return;
                default:
                    answerOpenCalls();
                    put("user", blocks);
            }
        }

        private void addCalls(@Nullable JSONArray calls) throws JSONException {
            for (int i = 0; calls != null && i < calls.length(); i++) {
                JSONObject call = calls.optJSONObject(i);
                JSONObject function = call == null ? null : call.optJSONObject("function");
                if (function == null) continue;
                String name = function.optString("name", "");
                JSONObject input = input(function.opt("arguments"));
                if (!offersTools) {
                    put("assistant", new JSONArray().put(text("[Called " + name + " with " + input + "]")));
                    continue;
                }
                String id = callId(call.optString("id", ""));
                put("assistant", new JSONArray().put(new JSONObject().put("type", "tool_use").put("id", id)
                    .put("name", name).put("input", input)));
                open.add(id);
            }
        }

        private void addResult(@NonNull String rawId, @NonNull JSONArray content) throws JSONException {
            String id = callId(rawId);
            if (!open.remove(id)) {
                // Its call is not in this request.
                put("user", new JSONArray().put(text("[Result]\n" + textOf(content))));
                return;
            }
            JSONObject result = new JSONObject().put("type", "tool_result").put("tool_use_id", id);
            if (content.length() > 0) result.put("content", content);
            put("user", new JSONArray().put(result));
        }

        /** Every call needs a result in the very next turn; one that never came says so. */
        void answerOpenCalls() throws JSONException {
            for (String id : open) {
                put("user", new JSONArray().put(new JSONObject().put("type", "tool_result").put("tool_use_id", id)
                    .put("is_error", true).put("content", "This call was not run.")));
            }
            open.clear();
        }

        private void put(@NonNull String role, @NonNull JSONArray blocks) throws JSONException {
            if (blocks.length() == 0) return;
            JSONObject last = turns.optJSONObject(turns.length() - 1);
            if (last == null || !role.equals(last.getString("role"))) {
                last = new JSONObject().put("role", role).put("content", new JSONArray());
                turns.put(last);
            }
            JSONArray content = last.getJSONArray("content");
            for (int i = 0; i < blocks.length(); i++) content.put(blocks.get(i));
        }

        @Nullable
        JSONObject lastBlock() {
            JSONObject turn = turns.optJSONObject(turns.length() - 1);
            JSONArray content = turn == null ? null : turn.optJSONArray("content");
            return content == null ? null : content.optJSONObject(content.length() - 1);
        }
    }

    /** The thoughts of a kept answer as the blocks they were. One without a signature is refused, so it stays out. */
    @NonNull
    private static JSONArray thoughts(@Nullable JSONArray details) throws JSONException {
        JSONArray blocks = new JSONArray();
        for (int i = 0; details != null && i < details.length(); i++) {
            JSONObject detail = details.optJSONObject(i);
            if (detail == null) continue;
            if (THOUGHT.equals(detail.optString("type")) && !detail.isNull("signature")) {
                blocks.put(new JSONObject().put("type", "thinking").put("thinking", detail.isNull("text") ? "" : detail.optString("text"))
                    .put("signature", detail.optString("signature")));
            } else if (SEALED.equals(detail.optString("type"))) {
                blocks.put(new JSONObject().put("type", "redacted_thinking").put("data", detail.optString("data")));
            }
        }
        return blocks;
    }

    /** A thinking block as {@link #thoughts} takes it back, or {@code null} for any other and for one nobody signed. */
    @Nullable
    private static JSONObject detail(@NonNull JSONObject block, int index) throws JSONException {
        String type = block.optString("type", "");
        if ("redacted_thinking".equals(type)) {
            return new JSONObject().put("type", SEALED).put("data", block.optString("data", "")).put("index", index);
        }
        if (!"thinking".equals(type) || block.optString("signature", "").isEmpty()) return null;
        return new JSONObject().put("type", THOUGHT).put("text", block.optString("thinking", ""))
            .put("signature", block.getString("signature")).put("index", index);
    }

    /** An OpenAI message's content as blocks; blank text is refused by the format, so it stays out. */
    @NonNull
    private static JSONArray blocks(@Nullable Object content) throws JSONException {
        JSONArray blocks = new JSONArray();
        if (content instanceof String) {
            if (!((String) content).trim().isEmpty()) blocks.put(text((String) content));
            return blocks;
        }
        if (!(content instanceof JSONArray)) return blocks;
        JSONArray parts = (JSONArray) content;
        for (int i = 0; i < parts.length(); i++) {
            JSONObject part = parts.optJSONObject(i);
            if (part == null) continue;
            JSONObject image = part.optJSONObject("image_url");
            if (image != null) {
                blocks.put(new JSONObject().put("type", "image").put("source", imageSource(image.optString("url", ""))));
            } else if (part.has("text")) {
                if (!part.optString("text", "").trim().isEmpty()) blocks.put(text(part.getString("text")));
            } else {
                blocks.put(part); // Nothing this format has: the server says so in its own words.
            }
        }
        return blocks;
    }

    @NonNull
    private static JSONObject imageSource(@NonNull String url) throws JSONException {
        int comma = url.indexOf(',');
        if (!url.startsWith("data:") || comma < 0) return new JSONObject().put("type", "url").put("url", url);
        String type = url.substring("data:".length(), comma);
        int end = type.indexOf(';');
        return new JSONObject().put("type", "base64").put("media_type", end < 0 ? type : type.substring(0, end))
            .put("data", url.substring(comma + 1));
    }

    @NonNull
    private static JSONObject text(@NonNull String text) throws JSONException {
        return new JSONObject().put("type", "text").put("text", text);
    }

    @NonNull
    private static JSONObject kept(@NonNull JSONObject block) throws JSONException {
        return block.put("cache_control", new JSONObject().put("type", "ephemeral"));
    }

    @NonNull
    private static String textOf(@NonNull JSONArray blocks) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject block = blocks.optJSONObject(i);
            if (block == null || !block.has("text")) continue;
            if (text.length() > 0) text.append('\n');
            text.append(block.optString("text"));
        }
        return text.toString();
    }

    /** Ids from another server may hold characters this format refuses. */
    @NonNull
    private static String callId(@NonNull String id) {
        return id.isEmpty() ? "call" : id.replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    @NonNull
    private static JSONObject input(@Nullable Object arguments) throws JSONException {
        if (arguments instanceof JSONObject) return (JSONObject) arguments;
        String written = arguments == null || arguments == JSONObject.NULL ? "" : String.valueOf(arguments).trim();
        if (written.isEmpty()) return new JSONObject();
        try {
            return new JSONObject(written);
        } catch (JSONException e) {
            return new JSONObject().put("arguments", written); // What the model wrote, for it to see.
        }
    }

    @NonNull
    private static JSONArray tools(@Nullable JSONArray offered) throws JSONException {
        JSONArray tools = new JSONArray();
        for (int i = 0; offered != null && i < offered.length(); i++) {
            JSONObject tool = offered.optJSONObject(i);
            JSONObject function = tool == null ? null : tool.optJSONObject("function");
            if (function == null) continue;
            JSONObject schema = function.optJSONObject("parameters");
            JSONObject out = new JSONObject().put("name", function.optString("name", ""));
            String description = function.optString("description", "");
            if (!description.isEmpty()) out.put("description", description);
            tools.put(out.put("input_schema", schema != null && schema.has("type") ? schema
                : new JSONObject().put("type", "object").put("properties", new JSONObject())));
        }
        return tools;
    }

    /** {@code null} leaves the choice to the model, which is what the format does by itself. */
    @Nullable
    private static JSONObject toolChoice(@Nullable Object choice) throws JSONException {
        if ("none".equals(choice)) return new JSONObject().put("type", "none");
        if ("required".equals(choice)) return new JSONObject().put("type", "any");
        JSONObject function = choice instanceof JSONObject ? ((JSONObject) choice).optJSONObject("function") : null;
        return function == null ? null : new JSONObject().put("type", "tool").put("name", function.optString("name", ""));
    }

    @NonNull
    private static JSONArray stops(@Nullable Object stop) throws JSONException {
        JSONArray given = stop instanceof JSONArray ? (JSONArray) stop : new JSONArray();
        if (stop instanceof String) given.put(stop);
        JSONArray stops = new JSONArray();
        for (int i = 0; i < given.length(); i++) {
            if (!given.optString(i, "").trim().isEmpty()) stops.put(given.getString(i));
        }
        return stops;
    }

    // ---------------------------------------------------------------- reply

    /** A whole reply as a chat completion. Throws when it is not a message. */
    @NonNull
    static JSONObject reply(@NonNull JSONObject message) throws JSONException {
        JSONArray content = message.getJSONArray("content");
        StringBuilder text = new StringBuilder();
        StringBuilder thinking = new StringBuilder();
        JSONArray calls = new JSONArray();
        JSONArray details = new JSONArray();
        for (int i = 0; i < content.length(); i++) {
            JSONObject block = content.optJSONObject(i);
            if (block == null) continue;
            JSONObject detail = detail(block, i);
            if (detail != null) details.put(detail);
            switch (block.optString("type", "")) {
                case "text":
                    text.append(block.optString("text", ""));
                    break;
                case "thinking":
                    thinking.append(block.optString("thinking", ""));
                    break;
                case "tool_use":
                    JSONObject input = block.optJSONObject("input");
                    calls.put(call(block, input == null ? "{}" : input.toString()));
                    break;
                default:
            }
        }
        JSONObject answer = new JSONObject().put("role", "assistant").put("content", text.toString());
        if (thinking.length() > 0) answer.put("reasoning_content", thinking.toString());
        if (details.length() > 0) answer.put(DETAILS, details);
        if (calls.length() > 0) answer.put("tool_calls", calls);
        JSONObject usage = message.optJSONObject("usage");
        JSONObject completion = new JSONObject().put("id", message.optString("id", ""))
            .put("object", "chat.completion").put("model", message.optString("model", ""))
            .put("choices", new JSONArray().put(new JSONObject().put("index", 0).put("message", answer)
                .put("finish_reason", finishReason(message.optString("stop_reason", "")))));
        if (usage != null) completion.put("usage", usage(usage, usage));
        return completion;
    }

    @NonNull
    private static JSONObject call(@NonNull JSONObject block, @NonNull String arguments) throws JSONException {
        return new JSONObject().put("id", block.optString("id", "")).put("type", "function")
            .put("function", new JSONObject().put("name", block.optString("name", "")).put("arguments", arguments));
    }

    @NonNull
    static String finishReason(@NonNull String stopReason) {
        switch (stopReason) {
            case "tool_use":
                return "tool_calls";
            case "max_tokens":
            case "model_context_window_exceeded":
                return "length";
            case "refusal":
                return "content_filter";
            default:
                return "stop";
        }
    }

    /** The whole prompt: what the server kept from before is counted apart. */
    private static int promptTokens(@NonNull JSONObject usage) {
        return usage.optInt("input_tokens", 0) + usage.optInt("cache_read_input_tokens", 0)
            + usage.optInt("cache_creation_input_tokens", 0);
    }

    @NonNull
    private static JSONObject usage(@NonNull JSONObject in, @NonNull JSONObject out) throws JSONException {
        int prompt = promptTokens(in), completion = out.optInt("output_tokens", 0);
        return new JSONObject().put("prompt_tokens", prompt).put("completion_tokens", completion)
            .put("total_tokens", prompt + completion)
            // Each part has a price of its own.
            .put("prompt_tokens_details", new JSONObject().put("cached_tokens", in.optInt("cache_read_input_tokens", 0))
                .put("cache_write_tokens", in.optInt("cache_creation_input_tokens", 0)));
    }

    /** The status an error would have had, for one that comes inside a stream. */
    static int errorStatus(@NonNull String type) {
        switch (type) {
            case "invalid_request_error": return 400;
            case "authentication_error": return 401;
            case "billing_error": return 402;
            case "permission_error": return 403;
            case "not_found_error": return 404;
            case "request_too_large": return 413;
            case "rate_limit_error": return 429;
            case "api_error": return 500;
            case "timeout_error": return 504;
            case "overloaded_error": return 529;
            default: return 502;
        }
    }

    /** A streamed reply: each event as the chunk it makes, if any. One per stream. */
    static final class Stream {
        private String id = "";
        private String model = "";
        /** What went in, as the stream's start said it; its end says so again, or not. */
        private JSONObject read = new JSONObject();
        /** The calls so far, by the index of their block. */
        private final Map<Integer, Call> calls = new HashMap<>();
        /** The thinking blocks that are still coming, by their index. */
        private final Map<Integer, JSONObject> thoughts = new HashMap<>();

        private static final class Call {
            final int index;
            @Nullable final JSONObject input;
            boolean written;

            Call(int index, @Nullable JSONObject input) {
                this.index = index;
                this.input = input;
            }
        }

        /** Whether this event ends the stream. */
        static boolean ends(@NonNull JSONObject event) {
            return "message_stop".equals(event.optString("type", ""));
        }

        /** The chunk for {@code event}; {@code null} for a ping or an event not known here. */
        @Nullable
        JSONObject accept(@NonNull JSONObject event) throws JSONException {
            int block = event.optInt("index", 0);
            switch (event.optString("type", "")) {
                case "message_start":
                    JSONObject message = event.optJSONObject("message");
                    if (message == null) return null;
                    id = message.optString("id", "");
                    model = message.optString("model", "");
                    JSONObject started = message.optJSONObject("usage");
                    if (started != null) read = started;
                    return null;
                case "content_block_start":
                    return started(block, event.optJSONObject("content_block"));
                case "content_block_delta":
                    return delta(block, event.optJSONObject("delta"));
                case "content_block_stop":
                    JSONObject thought = thoughts.remove(block);
                    if (thought != null) {
                        JSONObject detail = detail(thought, block);
                        return detail == null ? null : chunk(new JSONObject().put(DETAILS, new JSONArray().put(detail)), null);
                    }
                    Call call = calls.get(block);
                    if (call == null || call.written) return null;
                    // A call with nothing to say, or one whose input came whole.
                    return arguments(call, call.input == null ? "{}" : call.input.toString());
                case "message_delta":
                    return ended(event);
                default:
                    return null;
            }
        }

        @Nullable
        private JSONObject started(int index, @Nullable JSONObject block) throws JSONException {
            if (block == null) return null;
            String type = block.optString("type", "");
            if ("text".equals(type)) return text("content", block.optString("text", ""));
            if (type.endsWith("thinking")) {
                thoughts.put(index, new JSONObject(block.toString()));
                return text("reasoning_content", block.optString("thinking", ""));
            }
            if (!"tool_use".equals(type)) return null;
            Call call = new Call(calls.size(), block.optJSONObject("input"));
            calls.put(index, call);
            return chunk(new JSONObject().put("tool_calls",
                new JSONArray().put(call(block, "").put("index", call.index))), null);
        }

        @Nullable
        private JSONObject delta(int index, @Nullable JSONObject delta) throws JSONException {
            if (delta == null) return null;
            switch (delta.optString("type", "")) {
                case "text_delta":
                    return text("content", delta.optString("text", ""));
                case "thinking_delta":
                    grow(index, "thinking", delta);
                    return text("reasoning_content", delta.optString("thinking", ""));
                case "signature_delta":
                    grow(index, "signature", delta);
                    return null;
                case "input_json_delta":
                    Call call = calls.get(index);
                    String piece = delta.optString("partial_json", "");
                    return call == null || piece.isEmpty() ? null : arguments(call, piece);
                default:
                    return null;
            }
        }

        private void grow(int index, @NonNull String key, @NonNull JSONObject delta) throws JSONException {
            JSONObject thought = thoughts.get(index);
            if (thought != null) thought.put(key, thought.optString(key, "") + delta.optString(key, ""));
        }

        @NonNull
        private JSONObject ended(@NonNull JSONObject event) throws JSONException {
            JSONObject delta = event.optJSONObject("delta");
            String reason = delta == null || delta.isNull("stop_reason") ? "" : delta.optString("stop_reason", "");
            JSONObject chunk = chunk(new JSONObject(), reason.isEmpty() ? null : finishReason(reason));
            JSONObject usage = event.optJSONObject("usage");
            if (usage != null) {
                chunk.put("usage", usage(promptTokens(usage) >= promptTokens(read) ? usage : read, usage));
            }
            return chunk;
        }

        @Nullable
        private JSONObject text(@NonNull String field, @NonNull String text) throws JSONException {
            return text.isEmpty() ? null : chunk(new JSONObject().put(field, text), null);
        }

        @NonNull
        private JSONObject arguments(@NonNull Call call, @NonNull String piece) throws JSONException {
            call.written = true;
            return chunk(new JSONObject().put("tool_calls", new JSONArray().put(new JSONObject().put("index", call.index)
                .put("function", new JSONObject().put("arguments", piece)))), null);
        }

        @NonNull
        private JSONObject chunk(@NonNull JSONObject delta, @Nullable String finishReason) throws JSONException {
            return new JSONObject().put("id", id).put("object", "chat.completion.chunk").put("model", model)
                .put("choices", new JSONArray().put(new JSONObject().put("index", 0).put("delta", delta)
                    .put("finish_reason", finishReason == null ? JSONObject.NULL : finishReason)));
        }
    }
}
