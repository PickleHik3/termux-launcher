package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.AssistantCommandEnd.Look;
import com.termux.app.assistant.AssistantTerminal.Result;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.tools.BashRisk;
import com.termux.app.terminal.ShellForeground;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * One terminal's shell as something that takes commands: it is waited for until it stands at its prompt, is
 * typed one command at a time, and says what that printed and how it went. What a prompt looks like, who is in
 * front of it, and that a line never ran is known here alone. Whose terminal it is, and what they call it, is
 * {@link AssistantShells}' to know.
 *
 * <p>What it knows is the main thread's. A call marked so is made there; every other one waits, off it.
 */
final class CommandShell {

    /** What runs in a terminal, as the system tells it. Main thread. */
    interface Foreground {
        /** The process group in front in the shell's terminal, its own pid for the shell; null when that cannot be read. */
        @Nullable Integer inFront(@NonNull TerminalSession shell);
        /** The name of the shell at its prompt that process {@code pid} is; null for a program, and while its start-up file runs one. */
        @Nullable String shellAt(int pid);
    }

    /** Whoever has something run. Any thread. */
    interface Caller {
        boolean cancelled();
        /** The user is being asked something by what runs: the time they take to answer is none of the command's. */
        boolean asksUser();
        /** What the call was let do. */
        @NonNull Risk let();
        /** Its command was typed. */
        void typed();
    }

    static final long LOOK_MS = 100L;
    /** What a program gets to answer typed keys before the screen is read. */
    private static final long KEYS_MS = 700L;
    /** How long a shell gets to give a new prompt after ctrl+c. */
    private static final long PROMPT_MS = 1_500L;
    /** How long a command waits for one that is about to end. */
    private static final long TURN_MS = 1_000L;
    /** A shell that never shows its first line is ready once it sat at its prompt this long. */
    private static final long SETTLED_MS = 1_200L;
    /** One that shows it but never runs it, not knowing the words, is ready once it stood at a prompt this long. */
    private static final long UNREAD_MS = 6_000L;
    /** Of what a shell says when it refuses a line. */
    private static final int REFUSAL_LINES = 8;
    /** Of what a command printed, the most that is read back. */
    static final int PRINTED_ROWS = 2_000;
    /** What is told of each pane of a new Workspace, so that all of them fit an answer. */
    private static final int PANE_CHARS_MOST = 1_200;

    /**
     * The first line of a shell the user has, for a pane of a Workspace: loads the app's prompt marks,
     * which tell where a command ends and how, stops the shell from reading "!" as a word from its
     * history, which the card could not show, and wipes the welcome and this line. Their shells load
     * the marks only when their rc file asks for them; a chat's own bash is given the file as it starts.
     * Leading space: shells set to leave such lines out of their history do.
     *
     * <p>What it does is in the file: the line itself is typed, so it holds nothing a plugin of the
     * user's answers. One that closes brackets and quotes (autopair) once left it unfinished, and the
     * command after it became a part of it.
     */
    static final String FIRST_LINE = " . ~/.termux/shell-integration/assistant.sh\r";
    /** On the screen from the moment it is typed until it has run. */
    private static final String FIRST_LINE_WORDS = ". ~/.termux/shell-";

    static final String NOT_READY = "The terminal cannot be opened right now. Nothing ran.";
    static final String STARTING = "The terminal is still starting. Nothing ran. Try again.";
    static final String BUSY = "A program is still running in the terminal. Nothing ran. Use terminal_read to look, or "
        + "terminal_type with ctrl+c to stop it.";
    static final String AT_PROMPT = "No program runs in this terminal: it is at its prompt. Nothing was typed. Use terminal_run.";
    static final String STOPPED = "Stopped by the user.";
    static final String REFUSED = "The shell refused the command line: it is not in its syntax. Nothing ran, and the line was dropped.";
    static final String UNFINISHED = "The command line was not finished: a quote, a bracket or a heredoc is still open. "
        + "Nothing ran, and the line was dropped. Send the whole command again.";

