package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Terminals by name, for a program: what {@code launcherctl run}, {@code start}, {@code status}, {@code read},
 * {@code send}, {@code wait}, {@code stop} and {@code show} ask of the launcher (ADR 0086). They are the
 * Assistant's terminals ({@link AssistantShells}) with a name each: a command goes in, and what it printed and
 * its exit code come out. Every caller has names of its own and reaches no terminal but its own.
 *
 * <p>A chat's stand out of sight until they are shown. A program in a pane gets a window beside its own.
 * Calls block, and are made off the main thread.
 */
public final class NamedTerminals {

    /** What a verb came to. */
    public static final class Answer {
        /** Why nothing was done, as a code; null when it was. */
        @Nullable public final String code;
        /** What a script's {@code launcherctl} exits with: a command's own code, 0, {@link #GOES_ON} or {@link #REFUSED}. */
        public final int exit;
        /** What a program printed; "" for nothing. */
        @NonNull public final String text;
        /** One line on how it stands, or why nothing was done. */
        @NonNull public final String note;
        /** The same as fields. */
        @NonNull public final JSONObject fields;

        private Answer(@Nullable String code, int exit, @NonNull String text, @NonNull String note, @NonNull JSONObject fields) {
            this.code = code;
            this.exit = exit;
            this.text = text;
            this.note = note;
            this.fields = fields;
        }

        /** The text, and as the last line the exit code and the note. */
        @NonNull
        public String lines() {
            return text + (text.isEmpty() || text.endsWith("\n") ? "" : "\n") + exit + " " + note + "\n";
        }
    }

    /** Exit codes that are launcherctl's own, as timeout(1) and docker run have them. */
    static final int GOES_ON = 124, REFUSED = 125;

    /** How long {@code run} and {@code wait} wait when nobody says, and at most. */
    public static final long WAIT_MS = 60_000L, WAIT_MOST_MS = 600_000L;
    /** What a program that is started gets to fail at once. */
    private static final long START_MS = 1_500L;
    /** Of a command's output, what an answer brings: the end, where the error is. */
    private static final int LINES = 300, CHARS = 16_000;
    private static final int READ_LINES = 60, READ_LINES_MOST = AssistantShells.PRINTED_ROWS, READ_CHARS = 64_000;
    private static final int NAME_MOST = 32;

    private static final NamedTerminals SHARED = new NamedTerminals(AssistantShells.shared());

    private final AssistantShells shells;
    /** The callers that are no chat, each with the number its terminals are kept under. */
    private final Map<String, Long> others = new HashMap<>();
    private long nextOther = -1000L;
    /** One at a time for each name, so that two calls open one terminal. */
    private final Map<String, Object> locks = new java.util.concurrent.ConcurrentHashMap<>();

    NamedTerminals(@NonNull AssistantShells shells) {
        this.shells = shells;
    }

    @NonNull
    public static NamedTerminals shared() {
        return SHARED;
    }

    // ---- running ----

    /**
     * Runs {@code command} in the terminal {@code name}, opened in {@code cwd} when there is none, and waits for its
     * end, a question or {@code waitMs}. {@code start}: does not wait, for what is there to go on.
     */
    @NonNull
    public Answer run(@NonNull String caller, @NonNull String name, @NonNull String command, @Nullable String cwd,
                      long waitMs, boolean start, @NonNull BooleanSupplier gone) throws JSONException {
        if (command.trim().isEmpty()) return refused("bad_request", "Run what? launcherctl " + (start ? "start " : "run ") + name + " -- CMD");
        long owner = owner(caller);
        int pane;
        boolean opened = false;
        synchronized (locks.computeIfAbsent(owner + " " + name, key -> new Object())) {
            pane = shells.paneCalled(owner, name);
            AssistantShells.Seen seen = pane < 0 ? null : shells.seen(owner, pane);
            if (seen == null && pane != 0) {
                String wrong = wrongName(name);
                if (wrong != null) return refused("bad_name", wrong);
                pane = shells.openCalled(owner, name, folder(cwd), caller.isEmpty() ? null : caller, gone);
                if (pane == AssistantShells.NO_ROOM) return refused("too_many_terminals", "The launcher already runs as many terminals as it can: stop one first");
                if (pane < 0) return refused("not_ready", "The launcher's terminal is not ready yet: try again in a moment");
                opened = true;
            } else if (seen == null) {
                // A chat's own opens by itself.
                opened = true;
            } else if (seen.shared) {
                return refused("not_yours", "Terminal " + name + " is the person's: only the Assistant's own terminal tools ask them before typing in it");
            } else if (seen.running) {
                return refused("busy", name + " is busy" + (seen.command == null ? "" : " with " + brief(seen.command) + " (" + time(seen.ranMs) + ")")
                    + ": launcherctl wait " + name + ", stop it, or use another name");
            }
        }
        AssistantTerminal.Result result = shells.run(owner, pane, command, start ? START_MS : waitMs, true, gone);
        // Whoever waited for it was stopped, by the user or by its time: what a chat runs stops with it.
        if (result.running && !start && owner > 0 && gone.getAsBoolean()) shells.interrupt(owner, pane);
        AssistantShells.Seen seen = shells.seen(owner, pane);
        if (result.problem != null && !result.closed) return problem(name, result);
        if (result.closed || seen == null) {
            AssistantTerminal.Result ending = result.closed ? null : shells.goneWith(owner, name);
            return closed(name, ending == null ? result : ending);
        }
        String in = opened || cwd == null || same(cwd, seen.cwd) ? "" : ", in " + home(seen.cwd);
        String printed = cut(shells.printedBy(owner, pane, READ_LINES), name);
        if (!result.running) return ended(name, seen, printed, start ? name + " ended at once: " : "", in);
        return start ? answer(name, "running", 0, printed, name + " is running" + in) : goesOn(name, seen, printed, in);
    }

