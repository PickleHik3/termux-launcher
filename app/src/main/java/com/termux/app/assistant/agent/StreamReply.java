package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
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
    }

    final StringBuilder text = new StringBuilder();
    private final Map<Integer, Call> calls = new TreeMap<>();

    /** Takes in a chunk of a stream, or a whole reply ({@code message} where a chunk has {@code delta}). */
    void add(@Nullable JSONObject chunk) {
        if (chunk == null) return;
        JSONArray choices = chunk.optJSONArray("choices");
        JSONObject choice = choices == null ? null : choices.optJSONObject(0);
        if (choice == null) return;
        JSONObject delta = choice.optJSONObject("delta");
        if (delta == null) delta = choice.optJSONObject("message");
        JSONArray list = delta == null ? null : delta.optJSONArray("tool_calls");
        if (list == null) return;
        for (int i = 0; i < list.length(); i++) {
            JSONObject piece = list.optJSONObject(i);
            JSONObject function = piece == null ? null : piece.optJSONObject("function");
            if (function == null) continue;
            int index = piece.optInt("index", i);
            Call call = calls.get(index);
            if (call == null) calls.put(index, call = new Call());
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

    /** The calls in the order the model made them; one without a name is no call. */
    @NonNull
    List<Call> calls() {
        List<Call> out = new ArrayList<>();
        for (Call call : calls.values()) if (!call.name.isEmpty()) out.add(call);
        return out;
    }
}
