package com.termux.app.assistant;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.registry.SettingsRegistry;
import com.termux.launcherctl.TerminalsByName;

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
public final class NamedTerminals implements TerminalsByName {

    /** Exit codes that are launcherctl's own, as timeout(1) and docker run have them. */
    static final int GOES_ON = 124, REFUSED = 125;

    /** What a program that is started gets to fail at once. */
    private static final long START_MS = 1_500L;
    /** Of a command's output, what an answer brings: the end, where the error is. */
    private static final int LINES = 300, CHARS = 16_000;
    private static final int READ_LINES = 60, READ_LINES_MOST = CommandShell.PRINTED_ROWS, READ_CHARS = 64_000;
    private static final int NAME_MOST = 32;

    private static final NamedTerminals SHARED = new NamedTerminals(AssistantShells.shared());

    private final AssistantShells shells;
    /** The callers that are no chat, each with the number its terminals are kept under. */
    private final Map<String, Long> others = new HashMap<>();
    private long nextOther = -1000L;
    /** The coding agents that have a name as terminals do, and never one that a terminal has. */
    @NonNull private volatile NamedAgents agents = new NamedAgents(() -> null, () -> null, chat -> { });
    /** One at a time for each name, so that two calls open one terminal. */
    private final Map<String, Object> locks = new java.util.concurrent.ConcurrentHashMap<>();

    NamedTerminals(@NonNull AssistantShells shells) {
        this.shells = shells;
    }

    @NonNull
    public static NamedTerminals shared() {
        return SHARED;
    }

    void setAgents(@NonNull NamedAgents agents) {
        this.agents = agents;
    }

    /** The app says once, as it starts, that coding agents are to be had here too. */
    public void giveAgents(@NonNull Context app) {
        setAgents(new NamedAgents(() -> {
            AssistantEngine engine = AssistantEngine.started();
            return engine == null ? null : engine.others();
        }, () -> AssistantEngine.getInstance(app).others(), chat -> app.startActivity(AssistantEntry.chat(app, chat))));
    }

    // ---- running ----

    @NonNull
    @Override
    public Answer startAgent(@NonNull String caller, @NonNull String name, @NonNull String agent, @Nullable String model, @NonNull String task,
                             @Nullable String cwd, @NonNull BooleanSupplier gone) throws JSONException {
        long owner = owner(caller);
        if (shells.paneCalled(owner, name) >= 0) return refused("busy", "You have a terminal called " + name + ": use another name");
        return agents.start(owner, name, agent, model, task, folder(cwd), gone);
    }

