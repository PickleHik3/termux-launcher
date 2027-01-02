package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.assistant.agent.Risk;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What one answer did in the Assistant's terminal: each command, how it ended and the end of what it
 * printed. Kept with the answer as JSON, so a reopened chat still shows it. Immutable: every change
 * is a new job, so the page's thread reads one without a lock.
 */
public final class AssistantJob {

    /** Where a step is. {@link #ASKING} waits for the user's word. */
    public enum State { ASKING, RUNNING, DONE, REFUSED, STOPPED }

    /** How far a yes to a step goes: the user picks between this once and the chat, it is for this once, or it is for the chat. */
    public enum Yes { EITHER, ONCE, CHAT }

    /** What a step is, for the words it is asked about and the icon it stands with. */
    public enum Kind {
        /** A command line in a terminal. */
        COMMAND,
        /** A command line run as a program, with no terminal. */
        PROGRAM,
        /** A change to a file of the user's. */
        FILE,
        /** A change to a launcher setting. */
        SETTING,
        /** Work given to a coding agent, or asked after: {@link Step#chat} is its chat. */
        AGENT,
        /** Something done in another app of the phone's: a line on what, and under it what the user is asked with. */
        PHONE,
        /** Something done on a web page, told as {@link #PHONE} is. */
        WEB,
        /** A look at a place of the launcher: {@link Step#path} is the picture. */
        SIGHT,
        /** Something read or searched: it changes nothing and shows no output. */
        LOOK,
        /** The checklist of the work, as it stood then: a line on where it is, and one for each step. */
        PLAN,
        /** The user was to choose: the question, and a line for each answer. {@link Step#output} is what they chose. */
        CHOICE
    }

    /** The most of a step's output kept with the answer. */
    static final int KEPT_OUTPUT_CHARS = 2000;

    public static final class Step {
        @NonNull public final String command;
        @NonNull public final State state;
        /** Null while it runs, or when the shell did not say. */
        @Nullable public final Integer exitCode;
        @NonNull public final String output;
        /** The Workspace, or the user's terminal, it works in, by name; null for the Assistant's own terminal. */
        @Nullable public final String workspace;
        /** The pane of {@link #workspace}, from 1; 0 for all of them: {@link #command} has a line for each. */
        public final int pane;
        /** {@link #workspace} is a terminal of the user's: the question says so. Not kept. */
        public final boolean usersOwn;
        @NonNull public final Kind kind;
        /** The chat it is about; 0 for none. */
        final long chat;
        /** What it does to what the user has, as it was judged before it ran; null where nobody said. */
        @Nullable public final Risk risk;
        /** How far a yes to it goes. Not kept. */
        @NonNull final Yes yes;
        /** How long the answer's words were when it was taken: it stands after those. -1 where nobody said. */
        final int at;
        /** The model wants the user to watch it: the terminal opens for it. Not kept. */
        final boolean shown;
        /** When it began to run, by the clock; not kept. How long it ran, ms; -1 while it does and where nobody said. */
        final long startedMs;
        public final long tookMs;
        /** How many lines a change to a file gave it and took from it; -1 where nobody counted. */
        final int plus, minus;
        /** The file it makes or changes, wherever the chat works by now, or the picture it took; null for any other step, and where nobody said. */
        @Nullable final String path;
        /** What the file it changed was before; null where that is not kept. */
        @Nullable final Earlier earlier;
        /** All it changes in that file, its lines numbered ({@code LineDiff#numbered}); null where nobody said, {@link #command} has the first of them. */
        @Nullable final String whole;
        /** What it would delete, while it asks and where that can be counted. Not kept. */
        @Nullable com.termux.app.assistant.agent.tools.Removal takes;

