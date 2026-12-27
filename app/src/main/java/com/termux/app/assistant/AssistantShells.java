package com.termux.app.assistant;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.HostedFloatSlot;
import com.termux.app.terminal.ShellForeground;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * The shells behind {@link AssistantTerminal}: one a chat, started by its first command and living
 * in the terminal service like any other. A new chat's shell takes the place of the others that sit
 * at their prompt, so chats leave no row of shells behind. The activity lends what it alone can do
 * ({@link Host}); a call waits a moment for one to be there. State is the main thread's.
 */
public final class AssistantShells implements AssistantTerminal, AssistantTerminalStage.Shells {

    /** What the shells need from the activity. All on the main thread. */
    public interface Host {
        /** Whether shells may be started: the service is bound and the start has settled. */
        boolean shellsReady();
        /** A new login shell with a size, so that it runs with nobody looking; null when none can start. */
        @Nullable TerminalSession createShell();
        void killShell(@NonNull TerminalSession shell);
        /** The process group in front in the shell's terminal, its own pid for the shell; null when that cannot be read. */
        @Nullable Integer inFront(@NonNull TerminalSession shell);
        /** Draws {@code shell} in {@code slot}, at the slot's size; false when a Workspace has it. */
        boolean showShell(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot);
        /** Takes it out of {@code slot}; it runs on. */
        void hideShell(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot);
        /** Makes it a pane of a Workspace, the user's from now on, and goes there. */
        boolean openInWorkspace(@NonNull TerminalSession shell);
    }

    private static final long LOOK_MS = 100L;
    /** How long a new shell gets for its start-up files, which may be slow, and the first line after them. */
    private static final long READY_MS = 20_000L;
    private static final long MAIN_MS = 5_000L;
    /** What a program gets to answer typed keys before the screen is read. */
    private static final long KEYS_MS = 700L;
    /** How long a shell gets to give a new prompt after ctrl+c. */
    private static final long PROMPT_MS = 1_500L;

    /**
     * The first line of a shell of its own: loads the app's prompt marks, which tell where a command
     * ends and how, stops the shell from reading "!" as a word from its history, which the card could
     * not show, and wipes the welcome and this line. The user's own shells load the marks only when
     * their rc file asks for them. Leading space: shells set to leave such lines out of their history do.
     */
    private static final String FIRST_LINE = " [ -n \"$BASH_VERSION\" ] && set +H && . ~/.termux/shell-integration/termux-launcher.bash; "
        + "[ -n \"$ZSH_VERSION\" ] && setopt no_bang_hist && . ~/.termux/shell-integration/termux-launcher.zsh; printf '\\033[H\\033[2J\\033[3J'\r";
    /** On the screen from the moment it is typed until it has run. */
    private static final String FIRST_LINE_WORDS = "[ -n \"$BASH_VERSION\" ]";
    /** A shell that never shows it is ready once it sat at its prompt this long. */
    private static final long SETTLED_MS = 1_200L;
    /** One that shows it but never runs it, not knowing the words, is ready once it stood at a prompt this long. */
    private static final long UNREAD_MS = 6_000L;

    static final String NOT_READY = "The terminal cannot be opened right now. Nothing ran.";
    static final String STARTING = "The terminal is still starting. Nothing ran. Try again.";
    static final String BUSY = "A program is still running in the terminal. Nothing ran. Use read_terminal to look, or "
        + "type_in_terminal with ctrl+c to stop it.";
    static final String NONE_OPEN = "Your terminal is not open. run_command opens it.";
    static final String UNFINISHED = "The command line was not finished: a quote, a bracket or a heredoc is still open. "
        + "Nothing ran, and the line was dropped. Send the whole command again.";

    private static final AssistantShells SHARED = new AssistantShells(new Handler(Looper.getMainLooper()));

    private final Handler main;
    private final Map<Long, Shell> shells = new HashMap<>();