    @NonNull final TerminalSession session;
    private final Foreground foreground;
    private final MainCalls main;
    /** The bash that was set up as it started; false for a shell the user has, which gets {@link #FIRST_LINE}. */
    private final boolean own;
    /** What is started in it is there to stay, like what a Workspace was set up with: a later Stop leaves it. */
    private final boolean stays;
    /** A terminal of the user's: anything may run in it, and stand on its line. */
    private final boolean users;
    /** The user works in it as well: a prompt may be another by now, and what runs may be theirs. */
    private boolean usersToo;
    /** The user shared it and took it back: it is as good as closed. */
    private boolean takenBack;
    /** It has run its first line, or what it was set up with. */
    private boolean ready;
    /**
     * The process group that is the shell: the one in front at the newest marked prompt that stood
     * still, so also a shell the first one opened ("fish" in a start-up file). Only {@link #lookNow} sets it.
     */
    private int front;
    /** The prompts counted when {@link #front} was taken. */
    private int frontPrompts;
    /** What the last look found, and since when it stands. */
    @NonNull private String stands = "";
    private long standsSince;
    /** {@link Look#line} at a prompt with nothing typed after it. */
    @Nullable private String atPrompt;
    /** The shell before the caller's last command, until that has ended; null for none. */
    @Nullable private Look going;
    private boolean interrupted;
    /** The prompts counted when a shell without marks took this one's place ("exec bash"); -1 for never. */
    private int unmarkedSince = -1;
    /** The last command typed at it, the shell before it, and when. */
    @Nullable private String command;
    @Nullable private Look began;
    private long beganMs;
    /** A command is being run in it: another one waits its turn, or is told so. */
    private final AtomicBoolean taken = new AtomicBoolean();
    /** A shell of adb's or root's was opened in it, and not left. */
    private volatile boolean reaching;
    /** What the call that ran its last command was let do. */
    @NonNull private Risk let = Risk.READ;

    private CommandShell(@NonNull TerminalSession session, @NonNull Foreground foreground, @NonNull MainCalls main,
                         boolean own, boolean stays, boolean users) {
        this.session = session;
        this.foreground = foreground;
        this.main = main;
        this.own = own;
        this.stays = stays;
        this.users = usersToo = ready = users;
        front = session.getPid();
    }

    /** One just started, that has yet to come to its prompt ({@link #begin}, {@link #waitReady}). */
    @NonNull
    static CommandShell started(@NonNull TerminalSession session, @NonNull Foreground foreground, @NonNull MainCalls main,
                                boolean own, boolean stays) {
        return new CommandShell(session, foreground, main, own, stays, false);
    }

    /** A terminal the user has, as it stands. */
    @NonNull
    static CommandShell ofUser(@NonNull TerminalSession session, @NonNull Foreground foreground, @NonNull MainCalls main) {
        return new CommandShell(session, foreground, main, false, true, true);
    }

    // ------------------------------------------------------------------- whose it is

    /** From now on the user works in it as well. Main thread. */
    void giveToUser() {
        usersToo = true;
    }

    /** Main thread. */
    boolean isUsersToo() {
        return usersToo;
    }

    /** The user no longer lets it be read: every call that waits comes back. Main thread. */
    void takeBack() {
        takenBack = true;
    }

    // ------------------------------------------------------------------- its start

    /** Types the line that sets it up, where it was not as it started. Main thread. */
    void begin() {
        if (!own) session.write(FIRST_LINE);
    }

    /** Waits until it has been set up and stands at its prompt; false when it does not by {@code until}. */
    boolean waitReady(long until, @NonNull BooleanSupplier cancelled) {
        boolean seen = false, stood = false;
        long idleSince = -1L;
        while (!ready) {
            if (cancelled.getAsBoolean()) return false;
            Look is = look();
            if (is == null || !is.alive) return false;
            boolean typed = Boolean.TRUE.equals(main.call(() ->
                AssistantShellText.tail(session.getEmulator(), AssistantShellText.ROWS_MOST).contains(FIRST_LINE_WORDS)));
            seen |= typed;
            // The start-up file may have cleared the screen itself, and work on.
            if (is.busy() || stood && !typed) idleSince = -1L;
            else if (idleSince < 0L) idleSince = MainCalls.now();
            stood = typed;
            // Its end is told by its words being gone: marks also come from the user's own rc file. While
            // they stand, that file still runs, and looks like a shell at its prompt but for the cursor. It
            // is never interrupted: ctrl+c would end the user's file half way, and what is typed waits for it.
            long enough = own ? is.midLine ? is.marks && is.prompts > 0 ? 0L : SETTLED_MS : UNREAD_MS
                : !seen ? SETTLED_MS : !typed ? is.midLine ? LOOK_MS : UNREAD_MS
                : is.midLine ? UNREAD_MS : Long.MAX_VALUE;
            if (idleSince >= 0L && MainCalls.now() - idleSince >= enough) {
                settle();
                ready = true;
            } else if (MainCalls.now() >= until || !MainCalls.sleep(LOOK_MS)) {
                return false;
            }
        }
        return true;
    }