        private Step(@NonNull String command, @NonNull State state, @Nullable Integer exitCode, @NonNull String output,
             @Nullable String workspace, int pane, boolean usersOwn, @NonNull Yes yes, @NonNull Kind kind, @Nullable Risk risk, int at,
             boolean shown, long startedMs, long tookMs, long chat, int plus, int minus, @Nullable Earlier earlier, @Nullable String path, @Nullable String whole) {
            this.whole = whole;
            this.path = path;
            this.earlier = earlier;
            this.plus = plus;
            this.minus = minus;
            this.chat = chat;
            this.shown = shown;
            this.startedMs = startedMs;
            this.tookMs = tookMs;
            this.yes = yes;
            this.kind = kind;
            this.risk = risk;
            this.at = at;
            this.command = command;
            this.state = state;
            this.exitCode = exitCode;
            this.output = output;
            this.workspace = workspace;
            this.pane = pane;
            this.usersOwn = usersOwn;
        }

        /** Whether it is done where others wrote what is seen, and its own words say what it does. */
        boolean isAbroad() {
            return kind == Kind.PHONE || kind == Kind.WEB;
        }

        /** Whether it sets a Workspace up. */
        public boolean builds() {
            return workspace != null && pane == 0;
        }

        /** It lost, or would lose, something that is hard to get back. */
        public boolean loses() {
            return risk == Risk.DESTRUCTIVE;
        }

        /** It did more than look. */
        boolean changes() {
            return risk != null && risk != Risk.READ;
        }

        /** It ended and said that it failed. */
        public boolean failed() {
            return state == State.DONE && exitCode != null && exitCode != 0;
        }

        /** It is a command line, which ends with a code and takes its time. */
        boolean isCommand() {
            return kind == Kind.COMMAND || kind == Kind.PROGRAM;
        }

        /** What a {@link Kind#CHOICE} asks. */
        @NonNull
        String question() {
            return command.split("\n", 2)[0];
        }

        /** The answers it has: each its words, after a tab what it means, and after another the file of a picture that shows it. */
        @NonNull
        List<String> choices() {
            String[] lines = command.split("\n");
            return java.util.Arrays.asList(lines).subList(1, lines.length);
        }

        /** The question and the answers as they are read, without the pictures. */
        @NonNull
        String asked() {
            StringBuilder out = new StringBuilder(question());
            for (String each : choices()) {
                String[] said = each.split("\t", 3);
                out.append('\n').append(said[0]);
                if (said.length > 1 && !said[1].isEmpty()) out.append(": ").append(said[1]);
            }
            return out.toString();
        }

        /** The file it makes or changes, as the model named it; null for any other step. */
        @Nullable
        String file() {
            if (kind != Kind.FILE || !command.startsWith("write ") && !command.startsWith("edit ")) return null;
            String path = command.substring(command.indexOf(' ') + 1).split("\n", 2)[0].trim();
            return path.isEmpty() ? null : path;
        }

        /** What it took from its file and gave it, a line each; "" for a step that touches none. */
        @NonNull
        String change() {
            int first = file() == null ? -1 : command.trim().indexOf('\n');
            return first < 0 ? "" : command.trim().substring(first + 1);
        }

        /** That file was there: {@code write} says of one that all of it goes. */
        boolean edits() {
            return command.startsWith("edit ") || command.contains("\n- ");
        }
    }

    /** What a changed file was before, and how to put that back ({@code EarlierFiles}). */
    static final class Earlier {
        /** Where the file is, the name what it was is kept by, and the mark of what the change made of it. */
        @NonNull final String path, name, left;
        /** The user put it back: what is kept is what the change had made of it. */
        final boolean isBack;

        Earlier(@NonNull String path, @NonNull String name, @NonNull String left, boolean isBack) {
            this.path = path;
            this.name = name;
            this.left = left;
            this.isBack = isBack;
        }

        @NonNull
        JSONObject toJson() throws JSONException {
            return new JSONObject().put("path", path).put("name", name).put("left", left).put("back", isBack);
        }

        @Nullable
        static Earlier fromJson(@Nullable JSONObject json) {
            return json == null ? null : new Earlier(json.optString("path"), json.optString("name"), json.optString("left"), json.optBoolean("back"));
        }
    }

    static final AssistantJob NONE = new AssistantJob(Collections.emptyList());

