package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;

/**
 * What a chat's model has been told and has done, as chat completions take it: the user's messages,
 * the model's answers with the calls they made, and each call's result. It is kept whole and sent
 * again with the next question; {@link #fit} decides what of it a request carries.
 *
 * <p>One rule holds everywhere: an answer that made calls is followed by one result for each, and is
 * sent with all of them or not at all. A server refuses a chat where that is broken.
 */
public final class AgentTranscript {
    /** The role of the mark a summary leaves in what a chat keeps; never sent. */
    static final String COMPACTION = "compaction";
    /** On the message a summary stands as: the summary alone, for the next one to bring up to date. Never sent. */
    private static final String SUMMED = "_tai_summary";
    /** On that message and on the mark: what a call before it left standing ({@link AgentTool#standing}). Never sent by itself. */
    private static final String STANDS = "_tai_stands";
    /**
     * Ends a question whose answer was stopped before it said anything. A chat never has two questions in a row, so
     * without it the next one joins it and the model does what the user had just stopped.
     */
    static final String STOPPED = "[The message above was not answered: its answer was stopped. Do not act on it now, "
        + "unless what follows asks for it.]";
    /** Stands where an older result was. */
    static final String OLD_OUTPUT = "(older output left out)";
    /** Stands after the words of a message whose pictures no longer fit. */
    static final String OLD_IMAGE = "(older image left out)";
    /** Stands where an older call's long arguments were; still an object, as arguments must be. */
    static final String OLD_ARGUMENTS = "{\"note\":\"(older arguments left out)\"}";
    /** A result or arguments shorter than this are never worth replacing. */
    private static final int WORTH_CUTTING = 400;
    /** On a question sent into an answer being made: it is part of that turn, not the start of one. Never sent. */
    private static final String STEERED = "_tai_steer";
    /** On an answer: how long the chat was with it, prompt and tools included, as its service counted. Never sent. */
    private static final String MEASURED = "_tai_tokens";
    /** On a kept steered command: what the model was told for it. Never sent. */
    private static final String EXPANDED = "_tai_expanded";
    /** What a service wants back with a call. */
    private static final String EXTRA = "extra_content";
    /** The most of the window kept free for the answer. */
    private static final int ANSWER_RESERVE_TOKENS = 8192;

    private final List<JSONObject> messages = new ArrayList<>();
    /** Told each message an answer adds, so it can be kept as it is made; null while a chat is put together. */
    @Nullable private Consumer<JSONObject> onAppend;

    /** What a call leaves standing, by its tool's name and its arguments: {@link AgentTool#standing}. */
    interface Standing {
        @Nullable String of(@NonNull String tool, @NonNull String arguments);
    }

    @NonNull private Standing standing = (tool, arguments) -> null;

    void standingBy(@NonNull Standing standing) {
        this.standing = standing;
    }