    /** What to say of one that did not come to its prompt in time. */
    @NonNull
    String whyNotReady() {
        Look is = look();
        return is == null ? NOT_READY : is.busy() ? BUSY : STARTING;
    }

    // ------------------------------------------------------------------- commands

    /**
     * Types {@code line} and waits until it has ended, seems to wait for input or goes on without a word,
     * {@code timeoutMs} has passed or it was cancelled. {@code patient}: see {@link AssistantCommandEnd}.
     * {@code then} is done while the terminal is still this command's.
     */
    @NonNull
    <T> T run(@NonNull String line, long timeoutMs, boolean patient, @NonNull Caller caller, @NonNull Function<Result, T> then) {
        if (!take(caller)) return then.apply(Result.problem(caller.cancelled() ? STOPPED : BUSY));
        try {
            return then.apply(run(line, timeoutMs, patient, caller));
        } finally {
            taken.set(false);
        }
    }

    /** One command at a time: false when another one is still being waited for after a moment. */
    private boolean take(@NonNull Caller caller) {
        long until = MainCalls.now() + TURN_MS;
        while (!taken.compareAndSet(false, true)) {
            if (caller.cancelled() || MainCalls.now() >= until || !MainCalls.sleep(LOOK_MS)) return false;
        }
        return true;
    }

    @NonNull
    private Result run(@NonNull String line, long timeoutMs, boolean patient, @NonNull Caller caller) {
        Look stood = lookTwice();
        if (stood == null || !stood.alive) return Result.problem(NOT_READY);
        if (stood.busy()) return Result.problem(BUSY);
        // Something may stand on the line, and the command would be added to it.
        Look before = stood.line.equals(atPrompt) ? stood : freshPrompt(stood);
        if (before == null) return Result.problem(NOT_READY);
        boolean reached = reaching;
        Integer in = main.call(() -> foreground.inFront(session));
        Boolean typed = main.call(() -> {
            if (caller.cancelled() || takenBack) return false;
            enter(line, before, caller.let());
            return true;
        });
        if (!Boolean.TRUE.equals(typed)) return Result.problem(caller.cancelled() ? STOPPED : NOT_READY);
        caller.typed();
        AssistantCommandEnd end = new AssistantCommandEnd(before, MainCalls.now(), patient);
        OwnTime time = new OwnTime(MainCalls.now());
        long until = MainCalls.now() + timeoutMs;
        while (true) {
            boolean slept = MainCalls.sleep(LOOK_MS);
            Look is = look();
            if (is == null || !is.alive) return closing(PRINTED_ROWS);
            long at = time.at(MainCalls.now(), caller.asksUser());
            switch (end.at(is, at)) {
                case ENDED:
                    // "su" that was refused leaves no shell of root's behind.
                    if (!reached && in != null && in.equals(main.call(() -> foreground.inFront(session)))) reaching = false;
                    if (is.refused(before, line)) {
                        dropLine(is);
                        String said = main.call(() -> AssistantShellText.tail(session.getEmulator(), REFUSAL_LINES));
                        return Result.problem(said == null || said.isEmpty() ? REFUSED : REFUSED + " It shows:\n" + said);
                    }
                    if (is.marks && is.prompts == before.prompts) unmarked(is.prompts);
                    settle();
                    return output(line, before, false);
                case UNFINISHED:
                    dropLine(is);
                    return Result.problem(UNFINISHED);
                case RUNNING:
                    return leftRunning(line, before, caller);
                default:
                    if (!slept || caller.cancelled() || at >= until) return leftRunning(line, before, caller);
            }
        }
    }