    @NonNull
    @Override
    public Answer run(@NonNull String caller, @NonNull String name, @NonNull String command, @Nullable String cwd,
                      long waitMs, boolean start, @NonNull BooleanSupplier gone) throws JSONException {
        if (command.trim().isEmpty()) return refused("bad_request", "Run what? launcherctl " + (start ? "start " : "run ") + name + " -- CMD");
        long owner = owner(caller);
        StartedAgent agent = agents.called(owner, name);
        if (agent != null) {
            return refused("busy", name + " is an agent of yours, " + agent.kind.title + ": launcherctl send " + name + " TEXT tells it more. Use another name for a terminal");
        }
        int pane;
        boolean opened = false, again = false;
        synchronized (locks.computeIfAbsent(owner + " " + name, key -> new Object())) {
            pane = shells.paneCalled(owner, name);
            CommandShell.Seen seen = pane < 0 ? null : shells.seen(owner, pane);
            if (seen == null && pane != 0) {
                String wrong = wrongName(name);
                if (wrong != null) return refused("bad_name", wrong);
                again = shells.goneWith(owner, name) != null;
                pane = shells.openCalled(owner, name, folder(cwd), caller.isEmpty() ? null : caller, gone);
                if (pane == AssistantShells.NO_ROOM) return refused("too_many_terminals", "The launcher already runs as many terminals as it can: stop one first");
                if (pane < 0) return refused("not_ready", "The launcher's terminal is not ready yet: try again in a moment");
                opened = true;
            } else if (seen == null) {
                // A chat's own opens by itself.
                opened = true;
            } else if (seen.shared) {
                return refused("not_yours", "Terminal " + name + " is the person's: only the Assistant's own terminal tools ask them before typing in it");
            } else if (owner > 0 && seen.reaches) {
                return refused("asks_the_person", REACHES + name + ": only terminal_type may type there, which asks the person. launcherctl stop "
                    + name + " ends it");
            } else if (seen.running) {
                return refused("busy", name + " is busy" + (seen.command == null ? "" : " with " + brief(seen.command) + " (" + time(seen.ranMs) + ")")
                    + ": launcherctl wait " + name + ", stop it, or use another name");
            }
        }
        AssistantShells.Ran ran = shells.runCalled(owner, pane, command, start ? START_MS : waitMs, READ_LINES, gone);
        AssistantTerminal.Result result = ran.result;
        // Whoever waited for it was stopped, by the user or by its time: what a chat runs stops with it.
        if (result.running && !start && owner > 0 && gone.getAsBoolean()) shells.interrupt(owner, pane);
        CommandShell.Seen seen = ran.seen;
        if (result.problem != null && !result.closed) return problem(name, result);
        if (result.closed || seen == null) {
            AssistantTerminal.Result ending = result.closed ? null : shells.goneWith(owner, name);
            return closed(name, ending == null ? result : ending);
        }
        String in = again ? "; " + name + " had closed, so this is a new one" : opened || cwd == null || same(cwd, seen.cwd) ? "" : ", in " + home(seen.cwd);
        String printed = cut(ran.printed, name);
        if (!result.running) return ended(name, seen, printed, start ? name + " ended at once: " : "", in);
        return start ? answer(name, "running", 0, printed, name + " is running" + in) : goesOn(name, seen, printed, in);
    }