    /** Waits until what runs in {@code name} has ended, asks something, or printed {@code text}. */
    @NonNull
    public Answer await(@NonNull String caller, @NonNull String name, @Nullable String text, long waitMs,
                        @NonNull BooleanSupplier gone) throws JSONException {
        long owner = owner(caller);
        int pane = shells.paneCalled(owner, name);
        AssistantShells.Came came = pane < 0 ? AssistantShells.Came.GONE : shells.awaitCalled(owner, pane, text, waitMs, gone);
        AssistantShells.Seen seen = pane < 0 ? null : shells.seen(owner, pane);
        if (came == AssistantShells.Came.GONE || seen == null) {
            AssistantTerminal.Result ending = shells.goneWith(owner, name);
            if (ending == null) return pane < 0 ? none(owner, name) : closed(name, AssistantTerminal.Result.closed());
            if (text == null) return closed(name, ending);
            for (String line : ending.output.split("\n")) {
                if (line.contains(text)) return answer(name, "said", 0, line, name + " printed it, and is closed");
            }
            return answer(name, "closed", 1, cut(ending.output, name), name + " closed without printing that"
                + (ending.exitCode == null ? "" : ": exit " + ending.exitCode));
        }
        String printed = shells.printedBy(owner, pane, READ_LINES);
        if (came == AssistantShells.Came.SAID && text != null) {
            for (String line : printed.split("\n")) {
                if (line.contains(text)) return answer(name, "said", 0, line, name + " printed it");
            }
            return answer(name, "said", 0, "", name + " printed it");
        }
        if (came == AssistantShells.Came.ENDED && text != null && seen.command != null) {
            return answer(name, "ended", 1, cut(printed, name), name + " ended without printing that: " + how(seen));
        }
        return came == AssistantShells.Came.ENDED ? ended(name, seen, cut(printed, name), "", "") : goesOn(name, seen, cut(printed, name), "");
    }

    // ---- looking ----

    /** What {@code name} printed last, its last {@code lines} lines. */
    @NonNull
    public Answer read(@NonNull String caller, @NonNull String name, int lines) throws JSONException {
        long owner = owner(caller);
        int pane = shells.paneCalled(owner, name);
        AssistantShells.Seen seen = pane < 0 ? null : shells.seen(owner, pane);
        int most = Math.max(1, Math.min(READ_LINES_MOST, lines <= 0 ? READ_LINES : lines));
        AssistantTerminal.Result ending = seen == null ? shells.goneWith(owner, name) : null;
        if (ending != null && ending.exitCode != null) {
            return answer(name, "closed", 0, last(ending.output, most, READ_CHARS), "exit " + ending.exitCode + "; " + name + " is closed");
        }
        if (seen == null) return none(owner, name);
        return answer(name, state(seen), 0, last(shells.printedBy(owner, pane, most), most, READ_CHARS), how(seen));
    }