    /** Runs {@code line} at the prompt {@code from}, for a call that was let do {@code allowed}. Main thread. */
    private void enter(@NonNull String line, @NonNull Look from, @NonNull Risk allowed) {
        noteReach(line);
        let = allowed;
        begins(line, from);
        // A command of several lines goes in as one paste, so the shell runs it as one.
        session.getEmulator().paste(line);
        session.write("\r");
    }

    /** {@code line} is the command that runs from the prompt {@code from} on. */
    private void begins(@NonNull String line, @NonNull Look from) {
        going(from);
        command = line.trim();
        began = from;
        beganMs = MainCalls.now();
    }

    private void going(@NonNull Look from) {
        going = from;
        interrupted = false;
    }

    /** {@code line} was typed in it, with Enter. */
    private void noteReach(@NonNull String line) {
        if (BashRisk.opensReaching(line)) reaching = true;
        else if (line.trim().matches("(?i)exit|logout")) reaching = false;
    }

    @NonNull
    private Result leftRunning(@NonNull String line, @NonNull Look before, @NonNull Caller caller) {
        Result result = output(line, before, true);
        letRun(caller);
        return result;
    }

    private void letRun(@NonNull Caller caller) {
        if (stays && !caller.cancelled()) ended();
    }

    /** Types {@code keys} at the program in front, waits a moment, and reads the screen. */
    @NonNull
    Result type(@NonNull String keys, @NonNull Caller caller) {
        if (users) {
            Look is = look();
            // At their prompt it would join what they left on the line, and "enter" would run that.
            if (is != null && !is.busy()) {
                return keys.length() > 1 && keys.endsWith("\r")
                    ? run(keys.substring(0, keys.length() - 1), AssistantTerminalTools.COMMAND_WAIT_MS, false, caller, result -> result)
                    : Result.problem(AT_PROMPT);
            }
        }
        AssistantShellText.Place from = main.call(() -> {
            if (takenBack) return null;
            AssistantShellText.Place at = AssistantShellText.cursor(session.getEmulator());
            Look is = lookNow();
            if (!is.busy()) {
                if (users) return null;
                // At the prompt it may start a program, which is the caller's as well.
                going(is);
                if (keys.length() > 1 && keys.endsWith("\r")) begins(keys, is);
                let = Risk.READ;
            }
            Risk now = caller.let();
            if (now.compareTo(let) > 0) let = now;
            if (keys.endsWith("\r")) noteReach(keys);
            else if (keys.equals("\004")) reaching = false;
            session.write(keys);
            return at;
        });
        if (from == null) return users && !takenBack ? Result.problem(AT_PROMPT) : Result.closed();
        long until = MainCalls.now() + KEYS_MS;
        Look is = null;
        // Looked at all the while: a prompt that came meanwhile is known to stand then.
        while ((MainCalls.now() < until || caller.asksUser()) && !caller.cancelled() && MainCalls.sleep(LOOK_MS)) is = look();
        if (keys.equals("\u0003") && is != null && is.marks && is.running && Boolean.TRUE.equals(is.idle)) {
            // A shell that marks its prompts gives one after ctrl+c: this is another, started in its place.
            unmarked(is.prompts);
        }
        Result found = screen(emulator -> AssistantShellText.since(emulator, from, AssistantTerminalTools.READ_LINES));
        letRun(caller);
        return found;
    }

    /** The last {@code lines} lines, once what runs in it has ended, asks something, or {@code waitMs} has passed. */
    @NonNull
    Result read(int lines, long waitMs, @NonNull Caller caller) {
        Look is = look();
        if (is == null) return Result.problem(AssistantShells.NONE_OPEN);
        long until = MainCalls.now() + waitMs, stoodSince = MainCalls.now();
        String place = is.place;
        while (is != null && is.alive && is.busy() && !caller.cancelled()
            && (caller.asksUser() || MainCalls.now() < until && !(is.midLine && MainCalls.now() - stoodSince >= AssistantCommandEnd.ASKS_MS))
            && MainCalls.sleep(LOOK_MS)) {
            is = look();
            if (is == null || is.place.equals(place)) continue;
            place = is.place;
            stoodSince = MainCalls.now();
        }
        return screen(emulator -> AssistantShellText.tail(emulator, lines));
    }