    /** A chat's shell and what is known of it. */
    private static final class Shell {
        @NonNull final TerminalSession session;
        /** The user took it to a Workspace: the chat still types in it, but it is the user's to close. */
        boolean moved;
        /** It has run its first line. */
        boolean ready;
        /**
         * The process group that is the shell: the one in front at the newest marked prompt that stood
         * still, so also a shell the first one opened ("fish" in a start-up file). Only {@link #lookNow} sets it.
         */
        int front;
        /** The prompts counted when {@link #front} was taken. */
        int frontPrompts;
        /** What the last look found, and since when it stands. */
        @NonNull String stands = "";
        long standsSince;
        /** {@link AssistantCommandEnd.Look#line} at a prompt with nothing typed after it. */
        @Nullable String atPrompt;
        /** The shell before the chat's last command, until that has ended; null for none. */
        @Nullable AssistantCommandEnd.Look going;
        boolean interrupted;
        /** The prompts counted when a shell without marks took this one's place ("exec bash"); -1 for never. */
        int unmarkedSince = -1;

        Shell(@NonNull TerminalSession session) {
            this.session = session;
            front = session.getPid();
        }
    }

    private WeakReference<Host> hostRef = new WeakReference<>(null);
    @Nullable private Runnable opened;

    AssistantShells(@NonNull Handler main) {
        this.main = main;
    }

    @NonNull
    public static AssistantShells shared() {
        return SHARED;
    }

    /** The activity on screen now. */
    public void attach(@NonNull Host host) {
        hostRef = new WeakReference<>(host);
    }

    /** The activity goes; one that took its place already stays. */
    public void detach(@NonNull Host host) {
        if (hostRef.get() == host) hostRef = new WeakReference<>(null);
    }

    /** The shell of {@code chatId}, running, or null. Main thread. */
    @Override @Nullable
    public TerminalSession shellOf(long chatId) {
        Shell shell = running(chatId);
        return shell == null ? null : shell.session;
    }

    @Nullable
    private Shell running(long chatId) {
        Shell shell = shells.get(chatId);
        return shell != null && shell.session.isRunning() ? shell : null;
    }

    /** Whether {@code shell} is the Assistant's: such a shell is never adopted as a window. Main thread. */
    public boolean owns(@Nullable TerminalSession shell) {
        for (Shell each : shells.values()) if (each.session == shell) return !each.moved;
        return false;
    }

    /** The user took {@code shell} to a Workspace. Main thread. */
    public void onMovedOut(@NonNull TerminalSession shell) {
        for (Shell each : shells.values()) if (each.session == shell) each.moved = true;
    }

    @Override
    public boolean show(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot) {
        Host host = hostRef.get();
        return host != null && host.showShell(shell, slot);
    }

    @Override
    public void hide(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot) {
        Host host = hostRef.get();
        if (host != null) host.hideShell(shell, slot);
    }

    /** Takes the chat's shell to a Workspace. Main thread. */
    void openInWorkspace(@NonNull TerminalSession shell) {
        Host host = hostRef.get();
        if (host != null) host.openInWorkspace(shell);
    }

    @Override
    public void setOpened(@Nullable Runnable opened) {
        this.opened = opened;
    }

    @Override
    public void endChat(long chatId) {
        Shell shell = shells.remove(chatId);
        Host host = hostRef.get();
        if (shell != null && host != null && !shell.moved) host.killShell(shell.session);
    }

    @Override
    public void endAllChats() {
        for (long chatId : new ArrayList<>(shells.keySet())) endChat(chatId);
    }

    @NonNull
    @Override
    public Result run(long chatId, @NonNull String command, long timeoutMs, @NonNull BooleanSupplier cancelled) {
        Shell shell = open(chatId, cancelled);
        AssistantCommandEnd.Look before = shell == null ? null : look(shell);
        if (before == null) {
            Shell there = onMain(() -> running(chatId));
            AssistantCommandEnd.Look is = there == null || cancelled.getAsBoolean() ? null : look(there);
            return Result.problem(is == null ? NOT_READY : is.busy() ? BUSY : STARTING);
        }
        // At a prompt nobody looked at yet, the first look cannot tell who stands there.
        for (int i = 0; i < 2 && before != null && before.busy() && sleep(LOOK_MS); i++) before = look(shell);
        if (before == null) return Result.problem(NOT_READY);
        if (before.busy()) return Result.problem(BUSY);
        if (!before.line.equals(shell.atPrompt)) {
            // Something may stand on the line, and the command would be added to it.
            before = freshPrompt(shell, before);
            if (before == null) return Result.problem(NOT_READY);
        }
        AssistantCommandEnd.Look from = before;
        Boolean typed = onMain(() -> {
            if (cancelled.getAsBoolean()) return false;
            shell.going = from;
            shell.interrupted = false;
            // A command of several lines goes in as one paste, so the shell runs it as one.
            shell.session.getEmulator().paste(command);
            shell.session.write("\r");
            return true;
        });
        if (!Boolean.TRUE.equals(typed)) return Result.problem(cancelled.getAsBoolean() ? "Stopped by the user." : NOT_READY);
        AssistantCommandEnd end = new AssistantCommandEnd(before, now());
        long until = now() + timeoutMs;
        while (true) {
            boolean slept = sleep(LOOK_MS);
            AssistantCommandEnd.Look is = look(shell);
            if (is == null || !is.alive) return Result.closed();
            switch (end.at(is, now())) {
                case ENDED:
                    if (is.marks && is.prompts == before.prompts) unmarked(shell, is.prompts);
                    settle(shell);
                    return output(shell, command, before, false);
                case UNFINISHED:
                    freshPrompt(shell, is);
                    ended(shell);
                    return Result.problem(UNFINISHED);
                case RUNNING:
                    return output(shell, command, before, true);
                default:
                    if (!slept || cancelled.getAsBoolean() || now() >= until) return output(shell, command, before, true);
            }
        }
    }

