package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * OpenAI's Responses format from and to the chat-completions shape the rest of the app keeps: a
 * request ({@link #request}), a whole reply ({@link #reply}) and a streamed one ({@link Stream}). Pure.
 *
 * <p>What differs, and is settled here:
 * <ul>
 *   <li>Nothing is kept on the server ({@code store: false}), so the model's thinking goes back from
 *   here: sealed, in {@code reasoning_details} as OpenRouter writes it, with a note of which call of
 *   the answer it stood before, since a chat completion keeps the words and the calls apart.</li>
 *   <li>A call goes back without the server's id of the item, only its {@code call_id}: with the id
 *   the server refuses a chat in which the thought before it was left out.</li>
 *   <li>{@code max_output_tokens} counts the thinking too, so a cap made for the answer alone gets
 *   {@link TaiMessagesFormat#THINKING_ROOM} on top.</li>
 *   <li>There is no {@code stop} and no penalties: they stay behind.</li>
 * </ul>
 */
final class TaiResponsesFormat {
    /** The smallest {@code max_output_tokens} OpenAI takes. */
    static final int MIN_OUTPUT_TOKENS = 16;
    private static final String DETAILS = "reasoning_details";
    private static final String SEALED = "reasoning.encrypted";
    /** OpenRouter's name for this kind of thought; one of another kind is not sent here. */
    private static final String THOUGHT_FORMAT = "openai-responses-v1";
    /** On a kept thought: how many calls of its answer came before it. */
    private static final String CALLS_BEFORE = "calls_before";
    /** On a kept thought: the answer's words came before it. */
    private static final String AFTER_TEXT = "after_text";
    private static final String INCLUDE_THOUGHTS = "reasoning.encrypted_content";
    private static final String JSON_ONLY = "Answer with JSON only: no other words and no code fence.";

    private TaiResponsesFormat() {}

    // ---------------------------------------------------------------- request

    /** The Responses body for an OpenAI chat body that {@link TaiRemoteClient#sanitize} already cleaned. */
    @NonNull
    static JSONObject request(@NonNull JSONObject chat) throws JSONException {
        JSONArray input = new JSONArray();
        StringBuilder instructions = new StringBuilder();
        JSONArray messages = chat.optJSONArray("messages");
        for (int i = 0; messages != null && i < messages.length(); i++) {
            JSONObject message = messages.optJSONObject(i);
            if (message != null) add(input, instructions, message);
        }
        JSONObject body = new JSONObject().put("model", chat.optString("model", "")).put("store", false);
        if (instructions.length() > 0) body.put("instructions", instructions.toString());

        JSONObject format = textFormat(chat.optJSONObject("response_format"));
        if (format != null) {
            body.put("text", new JSONObject().put("format", format));
            // The server wants the word among the messages; the instructions do not count.
            input.put(new JSONObject().put("role", "system").put("content", JSON_ONLY));
        }
        body.put("input", input);

        JSONArray tools = tools(chat.optJSONArray("tools"));
        if (tools.length() > 0) {
            body.put("tools", tools);
            Object choice = toolChoice(chat.opt("tool_choice"));
            if (choice != null) body.put("tool_choice", choice);
        }
        int cap = chat.optInt("max_completion_tokens", chat.optInt("max_tokens", 0));
        if (cap > 0) body.put("max_output_tokens", Math.max(MIN_OUTPUT_TOKENS, cap + TaiMessagesFormat.THINKING_ROOM));
        for (String key : new String[] {"temperature", "top_p"}) if (!chat.isNull(key)) body.put(key, chat.get(key));
        String effort = chat.optString("reasoning_effort", "");
        if (tools.length() > 0 || !effort.isEmpty()) {
            JSONObject reasoning = new JSONObject().put("summary", "auto");
            if (!effort.isEmpty()) reasoning.put("effort", effort);
            body.put("reasoning", reasoning).put("include", new JSONArray().put(INCLUDE_THOUGHTS));
        }
        if (chat.optBoolean("stream", false)) body.put("stream", true);
        return body;
    }

    /**
     * The body to ask again with, or {@code null}: a server that refuses an optional parameter gets
     * the body without it, and one that cannot read a thought gets the chat without the thoughts.
     */
    @Nullable
    static JSONObject retryBody(@NonNull JSONObject sent, int status, @Nullable String errorBody) throws JSONException {
        if (status != 400 && status != 422 || errorBody == null) return null;
        String error = errorBody.toLowerCase(Locale.ROOT);
        JSONObject retry = new JSONObject(sent.toString());
        int cap = sent.optInt("max_output_tokens", 0);
        if (cap > 0 && error.contains("max_output_tokens")) {
            if (cap <= TaiMessagesFormat.THINKING_ROOM) retry.remove("max_output_tokens");
            else retry.put("max_output_tokens", Math.max(MIN_OUTPUT_TOKENS, cap - TaiMessagesFormat.THINKING_ROOM));
            return retry;
        }
        if (error.contains("encrypted content") || error.contains("encrypted_content")
            || error.contains("type 'reasoning'") || error.contains("'rs_")) {
            if (dropThoughts(retry)) return retry;
        }
        for (String key : new String[] {"temperature", "top_p"}) {
            if (sent.has(key) && error.contains(key)) {
                retry.remove(key);
                return retry;
            }
        }
        if (sent.has("text") && (error.contains("text.format") || error.contains("json_object") || error.contains("json mode"))) {
            retry.remove("text");
            return retry;
        }
        JSONObject reasoning = retry.optJSONObject("reasoning");
        // OpenAI gives summaries to verified organisations only.
        if (reasoning != null && reasoning.has("summary") && error.contains("summar")) {
            reasoning.remove("summary");
            if (reasoning.length() == 0) retry.remove("reasoning");
            return retry;
        }
        if (sent.has("include") && (error.contains("encrypted") || error.contains("'include") || error.contains("\"include")
            || error.contains("include["))) {
            retry.remove("include");
            return retry;
        }
        if (reasoning != null && (error.contains("reasoning") || error.contains("effort") || error.contains("thinking"))) {
            retry.remove("reasoning");
            return retry;
        }
        return null;
    }

    /** Takes the thoughts out of {@code body}'s input; false when it had none. */
    private static boolean dropThoughts(@NonNull JSONObject body) throws JSONException {
        JSONArray input = body.optJSONArray("input");
        if (input == null) return false;
        JSONArray rest = new JSONArray();
        for (int i = 0; i < input.length(); i++) {
            if (!"reasoning".equals(input.getJSONObject(i).optString("type"))) rest.put(input.get(i));
        }
        body.put("input", rest);
        return rest.length() < input.length();
    }

    private static void add(@NonNull JSONArray input, @NonNull StringBuilder instructions, @NonNull JSONObject message)
        throws JSONException {
        Object content = message.opt("content");
        switch (message.optString("role", "user")) {
            case "system":
            case "developer":
                String text = textOf(content);
                if (text.trim().isEmpty()) return;
                if (instructions.length() > 0) instructions.append("\n\n");
                instructions.append(text);
                return;
            case "tool":
                input.put(new JSONObject().put("type", "function_call_output")
                    .put("call_id", message.optString("tool_call_id", "")).put("output", textOf(content)));
                return;
            case "assistant":
                addAnswer(input, message);
                return;
            default:
                JSONArray parts = userParts(content);
                if (parts.length() > 0) input.put(new JSONObject().put("role", "user").put("content", parts));
        }
    }

    /**
     * An answer as the items it was: its words and its calls, each with the thoughts that stood before
     * it. A thought with nothing after it is refused, so it stays out.
     */
    private static void addAnswer(@NonNull JSONArray input, @NonNull JSONObject message) throws JSONException {
        List<JSONObject> thoughts = thoughts(message.optJSONArray(DETAILS));
        String text = textOf(message.opt("content"));
        JSONArray calls = message.optJSONArray("tool_calls");
        if (!text.trim().isEmpty()) {
            for (JSONObject thought : thoughts) {
                if (thought.optInt(CALLS_BEFORE) == 0 && !thought.optBoolean(AFTER_TEXT)) input.put(item(thought));
            }
            input.put(new JSONObject().put("role", "assistant").put("content", text));
        }
        for (int i = 0; calls != null && i < calls.length(); i++) {
            JSONObject call = calls.optJSONObject(i);
            JSONObject function = call == null ? null : call.optJSONObject("function");
            if (function == null) continue;
            for (JSONObject thought : thoughts) {
                // Those before the words went out with them.
                boolean sent = !text.trim().isEmpty() && i == 0 && !thought.optBoolean(AFTER_TEXT);
                if (thought.optInt(CALLS_BEFORE) == i && !sent) input.put(item(thought));
            }
            String arguments = function.isNull("arguments") ? "" : String.valueOf(function.opt("arguments"));
            input.put(new JSONObject().put("type", "function_call").put("call_id", call.optString("id", ""))
                .put("name", function.optString("name", "")).put("arguments", arguments.trim().isEmpty() ? "{}" : arguments)
                .put("status", "completed"));
        }
    }

    /** The kept thoughts this format can take back: those sealed by a server of this format. */
    @NonNull
    private static List<JSONObject> thoughts(@Nullable JSONArray details) {
        List<JSONObject> thoughts = new ArrayList<>();
        for (int i = 0; details != null && i < details.length(); i++) {
            JSONObject detail = details.optJSONObject(i);
            if (detail != null && SEALED.equals(detail.optString("type")) && THOUGHT_FORMAT.equals(detail.optString("format"))) {
                thoughts.add(detail);
            }
        }
        return thoughts;
    }

    /** A kept thought as the input item it came as. */
    @NonNull
    private static JSONObject item(@NonNull JSONObject thought) throws JSONException {
        JSONArray summary = thought.optJSONArray("summary");
        JSONObject item = new JSONObject().put("type", "reasoning")
            .put("summary", summary == null ? new JSONArray() : summary)
            .put("encrypted_content", thought.optString("data", ""));
        String id = thought.optString("id", "");
        if (!id.isEmpty()) item.put("id", id);
        return item;
    }

    @NonNull
    private static JSONArray userParts(@Nullable Object content) throws JSONException {
        JSONArray parts = new JSONArray();
        if (content instanceof String) {
            if (!((String) content).isEmpty()) parts.put(new JSONObject().put("type", "input_text").put("text", content));
            return parts;
        }
        if (!(content instanceof JSONArray)) return parts;
        JSONArray given = (JSONArray) content;
        for (int i = 0; i < given.length(); i++) {
            JSONObject part = given.optJSONObject(i);
            if (part == null) continue;
            JSONObject image = part.optJSONObject("image_url");
            if (image != null) {
                parts.put(new JSONObject().put("type", "input_image").put("detail", image.optString("detail", "auto"))
                    .put("image_url", image.optString("url", "")));
            } else if (part.has("text")) {
                if (!part.optString("text", "").isEmpty()) {
                    parts.put(new JSONObject().put("type", "input_text").put("text", part.getString("text")));
                }
            } else {
                parts.put(part); // Nothing this format has: the server says so in its own words.
            }
        }
        return parts;
    }

    @NonNull
    private static String textOf(@Nullable Object content) {
        if (content instanceof String) return (String) content;
        StringBuilder text = new StringBuilder();
        JSONArray parts = content instanceof JSONArray ? (JSONArray) content : new JSONArray();
        for (int i = 0; i < parts.length(); i++) {
            JSONObject part = parts.optJSONObject(i);
            if (part == null || !part.has("text")) continue;
            if (text.length() > 0) text.append('\n');
            text.append(part.optString("text"));
        }
        return text.toString();
    }

    /** Strict off: the app's schemas leave fields optional, which strict mode refuses. */
    @NonNull
    private static JSONArray tools(@Nullable JSONArray offered) throws JSONException {
        JSONArray tools = new JSONArray();
        for (int i = 0; offered != null && i < offered.length(); i++) {
            JSONObject tool = offered.optJSONObject(i);
            JSONObject function = tool == null ? null : tool.optJSONObject("function");
            if (function == null) continue;
            JSONObject schema = function.optJSONObject("parameters");
            JSONObject out = new JSONObject().put("type", "function").put("name", function.optString("name", ""));
            String description = function.optString("description", "");
            if (!description.isEmpty()) out.put("description", description);
            tools.put(out.put("parameters", schema != null && schema.has("type") ? schema
                : new JSONObject().put("type", "object").put("properties", new JSONObject())).put("strict", false));
        }
        return tools;
    }

    @Nullable
    private static Object toolChoice(@Nullable Object choice) throws JSONException {
        if (choice instanceof String) return choice;
        JSONObject function = choice instanceof JSONObject ? ((JSONObject) choice).optJSONObject("function") : null;
        return function == null ? null : new JSONObject().put("type", "function").put("name", function.optString("name", ""));
    }

    /** Chat completions' {@code response_format} as {@code text.format}; {@code null} for plain text. */
    @Nullable
    private static JSONObject textFormat(@Nullable JSONObject format) throws JSONException {
        if (format == null || !format.optString("type").startsWith("json")) return null;
        JSONObject schema = format.optJSONObject("json_schema");
        if (schema == null) return new JSONObject().put("type", "json_object");
        return new JSONObject(schema.toString()).put("type", "json_schema");
    }

    // ---------------------------------------------------------------- reply

    /**
     * What a response or an event that failed says, as {@code {error: {message, code, status_code}}};
     * {@code null} for one that did not fail.
     */
    @Nullable
    static JSONObject failure(@NonNull JSONObject response) throws JSONException {
        JSONObject error = response.optJSONObject("error");
        boolean failed = "failed".equals(response.optString("status")) || "error".equals(response.optString("type"));
        if (error == null && !failed) return null;
        if (error == null) error = response;
        String code = error.isNull("code") ? "" : error.optString("code", "");
        if (code.isEmpty() && !error.isNull("type") && !"error".equals(error.optString("type"))) code = error.optString("type", "");
        if (code.isEmpty()) code = "remote_error";
        String message = error.isNull("message") ? "" : error.optString("message", "");
        return new JSONObject().put("error", new JSONObject().put("code", code)
            .put("message", message.isEmpty() ? "Remote model error" : message).put("status_code", errorStatus(code)));
    }

    /** The status an error would have had, for one that comes inside a 200. */
    static int errorStatus(@NonNull String code) {
        if (code.startsWith("rate_limit") || "insufficient_quota".equals(code)) return 429;
        if (code.startsWith("invalid") || "context_length_exceeded".equals(code)) return 400;
        if ("authentication_error".equals(code)) return 401;
        if ("server_error".equals(code)) return 500;
        return 502;
    }

    /** A whole reply as a chat completion. Throws when it is not a response. */
    @NonNull
    static JSONObject reply(@NonNull JSONObject response) throws JSONException {
        JSONArray output = response.getJSONArray("output");
        StringBuilder text = new StringBuilder();
        StringBuilder thinking = new StringBuilder();
        JSONArray calls = new JSONArray();
        JSONArray details = new JSONArray();
        for (int i = 0; i < output.length(); i++) {
            JSONObject item = output.optJSONObject(i);
            if (item == null) continue;
            switch (item.optString("type", "")) {
                case "message":
                    text.append(messageText(item));
                    break;
                case "reasoning":
                    String thought = thoughtText(item);
                    if (!thought.isEmpty()) thinking.append(thinking.length() > 0 ? "\n\n" : "").append(thought);
                    JSONObject detail = detail(item, i, calls.length(), text.length() > 0);
                    if (detail != null) details.put(detail);
                    break;
                case "function_call":
                    calls.put(call(item, item.optString("arguments", "{}")));
                    break;
                default:
            }
        }
        JSONObject answer = new JSONObject().put("role", "assistant").put("content", text.toString());
        if (thinking.length() > 0) answer.put("reasoning_content", thinking.toString());
        if (details.length() > 0) answer.put(DETAILS, details);
        if (calls.length() > 0) answer.put("tool_calls", calls);
        JSONObject completion = new JSONObject().put("id", response.optString("id", ""))
            .put("object", "chat.completion").put("model", response.optString("model", ""))
            .put("choices", new JSONArray().put(new JSONObject().put("index", 0).put("message", answer)
                .put("finish_reason", finishReason(response, calls.length() > 0))));
        JSONObject usage = response.optJSONObject("usage");
        if (usage != null) completion.put("usage", usage(usage));
        return completion;
    }

    @NonNull
    static String finishReason(@NonNull JSONObject response, boolean called) {
        if ("incomplete".equals(response.optString("status"))) {
            JSONObject why = response.optJSONObject("incomplete_details");
            String reason = why == null ? "" : why.optString("reason");
            if ("max_output_tokens".equals(reason)) return "length";
            if ("content_filter".equals(reason)) return "content_filter";
        }
        return called ? "tool_calls" : "stop";
    }

    /** {@code input_tokens} holds the cached part already, as {@code prompt_tokens} does. */
    @NonNull
    private static JSONObject usage(@NonNull JSONObject usage) throws JSONException {
        int prompt = usage.optInt("input_tokens", 0), completion = usage.optInt("output_tokens", 0);
        JSONObject in = usage.optJSONObject("input_tokens_details");
        JSONObject out = usage.optJSONObject("output_tokens_details");
        return new JSONObject().put("prompt_tokens", prompt).put("completion_tokens", completion)
            .put("total_tokens", usage.optInt("total_tokens", prompt + completion))
            .put("prompt_tokens_details", new JSONObject()
                .put("cached_tokens", in == null ? 0 : in.optInt("cached_tokens", 0))
                .put("cache_write_tokens", in == null ? 0 : in.optInt("cache_write_tokens", 0)))
            .put("completion_tokens_details", new JSONObject()
                .put("reasoning_tokens", out == null ? 0 : out.optInt("reasoning_tokens", 0)));
    }

    /** A reasoning item as {@link #item} takes it back, or {@code null} for one that is not sealed. */
    @Nullable
    private static JSONObject detail(@NonNull JSONObject item, int index, int callsBefore, boolean afterText)
        throws JSONException {
        String sealed = item.isNull("encrypted_content") ? "" : item.optString("encrypted_content", "");
        if (sealed.isEmpty()) return null;
        JSONObject detail = new JSONObject().put("type", SEALED).put("data", sealed).put("format", THOUGHT_FORMAT)
            .put("index", index).put(CALLS_BEFORE, callsBefore).put(AFTER_TEXT, afterText);
        String id = item.isNull("id") ? "" : item.optString("id", "");
        if (!id.isEmpty()) detail.put("id", id);
        JSONArray summary = item.optJSONArray("summary");
        if (summary != null && summary.length() > 0) detail.put("summary", summary);
        return detail;
    }

    /** What a reasoning item says to the user: its summary, else its plain thought. */
    @NonNull
    private static String thoughtText(@NonNull JSONObject item) {
        JSONArray parts = item.optJSONArray("summary");
        if (parts == null || parts.length() == 0) parts = item.optJSONArray("content");
        StringBuilder text = new StringBuilder();
        for (int i = 0; parts != null && i < parts.length(); i++) {
            JSONObject part = parts.optJSONObject(i);
            if (part == null || part.optString("text", "").isEmpty()) continue;
            if (text.length() > 0) text.append("\n\n");
            text.append(part.optString("text"));
        }
        return text.toString();
    }

    @NonNull
    private static String messageText(@NonNull JSONObject item) {
        StringBuilder text = new StringBuilder();
        JSONArray content = item.optJSONArray("content");
        for (int i = 0; content != null && i < content.length(); i++) {
            JSONObject part = content.optJSONObject(i);
            if (part != null) text.append(part.optString("refusal".equals(part.optString("type")) ? "refusal" : "text", ""));
        }
        return text.toString();
    }

    @NonNull
    private static JSONObject call(@NonNull JSONObject item, @NonNull String arguments) throws JSONException {
        return new JSONObject().put("id", item.optString("call_id", "")).put("type", "function")
            .put("function", new JSONObject().put("name", item.optString("name", "")).put("arguments", arguments));
    }

    /** A streamed reply: each event as the chunk it makes, if any. One per stream. */
    static final class Stream {
        private String id = "";
        private String model = "";
        /** The calls so far, by the output index of their item. */
        private final Map<Integer, Call> calls = new HashMap<>();
        /** The messages whose words came in pieces, by output index. */
        private final Set<Integer> spoken = new HashSet<>();
        /** Reasoning items that ended without their seal, by id: some servers name it only at the end. */
        private final Map<String, int[]> unsealed = new HashMap<>();
        private boolean wrote;
        private boolean thought;

        private static final class Call {
            final int index;
            boolean written;

            Call(int index) {
                this.index = index;
            }
        }

        /** Whether this event ends the stream. */
        static boolean ends(@NonNull JSONObject event) {
            String type = event.optString("type", "");
            return "response.completed".equals(type) || "response.incomplete".equals(type);
        }

        /**
         * The chunk for {@code event}, an {@link #failure error} for one that says the answer failed,
         * or {@code null} for an event that adds nothing or is not known here.
         */
        @Nullable
        JSONObject accept(@NonNull JSONObject event) throws JSONException {
            int output = event.optInt("output_index", 0);
            String type = event.optString("type", "");
            switch (type) {
                case "response.created":
                    JSONObject created = event.optJSONObject("response");
                    if (created == null) return null;
                    id = created.optString("id", "");
                    model = created.optString("model", "");
                    return null;
                case "response.output_item.added":
                    JSONObject added = event.optJSONObject("item");
                    return added == null || !"function_call".equals(added.optString("type")) ? null
                        : started(output, added, added.optString("arguments", ""));
                case "response.output_text.delta":
                case "response.refusal.delta":
                    spoken.add(output);
                    return text("content", event.optString("delta", ""));
                case "response.reasoning_summary_part.added":
                    return thought ? text("reasoning_content", "\n\n") : null;
                case "response.reasoning_summary_text.delta":
                case "response.reasoning_text.delta":
                    thought = true;
                    return text("reasoning_content", event.optString("delta", ""));
                case "response.function_call_arguments.delta":
                    return arguments(calls.get(output), event.optString("delta", ""));
                case "response.function_call_arguments.done":
                    Call whole = calls.get(output);
                    return whole == null || whole.written ? null : arguments(whole, event.optString("arguments", ""));
                case "response.output_item.done":
                    JSONObject item = event.optJSONObject("item");
                    return item == null ? null : done(output, item);
                case "response.completed":
                case "response.incomplete":
                    JSONObject response = event.optJSONObject("response");
                    return ended(response == null ? new JSONObject() : response);
                case "response.failed":
                    JSONObject failed = event.optJSONObject("response");
                    JSONObject told = failed == null ? null : failure(failed);
                    return told != null ? told : failure(new JSONObject().put("type", "error"));
                case "error":
                    return failure(event);
                default:
                    return null;
            }
        }

        @Nullable
        private JSONObject done(int output, @NonNull JSONObject item) throws JSONException {
            switch (item.optString("type", "")) {
                case "message":
                    return spoken.contains(output) ? null : text("content", messageText(item));
                case "reasoning":
                    JSONObject detail = detail(item, output, calls.size(), wrote);
                    if (detail == null) {
                        unsealed.put(item.optString("id", ""), new int[] {output, calls.size(), wrote ? 1 : 0});
                        return null;
                    }
                    return chunk(new JSONObject().put(DETAILS, new JSONArray().put(detail)), null);
                case "function_call":
                    Call call = calls.get(output);
                    String arguments = item.optString("arguments", "");
                    if (arguments.isEmpty()) arguments = "{}";
                    if (call == null) return started(output, item, arguments);
                    return call.written ? null : arguments(call, arguments);
                default:
                    return null;
            }
        }

        @NonNull
        private JSONObject started(int output, @NonNull JSONObject item, @NonNull String arguments) throws JSONException {
            Call call = new Call(calls.size());
            call.written = !arguments.isEmpty();
            calls.put(output, call);
            return chunk(new JSONObject().put("tool_calls",
                new JSONArray().put(call(item, arguments).put("index", call.index))), null);
        }

        @NonNull
        private JSONObject ended(@NonNull JSONObject response) throws JSONException {
            JSONArray details = new JSONArray();
            JSONArray output = response.optJSONArray("output");
            for (int i = 0; output != null && i < output.length(); i++) {
                JSONObject item = output.optJSONObject(i);
                int[] at = item == null ? null : unsealed.remove(item.optString("id", ""));
                JSONObject detail = at == null ? null : detail(item, at[0], at[1], at[2] == 1);
                if (detail != null) details.put(detail);
            }
            JSONObject delta = new JSONObject();
            if (details.length() > 0) delta.put(DETAILS, details);
            JSONObject chunk = chunk(delta, finishReason(response, !calls.isEmpty()));
            JSONObject usage = response.optJSONObject("usage");
            if (usage != null) chunk.put("usage", usage(usage));
            return chunk;
        }

        @Nullable
        private JSONObject text(@NonNull String field, @NonNull String text) throws JSONException {
            if (text.isEmpty()) return null;
            wrote |= "content".equals(field);
            return chunk(new JSONObject().put(field, text), null);
        }

        @Nullable
        private JSONObject arguments(@Nullable Call call, @NonNull String piece) throws JSONException {
            if (call == null || piece.isEmpty()) return null;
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