    /** Every terminal of {@code caller}'s, and {@code front}, what the person is looking at. */
    @NonNull
    public Answer status(@NonNull String caller, @NonNull String front) throws JSONException {
        List<AssistantShells.Seen> all = shells.seen(owner(caller));
        JSONArray terminals = new JSONArray();
        StringBuilder text = new StringBuilder("In front: ").append(front.isEmpty() ? "another app" : front).append('\n');
        int names = 0, states = 0;
        for (AssistantShells.Seen each : all) {
            names = Math.max(names, each.name.length());
            states = Math.max(states, how(each).length());
        }
        for (AssistantShells.Seen each : all) {
            terminals.put(fields(each));
            text.append(padded(each.name, names)).append("  ").append(padded(how(each), states)).append("  ")
                .append(each.command == null ? "" : brief(each.command));
            if (each.running && !each.says.isEmpty()) text.append("  | ").append(brief(each.says));
            text.append('\n');
        }
        return new Answer(null, 0, text.toString(), all.isEmpty() ? "no terminals yet: launcherctl run NAME -- CMD opens one" : "",
            new JSONObject().put("ok", true).put("front", front).put("terminals", terminals));
    }

    // ---- acting on one ----

    /** Types {@code text} and Enter at the program that runs in {@code name}, or presses {@code key}. */
    @NonNull
    public Answer send(@NonNull String caller, @NonNull String name, @Nullable String text, @Nullable String key,
                       @NonNull BooleanSupplier gone) throws JSONException {
        if (key != null && !KEYS.contains(key.toLowerCase(Locale.ROOT))) {
            return refused("bad_request", "No such key: " + key + ". There is " + String.join(", ", KEYS));
        }
        if (key == null && text == null) return refused("bad_request", "Send what? launcherctl send " + name + " TEXT, or --key ctrl+c");
        long owner = owner(caller);
        int pane = shells.paneCalled(owner, name);
        AssistantShells.Seen seen = pane < 0 ? null : shells.seen(owner, pane);
        if (seen == null) return none(owner, name);
        if (seen.shared) return refused("not_yours", "Terminal " + name + " is the person's: only the Assistant's own terminal tools ask them before typing in it");
        if (owner > 0 && seen.command != null && com.termux.app.assistant.agent.tools.BashRisk.opensReaching(seen.command)) {
            return refused("asks_the_person", "A shell of root's or adb's is open in " + name + ": only terminal_type may type there, which asks the person");
        }
        if (!seen.running) return refused("not_running", "Nothing runs in " + name + " to send it to: launcherctl run " + name + " -- CMD runs a command");
        AssistantTerminal.Result result = shells.type(owner, pane, AssistantTerminalTools.keys(key != null ? key : text), gone);
        if (result.problem != null && !result.closed) return problem(name, result);
        AssistantShells.Seen now = shells.seen(owner, pane);
        if (now == null) return answer(name, "closed", 0, "", name + " closed");
        String shows = result.output.trim();
        // Back at its prompt, which is no output.
        if (!now.running) shows = shows.substring(0, Math.max(0, shows.lastIndexOf('\n')));
        return answer(name, state(now), 0, cut(shows, name), how(now));
    }

    /** What {@link #send} has a name for. */
    private static final List<String> KEYS = java.util.Arrays.asList("ctrl+c", "ctrl+d", "enter", "esc", "up", "down");

    /** Ends what runs in {@code name} and closes it. */
    @NonNull
    public Answer stop(@NonNull String caller, @NonNull String name) throws JSONException {
        long owner = owner(caller);
        int pane = shells.paneCalled(owner, name);
        AssistantShells.Seen seen = pane < 0 ? null : shells.seen(owner, pane);
        if (seen == null) return none(owner, name);
        if (!shells.stop(owner, pane)) {
            return refused("not_yours", seen.shared ? "Terminal " + name + " is the person's: they close it"
                : "The person has taken " + name + " and runs something of their own in it: they close it");
        }
        return answer(name, "stopped", 0, "", name + " stopped");
    }

    /** Takes the person to {@code name}, in a Workspace; null when {@code caller} has no such terminal. */
    @Nullable
    public Answer show(@NonNull String caller, @NonNull String name) throws JSONException {
        long owner = owner(caller);
        int pane = shells.paneCalled(owner, name);
        if (pane < 0) return null;
        return shells.reveal(owner, pane) ? answer(name, "shown", 0, "", name + " is in front")
            : refused("not_ready", "It cannot be shown right now: try again in a moment");
    }