    @NonNull
    @Override
    public Result type(long chatId, @NonNull String keys, @NonNull BooleanSupplier cancelled) {
        Shell shell = onMain(() -> running(chatId));
        if (shell == null) return Result.problem(NONE_OPEN);
        AssistantShellText.Place from = onMain(() -> {
            AssistantShellText.Place at = AssistantShellText.cursor(shell.session.getEmulator());
            AssistantCommandEnd.Look is = lookNow(shell);
            if (!is.busy()) {
                // At the prompt it may start a program, which is the chat's as well.
                shell.going = is;
                shell.interrupted = false;
            }
            shell.session.write(keys);
            return at;
        });
        if (from == null) return Result.closed();
        long until = now() + KEYS_MS;
        AssistantCommandEnd.Look is = null;
        // Looked at all the while: a prompt that came meanwhile is known to stand then.
        while (now() < until && !cancelled.getAsBoolean() && sleep(LOOK_MS)) is = look(shell);
        if (keys.equals("\u0003") && is != null && is.marks && is.running && Boolean.TRUE.equals(is.idle)) {
            // A shell that marks its prompts gives one after ctrl+c: this is another, started in its place.
            unmarked(shell, is.prompts);
        }
        return screen(shell, emulator -> AssistantShellText.since(emulator, from, AssistantTerminalTurn.READ_LINES));
    }

    @NonNull
    @Override
    public Result read(long chatId, int lines, long waitMs, @NonNull BooleanSupplier cancelled) {
        Shell shell = onMain(() -> running(chatId));
        AssistantCommandEnd.Look is = shell == null ? null : look(shell);
        if (is == null) return Result.problem(NONE_OPEN);
        long until = now() + waitMs, stoodSince = now();
        String place = is.place;
        while (is != null && is.alive && is.busy() && now() < until && !cancelled.getAsBoolean()
            && !(is.midLine && now() - stoodSince >= AssistantCommandEnd.ASKS_MS) && sleep(LOOK_MS)) {
            is = look(shell);
            if (is == null || is.place.equals(place)) continue;
            place = is.place;
            stoodSince = now();
        }
        return screen(shell, emulator -> AssistantShellText.tail(emulator, lines));
    }

    /** What {@code text} finds on the shell's screen, and whether something still runs. */
    @NonNull
    private Result screen(@NonNull Shell shell, @NonNull java.util.function.Function<TerminalEmulator, String> text) {
        AssistantCommandEnd.Look is = look(shell);
        if (is == null || !is.alive) return Result.closed();
        AssistantCommandEnd.Look going = shell.going;
        if (going != null && !is.busy() && (!is.marks || is.endedSince(going))) ended(shell);
        String found = onMain(() -> text.apply(shell.session.getEmulator()));
        return new Result(found == null ? "" : found, null, is.busy());
    }

    @Override
    public void interrupt(long chatId) {
        onMain(() -> {
            Shell shell = running(chatId);
            AssistantCommandEnd.Look going = shell == null ? null : shell.going;
            // Only the chat's own command, and once: at the prompt it would hit what the user types there.
            if (going == null || shell.interrupted) return false;
            AssistantCommandEnd.Look is = lookNow(shell);
            // In a Workspace, what runs after it is the user's.
            if (!is.busy() || shell.moved && is.endedSince(going)) return false;
            shell.interrupted = true;
            shell.session.write("\u0003");
            return true;
        });
    }

