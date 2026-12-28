package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.ContextFitter;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * What a chat's model has been told and has done, as chat completions take it: the user's messages,
 * the model's answers with the calls they made, and each call's result. It is kept whole and sent
 * again with the next question; {@link #fit} decides what of it a request carries.
 *
 * <p>One rule holds everywhere: an answer that made calls is followed by one result for each, and is
 * sent with all of them or not at all. A server refuses a chat where that is broken.
 */
public final class AgentTranscript {
    /** Stands where an older result was. */
    static final String OLD_OUTPUT = "(older output left out)";
    /** Stands where an older call's long arguments were; still an object, as arguments must be. */
    static final String OLD_ARGUMENTS = "{\"note\":\"(older arguments left out)\"}";
    /** A result or arguments shorter than this are never worth replacing. */
    private static final int WORTH_CUTTING = 400;
    /** The most of the window kept free for the answer. */
    private static final int ANSWER_RESERVE_TOKENS = 8192;

    private final List<JSONObject> messages = new ArrayList<>();

    /** What a request carries. */
    public static final class Fit {
        @NonNull public final JSONArray messages;
        /** Older turns were left out whole. */
        public final boolean turnsLeftOut;

        Fit(@NonNull JSONArray messages, boolean turnsLeftOut) {
            this.messages = messages;
            this.turnsLeftOut = turnsLeftOut;
        }
    }

    public AgentTranscript() {
    }

    /** As {@link #toJson} wrote it; what cannot be read is an empty chat. */
    @NonNull
    public static AgentTranscript fromJson(@Nullable String json) {
        AgentTranscript transcript = new AgentTranscript();
        if (json == null || json.isEmpty()) return transcript;
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject message = array.optJSONObject(i);
                if (message != null) transcript.messages.add(message);
            }
        } catch (JSONException e) {
            transcript.messages.clear();
        }
        transcript.mend();
        return transcript;
    }

    @NonNull
    public String toJson() {
        return new JSONArray(messages).toString();
    }

    public boolean isEmpty() {
        return messages.isEmpty();
    }

    public int size() {
        return messages.size();
    }

    public void addUser(@NonNull String text) {
        messages.add(message("user", text));
    }

    /** The model's answer; {@code calls} as {@code {id, name, arguments}}, empty for words alone. */
    void addAssistant(@NonNull String text, @NonNull List<StreamReply.Call> calls) {
        JSONObject message = message("assistant", text);
        if (!calls.isEmpty()) {
            JSONArray list = new JSONArray();
            for (StreamReply.Call call : calls) {
                list.put(put(put(put(new JSONObject(), "id", call.id), "type", "function"), "function",
                    put(put(new JSONObject(), "name", call.name), "arguments", call.arguments.toString())));
            }
            put(message, "tool_calls", list);
        }
        messages.add(message);
    }

    void addResult(@NonNull String callId, @NonNull String text) {
        messages.add(put(message("tool", text), "tool_call_id", callId));
    }

    /**
     * Makes the rule of this class true again after a process that died between a call and its
     * result: a call left without one gets "interrupted", and a result without its call goes.
     */
    void mend() {
        List<JSONObject> mended = new ArrayList<>();
        for (int i = 0; i < messages.size(); i++) {
            JSONObject message = messages.get(i);
            String role = message.optString("role");
            if ("tool".equals(role)) continue;
            mended.add(message);
            JSONArray calls = message.optJSONArray("tool_calls");
            if (!"assistant".equals(role) || calls == null) continue;
            for (int c = 0; c < calls.length(); c++) {
                JSONObject call = calls.optJSONObject(c);
                String id = call == null ? "" : call.optString("id");
                JSONObject result = null;
                for (int j = i + 1; j < messages.size() && "tool".equals(messages.get(j).optString("role")); j++) {
                    if (id.equals(messages.get(j).optString("tool_call_id"))) result = messages.get(j);
                }
                mended.add(result != null ? result : put(message("tool", "Interrupted: this did not finish."), "tool_call_id", id));
            }
        }
        messages.clear();
        messages.addAll(mended);
    }

    /**
     * The messages of a request that has {@code windowTokens} in all and spends {@code fixedTokens}
     * of them on the system prompt and the tools. While it does not fit: first the long results and
     * arguments of earlier turns give way to a line, oldest first; then earlier turns go whole;
     * last, the long results of this turn but those of its newest step. The newest question is
     * always sent.
     */
    @NonNull
    public Fit fit(int windowTokens, int fixedTokens) {
        int budget = windowTokens - fixedTokens - Math.min(ANSWER_RESERVE_TOKENS, windowTokens / 4);
        List<JSONObject> sent = new ArrayList<>(messages.size());
        int total = 0;
        for (JSONObject message : messages) {
            sent.add(message);
            total += tokens(message);
        }
        int turn = lastIndexOf(sent, "user", sent.size());
        for (int i = 0; i < turn && total > budget; i++) {
            JSONObject cut = cut(sent.get(i));
            if (cut == null) continue;
            total += tokens(cut) - tokens(sent.get(i));
            sent.set(i, cut);
        }
        boolean leftOut = false;
        while (total > budget && turn > 0) {
            // The oldest turn: from the first message to the next question.
            int next = 1;
            while (next < sent.size() && !"user".equals(sent.get(next).optString("role"))) next++;
            for (int i = 0; i < next; i++) total -= tokens(sent.remove(0));
            turn -= next;
            leftOut = true;
        }
        int step = lastIndexOf(sent, "assistant", sent.size());
        for (int i = Math.max(0, turn); i < step && total > budget; i++) {
            JSONObject cut = cut(sent.get(i));
            if (cut == null) continue;
            total += tokens(cut) - tokens(sent.get(i));
            sent.set(i, cut);
        }
        return new Fit(new JSONArray(sent), leftOut);
    }

    /** An estimate of what {@link #fit} would send with nothing left out, for showing how full a chat is. */
    public int tokens() {
        int total = 0;
        for (JSONObject message : messages) total += tokens(message);
        return total;
    }

    /** {@code message} with its long result or arguments replaced, or null when it has none. */
    @Nullable
    private static JSONObject cut(@NonNull JSONObject message) {
        String role = message.optString("role");
        try {
            if ("tool".equals(role)) {
                if (message.optString("content").length() < WORTH_CUTTING) return null;
                return new JSONObject(message.toString()).put("content", OLD_OUTPUT);
            }
            JSONArray calls = message.optJSONArray("tool_calls");
            if (calls == null) return null;
            JSONObject copy = null;
            for (int i = 0; i < calls.length(); i++) {
                JSONObject function = calls.getJSONObject(i).optJSONObject("function");
                if (function == null || function.optString("arguments").length() < WORTH_CUTTING) continue;
                if (copy == null) copy = new JSONObject(message.toString());
                copy.getJSONArray("tool_calls").getJSONObject(i).getJSONObject("function").put("arguments", OLD_ARGUMENTS);
            }
            return copy;
        } catch (JSONException e) {
            return null;
        }
    }

    private static int lastIndexOf(List<JSONObject> list, String role, int before) {
        for (int i = before - 1; i >= 0; i--) if (role.equals(list.get(i).optString("role"))) return i;
        return -1;
    }

    private static int tokens(@NonNull JSONObject message) {
        int tokens = ContextFitter.estimateTokens(message.optString("content"));
        JSONArray calls = message.optJSONArray("tool_calls");
        if (calls != null) tokens += ContextFitter.estimateTokens(calls.toString());
        return tokens;
    }

    private static JSONObject message(String role, String content) {
        return put(put(new JSONObject(), "role", role), "content", content);
    }

    private static JSONObject put(JSONObject object, String key, Object value) {
        try {
            return object.put(key, value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