    @NonNull public final List<Step> steps;

    private AssistantJob(@NonNull List<Step> steps) {
        this.steps = Collections.unmodifiableList(steps);
    }

    public boolean isEmpty() {
        return steps.isEmpty();
    }

    /** The newest step, or null. */
    @Nullable
    public Step last() {
        return steps.isEmpty() ? null : steps.get(steps.size() - 1);
    }

    /** The model wants the user to watch some of it. */
    boolean isShown() {
        for (Step step : steps) if (step.shown) return true;
        return false;
    }

    /** Its newest command waits for the user's word. */
    boolean asks() {
        Step last = last();
        return last != null && last.state == State.ASKING;
    }

    /** The checklist as it was last written down, or null. */
    @Nullable
    Step plan() {
        for (int i = steps.size() - 1; i >= 0; i--) if (steps.get(i).kind == Kind.PLAN) return steps.get(i);
        return null;
    }

    /** Its newest step in a Workspace or a terminal of the user's; null while it kept to its own terminal. */
    @Nullable
    Step away() {
        for (int i = steps.size() - 1; i >= 0; i--) if (steps.get(i).workspace != null) return steps.get(i);
        return null;
    }

    /** Whether its steps stand among the answer's words; one that does not say where stands under them all. */
    boolean isAmongWords() {
        return !steps.isEmpty() && steps.get(0).at >= 0;
    }

    /** Where the steps that were taken after the same words as step {@code from} end. */
    int groupEnd(int from) {
        int to = from + 1;
        while (to < steps.size() && steps.get(to).at == steps.get(from).at) to++;
        return to;
    }

    @NonNull
    AssistantJob part(int from, int to) {
        return new AssistantJob(steps.subList(from, to));
    }

    /** The steps that still ask or run. */
    private int open() {
        int n = 0;
        for (Step step : steps) if (step.state == State.ASKING || step.state == State.RUNNING) n++;
        return n;
    }

    /** What the page shows of it, so that a change reads as one; {@code printed}: also of what its newest step prints. */
    @NonNull
    String signature(boolean printed) {
        Step last = last();
        if (last == null) return "";
        StringBuilder back = new StringBuilder();
        for (int i = 0; i < steps.size(); i++) if (steps.get(i).earlier != null) back.append(steps.get(i).earlier.isBack ? " -" : " +").append(i);
        return steps.size() + " " + open() + " " + last.state + " " + last.exitCode + (printed ? " " + last.output.hashCode() : "") + back;
    }

    @VisibleForTesting
    @NonNull
    AssistantJob with(@NonNull String command, @NonNull State state, @Nullable String workspace, int pane, boolean usersOwn) {
        return with(command, state, workspace, pane, usersOwn, Kind.COMMAND, -1, false);
    }

    @VisibleForTesting
    @NonNull
    AssistantJob with(@NonNull String command, @NonNull State state, @Nullable String workspace, int pane, boolean usersOwn,
                      @NonNull Kind kind, int at, boolean shown) {
        return with(command, state, workspace, pane, usersOwn, kind, null, at, shown);
    }

    @NonNull
    AssistantJob with(@NonNull String command, @NonNull State state, @Nullable String workspace, int pane, boolean usersOwn,
                      @NonNull Kind kind, @Nullable Risk risk, int at, boolean shown) {
        List<Step> next = new ArrayList<>(steps);
        next.add(new Step(command, state, null, "", workspace, pane, usersOwn, Yes.EITHER, kind, risk, at, shown, System.currentTimeMillis(), -1L, 0L, -1, -1, null, null, null));
        return new AssistantJob(next);
    }

    /** The newest step waits for the user's word; {@code yes}: how far theirs goes; {@code takes}: what it would delete. */
    @NonNull
    AssistantJob lastAsks(@NonNull Yes yes, @Nullable com.termux.app.assistant.agent.tools.Removal takes) {
        AssistantJob asks = lastBecame(State.ASKING, null, "", yes);
        if (asks != this) asks.last().takes = takes;
        return asks;
    }