    /**
     * Drops what stands on the shell's line, however it is quoted, for a new prompt. What the shell
     * says there; null when no new prompt came.
     */
    @Nullable
    private AssistantCommandEnd.Look freshPrompt(@NonNull Shell shell, @NonNull AssistantCommandEnd.Look at) {
        onMain(() -> {
            shell.session.write("\u0003");
            return true;
        });
        long until = now() + PROMPT_MS;
        while (now() < until && sleep(LOOK_MS)) {
            AssistantCommandEnd.Look is = look(shell);
            if (is == null || !is.alive) return null;
            if (is.busy()) continue;
            // Some shells draw the clean prompt again without a mark (fish).
            boolean clean = is.line.equals(shell.atPrompt);
            // Without marks the echoed ctrl+c is no prompt yet.
            if (!clean && (is.marks ? is.prompts <= at.prompts
                : !is.midLine || is.place.equals(at.place) || is.line.endsWith("^C"))) continue;
            settle(shell);
            return look(shell);
        }
        return null;
    }

    /** Waits until the prompt after an ended command is drawn, and keeps what it looks like. */
    private void settle(@NonNull Shell shell) {
        AssistantCommandEnd.Look last = null;
        for (int i = 0; i < 5; i++) {
            AssistantCommandEnd.Look is = look(shell);
            if (is == null || is.busy()) return;
            if (last != null && is.midLine && is.place.equals(last.place)) {
                onMain(() -> {
                    shell.atPrompt = is.line;
                    shell.going = null;
                    return true;
                });
                return;
            }
            last = is;
            if (!sleep(LOOK_MS)) return;
        }
        ended(shell);
    }

    private void unmarked(@NonNull Shell shell, int prompts) {
        onMain(() -> {
            shell.unmarkedSince = prompts;
            return true;
        });
    }

    private void ended(@NonNull Shell shell) {
        onMain(() -> {
            shell.going = null;
            return true;
        });
    }

    /** The chat's shell at its prompt, started when it has none; null when none can be. */
    @Nullable
    private Shell open(long chatId, @NonNull BooleanSupplier cancelled) {
        Shell there = onMain(() -> running(chatId));
        if (there == null) endUnused(chatId);
        long until = now() + READY_MS;
        Shell shell = there;
        while (shell == null) {
            shell = onMain(() -> openNow(chatId));
            if (shell == null && (cancelled.getAsBoolean() || now() >= until || !sleep(LOOK_MS))) return null;
        }
        Shell opened = shell;
        boolean seen = false, stood = false;
        long idleSince = -1L;
        while (!opened.ready) {
            if (cancelled.getAsBoolean()) return null;
            AssistantCommandEnd.Look is = look(opened);
            if (is == null || !is.alive) return null;
            boolean typed = Boolean.TRUE.equals(onMain(() ->
                AssistantShellText.tail(opened.session.getEmulator(), AssistantShellText.ROWS_MOST).contains(FIRST_LINE_WORDS)));
            seen |= typed;
            // The start-up file may have cleared the screen itself, and work on.
            if (is.busy() || stood && !typed) idleSince = -1L;
            else if (idleSince < 0L) idleSince = now();
            stood = typed;
            // Its end is told by its words being gone: marks also come from the user's own rc file. While
            // they stand, that file still runs, and looks like a shell at its prompt but for the cursor.
            long enough = !seen ? SETTLED_MS : !typed ? is.midLine ? LOOK_MS : UNREAD_MS
                : is.midLine ? UNREAD_MS : Long.MAX_VALUE;
            if (idleSince >= 0L && now() - idleSince >= enough) {
                settle(opened);
                opened.ready = true;
            } else if (now() >= until || !sleep(LOOK_MS)) {
                return null;
            }
        }
        return opened;
    }

