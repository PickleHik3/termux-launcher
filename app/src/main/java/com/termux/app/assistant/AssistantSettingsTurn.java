package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.fragments.settings.trmx.TrmxSettings;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One settings turn of the Assistant, as pure code (ADR 0035, "the model chooses, the app does"):
 * <ol>
 * <li>{@link #lookup} finds the settings nearest the person's words, from the ones the Assistant
 * may offer, and the ones it may not that match too;</li>
 * <li>{@link #instructions} and {@link #tools} are what the model is sent: only that shortlist;</li>
 * <li>{@link #interpret} reads the model's reply, a proper tool call or the same call written as
 * text, and keeps only a change that names a setting of this turn's shortlist with a value its
 * declaration allows (or up or down, which becomes one step). Anything else is dropped.</li>
 * </ol>
 * Nothing here writes a setting. The registry is only read; a step is previewed.
 */
final class AssistantSettingsTurn {
    static final int SHORTLIST = 8;
    private static final int SHORTLIST_ALL = 12;
    static final int MAX_CHANGES = 2;
    private static final int MAX_LINKS = 2;
    /** The one call for every change: {@code changes}, a list of id and value. */
    static final String TOOL_SET = "set_settings";
    /** One change as its own call: what earlier prompts offered and some models still write. */
    static final String TOOL_SET_ONE = "set_setting";
    static final String TOOL_ASK = "ask_user";

    private static final String INSTRUCTIONS =
        "You change settings of the launcher for the user. Only use the settings listed below. "
            + "To change settings, call set_settings once with every change, each an id and the new value. "
            + "For a relative request (bigger, less, a bit more), use the value up or down: the app moves "
            + "the setting one step. Change only what the user asked for: one setting, or two only when "
            + "they ask for two things. If the request is unclear, call ask_user with one short "
            + "question. If the user is not asking to change a setting, or nothing listed fits, answer in "
            + "one short sentence and change nothing.";

    /**
     * The same turn for an on-device model, which gets the guide's parts with the request instead of
     * tools to read it: what no setting does, it explains. It has no question to ask: offered
     * {@link #TOOL_ASK}, a small model asks back what the request already said.
     */
    private static final String LOCAL_INSTRUCTIONS = explaining(
        "call set_settings once with every change, each an id and the new value, and write nothing else. ",
        "do not call anything");
    /** {@link #LOCAL_INSTRUCTIONS} for a model that takes no tools: it writes what {@link #lineCalls} reads. */
    private static final String WRITTEN_INSTRUCTIONS = explaining(
        "answer with nothing but one line for each change, like this: set_setting terminal.font_size up\n", "write no such line");

    @NonNull
    private static String explaining(@NonNull String change, @NonNull String changeNothing) {
        return "You are the assistant of Trmx Launcher, an Android home screen with a built-in terminal. "
            + "If one of the settings listed below does exactly what the user asks, " + change + "For a "
            + "relative request (bigger, less, a bit more), use the value up or down. Never change a "
            + "setting that is only related. If no listed setting does it, " + changeNothing + ": tell "
            + "the user how to do it from the guide parts under the message, in at most two short "
            + "sentences, naming keys, buttons and menus as they do. If the message is not about the "
            + "launcher, answer it normally and briefly.";
    }

    /** A setting of this turn's shortlist with the value it holds now. */
    static final class Candidate {
        @NonNull final SettingDeclaration declaration;
        @NonNull final String current;

        Candidate(@NonNull SettingDeclaration declaration, @NonNull String current) {
            this.declaration = declaration;
            this.current = current;
        }
    }

    /** The lookup's answer: what the model may use, and the settings it may not offer that fit. */
    static final class Shortlist {
        @NonNull final List<Candidate> offered;
        @NonNull final List<SettingDeclaration> linked;

        Shortlist(@NonNull List<Candidate> offered, @NonNull List<SettingDeclaration> linked) {
            this.offered = offered;
            this.linked = linked;
        }

        @Nullable
        Candidate find(@Nullable String id) {
            if (id == null) return null;
            for (Candidate each : offered) if (each.declaration.id.equals(id)) return each;
            return null;
        }
    }

    /** What the reply came to. */
    static final class Answer {
        /** The checked changes, at most {@link #MAX_CHANGES}. */
        @NonNull final List<SettingsRegistry.Change> changes;
        /** The model's one question, when it asked and changed nothing. */
        @Nullable final String question;
        /** The model's own words with any call written as text taken out. */
        @NonNull final String text;
        /** Calls that were dropped: unknown id, off the shortlist, a value out of range. */
        final int dropped;

        Answer(@NonNull List<SettingsRegistry.Change> changes, @Nullable String question,
               @NonNull String text, int dropped) {
            this.changes = changes;
            this.question = question;
            this.text = text;
            this.dropped = dropped;
        }
    }

    private AssistantSettingsTurn() {
    }

    // ------------------------------------------------------------------------ lookup

    private static final Set<String> STOP = new HashSet<>(Arrays.asList(
        "the", "a", "an", "my", "me", "i", "it", "is", "are", "to", "of", "on", "in", "for", "and", "or",
        "too", "so", "can", "you", "please", "make", "set", "change", "turn", "how", "do", "does", "this",
        "that", "with", "at", "be", "want", "would", "like", "just", "when", "up", "down"));

    /**
     * What the user set for the Assistant itself (ask before, its model's temperature): neither offered nor
     * pointed at by it, and on its page only while an online model is its agent. The guide tells of them.
     */
    static boolean isItsOwn(@NonNull SettingDeclaration d) {
        return d.id.startsWith("assistant.");
    }

    /** Whether a link may stand for a setting it does not offer: Settings search has to find it. */
    static boolean mayLink(@NonNull SettingDeclaration d) {
        return !d.mayOffer && TrmxSettings.foundAs(d.id) != 0;
    }

    /**
     * The 8 settings nearest {@code message}: a keyword match on titles, summaries and complaint
     * phrases, from those the Assistant may offer. Settings it may not offer are never in
     * {@link Shortlist#offered}; the best of them that match are in {@link Shortlist#linked}.
     */
    @NonNull
    static Shortlist lookup(@NonNull SettingsRegistry registry, @NonNull String message) {
        String lower = message.toLowerCase(Locale.ROOT).trim();
        Set<String> query = stems(lower);
        List<SettingsRegistry.Entry> all = registry.list();
        List<Scored> offered = new ArrayList<>();
        List<Scored> linked = new ArrayList<>();
        for (SettingsRegistry.Entry entry : all) {
            SettingDeclaration d = entry.declaration;
            if (d.kind == SettingDeclaration.Kind.TEXT || d.title.isEmpty() || isItsOwn(d)) continue;
            if (!d.mayOffer && !mayLink(d)) continue;
            int score = score(d, lower, query);
            if (score <= 0) continue;
            (d.mayOffer ? offered : linked).add(new Scored(d, score));
        }
        offered.sort((a, b) -> b.score - a.score);
        linked.sort((a, b) -> b.score - a.score);
        List<Candidate> picked = new ArrayList<>();
        for (int i = 0; i < offered.size() && i < SHORTLIST; i++) {
            picked.add(new Candidate(offered.get(i).declaration, now(registry, offered.get(i).declaration)));
        }
        List<SettingDeclaration> links = new ArrayList<>();
        for (int i = 0; i < linked.size() && i < MAX_LINKS; i++) links.add(linked.get(i).declaration);
        return new Shortlist(picked, links);
    }

    /** The settings nearest {@code message} of all but the Assistant's own: for an agent, which the limits of {@link #lookup} are not for. */
    @NonNull
    static List<Candidate> lookupAll(@NonNull SettingsRegistry registry, @NonNull String message) {
        String lower = message.toLowerCase(Locale.ROOT).trim();
        Set<String> query = stems(lower);
        List<Scored> found = new ArrayList<>();
        for (SettingsRegistry.Entry entry : registry.list()) {
            SettingDeclaration d = entry.declaration;
            int score = d.title.isEmpty() || isItsOwn(d) ? 0 : score(d, lower, query) + (lower.contains(d.id) ? 16 : 0);
            if (score > 0) found.add(new Scored(d, score));
        }
        found.sort((a, b) -> b.score - a.score);
        List<Candidate> nearest = new ArrayList<>();
        for (int i = 0; i < found.size() && i < SHORTLIST_ALL; i++) {
            nearest.add(new Candidate(found.get(i).declaration, now(registry, found.get(i).declaration)));
        }
        return nearest;
    }

    private static final class Scored {
        final SettingDeclaration declaration;
        final int score;

        Scored(SettingDeclaration declaration, int score) {
            this.declaration = declaration;
            this.score = score;
        }
    }

    private static int score(@NonNull SettingDeclaration d, @NonNull String lowerMessage,
                             @NonNull Set<String> query) {
        int score = 0;
        Set<String> title = stems(d.title.toLowerCase(Locale.ROOT));
        Set<String> summary = stems(d.summary.toLowerCase(Locale.ROOT));
        Set<String> phraseWords = new HashSet<>();
        for (String phrase : d.phrases) {
            String p = phrase.toLowerCase(Locale.ROOT).trim();
            if (p.isEmpty()) continue;
            if (lowerMessage.contains(p) || (lowerMessage.length() > 3 && p.contains(lowerMessage))) score += 8;
            phraseWords.addAll(stems(p));
        }
        for (String word : query) {
            if (title.contains(word)) score += 3;
            if (phraseWords.contains(word)) score += 2;
            if (summary.contains(word)) score += 1;
        }
        return score;
    }

    private static final Pattern WORD = Pattern.compile("[a-z0-9]+");

    private static Set<String> stems(@NonNull String lower) {
        Set<String> out = new HashSet<>();
        Matcher m = WORD.matcher(lower);
        while (m.find()) {
            String w = m.group();
            if (w.length() < 3 || STOP.contains(w)) continue;
            if (w.length() > 3 && w.endsWith("s")) w = w.substring(0, w.length() - 1);
            out.add(w.length() > 5 ? w.substring(0, 5) : w);
        }
        return out;
    }

    // ------------------------------------------------------------------------ request

    /** The instructions and the shortlist, one line a setting, as the model's system message. */
    @NonNull
    static String instructions(@NonNull Shortlist shortlist) {
        return instructions(INSTRUCTIONS, shortlist);
    }

    /** {@link #instructions(Shortlist)} for an on-device model. */
    @NonNull
    static String localInstructions(@NonNull Shortlist shortlist) {
        return instructions(LOCAL_INSTRUCTIONS, shortlist);
    }

    /** {@link #instructions(Shortlist)} for an online model that takes no tools. */
    @NonNull
    static String writtenInstructions(@NonNull Shortlist shortlist) {
        return instructions(WRITTEN_INSTRUCTIONS, shortlist);
    }

    @NonNull
    private static String instructions(@NonNull String lead, @NonNull Shortlist shortlist) {
        StringBuilder out = new StringBuilder(lead).append("\n\nSettings:");
        for (Candidate c : shortlist.offered) {
            SettingDeclaration d = c.declaration;
            out.append('\n').append(d.id).append(" | ").append(d.title);
            if (!d.summary.isEmpty()) out.append(" - ").append(d.summary);
            out.append(" | ").append(allowed(d)).append(" | now: ").append(c.current);
        }
        return out.toString();
    }

    /** What {@code d} holds now, for the model: a switch that reads off in Settings, though it holds true, says so. */
    @NonNull
    static String now(@NonNull SettingsRegistry registry, @NonNull SettingDeclaration d) {
        String held = String.valueOf(registry.get(d.id));
        return held.equals(registry.shown(d.id)) ? held : held + ", but another setting holds it off";
    }

    /** Words for what a setting accepts, for the model. */
    @NonNull
    static String allowed(@NonNull SettingDeclaration d) {
        switch (d.kind) {
            case INTEGER:
                return "number " + d.min + " to " + d.max + " (up or down moves by " + d.step + ")";
            case BOOLEAN:
                return "true or false";
            case TEXT:
                return d.rangeNote.isEmpty() ? "text" : d.rangeNote;
            default:
                return "one of: " + String.join(", ", d.choices)
                    + (d.ordered ? " (in that order; up or down moves one place)" : "");
        }
    }

    /** The tools sent beside the instructions: set_settings over this turn's ids, and ask_user when {@code mayAsk}. */
    @NonNull
    static JSONArray tools(@NonNull Shortlist shortlist, boolean mayAsk) {
        try {
            JSONArray ids = new JSONArray();
            for (Candidate c : shortlist.offered) ids.put(c.declaration.id);
            JSONObject change = new JSONObject().put("type", "object")
                .put("properties", new JSONObject()
                    .put("id", new JSONObject().put("type", "string").put("enum", ids)
                        .put("description", "setting id"))
                    .put("value", new JSONObject().put("type", "string").put("description",
                        "new value: true or false, one of the listed options, a number, or up or down")))
                .put("required", new JSONArray().put("id").put("value"));
            JSONObject set = new JSONObject().put("type", "function").put("function", new JSONObject()
                .put("name", TOOL_SET).put("description", "Change one or two settings.")
                .put("parameters", new JSONObject().put("type", "object")
                    .put("properties", new JSONObject().put("changes", new JSONObject().put("type", "array")
                        .put("maxItems", MAX_CHANGES).put("items", change)))
                    .put("required", new JSONArray().put("changes"))));
            if (!mayAsk) return new JSONArray().put(set);
            JSONObject ask = new JSONObject().put("type", "function").put("function", new JSONObject()
                .put("name", TOOL_ASK).put("description", "Ask the user one short clarifying question.")
                .put("parameters", new JSONObject().put("type", "object")
                    .put("properties", new JSONObject().put("question", new JSONObject().put("type", "string")))
                    .put("required", new JSONArray().put("question"))));
            return new JSONArray().put(set).put(ask);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A rough token count for the instructions and tools, so the chat history leaves room for them. */
    static int reserveTokens(@NonNull String instructions, @NonNull JSONArray tools) {
        return (instructions.length() + tools.toString().length()) / 3 + 16;
    }

    // ------------------------------------------------------------------------ reply

    private static final class Call {
        final String name;
        final Map<String, String> args = new LinkedHashMap<>();

        Call(String name) {
            this.name = name;
        }
    }

    /**
     * Reads a reply: {@code toolCalls} as the runtime sent them (OpenAI shape, may be null) and
     * {@code text}, which may hold the same calls written out.
     */
    @NonNull
    static Answer interpret(@NonNull SettingsRegistry registry, @NonNull Shortlist shortlist,
                            @Nullable String text, @Nullable JSONArray toolCalls) {
        List<Call> calls = new ArrayList<>();
        if (toolCalls != null) {
            for (int i = 0; i < toolCalls.length(); i++) {
                Call call = structured(toolCalls.optJSONObject(i));
                if (call != null) calls.add(call);
            }
        }
        String rest = text == null ? "" : text;
        if (calls.isEmpty()) rest = looseCalls(named(shortlist, rest), calls);
        calls = oneChangeEach(calls);
        List<SettingsRegistry.Change> changes = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String question = null;
        int dropped = 0;
        for (Call call : calls) {
            if (TOOL_ASK.equals(call.name)) {
                String q = call.args.get("question");
                if (question == null && q != null && !q.trim().isEmpty()) question = q.trim();
            } else if (TOOL_SET_ONE.equals(call.name)) {
                SettingsRegistry.Change change = check(registry, shortlist, call);
                if (change == null) dropped++;
                else if (changes.size() >= MAX_CHANGES || !seen.add(change.id)) dropped++;
                else changes.add(change);
            } else {
                dropped++;
            }
        }
        return new Answer(changes, changes.isEmpty() ? question : null,
            titled(shortlist, rest).trim(), dropped);
    }

    /**
     * The calls with each set_settings split into one set_setting a change. A set_settings
     * without a list (an id and a value of its own) is one change too.
     */
    @NonNull
    private static List<Call> oneChangeEach(@NonNull List<Call> calls) {
        List<Call> out = new ArrayList<>();
        for (Call call : calls) {
            if (!TOOL_SET.equals(call.name) && !TOOL_SET_ONE.equals(call.name)) {
                out.add(call);
                continue;
            }
            String list = call.args.get("changes");
            if (list == null) {
                Call one = new Call(TOOL_SET_ONE);
                one.args.putAll(call.args);
                out.add(one);
                continue;
            }
            JSONArray changes;
            try {
                changes = new JSONArray(list.replace(QUOTE, "\""));
            } catch (JSONException e) {
                out.add(new Call(TOOL_SET_ONE)); // Unreadable: counted as dropped.
                continue;
            }
            for (int i = 0; i < changes.length(); i++) {
                Call one = new Call(TOOL_SET_ONE);
                JSONObject each = changes.optJSONObject(i);
                if (each != null) copy(each, one.args);
                out.add(one);
            }
        }
        return out;
    }

    /** Shown model text with a shortlist id, bare or in backticks, said as that setting's title. */
    @NonNull
    static String titled(@NonNull Shortlist shortlist, @NonNull String text) {
        String out = text;
        List<Candidate> byLength = new ArrayList<>(shortlist.offered);
        byLength.sort((a, b) -> b.declaration.id.length() - a.declaration.id.length());
        for (Candidate c : byLength) {
            String id = Pattern.quote(c.declaration.id);
            String title = Matcher.quoteReplacement(c.declaration.title);
            out = out.replaceAll("`" + id + "`", title)
                .replaceAll("(?<![\\w.])" + id + "(?![\\w]|\\.\\w)", title);
        }
        return out;
    }

    /** One call's change if it names a setting of the shortlist and a value that setting allows. */
    @Nullable
    private static SettingsRegistry.Change check(@NonNull SettingsRegistry registry,
                                                 @NonNull Shortlist shortlist, @NonNull Call call) {
        String id = call.args.get("id");
        String raw = call.args.get("value");
        Candidate candidate = shortlist.find(id == null ? null : id.trim());
        if (candidate == null || raw == null) return null;
        SettingDeclaration d = candidate.declaration;
        String value = raw.trim().toLowerCase(Locale.ROOT);
        String next;
        if (!d.choices.contains(value) && ("up".equals(value) || "down".equals(value))) {
            SettingsRegistry.Change step = registry.previewStep(d.id, "up".equals(value)
                ? SettingsRegistry.Direction.UP : SettingsRegistry.Direction.DOWN).change();
            if (step == null) return null;
            next = step.newValue;
        } else {
            next = d.kind == SettingDeclaration.Kind.INTEGER ? wholeNumber(value) : value;
            if (next == null || registry.check(d.id, next) != null) return null;
            // A retired name ("stack") is stored as what it now means ("slide"): preview that,
            // so an asked-for change that changes nothing is not offered as one.
            String stored = registry.canonical(d.id, next);
            if (stored != null) next = stored;
        }
        // What the user sees: a switch another one holds off is off, and turning it on is a change.
        String old = registry.shown(d.id);
        if (old == null || old.equals(next)) return null;
        return new SettingsRegistry.Change(d, old, next);
    }

    /** "120", "120.0" and "120%" as 120; null for anything else. */
    @Nullable
    private static String wholeNumber(@NonNull String value) {
        String v = value.endsWith("%") ? value.substring(0, value.length() - 1).trim() : value;
        try {
            return String.valueOf(Integer.parseInt(v));
        } catch (NumberFormatException e) {
            try {
                double d = Double.parseDouble(v);
                return d == Math.rint(d) && Math.abs(d) < Integer.MAX_VALUE ? String.valueOf((int) d) : null;
            } catch (NumberFormatException e2) {
                return null;
            }
        }
    }

    @Nullable
    private static Call structured(@Nullable JSONObject source) {
        if (source == null) return null;
        JSONObject function = source.optJSONObject("function");
        if (function == null) function = source;
        String name = function.optString("name", "");
        if (name.isEmpty()) return null;
        Call call = new Call(name);
        Object arguments = function.opt("arguments");
        if (arguments instanceof String) {
            try {
                arguments = ((String) arguments).trim().isEmpty() ? new JSONObject()
                    : new JSONObject((String) arguments);
            } catch (JSONException e) {
                parsePairs((String) arguments, call.args);
                return call;
            }
        }
        if (arguments instanceof JSONObject) copy((JSONObject) arguments, call.args);
        return call;
    }

    private static void copy(@NonNull JSONObject from, @NonNull Map<String, String> into) {
        JSONArray names = from.names();
        if (names == null) return;
        for (int i = 0; i < names.length(); i++) {
            String key = names.optString(i);
            Object value = from.opt(key);
            if (value != null && value != JSONObject.NULL) into.put(key, String.valueOf(value));
        }
    }

    /** Some models leave the call's name out: a line that is an offered setting's id and one word gets it back. */
    @NonNull
    private static String named(@NonNull Shortlist shortlist, @NonNull String text) {
        String[] lines = text.split("\n", -1);
        boolean found = false;
        for (int i = 0; i < lines.length; i++) {
            String line = unquote(lines[i]);
            if (line.startsWith(TOOL_SET_ONE + " ") && !line.equals(lines[i].trim())) {
                // The whole line in backticks.
                lines[i] = line;
                found = true;
            }
            String[] words = lines[i].trim().split("\\s+");
            if (words.length != 2) continue;
            for (Candidate c : shortlist.offered) {
                if (!c.declaration.id.equals(unquote(words[0]))) continue;
                lines[i] = TOOL_SET_ONE + " " + words[0] + " " + words[1];
                found = true;
            }
        }
        return found ? String.join("\n", lines) : text;
    }

    /** Whether {@code text}, as far as it has come, is a change written on a line and no sentence. */
    static boolean beginsCallLine(@NonNull Shortlist shortlist, @NonNull CharSequence text) {
        String t = text.toString().trim();
        while (!t.isEmpty() && "`'\"-* ".indexOf(t.charAt(0)) >= 0) t = t.substring(1);
        if (t.isEmpty()) return false;
        String word = t.split("\\s", 2)[0];
        boolean whole = word.length() < t.length();
        if (whole ? word.equals(TOOL_SET_ONE) : TOOL_SET_ONE.startsWith(word)) return true;
        for (Candidate c : shortlist.offered) {
            if (whole ? word.equals(c.declaration.id) : c.declaration.id.startsWith(word)) return true;
        }
        return false;
    }

    // ---- loose text: what a model that does not return a proper call writes instead

    private static final Pattern CALL_START = Pattern.compile("\\b(set_settings?|ask_user)\\s*([({])");
    private static final String QUOTE = "<|\"|>";

    /**
     * Finds calls written as text, in the forms the phone's models produce: {@code name{id:<|"|>x<|"|>,value:y}},
     * {@code name(id="x", value="y")} and {@code name {"id":"x","value":"y"}}, and a bare JSON object with
     * {@code name} and {@code arguments}. Adds them to {@code out}; returns the text without them.
     */
    @NonNull
    private static String looseCalls(@NonNull String text, @NonNull List<Call> out) {
        String t = text.replace("```json", "").replace("```", "");
        StringBuilder rest = new StringBuilder();
        int from = 0;
        Matcher m = CALL_START.matcher(t);
        while (m.find(from)) {
            int open = m.end() - 1;
            int close = matching(t, open);
            if (close < 0) break;
            Call call = new Call(m.group(1));
            parseBody(t.charAt(open) == '{' ? t.substring(open, close + 1) : t.substring(open + 1, close),
                call.args);
            out.add(call);
            rest.append(t, from, m.start());
            from = close + 1;
        }
        rest.append(t.substring(Math.min(from, t.length())));
        if (out.isEmpty()) {
            String lines = lineCalls(t, out);
            if (lines != null) return lines;
            String trimmed = t.trim();
            if (trimmed.startsWith("{")) {
                try {
                    JSONObject json = new JSONObject(trimmed.replace(QUOTE, "\""));
                    Call call = structured(json);
                    if (call != null && isTool(call.name)) {
                        out.add(call);
                        return "";
                    }
                } catch (JSONException ignored) {
                    // Not a call: it stays text.
                }
            }
            String tagged = taggedCalls(t, out);
            if (tagged != null) return tagged;
            if (changesList(t, out)) return "";
            return text;
        }
        return rest.toString();
    }

    private static boolean isTool(@NonNull String name) {
        return TOOL_SET.equals(name) || TOOL_SET_ONE.equals(name) || TOOL_ASK.equals(name);
    }

    private static final Pattern TAGGED_CALL = Pattern.compile(
        "<function=\\s*([\\w.]+)\\s*>(.*?)</function>", Pattern.DOTALL);
    private static final Pattern TAGGED_PARAMETER = Pattern.compile(
        "<\\s*parameter=\\s*\"?(\\w+)\"?\\s*>\\s*(.*?)\\s*</\\s*parameter\\s*>", Pattern.DOTALL);

    /**
     * Calls in the tagged form some models write and a server may refuse,
     * {@code <function=set_setting><parameter=id>x</parameter><parameter=value>y</parameter></function>}.
     * Adds them to {@code out}; returns the text before the first, or null when there is none.
     */
    @Nullable
    private static String taggedCalls(@NonNull String t, @NonNull List<Call> out) {
        Matcher m = TAGGED_CALL.matcher(t);
        int first = -1;
        while (m.find()) {
            if (first < 0) first = m.start();
            Call call = new Call(m.group(1));
            Matcher p = TAGGED_PARAMETER.matcher(m.group(2));
            while (p.find()) call.args.put(p.group(1), p.group(2).trim());
            out.add(call);
        }
        if (first < 0) return null;
        return t.substring(0, first).replace("<tool_call>", "").trim();
    }

    private static final Pattern CHANGES_KEY = Pattern.compile("\"changes\"\\s*:\\s*\\[");

    /**
     * A set_settings call whose JSON is broken around its list (a stray quote after it, as a server
     * refuses it): the {@code changes} list alone, read as one call. False when there is none.
     */
    private static boolean changesList(@NonNull String t, @NonNull List<Call> out) {
        Matcher m = CHANGES_KEY.matcher(t);
        if (!m.find()) return false;
        int open = m.end() - 1;
        int close = matching(t, open);
        if (close < 0) return false;
        Call call = new Call(TOOL_SET);
        call.args.put("changes", t.substring(open, close + 1));
        out.add(call);
        return true;
    }

    private static final Pattern CALL_LINE = Pattern.compile(
        "^[ \\t]*(?:[-*][ \\t]+)?(set_settings?|ask_user)[ \\t]+(\\S.*?)[ \\t]*$", Pattern.MULTILINE);

    /**
     * Calls written one to a line, {@code set_setting terminal.scrollback up} or {@code set_setting motion.animation_speed "off"}
     * (the value bare or quoted) and {@code ask_user <question>}. Adds them to {@code out}; returns the
     * text without those lines, or null when no line was a call.
     */
    @Nullable
    private static String lineCalls(@NonNull String t, @NonNull List<Call> out) {
        Matcher m = CALL_LINE.matcher(t);
        StringBuilder rest = new StringBuilder();
        int from = 0;
        while (m.find()) {
            Call call = new Call(m.group(1));
            String body = m.group(2);
            if (TOOL_ASK.equals(call.name)) {
                call.args.put("question", unquote(body));
            } else {
                String[] parts = body.split("\\s+", 2);
                if (parts.length < 2) continue;
                call.args.put("id", unquote(parts[0]));
                call.args.put("value", unquote(parts[1]));
            }
            out.add(call);
            rest.append(t, from, m.start());
            from = m.end();
        }
        if (out.isEmpty()) return null;
        rest.append(t.substring(from));
        return rest.toString();
    }

    @NonNull
    private static String unquote(@NonNull String v) {
        String s = v.trim();
        while (s.length() >= 2) {
            char a = s.charAt(0);
            char b = s.charAt(s.length() - 1);
            if (a == b && (a == '"' || a == '\'' || a == '`')) s = s.substring(1, s.length() - 1).trim();
            else break;
        }
        return s;
    }

    /** The index of the bracket ((, { or [) closing the one at {@code open}, skipping quoted text; -1 when none. */
    private static int matching(@NonNull String t, int open) {
        char openChar = t.charAt(open);
        char closeChar = openChar == '(' ? ')' : openChar == '[' ? ']' : '}';
        int depth = 0;
        char quote = 0;
        for (int i = open; i < t.length(); i++) {
            if (t.startsWith(QUOTE, i)) {
                int end = t.indexOf(QUOTE, i + QUOTE.length());
                if (end < 0) return -1;
                i = end + QUOTE.length() - 1;
                continue;
            }
            char c = t.charAt(i);
            if (quote != 0) {
                if (c == quote) quote = 0;
                continue;
            }
            if (c == '"' || c == '\'') quote = c;
            else if (c == openChar) depth++;
            else if (c == closeChar && --depth == 0) return i;
        }
        return -1;
    }

    private static void parseBody(@NonNull String body, @NonNull Map<String, String> into) {
        String trimmed = body.trim();
        if (trimmed.startsWith("{")) {
            try {
                copy(new JSONObject(trimmed.replace(QUOTE, "\"")), into);
                return;
            } catch (JSONException ignored) {
                // Pairs below.
            }
            parsePairs(trimmed.substring(1, trimmed.length() - 1), into);
            return;
        }
        parsePairs(trimmed, into);
    }

    private static final Pattern PAIR = Pattern.compile(
        "([A-Za-z_]+)\\s*[=:]\\s*(?:<\\|\"\\|>(.*?)<\\|\"\\|>|\"([^\"]*)\"|'([^']*)'|([^,)}]*))",
        Pattern.DOTALL);

    private static void parsePairs(@NonNull String body, @NonNull Map<String, String> into) {
        Matcher m = PAIR.matcher(body);
        while (m.find()) {
            String value = m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3)
                : m.group(4) != null ? m.group(4) : m.group(5);
            if (value != null) into.put(m.group(1), value.trim());
        }
    }

    // ------------------------------------------------------------------------ card

    /** The card for an answer: its changes, or the Settings links when only those fit; null for neither. */
    @Nullable
    static SettingsCard card(@NonNull Shortlist shortlist, @NonNull Answer answer) {
        List<SettingsCard.Link> links = new ArrayList<>();
        for (SettingDeclaration d : shortlist.linked) links.add(new SettingsCard.Link(d.id, d.title, d.title));
        if (!answer.changes.isEmpty()) {
            List<SettingsCard.Item> items = new ArrayList<>();
            for (SettingsRegistry.Change c : answer.changes) {
                items.add(new SettingsCard.Item(c.id, c.declaration.title, c.oldValue, c.newValue,
                    label(c.declaration, c.oldValue), label(c.declaration, c.newValue)));
            }
            return SettingsCard.changes(items, links);
        }
        if (answer.question == null && !links.isEmpty() && (answer.text.isEmpty() || shortlist.offered.isEmpty()))
            return SettingsCard.links(links);
        return null;
    }

    /** A value as a person reads it: On, Off, Large, 120. */
    @NonNull
    static String label(@NonNull SettingDeclaration d, @NonNull String value) {
        if (d.kind == SettingDeclaration.Kind.BOOLEAN) return Boolean.parseBoolean(value) ? "On" : "Off";
        if (d.kind != SettingDeclaration.Kind.CHOICE || value.isEmpty()) return value;
        String spaced = value.replace('_', ' ').replace('-', ' ');
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }
}
