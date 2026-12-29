package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.usage.TokenUsage;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** One reply of the model as it comes in pieces: its words and the calls it makes. */
final class StreamReply {
    /** A call the reply asked for. */
    static final class Call {
        @NonNull String id = "";
        @NonNull String name = "";
        @NonNull final StringBuilder arguments = new StringBuilder();
        /** What the service wants back with the call, as Google's signature of the thought behind it; null for nothing. */
        @Nullable Object extra;
    }

    /** What services name a model's plain thoughts. A few send them under two names at once: the first counts. */
    private static final String[] THOUGHTS = {"reasoning_content", "reasoning", "reasoning_text"};
    private static final String DETAILS = "reasoning_details";
    private static final String OPAQUE = "reasoning_opaque";
    /** What {@link #thought} is made of: only the model that thought it may be sent it again. */
    static final String[] THOUGHT_KEYS = {THOUGHTS[0], THOUGHTS[1], THOUGHTS[2], DETAILS, OPAQUE};
    /** Names the model of a kept message. Never sent: {@code _tai} keys stay on the phone. */
    static final String MODEL = "_tai_model";

    final StringBuilder text = new StringBuilder();
    private final Map<Integer, Call> calls = new TreeMap<>();
    @Nullable private String thoughtsName;
    private final StringBuilder thoughts = new StringBuilder();
    private final List<JSONObject> details = new ArrayList<>();
    @Nullable private String opaque;

    /** Whether the service cut the reply off at the most a model may write: what it was saying or calling is not whole. */
    boolean cutOff;
    /** What the service says it took; null while it has not said. */
    @Nullable TokenUsage usage;

    /** Takes in a chunk of a stream, or a whole reply ({@code message} where a chunk has {@code delta}). */
    void add(@Nullable JSONObject chunk) {
        if (chunk == null) return;
        TokenUsage told = TokenUsage.read(chunk.optJSONObject("usage"));
        if (told != null) usage = told;
        JSONArray choices = chunk.optJSONArray("choices");
        JSONObject choice = choices == null ? null : choices.optJSONObject(0);
        if (choice == null) return;
        cutOff |= "length".equals(choice.optString("finish_reason"));
        JSONObject delta = choice.optJSONObject("delta");
        if (delta == null) delta = choice.optJSONObject("message");
        if (delta == null) return;
        think(delta);
        JSONArray list = delta.optJSONArray("tool_calls");
        if (list == null) return;
        for (int i = 0; i < list.length(); i++) {
            JSONObject piece = list.optJSONObject(i);
            JSONObject function = piece == null ? null : piece.optJSONObject("function");
            if (function == null) continue;
            int index = piece.optInt("index", i);
            Call call = calls.get(index);
            if (call == null) calls.put(index, call = new Call());
            if (piece.has("extra_content")) call.extra = piece.opt("extra_content");
            String id = piece.optString("id", "");
            if (!id.isEmpty()) call.id = id;
            String name = function.optString("name", "");
            if (!name.isEmpty()) call.name = name;
            Object arguments = function.opt("arguments");
            // Most servers send the arguments as pieces of text, a few as the object itself.
            if (arguments instanceof String) call.arguments.append((String) arguments);
            else if (arguments instanceof JSONObject) call.arguments.setLength(0);
            if (arguments instanceof JSONObject) call.arguments.append(arguments);
        }
    }

    private void think(JSONObject delta) {
        for (String name : THOUGHTS) {
            if (delta.isNull(name) || delta.optString(name).isEmpty()) continue;
            thoughtsName = name;
            thoughts.append(delta.optString(name));
            break;
        }
        if (!delta.isNull(OPAQUE)) opaque = delta.optString(OPAQUE);
        JSONArray list = delta.optJSONArray(DETAILS);
        for (int i = 0; list != null && i < list.length(); i++) if (list.optJSONObject(i) != null) detail(list.optJSONObject(i));
    }

    /** Pieces of one detail come one after another and are joined, as pi does it. */
    private void detail(JSONObject piece) {
        JSONObject last = details.isEmpty() ? null : details.get(details.size() - 1);
        String type = piece.optString("type");
        String says = type.equals("reasoning.text") ? "text" : type.equals("reasoning.summary") ? "summary" : null;
        boolean same = last != null && says != null && type.equals(last.optString("type"))
            && (!piece.has("index") || !last.has("index") || piece.optInt("index") == last.optInt("index"));
        try {
            if (!same) {
                details.add(new JSONObject(piece.toString()));
                return;
            }
            last.put(says, (last.isNull(says) ? "" : last.optString(says)) + (piece.isNull(says) ? "" : piece.optString(says)));
            for (String key : new String[] {"signature", "id", "format"}) if (last.isNull(key) && !piece.isNull(key)) last.put(key, piece.get(key));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * What {@code model} thought, as its service sent it and wants it back with the next request: some
     * refuse a chat where the thought before a call is missing. Null when it sent nothing of the kind.
     */
    @Nullable
    JSONObject thought(@NonNull String model) {
        boolean extra = false;
        for (Call call : calls.values()) extra |= call.extra != null;
        if (!extra && details.isEmpty() && opaque == null && thoughtsName == null) return null;
        try {
            JSONObject thought = new JSONObject().put(MODEL, model);
            if (!details.isEmpty()) return thought.put(DETAILS, new JSONArray(details));
            if (opaque != null) thought.put(OPAQUE, opaque);
            return thoughtsName == null ? thought : thought.put(thoughtsName, thoughts.toString());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The calls in the order the model made them; one without a name is no call. */
    @NonNull
    List<Call> calls() {
        List<Call> out = new ArrayList<>();
        for (Call call : calls.values()) if (!call.name.isEmpty()) out.add(call);
        return out;
    }
}