    /** The newest step moved on. */
    @NonNull
    AssistantJob lastBecame(@NonNull State state, @Nullable Integer exitCode, @NonNull String output) {
        return lastBecame(state, exitCode, output, Yes.EITHER);
    }

    private AssistantJob lastBecame(State state, Integer exitCode, String output, @NonNull Yes yes) {
        return became(steps.size() - 1, state, exitCode, output, yes);
    }

    /** Step {@code index} moved on: a tool that calls a tool has its step before the newest. */
    @NonNull
    AssistantJob became(int index, @NonNull State state, @Nullable Integer exitCode, @NonNull String output) {
        return became(index, state, exitCode, output, Yes.EITHER);
    }

    private AssistantJob became(int index, State state, Integer exitCode, String output, @NonNull Yes yes) {
        if (index < 0 || index >= steps.size()) return this;
        List<Step> next = new ArrayList<>(steps);
        Step step = next.get(index);
        String kept = output.length() <= KEPT_OUTPUT_CHARS ? output
            : output.substring(output.length() - KEPT_OUTPUT_CHARS);
        long now = System.currentTimeMillis();
        // What the user took to answer is no part of its time.
        long started = state == State.RUNNING && step.state != State.RUNNING ? now : step.startedMs;
        // Of one read back from the store nobody knows when it began.
        boolean timed = started >= 0L && step.state == State.RUNNING && (state == State.DONE || state == State.STOPPED);
        next.set(index, new Step(step.command, state, exitCode, kept, step.workspace, step.pane, step.usersOwn, yes, step.kind, step.risk, step.at,
            step.shown, started, timed ? Math.max(0L, now - started) : -1L, step.chat, step.plus, step.minus, step.earlier, step.path, step.whole));
        return new AssistantJob(next);
    }

    /** Step {@code index} turned out to work in the terminal {@code pane}, called {@code workspace}: a program opened it. */
    @NonNull
    AssistantJob worksIn(int index, @NonNull String workspace, int pane) {
        List<Step> next = new ArrayList<>(steps);
        Step step = next.get(index);
        next.set(index, new Step(step.command, step.state, step.exitCode, step.output, workspace, pane, step.usersOwn, step.yes,
            step.kind, step.risk, step.at, step.shown, step.startedMs, step.tookMs, step.chat, step.plus, step.minus, step.earlier, step.path, step.whole));
        return new AssistantJob(next);
    }

    /** Step {@code index}, a command, turned out to do what {@code said} says, and nothing besides. */
    @NonNull
    AssistantJob does(int index, @NonNull String said, @NonNull Kind kind, @NonNull Risk risk) {
        List<Step> next = new ArrayList<>(steps);
        Step step = next.get(index);
        next.set(index, new Step(said, step.state, step.exitCode, step.output, step.workspace, step.pane, step.usersOwn, step.yes,
            kind, risk, step.at, step.shown, step.startedMs, step.tookMs, step.chat, step.plus, step.minus, step.earlier, step.path, step.whole));
        return new AssistantJob(next);
    }

    /** Step {@code index} is about chat {@code chat}. */
    @NonNull
    AssistantJob about(int index, long chat) {
        List<Step> next = new ArrayList<>(steps);
        Step step = next.get(index);
        next.set(index, new Step(step.command, step.state, step.exitCode, step.output, step.workspace, step.pane, step.usersOwn, step.yes,
            step.kind, step.risk, step.at, step.shown, step.startedMs, step.tookMs, chat, step.plus, step.minus, step.earlier, step.path, step.whole));
        return new AssistantJob(next);
    }

    /** What the file step {@code index} changed was before. */
    @NonNull
    AssistantJob earlier(int index, @NonNull Earlier earlier) {
        List<Step> next = new ArrayList<>(steps);
        Step step = next.get(index);
        next.set(index, new Step(step.command, step.state, step.exitCode, step.output, step.workspace, step.pane, step.usersOwn, step.yes,
            step.kind, step.risk, step.at, step.shown, step.startedMs, step.tookMs, step.chat, step.plus, step.minus, earlier, step.path, step.whole));
        return new AssistantJob(next);
    }

