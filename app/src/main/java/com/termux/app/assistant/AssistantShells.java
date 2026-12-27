package com.termux.app.assistant;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.HostedFloatSlot;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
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
        /** Whether the shell sits at its prompt; null when that cannot be read. */
        @Nullable Boolean isShellIdle(@NonNull TerminalSession shell);
        /** Draws {@code shell} in {@code slot}, at the slot's size; false when a Workspace has it. */
        boolean showShell(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot);
        /** Takes it out of {@code slot}; it runs on. */
        void hideShell(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot);
        /** Makes it a pane of a Workspace, the user's from now on, and goes there. */
        boolean openInWorkspace(@NonNull TerminalSession shell);
    }

    private static final long LOOK_MS = 100L;
    private static final long READY_MS = 8_000L;
    private static final long MAIN_MS = 5_000L;
    /** How long a shell that marks no command ends must sit at its prompt before the command counts as ended. */
    private static final long QUIET_MS = 600L;
    /** The same for one that marks them, but said nothing this time (another shell was started in it). */
    private static final long UNMARKED_MS = 2_500L;
    /** A screen that stands still this long with the cursor after some words is a program's question. */
    private static final long ASKS_MS = 4_000L;
    /** A command that prints nothing for this long is reported as running. */
    private static final long SILENT_MS = 15_000L;
    /** What a program gets to answer typed keys before the screen is read. */
    private static final long KEYS_MS = 700L;

    /**
     * The first line of a shell of its own: loads the app's prompt marks, which tell where a command
     * ends and how, and wipes the welcome and this line. The user's own shells load the marks only
     * when their rc file asks for them. Leading space: shells set to leave such lines out of their
     * history do.
     */
    private static final String FIRST_LINE = " [ -n \"$BASH_VERSION\" ] && . ~/.termux/shell-integration/termux-launcher.bash; "
        + "[ -n \"$ZSH_VERSION\" ] && . ~/.termux/shell-integration/termux-launcher.zsh; printf '\\033[H\\033[2J\\033[3J'\r";
    /** A shell that can load no marks is ready once it sat at its prompt this long. */
    private static final long SETTLED_MS = 1_200L;

    static final String NOT_READY = "The terminal cannot be opened right now. Nothing ran.";
    static final String BUSY = "A program is still running in the terminal. Nothing ran. Use read_terminal to look, or "
        + "type_in_terminal with ctrl+c to stop it.";
    static final String NONE_OPEN = "Your terminal is not open. run_command opens it.";
    static final String CLOSED = "The terminal closed.";

    private static final AssistantShells SHARED = new AssistantShells(new Handler(Looper.getMainLooper()));

    private final Handler main;
    private final Map<Long, TerminalSession> shells = new HashMap<>();
    /** Shells the user took to a Workspace: a chat still types in its own, but they are the user's to close. */
    private final Set<TerminalSession> moved = Collections.newSetFromMap(new WeakHashMap<>());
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
        TerminalSession shell = shells.get(chatId);
        return shell != null && shell.isRunning() ? shell : null;
    }

    /** Whether {@code shell} is the Assistant's: such a shell is never adopted as a window. Main thread. */
    public boolean owns(@Nullable TerminalSession shell) {
        return shell != null && shells.containsValue(shell) && !moved.contains(shell);
    }

    /** The user took {@code shell} to a Workspace. Main thread. */
    public void onMovedOut(@NonNull TerminalSession shell) {
        moved.add(shell);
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
        TerminalSession shell = shells.remove(chatId);
        Host host = hostRef.get();
        if (shell != null && host != null && !moved.contains(shell)) host.killShell(shell);
    }

    @NonNull
    @Override
    public Result run(long chatId, @NonNull String command, long timeoutMs, @NonNull BooleanSupplier cancelled) {
        TerminalSession shell = open(chatId, cancelled);
        if (shell == null) return Result.problem(NOT_READY);
        Look before = look(shell);
        if (before == null) return Result.problem(NOT_READY);
        if (before.busy()) return Result.problem(BUSY);
        onMain(() -> {
            // A command of several lines goes in as one paste, so the shell runs it as one.
            shell.getEmulator().paste(command);
            shell.write("\r");
            return true;
        });
        long begun = now(), quietSince = -1L;
        Still still = new Still();
        while (true) {
            if (!sleep(LOOK_MS)) return read(shell, command, before, true);
            Look is = look(shell);
            if (is == null || !is.alive) return Result.problem(CLOSED);
            if (is.ended > before.ended && is.prompts > before.prompts) return read(shell, command, before, false);
            boolean quiet = Boolean.TRUE.equals(is.idle) && !is.running;
            if (!quiet) quietSince = -1L;
            else if (quietSince < 0L) quietSince = now();
            else if (now() - quietSince >= (is.marks ? UNMARKED_MS : QUIET_MS)) return read(shell, command, before, false);
            long stood = still.stood(is);
            if (cancelled.getAsBoolean() || now() - begun >= timeoutMs || stood >= (is.midLine ? ASKS_MS : SILENT_MS)) {
                return read(shell, command, before, true);
            }
        }
    }

    @NonNull
    @Override
    public Result type(long chatId, @NonNull String keys, @NonNull BooleanSupplier cancelled) {
        TerminalSession shell = onMain(() -> shellOf(chatId));
        if (shell == null) return Result.problem(NONE_OPEN);
        onMain(() -> {
            shell.write(keys);
            return true;
        });
        long until = now() + KEYS_MS;
        while (now() < until && !cancelled.getAsBoolean() && sleep(LOOK_MS)) { }
        return read(chatId, AssistantTerminalTurn.READ_LINES, 0L, cancelled);
    }

    @NonNull
    @Override
    public Result read(long chatId, int lines, long waitMs, @NonNull BooleanSupplier cancelled) {
        TerminalSession shell = onMain(() -> shellOf(chatId));
        if (shell == null) return Result.problem(NONE_OPEN);
        Look is = look(shell);
        long until = now() + waitMs;
        Still still = new Still();
        while (is != null && is.alive && is.busy() && now() < until && !cancelled.getAsBoolean()
            && !(is.midLine && still.stood(is) >= ASKS_MS) && sleep(LOOK_MS)) {
            is = look(shell);
        }
        String text = onMain(() -> shell.getEmulator() == null ? "" : AssistantShellText.tail(shell.getEmulator(), lines));
        boolean busy = is != null && is.busy();
        return new Result(text == null ? "" : text, null, busy);
    }

    @Override
    public void interrupt(long chatId) {
        onMain(() -> {
            TerminalSession shell = shellOf(chatId);
            if (shell != null) shell.write("\u0003");
            return true;
        });
    }

    /** The chat's shell at its first prompt, started when it has none; null when none can be. */
    @Nullable
    private TerminalSession open(long chatId, @NonNull BooleanSupplier cancelled) {
        long until = now() + READY_MS;
        TerminalSession shell = null;
        while (shell == null) {
            shell = onMain(() -> openNow(chatId));
            if (shell == null && (cancelled.getAsBoolean() || now() >= until || !sleep(LOOK_MS))) return null;
        }
        // The first prompt: what is typed before it is shown twice.
        long idleSince = -1L;
        while (!cancelled.getAsBoolean() && now() < until) {
            Look is = look(shell);
            if (is == null || !is.alive) return null;
            if (is.prompts > 0) return shell;
            if (is.busy()) idleSince = -1L;
            else if (idleSince < 0L) idleSince = now();
            else if (now() - idleSince >= SETTLED_MS) return shell;
            if (!sleep(LOOK_MS)) return null;
        }
        return cancelled.getAsBoolean() ? null : shell;
    }

    @Nullable
    private TerminalSession openNow(long chatId) {
        TerminalSession shell = shellOf(chatId);
        if (shell != null) return shell;
        Host host = hostRef.get();
        if (host == null || !host.shellsReady()) return null;
        List<Long> done = new ArrayList<>();
        for (Map.Entry<Long, TerminalSession> each : shells.entrySet()) {
            boolean ended = !each.getValue().isRunning();
            if (ended || Boolean.TRUE.equals(host.isShellIdle(each.getValue()))) done.add(each.getKey());
        }
        for (long id : done) endChat(id);
        shell = host.createShell();
        if (shell == null) return null;
        shells.put(chatId, shell);
        shell.write(FIRST_LINE);
        if (opened != null) opened.run();
        return shell;
    }

    @NonNull
    private Result read(@NonNull TerminalSession shell, @NonNull String command, @NonNull Look before, boolean running) {
        Result result = onMain(() -> {
            TerminalEmulator emulator = shell.getEmulator();
            if (emulator == null) return Result.problem(CLOSED);
            // It may have ended since it was looked at: a Stop interrupts it on its own.
            boolean said = emulator.getCommandsEnded() > before.ended && emulator.getPromptsBegun() > before.prompts;
            boolean runs = running && !said;
            int exit = emulator.getLastCommandExitCode();
            return new Result(AssistantShellText.output(emulator, command, !runs),
                said && exit != TerminalEmulator.COMMAND_EXIT_CODE_UNKNOWN ? exit : null, runs);
        });
        return result == null ? Result.problem(CLOSED) : result;
    }

    /** How long the screen has stood still. */
    private static final class Still {
        @Nullable private String line;
        private long since;

        long stood(@NonNull Look is) {
            if (!is.line.equals(line)) {
                line = is.line;
                since = now();
            }
            return now() - since;
        }
    }

    /** What a shell says about itself at one moment. */
    private static final class Look {
        boolean alive, marks, running;
        /** The cursor stands after words on its line, and what the line and its place are. */
        boolean midLine;
        @NonNull String line = "";
        int ended, prompts;
        @Nullable Boolean idle;

        boolean busy() {
            return running || Boolean.FALSE.equals(idle);
        }
    }

    @Nullable
    private Look look(@NonNull TerminalSession shell) {
        return onMain(() -> {
            Look is = new Look();
            is.alive = shell.isRunning();
            Host host = hostRef.get();
            is.idle = host == null ? null : host.isShellIdle(shell);
            TerminalEmulator emulator = shell.getEmulator();
            if (emulator != null) {
                is.marks = emulator.hasShellIntegration();
                is.running = emulator.isShellIntegrationCommandRunning();
                is.ended = emulator.getCommandsEnded();
                is.prompts = emulator.getPromptsBegun();
                is.midLine = emulator.getCursorCol() > 0;
                is.line = emulator.getContent().historyRows() + " " + emulator.getCursorRow() + " " + emulator.getCursorCol()
                    + AssistantShellText.tail(emulator, 1);
            }
            return is;
        });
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