    /** {@link #show} found no terminal called {@code name}, and a Workspace was looked for: {@code there}. */
    @NonNull
    public Answer wentTo(@NonNull String name, boolean there) throws JSONException {
        return there ? answer(name, "shown", 0, "", "Workspace " + name + " is in front")
            : refused("no_such_terminal", "There is no terminal of yours and no Workspace called " + name);
    }

    // ---- who asks ----

    /** The number {@code caller}'s terminals are kept under: a chat's own; for any other one below every chat's. */
    private long owner(@NonNull String caller) {
        // What a script run in one of them asks, whoever named that terminal asks.
        long owner = caller.isEmpty() ? 0L : shells.ownerOf(caller);
        if (owner == 0L) owner = AssistantBash.chatOf(caller);
        if (owner != 0L) return owner;
        synchronized (others) {
            return others.computeIfAbsent(caller, key -> nextOther--);
        }
    }

    // ---- words ----

    /** Why {@code name} cannot be one; null when it can. */
    @Nullable
    static String wrongName(@NonNull String name) {
        if (name.matches("[0-9]+")) return "There is no terminal " + name + ". A name for a new one needs a letter, such as tests or web";
        return name.length() <= NAME_MOST && name.matches("[A-Za-z0-9][A-Za-z0-9._-]*") ? null
            : "A terminal's name is 1 to " + NAME_MOST + " letters, digits, dots and dashes, such as tests or web";
    }

    @NonNull
    private Answer none(long owner, @NonNull String name) throws JSONException {
        List<String> names = new ArrayList<>();
        for (AssistantShells.Seen each : shells.seen(owner)) names.add(each.name);
        return refused("no_such_terminal", "You have no terminal called " + name
            + (names.isEmpty() ? "" : ", only " + String.join(", ", names)) + ". launcherctl run " + name + " -- CMD opens one");
    }

    @NonNull
    private static Answer problem(@NonNull String name, @NonNull AssistantTerminal.Result result) throws JSONException {
        String why = result.problem == null ? "" : result.problem;
        if (why.equals(AssistantShells.BUSY)) return refused("busy", name + " is busy: launcherctl wait " + name + ", stop it, or use another name");
        if (why.equals(AssistantShells.UNFINISHED)) return refused("unfinished", "Nothing ran: a quote, a bracket or a heredoc is still open in that command");
        if (why.startsWith(AssistantShells.REFUSED)) return refused("refused", "Nothing ran: " + why);
        return refused("not_ready", name + " did not take the command, and nothing ran: try again in a moment");
    }

    @NonNull
    private static Answer refused(@NonNull String code, @NonNull String message) throws JSONException {
        return new Answer(code, REFUSED, "", message, new JSONObject().put("ok", false).put("error", code).put("message", message)
            .put("_statusCode", code.startsWith("bad_") ? 400 : code.startsWith("no_") ? 404 : 409));
    }

    @NonNull
    private static Answer answer(@NonNull String name, @NonNull String state, int exit, @NonNull String text, @NonNull String note) throws JSONException {
        return new Answer(null, exit, text, note, new JSONObject().put("ok", true).put("name", name).put("state", state)
            .put("output", text).put("note", note));
    }

    /** The command took its terminal along, or somebody closed it. */
    @NonNull
    private static Answer closed(@NonNull String name, @NonNull AssistantTerminal.Result ending) throws JSONException {
        if (ending.exitCode == null) return answer(name, "closed", REFUSED, "", name + " was closed, and how its command ended is not known");
        Answer answer = answer(name, "closed", ending.exitCode, cut(ending.output, name), "exit " + ending.exitCode + "; " + name + " is closed");
        answer.fields.put("exit", ending.exitCode.intValue());
        return answer;
    }

    @NonNull
    private static Answer ended(@NonNull String name, @NonNull AssistantShells.Seen seen, @NonNull String text, @NonNull String lead,
                                @NonNull String in) throws JSONException {
        if (seen.command == null) return answer(name, "idle", 0, text, "nothing has run in " + name + " yet");
        String how = seen.exit == null ? "ended after " + time(seen.ranMs) + "; its shell gives no exit code" : "exit " + seen.exit + (seen.ranMs < 1_000L ? "" : " after " + time(seen.ranMs));
        Answer answer = answer(name, "ended", seen.exit == null ? 0 : seen.exit, text, lead + how + in);
        answer.fields.put("exit", seen.exit == null ? JSONObject.NULL : seen.exit).put("seconds", seen.ranMs / 1000d);
        return answer;
    }