    /** What {@code text} finds on its screen, and whether something still runs. */
    @NonNull
    private Result screen(@NonNull Function<TerminalEmulator, String> text) {
        Look is = look();
        if (is == null || !is.alive) return closing(PRINTED_ROWS);
        Look last = going;
        if (last != null && !is.busy() && (!is.marks || is.endedSince(last))) ended();
        String found = main.call(() -> text.apply(session.getEmulator()));
        return new Result(found == null ? "" : found, null, is.busy());
    }

    /** What {@link #await} came back for. */
    enum Came { ENDED, ASKS, SAID, TIME, GONE }

    /**
     * Waits until what runs in it has ended, has a question, or printed {@code text} (null for none), or {@code waitMs};
     * {@link Came#GONE} once it is no longer {@code there}, which is asked on the main thread.
     */
    @NonNull
    Came await(@Nullable String text, long waitMs, @NonNull Caller caller, @NonNull BooleanSupplier there) {
        OwnTime time = new OwnTime(MainCalls.now());
        long until = MainCalls.now() + waitMs, askedAt = 0L;
        AssistantTextWatch watch = text == null ? null : new AssistantTextWatch(text);
        while (true) {
            long answered = askedAt;
            Came came = main.call(() -> {
                if (!there.getAsBoolean()) return Came.GONE;
                Look is = lookNow();
                TerminalEmulator emulator = session.getEmulator();
                if (watch != null && emulator != null && watch.finds(emulator, !is.busy(), () -> printed(is), MainCalls.now())) return Came.SAID;
                if (!is.busy()) return Came.ENDED;
                return asksSince(is, answered) ? Came.ASKS : Came.TIME;
            });
            boolean asks = caller.asksUser();
            if (came != null && came != Came.TIME && !(asks && came == Came.ASKS)) return came;
            if (time.at(MainCalls.now(), asks) >= until || caller.cancelled() || !MainCalls.sleep(LOOK_MS)) return Came.TIME;
            if (asks) askedAt = MainCalls.now();
        }
    }

    /** Ctrl+C for the caller's own command, once; nothing when that has ended. Main thread. */
    void interrupt() {
        // Only the caller's own command, and once: at the prompt it would hit what the user types there.
        if (going == null || interrupted) return;
        Look is = lookNow();
        // In a Workspace, what runs after it is the user's.
        if (!is.busy() || usersToo && is.endedSince(going)) return;
        interrupted = true;
        session.write("\u0003");
    }

    /** A command that is started while others are, and looked after by whoever started them all. */
    final class Line {
        private final String line;
        @Nullable private Look before;
        /** Null before it is typed, and once it is known how it went. */
        @Nullable private AssistantCommandEnd end;
        /** Why it did not run. */
        @Nullable private String lost;

        private Line(@NonNull String line) {
            this.line = line;
        }

        /** Types it, unless the terminal has closed. */
        void start(@NonNull BooleanSupplier cancelled) {
            Look stood = CommandShell.this.look();
            if (stood == null || !stood.alive) return;
            before = stood;
            end = new AssistantCommandEnd(stood, MainCalls.now());
            main.call(() -> {
                if (cancelled.getAsBoolean()) return false;
                enter(line, stood, Risk.READ);
                return true;
            });
        }

        /** Sees how it goes, and takes a line that did not run off the prompt. */
        void look() {
            Look is = end == null ? null : CommandShell.this.look();
            if (is == null || !is.alive) return;
            AssistantCommandEnd.Verdict verdict = end.at(is, MainCalls.now());
            if (verdict == AssistantCommandEnd.Verdict.UNFINISHED) lost = UNFINISHED;
            else if (verdict != AssistantCommandEnd.Verdict.ENDED) return;
            else if (is.refused(before, line)) lost = REFUSED;
            end = null;
            if (lost != null) dropLine(is);
        }