    /** What the newest call of {@code messages} that leaves something standing left; empty for nothing. */
    @NonNull
    private String standing(@NonNull List<JSONObject> messages) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            JSONObject message = messages.get(i);
            JSONArray calls = message.optJSONArray("tool_calls");
            for (int c = calls == null ? -1 : calls.length() - 1; c >= 0; c--) {
                JSONObject function = calls.optJSONObject(c) == null ? null : calls.optJSONObject(c).optJSONObject("function");
                String stands = function == null ? null : standing.of(function.optString("name"), function.optString("arguments"));
                if (stands != null) return stands;
            }
            if (message.has(STANDS)) return message.optString(STANDS);
        }
        return "";
    }

    /** What a request carries. */
    public static final class Fit {
        @NonNull public final JSONArray messages;
        /** Older turns were left out whole. */
        public final boolean turnsLeftOut;
        /** Nothing was left out: what the service counts is the length of the chat. */
        final boolean whole;
        /** What still stands of a call that was cut or left out; empty for nothing. */
        @NonNull final String stands;

        Fit(@NonNull JSONArray messages, boolean turnsLeftOut, boolean whole, @NonNull String stands) {
            this.stands = stands;
            this.whole = whole;
            this.messages = messages;
            this.turnsLeftOut = turnsLeftOut;
        }
    }

    /** A question. One straight after another joins it: a chat never has two in a row. */
    public void addUser(@NonNull String text) {
        addUser(text, Collections.emptyList());
    }

    /** A question with pictures, and with files whose places it is told. */
    public void addUser(@NonNull String said, @NonNull List<AgentImage> with) {
        String text = AgentImage.told(said, with);
        List<AgentImage> images = AgentImage.sent(with);
        JSONObject last = messages.isEmpty() ? null : messages.get(messages.size() - 1);
        if (last != null && "user".equals(last.optString("role"))) {
            put(last, "content", last.optString("content") + "\n\n" + text);
            List<AgentImage> all = new ArrayList<>(AgentImage.read(last.optJSONArray(AgentImage.IMAGES)));
            all.addAll(images);
            pictured(last, all);
        } else {
            messages.add(pictured(message("user", text), images));
        }
    }

    /** The answer that came last was stopped: a question it left with no word after it is marked as {@link #STOPPED}. */
    public void stopped() {
        JSONObject last = messages.isEmpty() ? null : messages.get(messages.size() - 1);
        if (last == null || !"user".equals(last.optString("role"))) return;
        // A summary with nothing after it is no question; one asked right after it has joined it.
        int summary = last.has(SUMMED) ? summed(last.optString(SUMMED), last.optString(STANDS)).length() : 0;
        if (last.optString("content").length() > summary) addUser(STOPPED);
    }

    private static JSONObject pictured(JSONObject message, List<AgentImage> images) {
        return images.isEmpty() ? message : put(message, AgentImage.IMAGES, AgentImage.toJson(images));
    }

    /**
     * A question the user sent into the answer being made. It stands where the model got it, and the
     * keeper is told it as it was sent, so a chat put together again has it at the same place.
     */
    void addSteered(@NonNull String text, @NonNull String typed, @NonNull List<AgentImage> images) {
        joinSteered(text, images);
        if (onAppend == null) return;
        JSONObject kept = pictured(message("user", typed), images);
        // A command is kept as typed, with what it stood for.
        if (!text.equals(typed)) put(kept, EXPANDED, text);
        onAppend.accept(kept);
    }

    /** What {@link #addSteered} keeps of a question, for an answer that has no transcript of its own. */
    @NonNull
    public static JSONObject steered(@NonNull String typed, @NonNull List<AgentImage> images) {
        return pictured(message("user", typed), images);
    }

    private void joinSteered(String text, List<AgentImage> images) {
        JSONObject last = messages.isEmpty() ? null : messages.get(messages.size() - 1);
        if (last != null && "user".equals(last.optString("role"))) addUser(text, images);
        else messages.add(pictured(put(message("user", AgentImage.told(text, images)), STEERED, true), AgentImage.sent(images)));
    }

    /** An earlier answer's words, from a chat that kept no more of it. */
    public void addAnswer(@NonNull String text) {
        messages.add(message("assistant", text));
    }

    /** A message as an earlier answer of this class made it, or the mark it left where it summed the chat up. */
    public void addKept(@NonNull JSONObject message) {
        if ("user".equals(message.optString("role"))) {
            joinSteered(message.optString(EXPANDED, message.optString("content")),
                AgentImage.read(message.optJSONArray(AgentImage.IMAGES)));
            return;
        }
        if (!COMPACTION.equals(message.optString("role"))) {
            messages.add(message);
            return;
        }
        // What was kept word for word then stands just before the mark; all before that is the summary now.
        int keep = Math.max(0, Math.min(messages.size(), message.optInt("keep", 0)));
        List<JSONObject> kept = new ArrayList<>(messages.subList(messages.size() - keep, messages.size()));
        messages.clear();
        String summary = message.optString("summary"), stands = message.optString(STANDS);
        JSONObject summed = put(message("user", summed(summary, stands)), SUMMED, summary);
        messages.add(stands.isEmpty() ? summed : put(summed, STANDS, stands));
        for (JSONObject each : kept) {
            // It was counted with all that the summary stands for now.
            each.remove(MEASURED);
            if ("user".equals(each.optString("role")) && messages.size() == 1) {
                addUser(each.optString("content"), AgentImage.read(each.optJSONArray(AgentImage.IMAGES)));
            }
            else messages.add(each);
        }
    }

    /** The words a summary is sent as, and after them what stands word for word. */
    private static String summed(String summary, String stands) {
        return AgentCompaction.SUMMARY + summary + (stands.isEmpty() ? "" : "\n\n" + stands);
    }

    /** What all of it comes to in tokens, roughly, were it sent whole. */
    int tokens() {
        int total = 0;
        for (JSONObject message : messages) total += tokens(message);
        return total;
    }

    /** How long the chat is with {@code fixedTokens} of prompt and tools: as last counted, and what came since guessed. */
    int length(int fixedTokens) {
        int since = 0;
        for (int i = messages.size() - 1; i >= 0; i--) {
            int counted = messages.get(i).optInt(MEASURED, 0);
            if (counted > 0) return counted + since;
            since += tokens(messages.get(i));
        }
        return fixedTokens + since;
    }

    /** Whether {@link #length} is more than a guess. */
    boolean measured() {
        for (JSONObject message : messages) if (message.optInt(MEASURED, 0) > 0) return true;
        return false;
    }

    /** A result longer than this may be cut, and what is left of one that was is shorter. */
    public static final int LONG_RESULT_CHARS = 4000;
    private static final int END_CHARS = 1000;

    /**
     * The kept messages of a chat nobody used for long, with each long result of a tool cut to its first and last
     * lines: null for a message that stays as it is, and null altogether when none was long.
     */
    @Nullable
    public static List<String> shortened(@NonNull List<String> kept) {
        List<String> out = new ArrayList<>(Collections.nCopies(kept.size(), null));
        boolean cut = false;
        for (int i = 0; i < kept.size(); i++) {
            if (kept.get(i).length() <= LONG_RESULT_CHARS) continue;
            JSONObject message = read(kept.get(i));
            String text = message == null || !"tool".equals(message.optString("role")) ? "" : message.optString("content");
            if (text.length() <= LONG_RESULT_CHARS) continue;
            out.set(i, put(message, "content", ends(text)).toString());
            cut = true;
        }
        if (!cut) return null;
        // How long the chat was with the whole of them says nothing any more.
        for (int i = 0; i < kept.size(); i++) {
            if (out.get(i) != null || !kept.get(i).contains(MEASURED)) continue;
            JSONObject message = read(kept.get(i));
            if (message != null && message.remove(MEASURED) != null) out.set(i, message.toString());
        }
        return out;
    }

    @Nullable
    private static JSONObject read(String json) {
        try {
            return new JSONObject(json);
        } catch (JSONException e) {
            return null;
        }
    }

    private static String ends(String text) {
        int head = text.lastIndexOf('\n', END_CHARS), tail = text.indexOf('\n', text.length() - END_CHARS) + 1;
        // A line longer than that is cut where it is, but never within a character.
        if (head < END_CHARS / 2) head = Character.isLowSurrogate(text.charAt(END_CHARS)) ? END_CHARS - 1 : END_CHARS;
        if (tail == 0 || tail > text.length() - END_CHARS / 2) {
            tail = text.length() - END_CHARS;
            if (Character.isLowSurrogate(text.charAt(tail))) tail++;
        }
        return text.substring(0, head) + "\n[... " + (tail - head) + " characters are no longer kept: this is an old chat ...]\n"
            + text.substring(tail);
    }

    /** Whether a kept message is the mark of a summary, which is no work of an answer's. */
    public static boolean isSummaryMark(@NonNull JSONObject kept) {
        return COMPACTION.equals(kept.optString("role"));
    }

    /** What a summary would replace. */
    static final class Older {
        @NonNull final String conversation;
        /** The summary that stands at its start, which is brought up to date; null for none. */
        @Nullable final String previous;

        Older(@NonNull String conversation, @Nullable String previous) {
            this.conversation = conversation;
            this.previous = previous;
        }
    }

    /** The messages a summary would replace, as text; null when nothing new would be summed up. */
    @Nullable
    Older olderPart(int keepTokens) {
        int cut = AgentCompaction.cut(messages, keepTokens);
        if (cut <= 0) return null;
        List<JSONObject> older = new ArrayList<>(messages.subList(0, cut));
        String previous = older.get(0).optString(SUMMED, "");
        if (!previous.isEmpty()) {
            // What was asked right after it joined it, and is told with the rest.
            String since = older.get(0).optString("content").substring(summed(previous, older.get(0).optString(STANDS)).length()).trim();
            if (since.isEmpty()) older.remove(0);
            else older.set(0, message("user", since));
        }
        String told = AgentCompaction.told(older, older.size());
        return told.isEmpty() ? null : new Older(told, previous.isEmpty() ? null : previous);
    }

    /**
     * Puts {@code summary} in the place of the older part: the same part {@link #olderPart} told. The
     * chat's keeper is told with a mark, so the chat reads the same when it is put together again.
     */
    void sumUp(@NonNull String summary, int keepTokens) {
        int cut = AgentCompaction.cut(messages, keepTokens);
        if (cut <= 0) return;
        int keep = messages.size() - cut;
        JSONObject mark = put(put(put(new JSONObject(), "role", COMPACTION), "summary", summary), "keep", keep);
        // The summary's writer may shorten a list; what stands is the app's to carry over. A newer call that stays says it itself.
        String stands = standing(messages);
        if (!stands.equals(standing(messages.subList(cut, messages.size())))) put(mark, STANDS, stands);
        addKept(mark);
        if (onAppend != null) onAppend.accept(mark);
    }

    /** The newest message. */
    @NonNull
    JSONObject last() {
        return messages.get(messages.size() - 1);
    }

    /** From now on every message an answer adds is told to {@code sink}, on the thread that adds it. */
    public void keepWith(@Nullable Consumer<JSONObject> sink) {
        mend();
        onAppend = sink;
    }

    private void added(JSONObject message) {
        messages.add(message);
        if (onAppend != null) onAppend.accept(message);
    }

    /**
     * The model's answer; {@code calls} as {@code {id, name, arguments}}, empty for words alone.
     * {@code thought}: what {@link StreamReply#thought} gave, null for nothing. {@code measured}: how long the
     * service counted the chat to be with it, 0 for not at all.
     */
    void addAssistant(@NonNull String text, @NonNull List<StreamReply.Call> calls, @Nullable JSONObject thought, int measured) {
        JSONObject message = message("assistant", text);
        if (measured > 0) put(message, MEASURED, measured);
        if (thought != null) for (Iterator<String> keys = thought.keys(); keys.hasNext(); ) {
            String key = keys.next();
            put(message, key, thought.opt(key));
        }
        if (!calls.isEmpty()) {
            JSONArray list = new JSONArray();
            for (StreamReply.Call call : calls) {
                // A null extra is not put at all.
                list.put(put(put(put(put(new JSONObject(), "id", call.id), "type", "function"), "function",
                    put(put(new JSONObject(), "name", call.name), "arguments", call.arguments.toString())), EXTRA, call.extra));
            }
            put(message, "tool_calls", list);
        }
        added(message);
    }

    void addAssistant(@NonNull String text, @NonNull List<StreamReply.Call> calls, @Nullable JSONObject thought) {
        addAssistant(text, calls, thought, 0);
    }

    /**
     * A message an extension adds while an answer is made; kept as the answer's own, marked as the
     * extension's. It stands where a steered one would: it never begins a turn.
     */
    void addInjected(@NonNull JSONObject message) {
        joinSteered(message.optString("content"), AgentImage.read(message.optJSONArray(AgentImage.IMAGES)));
        if (onAppend != null) onAppend.accept(message);
    }

    /** Messages of one role that stand together go as one: a chat never has two questions in a row. */
    @NonNull
    private static List<JSONObject> joined(@NonNull List<JSONObject> sent) {
        List<JSONObject> out = new ArrayList<>(sent.size());
        for (JSONObject message : sent) {
            JSONObject last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && "user".equals(last.optString("role")) && "user".equals(message.optString("role"))) {
                out.set(out.size() - 1, message("user", last.optString("content") + "\n\n" + message.optString("content")));
            } else {
                out.add(message);
            }
        }
        return out;
    }

    void addResult(@NonNull String callId, @NonNull String text) {
        addResult(callId, text, Collections.emptyList());
    }

    void addResult(@NonNull String callId, @NonNull String text, @NonNull List<AgentImage> images) {
        added(pictured(put(message("tool", text), "tool_call_id", callId), images));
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
     * always sent. What another model than {@code model} thought is left out.
     */
    @NonNull
    public Fit fit(int windowTokens, int fixedTokens, @NonNull String model) {
        int budget = windowTokens - fixedTokens - Math.min(ANSWER_RESERVE_TOKENS, windowTokens / 4);
        List<JSONObject> sent = new ArrayList<>(messages.size());
        int total = 0;
        for (JSONObject each : messages) {
            JSONObject message = each.has(StreamReply.MODEL) && !model.equals(each.optString(StreamReply.MODEL)) ? unthought(each) : each;
            sent.add(message);
            total += tokens(message);
        }
        int turn = sent.size() - 1;
        while (turn >= 0 && !asks(sent.get(turn))) turn--;
        boolean fits = total <= budget;
        // Pictures go first, the oldest first: all but those of the newest question and the newest step.
        int newest = Math.max(turn, lastIndexOf(sent, "assistant", sent.size()));
        for (int i = 0; i < newest && total > budget; i++) {
            if (i == turn || !sent.get(i).has(AgentImage.IMAGES)) continue;
            JSONObject bare = unpictured(sent.get(i));
            total += tokens(bare) - tokens(sent.get(i));
            sent.set(i, bare);
        }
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
            while (next < sent.size() && !asks(sent.get(next))) next++;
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
        String stands = fits ? "" : standing(messages);
        return new Fit(new JSONArray(joined(sent)), leftOut, fits, stands.equals(standing(sent)) ? "" : stands);
    }

    /** Whether a turn begins here. */
    private static boolean asks(@NonNull JSONObject message) {
        return "user".equals(message.optString("role")) && !message.has(STEERED);
    }

    /** {@code message} without what its model thought: only that model can read it. */
    @NonNull
    private static JSONObject unthought(@NonNull JSONObject message) {
        try {
            JSONObject copy = new JSONObject(message.toString());
            for (String key : StreamReply.THOUGHT_KEYS) copy.remove(key);
            JSONArray calls = copy.optJSONArray("tool_calls");
            for (int i = 0; calls != null && i < calls.length(); i++) calls.getJSONObject(i).remove(EXTRA);
            return copy;
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    @NonNull
    private static JSONObject unpictured(@NonNull JSONObject message) {
        try {
            JSONObject copy = new JSONObject(message.toString());
            copy.remove(AgentImage.IMAGES);
            return copy.put("content", copy.optString("content") + "\n" + OLD_IMAGE);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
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
        return AgentCompaction.tokens(message);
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