    @NonNull
    private static Answer goesOn(@NonNull String name, @NonNull AssistantShells.Seen seen, @NonNull String text, @NonNull String in) throws JSONException {
        String note = seen.asks ? "it waits for an answer: launcherctl send " + name + " TEXT" + in
            : "still running after " + time(seen.ranMs) + in + ": launcherctl wait " + name + " goes on waiting, launcherctl stop " + name + " ends it";
        Answer answer = answer(name, state(seen), GOES_ON, text, note);
        answer.fields.put("seconds", seen.ranMs / 1000d);
        return answer;
    }

    @NonNull
    private static String state(@NonNull AssistantShells.Seen seen) {
        return seen.asks ? "asks" : seen.running ? "running" : seen.command == null || seen.shared ? "idle" : "ended";
    }

    /** "running 12 min", "asks something", "exit 2, 3 min ago". */
    @NonNull
    private static String how(@NonNull AssistantShells.Seen seen) {
        switch (state(seen)) {
            case "asks": return "waits for an answer";
            case "running": return seen.shared ? "running, shared by the person" : "running " + time(seen.ranMs);
            case "idle": return seen.shared ? "shared by the person" : "nothing has run yet";
            default: return (seen.exit == null ? "ended" : "exit " + seen.exit) + (seen.agoMs <= 0 ? "" : ", " + time(seen.agoMs) + " ago");
        }
    }

    @NonNull
    private static JSONObject fields(@NonNull AssistantShells.Seen seen) throws JSONException {
        JSONObject out = new JSONObject().put("name", seen.name).put("state", state(seen))
            .put("command", seen.command == null ? JSONObject.NULL : seen.command)
            .put("exit", seen.exit == null ? JSONObject.NULL : seen.exit).put("seconds", seen.ranMs / 1000d)
            .put("says", seen.says).put("cwd", seen.cwd == null ? JSONObject.NULL : seen.cwd)
            .put("in_workspace", seen.placed).put("shared", seen.shared);
        return seen.agoMs <= 0 ? out : out.put("ended_seconds_ago", seen.agoMs / 1000d);
    }

    /** The first line, cut to fit beside others. */
    @NonNull
    private static String brief(@NonNull String text) {
        String line = text.trim().split("\n", 2)[0].trim();
        return line.length() > 80 ? line.substring(0, 79) + "…" : line.length() < text.trim().length() ? line + " …" : line;
    }

    @NonNull
    private static String cut(@NonNull String text, @NonNull String name) {
        String kept = last(text, LINES, CHARS);
        return kept.length() == text.length() ? text
            : "(the start is left out: launcherctl read " + name + " --lines " + READ_LINES_MOST + " gives more)\n" + kept;
    }

    /** The last {@code lines} lines of {@code text}, and no more than {@code chars}. */
    @NonNull
    private static String last(@NonNull String text, int lines, int chars) {
        int from = text.length();
        for (int i = 0; i < lines && from > 0; i++) from = text.lastIndexOf('\n', from - 1);
        String kept = from <= 0 ? text : text.substring(from + 1);
        if (kept.length() <= chars) return kept;
        int line = kept.indexOf('\n', kept.length() - chars);
        return kept.substring(line < 0 || line == kept.length() - 1 ? kept.length() - chars : line + 1);
    }

    @NonNull
    static String time(long ms) {
        if (ms < 10_000L) return String.format(Locale.ROOT, "%.1f s", ms / 1000d);
        long s = ms / 1000L;
        if (s < 120L) return s + " s";
        return s < 7200L ? s / 60L + " min" : s / 3600L + " h " + s % 3600L / 60L + " min";
    }

    @NonNull
    private static String padded(@NonNull String text, int width) {
        StringBuilder out = new StringBuilder(text);
        while (out.length() < width) out.append(' ');
        return out.toString();
    }

    // ---- folders ----

    @Nullable
    private static String folder(@Nullable String cwd) {
        return cwd != null && new File(cwd).isDirectory() ? cwd : null;
    }

    private static boolean same(@NonNull String one, @Nullable String other) {
        try {
            return other == null || new File(one).getCanonicalPath().equals(new File(other).getCanonicalPath());
        } catch (IOException e) {
            return one.equals(other);
        }
    }

    @NonNull
    private static String home(@Nullable String cwd) {
        String home = com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH;
        return cwd == null ? "?" : cwd.equals(home) ? "~" : cwd.startsWith(home + "/") ? "~" + cwd.substring(home.length()) : cwd;
    }
}