        /** The terminal's room, the command, how it went and what stands there. Main thread. */
        @NonNull
        String told(boolean stopped) {
            TerminalEmulator emulator = session.getEmulator();
            if (!session.isRunning() || emulator == null) return ": " + line + "\nIt was closed.";
            Look is = lookNow();
            boolean over = going != null && !is.busy() && (!is.marks || is.endedSince(going));
            int exit = emulator.getLastCommandExitCode();
            // What still runs is what the Workspace is for: the end of the answer does not end it, a Stop meanwhile does.
            if (over || !stopped) going = null;
            String shows = AssistantShellText.tail(emulator, emulator.mRows);
            return " (" + emulator.mColumns + " columns, " + emulator.mRows + " rows): " + line
                + "\n" + (lost != null ? lost : !over ? "Running." : exit == TerminalEmulator.COMMAND_EXIT_CODE_UNKNOWN ? "Ended." : "Ended with exit code " + exit + ".")
                + " It shows:\n" + shows.substring(Math.max(0, shows.length() - PANE_CHARS_MOST));
        }
    }

    @NonNull
    Line line(@NonNull String line) {
        return new Line(line);
    }

    /**
     * The time as a command has it: what the user takes to answer a question of its launcherctl is none of it. Each
     * look counts from the one before, so nothing between two of them adds up while a question stands for minutes.
     */
    static final class OwnTime {
        private long asked, last;

        OwnTime(long nowMs) {
            last = nowMs;
        }

        long at(long nowMs, boolean asks) {
            if (asks) asked += nowMs - last;
            last = nowMs;
            return nowMs - asked;
        }
    }

    // ------------------------------------------------------------------- how it stands

    /** One of the terminals somebody works in, as it stood when looked at; whose it is, {@link AssistantShells} adds. */
    static final class Seen {
        @NonNull String name = "";
        /** The last command run in it; null for none. */
        @Nullable String command;
        /** That command goes on; it has a question when {@link #asks}. */
        boolean running, asks;
        /** Its exit code once it ended; null when the shell did not say. */
        @Nullable Integer exit;
        /** How long that command has run, or took; and how long ago it ended. ms. */
        long ranMs, agoMs;
        /** The last line on it. */
        @NonNull String says = "";
        /** The folder its shell is in; null when that cannot be read. */
        @Nullable String cwd;
        /** A shell of adb's or root's is open in it. */
        boolean reaches;
        /** A terminal of the user's, which they share. */
        boolean shared;
        /** It stands in a Workspace. */
        boolean placed;
    }

    /** Main thread. */
    @NonNull
    Seen seen() {
        Seen seen = new Seen();
        Look is = lookNow();
        TerminalEmulator emulator = session.getEmulator();
        seen.reaches = reaching;
        seen.cwd = session.getCwd();
        seen.command = command;
        seen.running = is.busy();
        seen.asks = is.busy() && asksSince(is, 0L);
        if (emulator == null) return seen;
        seen.says = AssistantShellText.lastSaid(emulator);
        if (began == null) return seen;
        boolean over = !is.busy() && (!is.marks || is.endedSince(began));
        long ended = emulator.getCommandFinishedMs();
        if (over && ended >= beganMs) {
            seen.ranMs = ended - beganMs;
            seen.agoMs = MainCalls.now() - ended;
        } else {
            seen.ranMs = MainCalls.now() - beganMs;
        }
        int exit = emulator.getLastCommandExitCode();
        if (over && is.marks && exit != TerminalEmulator.COMMAND_EXIT_CODE_UNKNOWN) seen.exit = exit;
        return seen;
    }

    /** A question has stood on it for a while, counted from {@code answered} at the earliest. */
    private boolean asksSince(@NonNull Look is, long answered) {
        return AssistantCommandEnd.asks(is) && MainCalls.now() - Math.max(standsSince, answered) >= AssistantCommandEnd.ASKS_MS;
    }

    /** What is at work in it: nothing, the last command of a caller's, or something else, as the user may start. */
    enum Works { NOTHING, COMMAND, OTHER }

    /** Main thread. */
    @NonNull
    Works works() {
        Look is = lookNow();
        return !is.busy() ? Works.NOTHING : began != null && !is.endedSince(began) ? Works.COMMAND : Works.OTHER;
    }