    /** Ends the shells of other chats that sit at their prompt with nothing behind them. */
    private void endUnused(long chatId) {
        List<Long> idle = onMain(() -> {
            List<Long> found = new ArrayList<>();
            for (Map.Entry<Long, Shell> each : shells.entrySet()) {
                if (each.getKey() == chatId) continue;
                AssistantCommandEnd.Look is = lookNow(each.getValue());
                if (!is.alive || !is.busy() && is.idle != null) found.add(each.getKey());
            }
            return found;
        });
        if (idle == null) return;
        for (long id : idle) {
            int[] pids = onMain(() -> running(id) == null ? new int[2] : new int[] {running(id).session.getPid(), running(id).front});
            // A server started with & lives on behind the prompt, also one started before another shell was opened.
            if (pids == null || pids[0] > 0 && ShellForeground.hasChildren(pids[0], pids[1])
                || pids[1] > 0 && pids[1] != pids[0] && ShellForeground.hasChildren(pids[1], 0)) continue;
            onMain(() -> {
                endChat(id);
                return true;
            });
        }
    }

    @Nullable
    private Shell openNow(long chatId) {
        Shell shell = running(chatId);
        if (shell != null) return shell;
        Host host = hostRef.get();
        if (host == null || !host.shellsReady()) return null;
        TerminalSession session = host.createShell();
        if (session == null) return null;
        // One that ended leaves the service too.
        endChat(chatId);
        shell = new Shell(session);
        shells.put(chatId, shell);
        session.write(FIRST_LINE);
        if (opened != null) opened.run();
        return shell;
    }

    @NonNull
    private Result output(@NonNull Shell shell, @NonNull String command, @NonNull AssistantCommandEnd.Look before, boolean running) {
        Result result = onMain(() -> {
            TerminalEmulator emulator = shell.session.getEmulator();
            if (emulator == null) return Result.closed();
            // It may have ended since it was looked at: a Stop interrupts it on its own.
            AssistantCommandEnd.Look is = lookNow(shell);
            boolean said = is.endedSince(before);
            boolean runs = running && !said;
            int exit = emulator.getLastCommandExitCode();
            return new Result(AssistantShellText.output(emulator, command, !runs, is.marks, before.words()),
                said && exit != TerminalEmulator.COMMAND_EXIT_CODE_UNKNOWN ? exit : null, runs);
        });
        return result == null ? Result.closed() : result;
    }

    @Nullable
    private AssistantCommandEnd.Look look(@NonNull Shell shell) {
        return onMain(() -> lookNow(shell));
    }

    @NonNull
    private AssistantCommandEnd.Look lookNow(@NonNull Shell shell) {
        AssistantCommandEnd.Look is = new AssistantCommandEnd.Look();
        is.alive = shell.session.isRunning();
        Host host = hostRef.get();
        Integer front = host == null ? null : host.inFront(shell.session);
        TerminalEmulator emulator = shell.session.getEmulator();
        if (emulator == null) return is;
        is.marks = emulator.hasShellIntegration();
        is.running = emulator.isShellIntegrationCommandRunning();
        is.ended = emulator.getCommandsEnded();
        is.prompts = emulator.getPromptsBegun();
        if (is.prompts == shell.unmarkedSince) is.marks = is.running = false;
        is.midLine = emulator.getCursorCol() > 0;
        is.line = emulator.getCursorCol() + " " + AssistantShellText.tail(emulator, 1);
        is.place = AssistantShellText.cursor(emulator).row + " " + is.line;
        String stands = is.prompts + " " + is.running + " " + front + " " + is.place;
        if (!stands.equals(shell.stands)) {
            shell.stands = stands;
            shell.standsSince = now();
        }
        // Not the moment the mark comes: what the shell runs before it draws its prompt is in front then,
        // or the next line typed ahead.
        if (front != null && is.marks && !is.running && is.prompts > shell.frontPrompts && is.midLine
            && now() - shell.standsSince >= AssistantCommandEnd.STILL_MS) {
            shell.front = front;
            shell.frontPrompts = is.prompts;
        }
        is.idle = front == null ? null : front == shell.front;
        return is;
    }

    /** {@code work}'s answer from the main thread; null when it failed or the thread was too busy. */
    @Nullable
    private <T> T onMain(@NonNull Callable<T> work) {
        FutureTask<T> task = new FutureTask<>(work);
        if (Looper.myLooper() == main.getLooper()) task.run();
        else main.post(task);
        try {
            return task.get(MAIN_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            android.util.Log.w("AssistantShells", "Terminal call failed: " + e);
            return null;
        }
    }

    private static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    private static boolean sleep(long ms) {
        try {
            Thread.sleep(ms);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