    /** The most kept of one change, and of all of an answer's: they are stored with it. */
    static final int WHOLE_CHARS = 8000, WHOLES_CHARS = 160_000;

    @VisibleForTesting
    @NonNull
    AssistantJob lastCounts(int plus, int minus) {
        return lastCounts(plus, minus, null);
    }

    /** The newest step gives a file {@code plus} lines and takes {@code minus} from it: {@code whole}, as far as there is room for that. */
    @NonNull
    AssistantJob lastCounts(int plus, int minus, @Nullable String whole) {
        int kept = whole == null ? 0 : whole.length();
        for (Step each : steps) if (each.whole != null) kept += each.whole.length();
        if (kept > WHOLES_CHARS) whole = null;
        List<Step> next = new ArrayList<>(steps);
        int index = next.size() - 1;
        Step step = next.get(index);
        next.set(index, new Step(step.command, step.state, step.exitCode, step.output, step.workspace, step.pane, step.usersOwn, step.yes,
            step.kind, step.risk, step.at, step.shown, step.startedMs, step.tookMs, step.chat, plus, minus, step.earlier, step.path, whole));
        return new AssistantJob(next);
    }

    /** The newest step makes or changes the file {@code path}. */
    @NonNull
    AssistantJob lastIn(@NonNull String path) {
        return in(steps.size() - 1, path);
    }

    /** Step {@code index} is about the file {@code path}: it makes or changes it, or took it as a picture. */
    @NonNull
    AssistantJob in(int index, @NonNull String path) {
        List<Step> next = new ArrayList<>(steps);
        Step step = next.get(index);
        next.set(index, new Step(step.command, step.state, step.exitCode, step.output, step.workspace, step.pane, step.usersOwn, step.yes,
            step.kind, step.risk, step.at, step.shown, step.startedMs, step.tookMs, step.chat, step.plus, step.minus, step.earlier, path, step.whole));
        return new AssistantJob(next);
    }

    /** A file its steps made or changed: how many lines that gave it and took from it, all of them, and the way back. */
    static final class Change {
        @NonNull final String path;
        final int plus, minus;
        /** Lines that begin with "+ ", "- " or "  ", and what numbers them ({@code LineDiff#numbered}). */
        @NonNull final String diff;
        /** The steps that can put back what the file was before them, in the order they were taken; and those that did. */
        @NonNull final List<Integer> stands, isBack;

        private Change(@NonNull String path, int plus, int minus, @NonNull String diff, @NonNull List<Integer> stands, @NonNull List<Integer> isBack) {
            this.path = path;
            this.plus = plus;
            this.minus = minus;
            this.diff = diff;
            this.stands = stands;
            this.isBack = isBack;
        }

        /** The file is what it was before the answer. */
        boolean isUndone() {
            return stands.isEmpty() && !isBack.isEmpty();
        }

        /** The steps to turn round, in that order, for the file to go back, or to what the answer made of it once it {@link #isUndone()}. */
        @NonNull
        List<Integer> turns() {
            if (isUndone()) return isBack;
            List<Integer> turns = new ArrayList<>(stands);
            Collections.reverse(turns);
            return turns;
        }