    /** It sits at its prompt for certain, or has ended. Main thread. */
    boolean isUnused() {
        Look is = lookNow();
        return !is.alive || !is.busy() && is.idle != null;
    }

    /** Whether something lives on behind its prompt, as a server started with & does, also before another shell was opened in it. */
    boolean leftSomething() {
        int[] pids = main.call(() -> session.isRunning() ? new int[] {session.getPid(), front} : new int[2]);
        return pids == null || pids[0] > 0 && ShellForeground.hasChildren(pids[0], pids[1])
            || pids[1] > 0 && pids[1] != pids[0] && ShellForeground.hasChildren(pids[1], 0);
    }

    /** Whether a command was typed at it. Main thread. */
    boolean wasUsed() {
        return command != null;
    }

    /** A shell of adb's or root's is open in it. */
    boolean reaches() {
        return reaching;
    }

    /** What the call that ran its last command was let do. Main thread. */
    @NonNull
    Risk let() {
        return let;
    }

    /** What its last command printed, all of it that is kept; its last {@code lines} lines when it ran none. Main thread. */
    @NonNull
    String printed(int lines) {
        return command == null ? AssistantShellText.tail(session.getEmulator(), lines) : printed(lookNow());
    }

    @NonNull
    private String printed(@NonNull Look is) {
        TerminalEmulator emulator = session.getEmulator();
        if (emulator == null || command == null || began == null) return "";
        // A program that fills the screen (htop, vim) prints nothing to keep: what it shows is all there is.
        if (emulator.isAlternateBufferActive()) return AssistantShellText.tail(emulator, emulator.mRows);
        return AssistantShellText.output(emulator, command, !is.busy(), is.marks, began.words(), PRINTED_ROWS);
    }

    /**
     * What the last command of a shell that has ended printed, its last {@code rows} rows, and its exit code: the
     * shell's own where the command took it along, as "exit 4" does. Any thread.
     */
    @NonNull
    Result closing(int rows) {
        Result how = main.call(() -> {
            if (takenBack) return Result.takenBack();
            TerminalEmulator emulator = session.getEmulator();
            if (emulator == null || command == null || began == null || session.isRunning()) return Result.closed();
            // It closed later, at its prompt.
            boolean ended = lookNow().endedSince(began) && emulator.getLastCommandExitCode() != TerminalEmulator.COMMAND_EXIT_CODE_UNKNOWN;
            int code = ended ? emulator.getLastCommandExitCode() : session.getExitStatus();
            String text = "";
            try {
                text = AssistantShellText.output(emulator, command, ended, began.marks, began.words(), rows);
            } catch (RuntimeException e) {
                // Its window has gone, and the text with it: the code is what counts.
                android.util.Log.w("AssistantShells", "No text left of a closed terminal: " + e);
            }
            // The terminal's own word on it, and bash's.
            if (!ended) text = text.replaceFirst("\\s*\\[Process completed[^\\]]*\\]\\s*$", "").replaceFirst("(^|\\n)(exit|logout)\\s*$", "");
            return Result.closedWith(text, code < 0 ? 128 - code : code);
        });
        return how == null ? Result.closed() : how;
    }

    @NonNull
    private Result output(@NonNull String line, @NonNull Look before, boolean running) {
        Result result = main.call(() -> {
            TerminalEmulator emulator = session.getEmulator();
            if (emulator == null) return Result.closed();
            // It may have ended since it was looked at: a Stop interrupts it on its own.
            Look is = lookNow();
            boolean said = is.endedSince(before);
            boolean runs = running && !said;
            int exit = emulator.getLastCommandExitCode();
            return new Result(AssistantShellText.output(emulator, line, !runs, is.marks, before.words()),
                said && exit != TerminalEmulator.COMMAND_EXIT_CODE_UNKNOWN ? exit : null, runs);
        });
        return result == null ? Result.closed() : result;
    }

    // ------------------------------------------------------------------- its prompt

    /** Whether it stands at a prompt with nothing on its line, cleared where something was. Never where the user works too: that is theirs. */
    boolean standsEmpty() {
        Look is = lookTwice();
        if (is == null || !is.alive || is.busy() || usersToo) return false;
        return is.line.equals(atPrompt) || freshPrompt(is) != null;
    }