    @NonNull
    @Override
    public Answer await(@NonNull String caller, @NonNull String name, @Nullable String text, long waitMs,
                        @NonNull BooleanSupplier gone) throws JSONException {
        long owner = owner(caller);
        StartedAgent agent = agents.called(owner, name);
        if (agent != null) {
            return text == null ? agents.await(agent, waitMs, gone)
                : refused("bad_request", "--for is for what a terminal prints, and " + name + " is an agent: launcherctl wait " + name);
        }
        int pane = shells.paneCalled(owner, name);
        CommandShell.Came came = pane < 0 ? CommandShell.Came.GONE : shells.awaitCalled(owner, pane, text, waitMs, gone);
        CommandShell.Seen seen = pane < 0 ? null : shells.seen(owner, pane);
        if (came == CommandShell.Came.GONE || seen == null) {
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
        if (came == CommandShell.Came.SAID && text != null) {
            for (String line : printed.split("\n")) {
                if (line.contains(text)) return answer(name, "said", 0, line, name + " printed it");
            }
            return answer(name, "said", 0, "", name + " printed it");
        }
        if (came == CommandShell.Came.ENDED && text != null && seen.command != null) {
            return answer(name, "ended", 1, cut(printed, name), name + " ended without printing that: " + how(seen));
        }
        return came == CommandShell.Came.ENDED ? ended(name, seen, cut(printed, name), "", "") : goesOn(name, seen, cut(printed, name), "");
    }

    // ---- looking ----

    @NonNull
    @Override
    public Answer read(@NonNull String caller, @NonNull String name, int lines) throws JSONException {
        long owner = owner(caller);
        StartedAgent agent = agents.called(owner, name);
        if (agent != null) return agents.read(agent);
        int pane = shells.paneCalled(owner, name);
        CommandShell.Seen seen = pane < 0 ? null : shells.seen(owner, pane);
        int most = Math.max(1, Math.min(READ_LINES_MOST, lines <= 0 ? READ_LINES : lines));
        AssistantTerminal.Result ending = seen == null ? shells.goneWith(owner, name) : null;
        if (ending != null && ending.exitCode != null) {
            return answer(name, "closed", 0, last(ending.output, most, READ_CHARS), "exit " + ending.exitCode + "; " + name + " is closed");
        }
        if (seen == null) return none(owner, name);
        return answer(name, state(seen), 0, last(shells.printedBy(owner, pane, most), most, READ_CHARS), how(seen));
    }

    @NonNull
    @Override
    public Answer status(@NonNull String caller, @NonNull String front) throws JSONException {
        long owner = owner(caller);
        List<CommandShell.Seen> all = shells.seen(owner);
        JSONArray terminals = new JSONArray(), working = new JSONArray();
        List<String[]> rows = new ArrayList<>();
        for (StartedAgent each : agents.of(owner)) rows.add(agents.row(each, working));
        StringBuilder text = new StringBuilder("In front: ").append(front.isEmpty() ? "another app" : front).append('\n');
        int names = 0, states = 0;
        for (CommandShell.Seen each : all) {
            names = Math.max(names, each.name.length());
            states = Math.max(states, how(each).length());
        }
        for (String[] row : rows) {
            names = Math.max(names, row[0].length());
            states = Math.max(states, row[1].length());
        }
        for (CommandShell.Seen each : all) {
            terminals.put(fields(each));
            text.append(padded(each.name, names)).append("  ").append(padded(how(each), states)).append("  ")
                .append(each.command == null ? "" : brief(each.command));
            if (each.running && !each.says.isEmpty()) text.append("  | ").append(brief(each.says));
            text.append('\n');
        }
        for (String[] row : rows) text.append(padded(row[0], names)).append("  ").append(padded(row[1], states)).append("  ").append(row[2]).append('\n');
        return new Answer(0, text.toString(), all.isEmpty() && rows.isEmpty() ? "no terminals yet: launcherctl run NAME -- CMD opens one" : "",
            new JSONObject().put("ok", true).put("front", front).put("terminals", terminals).put("agents", working));
    }

    // ---- acting on one ----

    @NonNull
    @Override
    public Answer send(@NonNull String caller, @NonNull String name, @Nullable String text, @Nullable String key,
                       @NonNull BooleanSupplier gone) throws JSONException {
        if (key != null && !KEYS.contains(key.toLowerCase(Locale.ROOT))) {
            return refused("bad_request", "No such key: " + key + ". There is " + String.join(", ", KEYS));
        }
        if (key == null && text == null) return refused("bad_request", "Send what? launcherctl send " + name + " TEXT, or --key ctrl+c");
        long owner = owner(caller);
        StartedAgent agent = agents.called(owner, name);
        if (agent != null) {
            return key == null ? agents.send(agent, text)
                : refused("bad_request", name + " is an agent, which takes no keys: launcherctl stop " + name + " stops it");
        }
        int pane = shells.paneCalled(owner, name);
        CommandShell.Seen seen = pane < 0 ? null : shells.seen(owner, pane);
        if (seen == null) return none(owner, name);
        if (seen.shared) return refused("not_yours", "Terminal " + name + " is the person's: only the Assistant's own terminal tools ask them before typing in it");
        if (owner > 0 && seen.reaches) {
            return refused("asks_the_person", REACHES + name + ": only terminal_type may type there, which asks the person");
        }
        if (!seen.running) return refused("not_running", "Nothing runs in " + name + " to send it to: launcherctl run " + name + " -- CMD runs a command");
        AssistantTerminal.Result result = shells.type(owner, pane, AssistantTerminalTools.keys(key != null ? key : text), gone);
        if (result.problem != null && !result.closed) return problem(name, result);
        CommandShell.Seen now = shells.seen(owner, pane);
        if (now == null) return answer(name, "closed", 0, "", name + " closed");
        String shows = result.output.trim();
        // Back at its prompt, which is no output.
        if (!now.running) shows = shows.substring(0, Math.max(0, shows.lastIndexOf('\n')));
        return answer(name, state(now), 0, cut(shows, name), how(now));
    }

    private static final String REACHES = "A shell of root's or adb's is open in ";

    /** What {@link #send} has a name for. */
    private static final List<String> KEYS = java.util.Arrays.asList("ctrl+c", "ctrl+d", "enter", "esc", "up", "down");

    @NonNull
    @Override
    public Answer stop(@NonNull String caller, @NonNull String name) throws JSONException {
        long owner = owner(caller);
        StartedAgent agent = agents.called(owner, name);
        if (agent != null) return agents.stop(agent);
        int pane = shells.paneCalled(owner, name);
        CommandShell.Seen seen = pane < 0 ? null : shells.seen(owner, pane);
        if (seen == null) return none(owner, name);
        if (!shells.stop(owner, pane)) {
            return refused("not_yours", seen.shared ? "Terminal " + name + " is the person's: they close it"
                : "The person has taken " + name + " and runs something of their own in it: they close it");
        }
        return answer(name, "stopped", 0, "", name + " stopped");
    }

    @Nullable
    @Override
    public Answer show(@NonNull String caller, @NonNull String name) throws JSONException {
        long owner = owner(caller);
        StartedAgent agent = agents.called(owner, name);
        if (agent != null) return agents.show(agent);
        int pane = shells.paneCalled(owner, name);
        if (pane < 0) return null;
        return shells.reveal(owner, pane) ? answer(name, "shown", 0, "", name + " is in front")
            : refused("not_ready", "It cannot be shown right now: try again in a moment");
    }

    @NonNull
    @Override
    public Answer wentTo(@NonNull String name, boolean there) throws JSONException {
        return there ? answer(name, "shown", 0, "", "Workspace " + name + " is in front")
            : refused("no_such_terminal", "There is no terminal of yours and no Workspace called " + name);
    }

    // ---- what else launcherctl asks of the Assistant ----

    @Nullable
    @Override
    public String refusal(@NonNull Context app, @NonNull String caller, @NonNull List<String> words, @Nullable String cwd,
                          @NonNull BooleanSupplier gone) {
        return LauncherctlCheck.refusal(app, caller, words, cwd, gone);
    }

    @NonNull
    @Override
    public Answer browse(@NonNull Context app, @NonNull String caller, @NonNull JSONObject args, @NonNull BooleanSupplier gone) throws JSONException {
        return LauncherctlBrowser.does(app, caller, args, gone);
    }

    @NonNull
    @Override
    public String settingsAbout(@NonNull SettingsRegistry settings, @NonNull String query) {
        return AssistantLauncherTool.found(settings, query);
    }

    @NonNull
    @Override
    public java.util.function.Predicate<com.termux.terminal.TerminalSession> readableBy(@NonNull String caller) {
        long owner = owner(caller);
        return shell -> !caller.isEmpty() && caller.equals(shell.mHandle) || shells.reads(owner, shell);
    }

    // ---- who asks ----

    /** The number {@code caller}'s terminals are kept under: a chat's own; for any other one below every chat's. */
    private long owner(@NonNull String caller) {
        // What runs in a chat's terminal asks for that chat. One that a pane opened is a pane, with names of its own.
        long owner = caller.isEmpty() ? 0L : shells.ownerOf(caller);
        if (owner <= 0L) owner = AssistantBash.chatOf(caller);
        if (owner > 0L) return owner;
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
        for (CommandShell.Seen each : shells.seen(owner)) names.add(each.name);
        for (StartedAgent each : agents.of(owner)) names.add(each.name);
        return refused("no_such_terminal", "You have no terminal called " + name
            + (names.isEmpty() ? "" : ", only " + String.join(", ", names)) + ". launcherctl run " + name + " -- CMD opens one");
    }

    @NonNull
    private static Answer problem(@NonNull String name, @NonNull AssistantTerminal.Result result) throws JSONException {
        String why = result.problem == null ? "" : result.problem;
        if (why.equals(CommandShell.BUSY)) return refused("busy", name + " is busy: launcherctl wait " + name + ", stop it, or use another name");
        if (why.equals(CommandShell.UNFINISHED)) return refused("unfinished", "Nothing ran: a quote, a bracket or a heredoc is still open in that command");
        if (why.startsWith(CommandShell.REFUSED)) return refused("refused", "Nothing ran: " + why);
        return refused("not_ready", name + " did not take the command, and nothing ran: try again in a moment");
    }

    @NonNull
    static Answer refused(@NonNull String code, @NonNull String message) throws JSONException {
        return new Answer(REFUSED, "", message, new JSONObject().put("ok", false).put("error", code).put("message", message)
            .put("_statusCode", code.startsWith("bad_") ? 400 : code.startsWith("no_") ? 404 : 409));
    }

    @NonNull
    private static Answer answer(@NonNull String name, @NonNull String state, int exit, @NonNull String text, @NonNull String note) throws JSONException {
        return new Answer(exit, text, note, new JSONObject().put("ok", true).put("name", name).put("state", state)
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
    private static Answer ended(@NonNull String name, @NonNull CommandShell.Seen seen, @NonNull String text, @NonNull String lead,
                                @NonNull String in) throws JSONException {
        if (seen.command == null) return answer(name, "idle", 0, text, "nothing has run in " + name + " yet");
        String how = seen.exit == null ? "ended after " + time(seen.ranMs) + "; its shell gives no exit code" : "exit " + seen.exit + (seen.ranMs < 1_000L ? "" : " after " + time(seen.ranMs));
        Answer answer = answer(name, "ended", seen.exit == null ? 0 : seen.exit, text, lead + how + in);
        answer.fields.put("exit", seen.exit == null ? JSONObject.NULL : seen.exit).put("seconds", seen.ranMs / 1000d);
        return answer;
    }

    @NonNull
    private static Answer goesOn(@NonNull String name, @NonNull CommandShell.Seen seen, @NonNull String text, @NonNull String in) throws JSONException {
        String note = seen.asks ? "it waits for an answer: launcherctl send " + name + " TEXT" + in
            : "still running after " + time(seen.ranMs) + in + ": launcherctl wait " + name + " goes on waiting, launcherctl stop " + name + " ends it";
        Answer answer = answer(name, state(seen), GOES_ON, text, note);
        answer.fields.put("seconds", seen.ranMs / 1000d);
        return answer;
    }

    @NonNull
    private static String state(@NonNull CommandShell.Seen seen) {
        return seen.asks ? "asks" : seen.running ? "running" : seen.command == null || seen.shared ? "idle" : "ended";
    }

    /** "running 12 min", "asks something", "exit 2, 3 min ago". */
    @NonNull
    private static String how(@NonNull CommandShell.Seen seen) {
        switch (state(seen)) {
            case "asks": return "waits for an answer";
            case "running": return seen.shared ? "running, shared by the person" : "running " + time(seen.ranMs);
            case "idle": return seen.shared ? "shared by the person" : "nothing has run yet";
            default: return (seen.exit == null ? "ended" : "exit " + seen.exit) + (seen.agoMs <= 0 ? "" : ", " + time(seen.agoMs) + " ago");
        }
    }

    @NonNull
    private static JSONObject fields(@NonNull CommandShell.Seen seen) throws JSONException {
        JSONObject out = new JSONObject().put("name", seen.name).put("state", state(seen))
            .put("command", seen.command == null ? JSONObject.NULL : seen.command)
            .put("exit", seen.exit == null ? JSONObject.NULL : seen.exit).put("seconds", seen.ranMs / 1000d)
            .put("says", seen.says).put("cwd", seen.cwd == null ? JSONObject.NULL : seen.cwd)
            .put("in_workspace", seen.placed).put("shared", seen.shared);
        return seen.agoMs <= 0 ? out : out.put("ended_seconds_ago", seen.agoMs / 1000d);
    }

    /** The first line, cut to fit beside others. */
    @NonNull
    static String brief(@NonNull String text) {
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