        @NonNull
        private Change and(@NonNull Step step, int index) {
            List<Integer> still = new ArrayList<>(stands), turned = new ArrayList<>(isBack);
            if (step.earlier != null) (step.earlier.isBack ? turned : still).add(index);
            // After "@" alone come lines without a number.
            String more = step.whole != null ? step.whole : diff.startsWith("@") && !step.change().isEmpty() ? "@\n" + step.change() : step.change();
            return new Change(path, plus + Math.max(0, step.plus), minus + Math.max(0, step.minus),
                diff.isEmpty() || more.isEmpty() ? diff + more : diff + "\n" + more, still, turned);
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Change)) return false;
            Change c = (Change) o;
            return path.equals(c.path) && plus == c.plus && minus == c.minus && isBack.equals(c.isBack) && stands.equals(c.stands) && diff.equals(c.diff);
        }

        @Override
        public int hashCode() {
            return path.hashCode();
        }
    }

    /** The files its steps made or changed, each once, in the order they were first touched. */
    @NonNull
    List<Change> changes() {
        java.util.Map<String, Change> changes = new java.util.LinkedHashMap<>();
        for (int i = 0; i < steps.size(); i++) {
            Step step = steps.get(i);
            if (step.path == null || step.kind == Kind.SIGHT || step.state != State.DONE || step.failed()) continue;
            Change so = changes.get(step.path);
            changes.put(step.path, (so != null ? so : new Change(step.path, 0, 0, "", Collections.emptyList(), Collections.emptyList())).and(step, i));
        }
        return new ArrayList<>(changes.values());
    }

    /** The job as an ended answer leaves it: nothing still asks or runs. */
    @NonNull
    AssistantJob ended() {
        AssistantJob job = this;
        for (int i = 0; i < steps.size(); i++) {
            Step step = steps.get(i);
            if (step.state != State.ASKING && step.state != State.RUNNING) continue;
            job = job.became(i, step.state == State.ASKING ? State.REFUSED : State.STOPPED, null, step.output);
        }
        return job;
    }

    @Nullable
    String toJson() {
        if (steps.isEmpty()) return null;
        try {
            JSONArray out = new JSONArray();
            for (Step step : steps) {
                JSONObject each = new JSONObject().put("command", step.command)
                    .put("state", step.state.name()).put("output", step.output);
                if (step.exitCode != null) each.put("exit", step.exitCode.intValue());
                if (step.workspace != null) each.put("workspace", step.workspace).put("pane", step.pane);
                if (step.kind != Kind.COMMAND) each.put("kind", step.kind.name());
                if (step.risk != null) each.put("risk", step.risk.name());
                if (step.at >= 0) each.put("at", step.at);
                if (step.chat > 0L) each.put("chat", step.chat);
                if (step.tookMs >= 0L) each.put("ms", step.tookMs);
                if (step.earlier != null) each.put("earlier", step.earlier.toJson());
                if (step.path != null) each.put("path", step.path);
                if (step.plus >= 0) each.put("plus", step.plus).put("minus", step.minus);
                if (step.whole != null) each.put("whole", step.whole);
                out.put(each);
            }
            return new JSONObject().put("steps", out).toString();
        } catch (JSONException e) {
            return null;
        }
    }

    /** The job of a stored answer; {@link #NONE} for none or one that cannot be read. */
    @NonNull
    public static AssistantJob fromJson(@Nullable String json) {
        if (json == null || json.isEmpty()) return NONE;
        try {
            JSONArray stored = new JSONObject(json).getJSONArray("steps");
            List<Step> steps = new ArrayList<>();
            for (int i = 0; i < stored.length(); i++) {
                JSONObject each = stored.getJSONObject(i);
                steps.add(new Step(each.getString("command"), State.valueOf(each.getString("state")),
                    each.has("exit") ? each.getInt("exit") : null, each.optString("output", ""),
                    each.has("workspace") ? each.getString("workspace") : null, each.optInt("pane", 0), false, Yes.EITHER,
                    each.has("kind") ? Kind.valueOf(each.getString("kind")) : Kind.COMMAND,
                    each.has("risk") ? Risk.valueOf(each.getString("risk")) : null, each.optInt("at", -1),
                    false, -1L, each.optLong("ms", -1L), each.optLong("chat", 0L), each.optInt("plus", -1), each.optInt("minus", -1), Earlier.fromJson(each.optJSONObject("earlier")),
                    each.has("path") ? each.getString("path") : null,
                    each.has("whole") ? each.getString("whole") : null));
            }
            return new AssistantJob(steps);
        } catch (JSONException | IllegalArgumentException e) {
            return NONE;
        }
    }
}