    /**
     * Drops what stands on the shell's line, however it is quoted, for a new prompt. What the shell
     * says there; null when no new prompt came.
     */
    @Nullable
    private Look freshPrompt(@NonNull Look at) {
        Boolean dropped = main.call(() -> {
            if (takenBack) return false;
            session.write("\u0003");
            return true;
        });
        if (Boolean.FALSE.equals(dropped)) return null;
        long until = MainCalls.now() + PROMPT_MS;
        while (MainCalls.now() < until && MainCalls.sleep(LOOK_MS)) {
            Look is = look();
            if (is == null || !is.alive) return null;
            if (is.busy()) continue;
            // Some shells draw the clean prompt again without a mark (fish).
            boolean clean = is.line.equals(atPrompt);
            // Without marks the echoed ctrl+c is no prompt yet.
            if (!clean && (is.marks ? is.prompts <= at.prompts
                : !is.midLine || is.place.equals(at.place) || is.line.endsWith("^C"))) continue;
            settle();
            return look();
        }
        if (!usersToo) return null;
        // Where the user works too, the clean prompt may be one nobody has seen: in another folder, say.
        settle();
        Look is = look();
        return is == null || !is.alive || is.busy() || !is.line.equals(atPrompt) ? null : is;
    }

    /** Takes a line that did not run off the prompt. */
    private void dropLine(@NonNull Look at) {
        freshPrompt(at);
        ended();
    }

    /** Waits until the prompt after an ended command is drawn, and keeps what it looks like. */
    void settle() {
        Look last = null;
        for (int i = 0; i < 5; i++) {
            Look is = look();
            if (is == null || is.busy()) return;
            if (last != null && is.midLine && is.place.equals(last.place)) {
                main.call(() -> {
                    atPrompt = is.line;
                    going = null;
                    return true;
                });
                return;
            }
            last = is;
            if (!MainCalls.sleep(LOOK_MS)) return;
        }
        ended();
    }

    private void unmarked(int prompts) {
        main.call(() -> unmarkedSince = prompts);
    }

    private void ended() {
        main.call(() -> going = null);
    }

    /** At a prompt nobody looked at yet, the first look cannot tell who stands there. */
    @Nullable
    private Look lookTwice() {
        Look is = look();
        for (int i = 0; i < 2 && is != null && is.busy() && MainCalls.sleep(LOOK_MS); i++) is = look();
        return is;
    }

    @Nullable
    private Look look() {
        return main.call(this::lookNow);
    }

    @NonNull
    private Look lookNow() {
        Look is = new Look();
        is.alive = session.isRunning() && !takenBack;
        Integer in = foreground.inFront(session);
        TerminalEmulator emulator = session.getEmulator();
        if (emulator == null) return is;
        is.marks = emulator.hasShellIntegration();
        is.running = emulator.isShellIntegrationCommandRunning();
        is.ended = emulator.getCommandsEnded();
        is.prompts = emulator.getPromptsBegun();
        if (is.prompts == unmarkedSince) is.marks = is.running = false;
        is.midLine = emulator.getCursorCol() > 0;
        is.line = emulator.getCursorCol() + " " + AssistantShellText.tail(emulator, 1);
        is.place = AssistantShellText.cursor(emulator).row + " " + is.line;
        String now = is.prompts + " " + is.running + " " + in + " " + is.place;
        if (!now.equals(stands)) {
            stands = now;
            standsSince = MainCalls.now();
        }
        // Not the moment the mark comes: what the shell runs before it draws its prompt is in front then,
        // or the next line typed ahead.
        if (in != null && is.marks && !is.running && is.prompts > frontPrompts && is.midLine
            && MainCalls.now() - standsSince >= AssistantCommandEnd.STILL_MS) {
            front = in;
            frontPrompts = is.prompts;
        }
        // The user may have started anything in theirs, before it was shared as well.
        is.idle = in == null ? null : users ? (Boolean) (foreground.shellAt(in) != null) : (Boolean) (in == front);
        return is;
    }
}
