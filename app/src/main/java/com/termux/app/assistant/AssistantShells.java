package com.termux.app.assistant;

import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.tools.BashRisk;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.terminal.HostedFloatSlot;
import com.termux.app.terminal.ShellForeground;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TextStyle;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
public final class AssistantShells implements AssistantTerminal, AssistantTerminalStage.Shells, AssistantAway.Shells {

    /** What the shells need from the activity. All on the main thread. */
    public interface Host {
        /** Whether shells may be started: the service is bound and the start has settled. */
        boolean shellsReady();
        /** Whether {@link #createShell} can start a bash that reads none of the user's files. */
        boolean hasOwnBash();
        /**
         * A new shell with a size, so that it runs with nobody looking; null when none can start.
         * {@code own}: that bash, set up as it starts; else the shell the user has, as their terminals start it.
         * It starts in {@code cwd}, null for where terminals start, and is called {@code name}, null for no name.
         * {@code caller}: the chat it is, as launcherctl is told; null for none.
         */
        @Nullable TerminalSession createShell(boolean own, @Nullable String cwd, @Nullable String name, @Nullable String caller);
        /**
         * The same as a window of its own, right of the one with the pane {@code handle} and in its Workspace, or of
         * what is in front when no pane has that shell. The user is not taken to it.
         */
        @Nullable TerminalSession createBeside(@Nullable String handle, boolean own, @Nullable String cwd, @NonNull String name);
        void killShell(@NonNull TerminalSession shell);
        /** Ends it wherever it stands, its pane with it. */
        void closeShell(@NonNull TerminalSession shell);
        /** The process group in front in the shell's terminal, its own pid for the shell; null when that cannot be read. */
        @Nullable Integer inFront(@NonNull TerminalSession shell);
        /** The name of the shell at its prompt that process {@code pid} is; null for a program, and while its start-up file runs one. */
        @Nullable String shellAt(int pid);
        /** The user's terminals, the one they looked at last first. */
        @NonNull List<OpenTerminal> openTerminals();
        /** Draws {@code shell} in {@code slot}, at the slot's size; false when a Workspace has it. */
        boolean showShell(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot);
        /** Takes it out of {@code slot}; it runs on. */
        void hideShell(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot);
        /** Makes it a pane of a Workspace, the user's from now on, and goes there. */
        boolean openInWorkspace(@NonNull TerminalSession shell);
        /**
         * Makes it the next pane of the Workspace {@code uid}, 0 for a new one called {@code name}, which is
         * gone to from the AI page. The Workspace's uid; 0, with nothing opened, when it is gone.
         */
        long addToWorkspace(@NonNull TerminalSession shell, long uid, @NonNull String name);
        /**
         * Where {@code shell} stands on screen, into {@code text}, and the upper right terminal of its
         * Workspace, into {@code corner}; false while that Workspace is not what the user looks at.
         */
        boolean onScreen(@NonNull TerminalSession shell, @NonNull Rect text, @NonNull Rect corner);
        /** Goes to the AI page. */
        void openPage();
    }

    private static final long LOOK_MS = 100L;
    /** How long a new shell gets for its start-up files, which may be slow, and the first line after them. */
    private static final long READY_MS = 20_000L;
    private static final long MAIN_MS = 5_000L;
    /** What a program gets to answer typed keys before the screen is read. */
    private static final long KEYS_MS = 700L;
    /** How long a shell gets to give a new prompt after ctrl+c. */
    private static final long PROMPT_MS = 1_500L;
    /** From one pane of a new Workspace to the next, so that each is seen to come, and has its size before its command. */
    private static final long PANE_MS = 450L;
    /** What the programs of a new Workspace get to draw themselves before their panes are read. */
    private static final long DRAWN_MS = 3_500L;
    /** What is told of each pane then, so that all of them fit an answer. */
    private static final int PANE_CHARS_MOST = 1_200;
    /** Of what a shell says when it refuses a line. */
    private static final int REFUSAL_LINES = 8;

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
    /** A shell that never shows it is ready once it sat at its prompt this long. */
    private static final long SETTLED_MS = 1_200L;
    /** One that shows it but never runs it, not knowing the words, is ready once it stood at a prompt this long. */
    private static final long UNREAD_MS = 6_000L;

    static final String NOT_READY = "The terminal cannot be opened right now. Nothing ran.";
    static final String STARTING = "The terminal is still starting. Nothing ran. Try again.";
    static final String BUSY = "A program is still running in the terminal. Nothing ran. Use terminal_read to look, or "
        + "terminal_type with ctrl+c to stop it.";
    static final String AT_PROMPT = "No program runs in this terminal: it is at its prompt. Nothing was typed. Use terminal_run.";
    private static final String STOPPED = "Stopped by the user.";
    static final String NONE_OPEN = "Your terminal is not open. terminal_run opens it.";
    static final String FULL = "Another terminal could not be opened: the user may have as many open as the launcher allows. "
        + "Nothing ran. Tell them; closing some may help.";
    static final String REFUSED = "The shell refused the command line: it is not in its syntax. Nothing ran, and the line was dropped.";
    static final String UNFINISHED = "The command line was not finished: a quote, a bracket or a heredoc is still open. "
        + "Nothing ran, and the line was dropped. Send the whole command again.";

    /** Stands for the chat that begins with the question being written. */
    static final long NEW_CHAT = -1L;
    /** Of a shared terminal, what goes with a question. */
    private static final int SHARED_LINES = 120;

    private static final AssistantShells SHARED = new AssistantShells(new Handler(Looper.getMainLooper()));

    private final Handler main;
    private final Map<Long, Shell> shells = new HashMap<>();
    /**
     * The panes of the Workspaces a chat set up and the user's terminals shared with it, in the order they
     * came: the first is pane 1. One that was closed keeps its number, as null.
     */
    private final Map<Long, List<Shell>> panes = new HashMap<>();
    /** Shells started for a Workspace and not in it yet. */
    private final List<Shell> building = new ArrayList<>();

    /** The program each chat ran last, as its terminal shows it. */
    private final Map<Long, AssistantShown> shown = new java.util.concurrent.ConcurrentHashMap<>();

    /** A chat's shell and what is known of it. */
    private static final class Shell {
        @NonNull final TerminalSession session;
        /** The user took it to a Workspace: the chat still types in it, but it is the user's to close. */
        boolean moved;
        /** The bash that was set up as it started; false for a shell the user has, which gets {@link #FIRST_LINE}. */
        final boolean own;
        /** It has run its first line, or what it was set up with. */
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
        /** The name of the Workspace it was set up in, or of the user's terminal; null for a chat's own. */
        @Nullable String workspace;
        /** Every such name the chat worked in it under, since a terminal is called what runs in it. */
        final java.util.Set<String> names = new java.util.HashSet<>();
        /** A terminal of the user's, shared with the chat; where it stands. */
        @Nullable OpenTerminal shared;
        /** The user shared it and took it back: it is as good as closed. */
        boolean takenBack;
        /** Its pane's number, from 1; 0 for a chat's own. */
        int number;
        /** What whoever works in it calls it ({@link NamedTerminals}); null for one that was given no name. */
        @Nullable String name;
        /** The last command typed at it, the shell before it, and when. */
        @Nullable String command;
        @Nullable AssistantCommandEnd.Look began;
        long beganMs;

        /** A command is being run in it: another one waits its turn, or is told so. */
        final java.util.concurrent.atomic.AtomicBoolean taken = new java.util.concurrent.atomic.AtomicBoolean();
        /** A shell of adb's or root's was opened in it, and not left. */
        volatile boolean reaching;
        /** What the call that ran its last command was let do. */
        @NonNull Risk let = Risk.READ;

        /** {@code line} was typed in it, with Enter. */
        void typed(@NonNull String line) {
            if (BashRisk.opensReaching(line)) reaching = true;
            else if (line.trim().matches("(?i)exit|logout")) reaching = false;
        }

        /** {@code typed} is run at the prompt {@code from}. */
        void begins(@NonNull String typed, @NonNull AssistantCommandEnd.Look from) {
            command = typed.trim();
            began = from;
            beganMs = now();
        }

        Shell(@NonNull TerminalSession session) {
            this(session, false);
        }

        Shell(@NonNull TerminalSession session, boolean own) {
            this.session = session;
            this.own = own;
            front = session.getPid();
        }

        boolean usersOwn() {
            return shared != null;
        }
    }

    private WeakReference<Host> hostRef = new WeakReference<>(null);
    @Nullable private Runnable opened;
    /** The page shows what is shared: a terminal of the user's got another name or closed. */
    @Nullable private Runnable sharedChanged;
    /** The chats whose last shell was refused: as many are open as there may be. */
    private final java.util.Set<Long> full = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Whether a chat is being answered. */
    @NonNull private volatile java.util.function.LongPredicate atWork = chatId -> false;

    AssistantShells(@NonNull Handler main) {
        this.main = main;
    }

    @NonNull
    public static AssistantShells shared() {
        return SHARED;
    }

    void setAtWork(@NonNull java.util.function.LongPredicate atWork) {
        this.atWork = atWork;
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

    /** The shell of {@code pane}, running: 0 is the chat's own, the others stand in Workspaces it set up. */
    @Nullable
    private Shell running(long chatId, int pane) {
        if (pane == 0) return running(chatId);
        List<Shell> placed = panes.get(chatId);
        Shell shell = placed == null || pane < 0 || pane > placed.size() ? null : placed.get(pane - 1);
        return shell != null && shell.session.isRunning() ? shell : null;
    }

    /** Main thread. */
    @Override @Nullable
    public TerminalSession paneShell(long chatId, int pane) {
        Shell shell = placed(chatId, pane);
        return shell == null ? null : shell.session;
    }

    /** The shell of {@code pane}, 0 for the newest one it set up that is open. */
    @Nullable
    private Shell placed(long chatId, int pane) {
        if (pane > 0) return running(chatId, pane);
        for (int i = panes.getOrDefault(chatId, java.util.Collections.emptyList()).size(); i > 0; i--) {
            Shell shell = running(chatId, i);
            if (shell != null && !shell.usersOwn() && shell.name == null) return shell;
        }
        return null;
    }

    /** A pane that was closed keeps its number alone: its terminal holds all it ever printed. */
    private void forgetClosed() {
        for (Map.Entry<Long, List<Shell>> owned : panes.entrySet()) {
            owned.getValue().replaceAll(each -> {
                if (each == null || each.session.isRunning()) return each;
                if (each.name != null) endings.put(owned.getKey() + " " + each.name, closing(each, ENDING_ROWS));
                return null;
            });
        }
    }

    /** How the newest terminals with a name went that closed by themselves, by owner and name: whoever waits for one asks later. */
    private final Map<String, Result> endings = new java.util.LinkedHashMap<String, Result>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Result> eldest) {
            return size() > 16;
        }
    };

    /** How the terminal went that {@code owner} called {@code name}; null when it is there, or never was. */
    @Nullable
    Result goneWith(long owner, @NonNull String name) {
        return onMain(() -> {
            forgetClosed();
            return endings.get(owner + " " + name);
        });
    }

    /** What is kept of what those printed. */
    private static final int ENDING_ROWS = 100;

    /**
     * What the last command of a shell that has ended printed, its last {@code rows} rows, and its exit code: the
     * shell's own where the command took it along, as "exit 4" does.
     */
    @NonNull
    private Result closing(@NonNull Shell shell, int rows) {
        Result how = onMain(() -> {
            if (shell.takenBack) return Result.takenBack();
            TerminalEmulator emulator = shell.session.getEmulator();
            if (emulator == null || shell.command == null || shell.began == null || shell.session.isRunning()) return Result.closed();
            // It closed later, at its prompt.
            boolean ended = lookNow(shell).endedSince(shell.began) && emulator.getLastCommandExitCode() != TerminalEmulator.COMMAND_EXIT_CODE_UNKNOWN;
            int code = ended ? emulator.getLastCommandExitCode() : shell.session.getExitStatus();
            String text = "";
            try {
                text = AssistantShellText.output(emulator, shell.command, ended, shell.began.marks, shell.began.words(), rows);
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

    @Override
    public boolean onScreen(@NonNull TerminalSession shell, @NonNull Rect text, @NonNull Rect corner) {
        Host host = hostRef.get();
        return host != null && host.onScreen(shell, text, corner);
    }

    /** Goes to the AI page. Main thread. */
    void openPage() {
        Host host = hostRef.get();
        if (host != null) host.openPage();
    }

    @Override @Nullable
    public String workspaceOf(long chatId, int pane) {
        return onMain(() -> {
            sharedShells(chatId);
            Shell shell = placed(chatId, pane);
            if (shell == null) return null;
            shell.names.add(shell.workspace);
            return shell.workspace;
        });
    }

    /** Whether the chat did work in {@code pane} under the name {@code workspace}, and it is still there. */
    boolean stillThere(long chatId, int pane, @NonNull String workspace) {
        Shell shell = placed(chatId, pane);
        return shell != null && shell.names.contains(workspace);
    }

    // ------------------------------------------------------------------- the user's terminals

    /** The terminals the user could share with the chat now: none it may use already. Main thread. */
    @NonNull
    List<OpenTerminal> toShare(long chatId) {
        Host host = hostRef.get();
        List<OpenTerminal> open = new ArrayList<>(host == null ? java.util.Collections.emptyList() : host.openTerminals());
        TerminalSession own = shellOf(chatId);
        List<Shell> known = panes.getOrDefault(chatId, java.util.Collections.emptyList());
        open.removeIf(each -> {
            for (Shell one : known) if (one != null && one.session == each.shell) return true;
            return each.shell == own;
        });
        return open;
    }

    /** The user lets the chat read {@code terminal}, and ask to type in it. Main thread. */
    void share(long chatId, @NonNull OpenTerminal terminal) {
        List<Shell> all = panes.computeIfAbsent(chatId, id -> new ArrayList<>());
        for (Shell each : all) if (each != null && each.session == terminal.shell) return;
        Shell shell = new Shell(terminal.shell);
        shell.moved = true;
        shell.ready = true;
        shell.shared = terminal;
        shell.workspace = terminal.name;
        all.add(shell);
        shell.number = all.size();
    }

    /** The user takes it back; its pane's number, 0 for none. Main thread. */
    int unshare(long chatId, @NonNull TerminalSession shell) {
        List<Shell> all = panes.getOrDefault(chatId, java.util.Collections.emptyList());
        for (int i = 0; i < all.size(); i++) {
            Shell each = all.get(i);
            if (each == null || !each.usersOwn() || each.session != shell) continue;
            each.takenBack = true;
            all.set(i, null);
            return i + 1;
        }
        return 0;
    }

    /** What the user shares with the chat, in the order they did. Main thread. */
    @NonNull
    List<OpenTerminal> sharedWith(long chatId) {
        List<OpenTerminal> shared = new ArrayList<>();
        for (Shell each : sharedShells(chatId)) shared.add(each.shared);
        return shared;
    }

    /** They, with the names and places they have now. */
    @NonNull
    private List<Shell> sharedShells(long chatId) {
        forgetClosed();
        List<Shell> shared = new ArrayList<>();
        for (Shell each : panes.getOrDefault(chatId, java.util.Collections.emptyList())) {
            if (each != null && each.usersOwn()) shared.add(each);
        }
        Host host = shared.isEmpty() ? null : hostRef.get();
        if (host == null) return shared;
        for (OpenTerminal open : host.openTerminals()) {
            for (Shell each : shared) {
                if (each.session != open.shell) continue;
                each.shared = open;
                each.workspace = open.name;
            }
        }
        return shared;
    }

    void setSharedChanged(@Nullable Runnable changed) {
        sharedChanged = changed;
    }

    /** {@code shell} got another title or ended. Main thread. */
    public void onChanged(@NonNull TerminalSession shell) {
        if (sharedChanged == null) return;
        for (List<Shell> all : panes.values()) {
            for (Shell each : all) {
                if (each == null || each.shared == null || each.session != shell) continue;
                sharedChanged.run();
                return;
            }
        }
    }

    /** Main thread. */
    @Override
    public void beginChat(long chatId) {
        List<Shell> waiting = panes.remove(NEW_CHAT);
        if (waiting != null) panes.putIfAbsent(chatId, waiting);
    }

    @Override
    public boolean isShared(long chatId, int pane) {
        // Not known in time counts as shared: that asks more.
        return pane > 0 && !Boolean.FALSE.equals(onMain(() -> {
            Shell shell = running(chatId, pane);
            return shell != null && shell.usersOwn();
        }));
    }

    @Override
    public boolean callsUpHistory(long chatId, int pane) {
        return !Boolean.FALSE.equals(onMain(() -> {
            Shell shell = running(chatId, pane);
            Host host = hostRef.get();
            Integer front = shell == null || host == null ? null : host.inFront(shell.session);
            return front == null || !"fish".equals(host.shellAt(front));
        }));
    }

    @NonNull
    @Override
    public List<Shared> shared(long chatId) {
        List<Shared> all = onMain(() -> {
            List<Shared> found = new ArrayList<>();
            for (Shell each : sharedShells(chatId)) {
                TerminalEmulator emulator = each.session.getEmulator();
                found.add(new Shared(each.number, each.shared.name,
                    emulator == null ? "" : AssistantShellText.tail(emulator, SHARED_LINES), lookNow(each).busy()));
            }
            return found;
        });
        return all == null ? java.util.Collections.emptyList() : all;
    }

    /** Whether {@code shell} is the Assistant's: such a shell is never adopted as a window. Main thread. */
    public boolean owns(@Nullable TerminalSession shell) {
        for (Shell each : building) if (each.session == shell) return true;
        for (Shell each : shells.values()) if (each.session == shell) return !each.moved;
        for (List<Shell> all : panes.values()) {
            for (Shell each : all) if (each != null && each.session == shell && each.name != null) return !each.moved;
        }
        return false;
    }

    /** What the terminal {@code shell} is called; null for one without a name. Main thread. */
    @Nullable
    String nameOf(@NonNull TerminalSession shell) {
        for (List<Shell> all : panes.values()) for (Shell each : all) if (each != null && each.session == shell) return each.name;
        return null;
    }

    /** The user took {@code shell} to a Workspace. Main thread. */
    public void onMovedOut(@NonNull TerminalSession shell) {
        for (Shell each : shells.values()) if (each.session == shell) each.moved = true;
        for (List<Shell> all : panes.values()) for (Shell each : all) if (each != null && each.session == shell) each.moved = true;
        // They may type in it from now on, at its new width.
        shell.setShellWaits(false);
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

    /** How long a new shell gets to come to its prompt. */
    private static final long FRESH_PROMPT_MS = 5_000L;
    /** Those that take several lines pasted as one piece and run none of them. */
    private static final Set<String> PASTES_WHOLE = new java.util.HashSet<>(java.util.Arrays.asList("bash", "zsh", "fish"));

    /**
     * Types {@code command} in the user's terminal they looked at last, or in a new one when a program runs in that or
     * there is none, and goes there. Enter is theirs to press: {@code instead} runs where that cannot be kept, as with
     * several lines for a shell that takes each as entered, and where there is no shell to type for. Main thread.
     */
    void typeAtPrompt(@NonNull String command, @NonNull Runnable instead) {
        if (command.trim().isEmpty()) return;
        Host host = hostRef.get();
        List<OpenTerminal> open = host == null ? new ArrayList<>() : host.openTerminals();
        TerminalSession last = open.isEmpty() ? null : open.get(0).shell;
        // One not seen since the launcher started has yet to start.
        boolean starts = last != null && last.getEmulator() == null, there = starts || last != null && promptOf(host, last) != null;
        TerminalSession shell = there ? last : host == null || !host.shellsReady() ? null : host.createShell(false, null, null, null);
        if (shell == null || !host.openInWorkspace(shell)) {
            // One nobody can go to is not left running.
            if (shell != null && !there) host.killShell(shell);
            instead.run();
            return;
        }
        type(host, shell, command, instead, there && !starts ? 0L : FRESH_PROMPT_MS);
    }

    /** Goes to a terminal of the user's that stands at its prompt in {@code folder}, or to a new one there. Main thread. */
    void goTo(@NonNull java.io.File folder) {
        Host host = hostRef.get();
        if (host == null) return;
        for (OpenTerminal each : host.openTerminals()) {
            String at = promptOf(host, each.shell) == null ? null : each.shell.getCwd();
            if (at != null && isSame(folder, new java.io.File(at)) && host.openInWorkspace(each.shell)) return;
        }
        TerminalSession made = host.shellsReady() ? host.createShell(false, folder.getPath(), null, null) : null;
        // One nobody can go to is not left running.
        if (made != null && !host.openInWorkspace(made)) host.killShell(made);
    }

    private static boolean isSame(@NonNull java.io.File one, @NonNull java.io.File other) {
        try {
            return one.getCanonicalPath().equals(other.getCanonicalPath());
        } catch (java.io.IOException e) {
            return one.equals(other);
        }
    }

    /**
     * A shell says that it takes a paste as one piece when it stands at its prompt. So do programs, tmux in a start-up
     * file for one, which hand the lines on one by one: it is looked at each time who is there, and last just before it.
     */
    private void type(@NonNull Host host, @NonNull TerminalSession shell, @NonNull String command, @NonNull Runnable instead, long left) {
        com.termux.terminal.TerminalEmulator emulator = shell.getEmulator();
        String name = promptOf(host, shell);
        boolean whole = name != null && emulator.isBracketedPasteMode();
        // What has taken the screen is there to stay.
        boolean taken = emulator != null && emulator.isAlternateBufferActive();
        if (!whole && !taken && left > 0L && shell.isRunning()) {
            main.postDelayed(() -> type(host, shell, command, instead, left - LOOK_MS), LOOK_MS);
        } else if (name == null || command.indexOf('\n') >= 0 && !(whole && PASTES_WHOLE.contains(name))) {
            instead.run();
        } else {
            emulator.paste(command);
        }
    }

    /** The name of the shell that stands at its prompt in {@code shell}'s terminal, null for none. No prompt is on a program's own screen. */
    @Nullable
    private static String promptOf(@NonNull Host host, @NonNull TerminalSession shell) {
        com.termux.terminal.TerminalEmulator emulator = shell.getEmulator();
        if (emulator == null || !shell.isRunning() || emulator.isAlternateBufferActive()) return null;
        Integer front = host.inFront(shell);
        return front == null ? null : host.shellAt(front);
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
        AssistantShown last = shown.remove(chatId);
        if (last != null) last.drop();
        List<Shell> named = panes.remove(chatId);
        endings.keySet().removeIf(key -> key.startsWith(chatId + " "));
        workedIn.remove(chatId);
        Host host = hostRef.get();
        // What the user took to a Workspace is theirs, as the panes set up there are.
        if (named != null && host != null) {
            for (Shell each : named) if (each != null && each.name != null && !each.moved) host.killShell(each.session);
        }
        endOwn(chatId);
    }

    /** Ends the chat's own shell; the Workspaces it set up stay known to it. */
    private void endOwn(long chatId) {
        Shell shell = shells.remove(chatId);
        Host host = hostRef.get();
        if (shell != null && host != null && !shell.moved) host.killShell(shell.session);
    }

    @Override
    public void endAllChats() {
        java.util.Set<Long> all = new java.util.HashSet<>(shells.keySet());
        all.addAll(shown.keySet());
        all.addAll(panes.keySet());
        for (long owner : all) if (owner >= NEW_CHAT) endChat(owner);
    }

    @Override
    public boolean ownIsBash() {
        Host host = hostRef.get();
        return host == null || host.hasOwnBash();
    }

    @NonNull
    @Override
    public String shellName() {
        // The link chsh keeps, which login follows.
        java.io.File chosen = new java.io.File(com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH, ".termux/shell");
        try {
            return chosen.canExecute() ? chosen.getCanonicalFile().getName() : "bash";
        } catch (java.io.IOException e) {
            return "bash";
        }
    }

    // ------------------------------------------------------------------- programs beside the shell

    @NonNull
    @Override
    public BashTool.Screen screen() {
        return (chatId, command) -> {
            AssistantShown next = new AssistantShown(command, () -> main.post(() -> {
                if (opened != null) opened.run();
            }));
            AssistantShown before = shown.put(chatId, next);
            Thread thread = new Thread(() -> next.carry(new ShellPaper(chatId, next), before), "assistant-shown");
            thread.setDaemon(true);
            thread.start();
            return next;
        };
    }

    @Override
    public boolean takesPrograms(long chatId) {
        AssistantShown last = shown.get(chatId);
        return last != null && last.isForTerminal();
    }

    @Override
    public boolean isPrinting(long chatId) {
        AssistantShown last = shown.get(chatId);
        return last != null && !last.isDone();
    }

    /** What is typed at the chat's shell comes after what a program before it printed there. */
    private void waitForPrograms(long chatId, int pane, @NonNull BooleanSupplier cancelled) {
        AssistantShown last = pane == 0 ? shown.get(chatId) : null;
        long until = now() + READY_MS;
        try {
            while (last != null && now() < until && !cancelled.getAsBoolean() && !last.awaitDone(LOOK_MS)) { }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * The chat's own shell as what a program prints is laid on: it stands at its prompt and knows nothing
     * of it, and is given an Enter after it for the next prompt. Nothing else is ever typed for a program.
     */
    private final class ShellPaper implements AssistantShown.Paper {
        private final long chatId;
        private final AssistantShown of;
        @Nullable private Shell shell;
        private long typedMs;

        ShellPaper(long chatId, @NonNull AssistantShown of) {
            this.chatId = chatId;
            this.of = of;
        }

        @Override
        public boolean open() {
            Shell at = AssistantShells.this.open(chatId, of::isDropped);
            AssistantCommandEnd.Look is = at == null ? null : look(at);
            // At a prompt nobody looked at yet, the first look cannot tell who stands there.
            for (int i = 0; i < 2 && is != null && is.busy() && sleep(LOOK_MS); i++) is = look(at);
            // In a Workspace it is the user's: what they have on its line stays, and nothing is laid over it.
            if (is == null || !is.alive || is.busy() || at.moved) return false;
            if (!is.line.equals(at.atPrompt) && freshPrompt(at, is) == null) return false;
            shell = at;
            return Boolean.TRUE.equals(onMain(() -> {
                typedMs = at.session.getLastTypedUptimeMs();
                if (of.isDropped()) return false;
                at.session.setShellWaits(true);
                return true;
            }));
        }

        @Override
        public boolean print(@NonNull String text) {
            return Boolean.TRUE.equals(onMain(() -> {
                if (!untouched()) return left();
                lay(text);
                return true;
            }));
        }

        @Override
        public boolean begin(@NonNull String command) {
            return Boolean.TRUE.equals(onMain(() -> {
                if (!untouched()) return left();
                TerminalEmulator emulator = shell.session.getEmulator();
                int[] colours = emulator.mColors.mCurrentColors;
                // The prompt that waited here is no part of it, and its line is the space to the step before.
                lay("\r\033[0m\033[K" + (emulator.getCursorRow() > 0 ? "\r\n" : "") + TerminalStep.head(command,
                    new TerminalStep.Paper(emulator.mColumns, colours[TextStyle.COLOR_INDEX_BACKGROUND],
                        colours[TextStyle.COLOR_INDEX_FOREGROUND], colours[TextStyle.COLOR_INDEX_CURSOR])));
                return true;
            }));
        }

        private void lay(@NonNull String text) {
            byte[] bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            shell.session.printToScreen(bytes, bytes.length);
        }

        @Override
        public void close(@Nullable Integer exit, long ms) {
            boolean next = Boolean.TRUE.equals(onMain(() -> {
                if (!untouched()) return left();
                boolean whole = shell.session.getEmulator().getCursorCol() == 0;
                // The shell begins the line of its next prompt itself.
                lay("\033[0m" + (whole ? "" : "\r\n") + TerminalStep.foot(exit, ms));
                shell.session.write("\r");
                return true;
            }));
            if (!next || !sleep(LOOK_MS)) return;
            // At its next prompt it may draw that again.
            onMain(this::left);
            settle(shell);
        }

        /** False, for whoever asks whether the shell is still this program's to print on. */
        private boolean left() {
            shell.session.setShellWaits(false);
            return false;
        }

        /** The user may have taken it to a Workspace meanwhile; once they type there it is left alone. */
        private boolean untouched() {
            return !of.isDropped() && shell.session.isRunning() && shell.session.getEmulator() != null
                && shell.session.getLastTypedUptimeMs() == typedMs;
        }
    }

    @NonNull
    @Override
    public Result run(long chatId, int pane, @NonNull String command, long timeoutMs, @NonNull BooleanSupplier cancelled) {
        return run(chatId, pane, command, timeoutMs, false, cancelled, result -> result);
    }

    /** What a command left in its terminal, read before another one can begin there. */
    static final class Ran {
        @NonNull final Result result;
        /** Null when the terminal is gone. */
        @Nullable final Seen seen;
        @NonNull final String printed;

        private Ran(@NonNull Result result, @Nullable Seen seen, @NonNull String printed) {
            this.result = result;
            this.seen = seen;
            this.printed = printed;
        }
    }

    /** {@link #run} for a terminal by name: a command that says nothing is waited for all the same. */
    @NonNull
    Ran runCalled(long owner, int pane, @NonNull String command, long timeoutMs, int lines, @NonNull BooleanSupplier cancelled) {
        return run(owner, pane, command, timeoutMs, true, cancelled,
            result -> new Ran(result, seen(owner, pane), result.problem == null ? printedBy(owner, pane, lines) : ""));
    }

    /** {@code patient}: see {@link AssistantCommandEnd}. {@code then} is done while the terminal is still this command's. */
    @NonNull
    private <T> T run(long chatId, int pane, @NonNull String command, long timeoutMs, boolean patient, @NonNull BooleanSupplier cancelled,
                      @NonNull java.util.function.Function<Result, T> then) {
        waitForPrograms(chatId, pane, cancelled);
        Shell shell = pane == 0 ? open(chatId, cancelled) : onMain(() -> running(chatId, pane));
        if (shell != null && !take(shell, cancelled)) return then.apply(Result.problem(cancelled.getAsBoolean() ? STOPPED : BUSY));
        try {
            return then.apply(run(shell, chatId, pane, command, timeoutMs, patient, cancelled));
        } finally {
            if (shell != null) shell.taken.set(false);
        }
    }

    /** One command at a time: false when another one is still being waited for in {@code shell} after a moment. */
    private static boolean take(@NonNull Shell shell, @NonNull BooleanSupplier cancelled) {
        long until = now() + TURN_MS;
        while (!shell.taken.compareAndSet(false, true)) {
            if (cancelled.getAsBoolean() || now() >= until || !sleep(LOOK_MS)) return false;
        }
        return true;
    }

    /** How long a command waits for one that is about to end. */
    private static final long TURN_MS = 1_000L;

    @NonNull
    private Result run(@Nullable Shell shell, long chatId, int pane, @NonNull String command, long timeoutMs, boolean patient,
                       @NonNull BooleanSupplier cancelled) {
        AssistantCommandEnd.Look before = shell == null ? null : look(shell);
        if (before == null) {
            Shell there = onMain(() -> running(chatId, pane));
            if (there == null && pane == 0 && full.contains(chatId)) return Result.problem(FULL);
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
        boolean reached = shell.reaching;
        Integer front = onMain(() -> frontOf(shell));
        Boolean typed = onMain(() -> {
            if (cancelled.getAsBoolean()) return false;
            shell.typed(command);
            shell.let = letNow(chatId);
            shell.going = from;
            shell.interrupted = false;
            shell.begins(command, from);
            // A command of several lines goes in as one paste, so the shell runs it as one.
            shell.session.getEmulator().paste(command);
            shell.session.write("\r");
            return true;
        });
        if (!Boolean.TRUE.equals(typed)) return Result.problem(cancelled.getAsBoolean() ? STOPPED : NOT_READY);
        if (shell.name != null) workedIn.put(chatId, new Worked(shell.name, shell.number));
        AssistantCommandEnd end = new AssistantCommandEnd(before, now(), patient);
        OwnTime time = new OwnTime(now());
        long until = now() + timeoutMs;
        while (true) {
            boolean slept = sleep(LOOK_MS);
            AssistantCommandEnd.Look is = look(shell);
            if (is == null || !is.alive) return closing(shell, PRINTED_ROWS);
            long at = time.at(now(), asksUser(chatId));
            switch (end.at(is, at)) {
                case ENDED:
                    // "su" that was refused leaves no shell of root's behind.
                    if (!reached && front != null && front.equals(onMain(() -> frontOf(shell)))) shell.reaching = false;
                    if (is.refused(before, command)) {
                        dropLine(shell, is);
                        String said = onMain(() -> AssistantShellText.tail(shell.session.getEmulator(), REFUSAL_LINES));
                        return Result.problem(said == null || said.isEmpty() ? REFUSED : REFUSED + " It shows:\n" + said);
                    }
                    if (is.marks && is.prompts == before.prompts) unmarked(shell, is.prompts);
                    settle(shell);
                    return output(shell, command, before, false);
                case UNFINISHED:
                    dropLine(shell, is);
                    return Result.problem(UNFINISHED);
                case RUNNING:
                    return leftRunning(shell, command, before, cancelled);
                default:
                    if (!slept || cancelled.getAsBoolean() || at >= until) return leftRunning(shell, command, before, cancelled);
            }
        }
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

    /** Whether a command of {@code chatId}'s has the user asked something now. */
    private static boolean asksUser(long chatId) {
        AssistantAgentTurn answer = AssistantAgentTurn.live(chatId);
        return answer != null && answer.asksWithin();
    }

    /** What the answer {@code chatId} is making was let do by the calls that run now. */
    @NonNull
    private static Risk letNow(long chatId) {
        AssistantAgentTurn answer = AssistantAgentTurn.live(chatId);
        return answer == null ? Risk.READ : answer.let();
    }

    @Nullable
    private Integer frontOf(@NonNull Shell shell) {
        Host host = hostRef.get();
        return host == null ? null : host.inFront(shell.session);
    }

    @Override
    public boolean reaches(long chatId, int pane) {
        return Boolean.TRUE.equals(onMain(() -> {
            Shell shell = running(chatId, pane);
            return shell != null && shell.reaching;
        }));
    }

    @NonNull
    private Result leftRunning(@NonNull Shell shell, @NonNull String command, @NonNull AssistantCommandEnd.Look before,
                               @NonNull BooleanSupplier cancelled) {
        Result result = output(shell, command, before, true);
        letRun(shell, cancelled);
        return result;
    }

    /** What was started in a Workspace's pane is there to stay, like what it was set up with: a later Stop leaves it. */
    private void letRun(@NonNull Shell shell, @NonNull BooleanSupplier cancelled) {
        if (shell.workspace != null && !cancelled.getAsBoolean()) ended(shell);
    }

    @NonNull
    @Override
    public Result type(long chatId, int pane, @NonNull String keys, @NonNull BooleanSupplier cancelled) {
        waitForPrograms(chatId, pane, cancelled);
        Shell shell = onMain(() -> running(chatId, pane));
        if (shell == null) return Result.problem(NONE_OPEN);
        if (shell.usersOwn()) {
            AssistantCommandEnd.Look stands = look(shell);
            // At their prompt it would join what they left on the line, and "enter" would run that.
            if (stands != null && !stands.busy()) {
                return keys.length() > 1 && keys.endsWith("\r")
                    ? run(chatId, pane, keys.substring(0, keys.length() - 1), AssistantTerminalTools.COMMAND_WAIT_MS, cancelled)
                    : Result.problem(AT_PROMPT);
            }
        }
        AssistantShellText.Place from = onMain(() -> {
            AssistantShellText.Place at = AssistantShellText.cursor(shell.session.getEmulator());
            AssistantCommandEnd.Look is = lookNow(shell);
            if (!is.busy()) {
                if (shell.usersOwn()) return null;
                // At the prompt it may start a program, which is the chat's as well.
                shell.going = is;
                shell.interrupted = false;
                if (keys.length() > 1 && keys.endsWith("\r")) shell.begins(keys, is);
                shell.let = Risk.READ;
            }
            Risk let = letNow(chatId);
            if (let.compareTo(shell.let) > 0) shell.let = let;
            if (keys.endsWith("\r")) shell.typed(keys);
            else if (keys.equals("\004")) shell.reaching = false;
            shell.session.write(keys);
            return at;
        });
        if (from == null) return shell.usersOwn() && !shell.takenBack ? Result.problem(AT_PROMPT) : Result.closed();
        long until = now() + KEYS_MS;
        AssistantCommandEnd.Look is = null;
        // Looked at all the while: a prompt that came meanwhile is known to stand then.
        while ((now() < until || asksUser(chatId)) && !cancelled.getAsBoolean() && sleep(LOOK_MS)) is = look(shell);
        if (keys.equals("\u0003") && is != null && is.marks && is.running && Boolean.TRUE.equals(is.idle)) {
            // A shell that marks its prompts gives one after ctrl+c: this is another, started in its place.
            unmarked(shell, is.prompts);
        }
        Result found = screen(shell, emulator -> AssistantShellText.since(emulator, from, AssistantTerminalTools.READ_LINES));
        letRun(shell, cancelled);
        return found;
    }

    @NonNull
    @Override
    public Result read(long chatId, int pane, int lines, long waitMs, @NonNull BooleanSupplier cancelled) {
        waitForPrograms(chatId, pane, cancelled);
        Shell shell = onMain(() -> running(chatId, pane));
        AssistantCommandEnd.Look is = shell == null ? null : look(shell);
        if (is == null) return Result.problem(NONE_OPEN);
        long until = now() + waitMs, stoodSince = now();
        String place = is.place;
        while (is != null && is.alive && is.busy() && !cancelled.getAsBoolean()
            && (asksUser(chatId) || now() < until && !(is.midLine && now() - stoodSince >= AssistantCommandEnd.ASKS_MS)) && sleep(LOOK_MS)) {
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
        if (is == null || !is.alive) return closing(shell, PRINTED_ROWS);
        AssistantCommandEnd.Look going = shell.going;
        if (going != null && !is.busy() && (!is.marks || is.endedSince(going))) ended(shell);
        String found = onMain(() -> text.apply(shell.session.getEmulator()));
        return new Result(found == null ? "" : found, null, is.busy());
    }

    @Override
    public void interrupt(long chatId) {
        onMain(() -> {
            List<Shell> all = new ArrayList<>(panes.getOrDefault(chatId, java.util.Collections.emptyList()));
            Shell own = running(chatId);
            if (own != null) all.add(own);
            for (Shell shell : all) if (shell != null && shell.session.isRunning()) interruptNow(shell);
            return true;
        });
    }

    /** Ctrl+C for the command {@code owner} runs in {@code pane}. */
    void interrupt(long owner, int pane) {
        onMain(() -> {
            Shell shell = running(owner, pane);
            if (shell != null) interruptNow(shell);
            return true;
        });
    }

    private void interruptNow(@NonNull Shell shell) {
        AssistantCommandEnd.Look going = shell.going;
        // Only the chat's own command, and once: at the prompt it would hit what the user types there.
        if (going == null || shell.interrupted) return;
        AssistantCommandEnd.Look is = lookNow(shell);
        // In a Workspace, what runs after it is the user's.
        if (!is.busy() || shell.moved && is.endedSince(going)) return;
        shell.interrupted = true;
        shell.session.write("\u0003");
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
        if (!shell.moved) return null;
        // Where the user works too, the clean prompt may be one nobody has seen: in another folder, say.
        settle(shell);
        AssistantCommandEnd.Look is = look(shell);
        return is == null || !is.alive || is.busy() || !is.line.equals(shell.atPrompt) ? null : is;
    }

    /** Takes a line that did not run off the prompt. */
    private void dropLine(@NonNull Shell shell, @NonNull AssistantCommandEnd.Look at) {
        freshPrompt(shell, at);
        ended(shell);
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
        if (there == null) {
            endUnused(chatId);
            // Asked here, not on the main thread, which starts the shell.
            AssistantBash.preload();
        }
        full.remove(chatId);
        long until = now() + READY_MS;
        Shell shell = there;
        while (shell == null) {
            shell = onMain(() -> cancelled.getAsBoolean() ? null : openNow(chatId));
            if (shell == null && (full.contains(chatId) || cancelled.getAsBoolean() || now() >= until || !sleep(LOOK_MS))) return null;
        }
        return waitReady(shell, until, cancelled) ? shell : null;
    }

    /** Waits until {@code opened} has been set up and stands at its prompt; false when it does not by {@code until}. */
    private boolean waitReady(@NonNull Shell opened, long until, @NonNull BooleanSupplier cancelled) {
        boolean seen = false, stood = false;
        long idleSince = -1L;
        while (!opened.ready) {
            if (cancelled.getAsBoolean()) return false;
            AssistantCommandEnd.Look is = look(opened);
            if (is == null || !is.alive) return false;
            boolean typed = Boolean.TRUE.equals(onMain(() ->
                AssistantShellText.tail(opened.session.getEmulator(), AssistantShellText.ROWS_MOST).contains(FIRST_LINE_WORDS)));
            seen |= typed;
            // The start-up file may have cleared the screen itself, and work on.
            if (is.busy() || stood && !typed) idleSince = -1L;
            else if (idleSince < 0L) idleSince = now();
            stood = typed;
            // Its end is told by its words being gone: marks also come from the user's own rc file. While
            // they stand, that file still runs, and looks like a shell at its prompt but for the cursor. It
            // is never interrupted: ctrl+c would end the user's file half way, and what is typed waits for it.
            long enough = opened.own ? is.midLine ? is.marks && is.prompts > 0 ? 0L : SETTLED_MS : UNREAD_MS
                : !seen ? SETTLED_MS : !typed ? is.midLine ? LOOK_MS : UNREAD_MS
                : is.midLine ? UNREAD_MS : Long.MAX_VALUE;
            if (idleSince >= 0L && now() - idleSince >= enough) {
                settle(opened);
                opened.ready = true;
            } else if (now() >= until || !sleep(LOOK_MS)) {
                return false;
            }
        }
        return true;
    }

    /** Whether the chat's next command may need its shell as it stands: the folder it is in, what was set there. */
    private boolean needsShell(long chatId) {
        return atWork.test(chatId) || isPrinting(chatId);
    }

    /** Ends the shells of other chats that sit at their prompt with nothing behind them and are not at work. */
    private void endUnused(long chatId) {
        Map<Shell, Long> idle = onMain(() -> {
            Map<Shell, Long> found = new HashMap<>();
            for (Map.Entry<Long, Shell> each : shells.entrySet()) found.put(each.getValue(), each.getKey());
            for (Map.Entry<Long, List<Shell>> each : panes.entrySet()) {
                // Those of other programs stand in a Workspace, and these may.
                for (Shell one : each.getValue()) if (one != null && one.name != null && !one.moved) found.put(one, each.getKey());
            }
            found.entrySet().removeIf(each -> {
                if (each.getValue() == chatId || needsShell(each.getValue())) return true;
                AssistantCommandEnd.Look is = lookNow(each.getKey());
                return is.alive && (is.busy() || is.idle == null);
            });
            return found;
        });
        if (idle == null) return;
        for (Map.Entry<Shell, Long> each : idle.entrySet()) {
            Shell unused = each.getKey();
            long id = each.getValue();
            int[] pids = onMain(() -> unused.session.isRunning() ? new int[] {unused.session.getPid(), unused.front} : new int[2]);
            // A server started with & lives on behind the prompt, also one started before another shell was opened.
            if (pids == null || pids[0] > 0 && ShellForeground.hasChildren(pids[0], pids[1])
                || pids[1] > 0 && pids[1] != pids[0] && ShellForeground.hasChildren(pids[1], 0)) continue;
            onMain(() -> {
                // It may have been asked something meanwhile.
                if (needsShell(id)) return false;
                if (unused.name == null) {
                    if (shells.get(id) == unused) endOwn(id);
                    return true;
                }
                Host host = hostRef.get();
                if (host != null && !unused.moved) host.killShell(unused.session);
                forgetClosed();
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
        boolean own = host.hasOwnBash();
        TerminalSession session = host.createShell(own, null, null, AssistantBash.caller(chatId));
        if (session == null) {
            full.add(chatId);
            return null;
        }
        // One that ended leaves the service too.
        endOwn(chatId);
        shell = new Shell(session, own);
        shells.put(chatId, shell);
        // While no pane shows it, launcherctl in it speaks for the chat.
        com.termux.app.terminal.AgentPaneRegistry.getInstance().note(AssistantBash.caller(chatId), session.mHandle);
        if (!own) session.write(FIRST_LINE);
        if (opened != null) opened.run();
        return shell;
    }

    // ------------------------------------------------------------------- terminals with a name

    /** The terminal with a name that a command was last run in, by owner. */
    private final Map<Long, Worked> workedIn = new java.util.concurrent.ConcurrentHashMap<>();

    static final class Worked {
        @NonNull final String name;
        final int pane;
        private final long atMs = System.currentTimeMillis();

        Worked(@NonNull String name, int pane) {
            this.name = name;
            this.pane = pane;
        }
    }

    /** The terminal with a name that {@code chatId} ran something in since {@code sinceMs}, the last one; null for none. Any thread. */
    @Nullable
    Worked workedIn(long chatId, long sinceMs) {
        Worked last = workedIn.get(chatId);
        return last == null || last.atMs < sinceMs ? null : last;
    }

    /** What {@link NamedTerminals} calls a chat's own terminal. */
    static final String OWN = "terminal";

    /** One of the terminals somebody works in, as it stood when looked at. */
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

    /** The terminal {@code owner} calls {@code name}, or the pane of that number: 0 for a chat's own, -1 for none. Any thread. */
    @Override
    public int paneCalled(long owner, @NonNull String name) {
        Integer found = onMain(() -> {
            forgetClosed();
            for (Shell each : panes.getOrDefault(owner, java.util.Collections.emptyList())) {
                if (each != null && name.equals(each.name)) return each.number;
            }
            if (owner > 0 && name.equals(OWN)) return 0;
            int number = name.matches("[1-9][0-9]{0,3}") ? Integer.parseInt(name) : 0;
            return number > 0 && running(owner, number) != null ? number : -1;
        });
        return found == null ? -1 : found;
    }

    @Override
    public int paneNext(long chatId) {
        Integer next = onMain(() -> panes.getOrDefault(chatId, java.util.Collections.emptyList()).size() + 1);
        return next == null ? 1 : next;
    }

    @Override
    public int openCalled(long chatId, @NonNull String name, @NonNull BooleanSupplier cancelled) {
        return Math.max(-1, openCalled(chatId, name, null, null, cancelled));
    }

    /**
     * Opens a terminal called {@code name} for {@code owner}, in {@code cwd}: a chat's out of sight, as its own is,
     * any other's as a window beside the pane {@code handle}. Its number once it stands at its prompt; else, below
     * zero, {@link #NONE_READY} or {@link #NO_ROOM}.
     */
    int openCalled(long owner, @NonNull String name, @Nullable String cwd, @Nullable String handle, @NonNull BooleanSupplier cancelled) {
        if (owner > 0) endUnused(owner);
        AssistantBash.preload();
        full.remove(owner);
        long until = now() + READY_MS;
        Shell opened = null;
        while (opened == null) {
            opened = onMain(() -> cancelled.getAsBoolean() ? null : openCalledNow(owner, name, cwd, handle));
            if (opened == null && (full.contains(owner) || cancelled.getAsBoolean() || now() >= until || !sleep(LOOK_MS))) {
                return full.contains(owner) ? NO_ROOM : NONE_READY;
            }
        }
        return waitReady(opened, until, cancelled) ? opened.number : NONE_READY;
    }

    static final int NONE_READY = -1, NO_ROOM = -2;
    /** Of what a command printed, the most that is read back. */
    static final int PRINTED_ROWS = 2_000;

    @Nullable
    private Shell openCalledNow(long owner, @NonNull String name, @Nullable String cwd, @Nullable String handle) {
        Host host = hostRef.get();
        if (host == null || !host.shellsReady()) return null;
        boolean own = host.hasOwnBash();
        TerminalSession session = owner > 0 ? host.createShell(own, cwd, name, AssistantBash.caller(owner)) : host.createBeside(handle, own, cwd, name);
        if (session == null) {
            full.add(owner);
            return null;
        }
        endings.remove(owner + " " + name);
        Shell shell = new Shell(session, own);
        shell.name = shell.workspace = name;
        shell.names.add(name);
        shell.moved = owner <= 0;
        List<Shell> all = panes.computeIfAbsent(owner, id -> new ArrayList<>());
        all.add(shell);
        shell.number = all.size();
        if (owner > 0) com.termux.app.terminal.AgentPaneRegistry.getInstance().note(AssistantBash.caller(owner), session.mHandle);
        if (!own) session.write(FIRST_LINE);
        return shell;
    }

    /** Whose terminal the shell {@code handle} is, while it is a chat's own or one with a name; 0 for nobody's. */
    long ownerOf(@NonNull String handle) {
        Long owner = onMain(() -> {
            for (Map.Entry<Long, Shell> each : shells.entrySet()) {
                if (!each.getValue().moved && handle.equals(each.getValue().session.mHandle)) return each.getKey();
            }
            for (Map.Entry<Long, List<Shell>> each : panes.entrySet()) {
                for (Shell one : each.getValue()) {
                    if (one != null && one.name != null && handle.equals(one.session.mHandle)) return each.getKey();
                }
            }
            return 0L;
        });
        return owner == null ? 0L : owner;
    }

    /** Who stands behind a program that runs in some terminal. */
    static final class Behind {
        /** Whose terminal it is, as {@link #ownerOf} counts them; 0 for nobody's here. */
        final long owner;
        /** The user took it to a Workspace, and what runs there is their own. */
        final boolean usersOwn;
        /** What the call was let do that ran the command there. */
        @NonNull final Risk let;

        private Behind(long owner, boolean usersOwn, @NonNull Risk let) {
            this.owner = owner;
            this.usersOwn = usersOwn;
            this.let = let;
        }
    }

    /** Who stands behind what runs in the shell {@code handle}; null when that could not be seen now. */
    @Nullable
    Behind behind(@NonNull String handle) {
        return onMain(() -> {
            Map<Shell, Long> all = new HashMap<>();
            for (Map.Entry<Long, Shell> each : shells.entrySet()) all.put(each.getValue(), each.getKey());
            for (Map.Entry<Long, List<Shell>> each : panes.entrySet()) {
                for (Shell one : each.getValue()) if (one != null && one.name != null) all.put(one, each.getKey());
            }
            for (Map.Entry<Shell, Long> each : all.entrySet()) {
                Shell shell = each.getKey();
                if (!handle.equals(shell.session.mHandle)) continue;
                AssistantCommandEnd.Look is = lookNow(shell);
                boolean own = shell.moved && (shell.began == null || !is.busy() || is.endedSince(shell.began));
                return new Behind(each.getValue(), own, shell.let);
            }
            return new Behind(0L, false, Risk.READ);
        });
    }

    /** Every terminal {@code owner} works in, its own first. */
    @NonNull
    List<Seen> seen(long owner) {
        List<Seen> all = onMain(() -> {
            sharedShells(owner);
            List<Seen> found = new ArrayList<>();
            Shell own = running(owner);
            // One stands ready before anything ran in it.
            if (own != null && (own.command != null || lookNow(own).busy())) found.add(seenNow(own));
            for (Shell each : panes.getOrDefault(owner, java.util.Collections.emptyList())) if (each != null) found.add(seenNow(each));
            return found;
        });
        return all == null ? java.util.Collections.emptyList() : all;
    }

    /** One of them; null when it is gone. */
    @Nullable
    Seen seen(long owner, int pane) {
        return onMain(() -> {
            Shell shell = running(owner, pane);
            return shell == null ? null : seenNow(shell);
        });
    }

    @NonNull
    private Seen seenNow(@NonNull Shell shell) {
        Seen seen = new Seen();
        AssistantCommandEnd.Look is = lookNow(shell);
        TerminalEmulator emulator = shell.session.getEmulator();
        seen.name = shell.name != null ? shell.name : shell.number == 0 ? OWN : String.valueOf(shell.number);
        seen.shared = shell.usersOwn();
        seen.reaches = shell.reaching;
        seen.placed = shell.moved;
        seen.cwd = shell.session.getCwd();
        seen.command = shell.usersOwn() && shell.command == null ? shell.workspace : shell.command;
        seen.running = is.busy();
        seen.asks = is.busy() && AssistantCommandEnd.asks(is) && now() - shell.standsSince >= AssistantCommandEnd.ASKS_MS;
        if (emulator == null) return seen;
        seen.says = AssistantShellText.lastSaid(emulator);
        if (shell.began == null) return seen;
        boolean over = !is.busy() && (!is.marks || is.endedSince(shell.began));
        long ended = emulator.getCommandFinishedMs();
        if (over && ended >= shell.beganMs) {
            seen.ranMs = ended - shell.beganMs;
            seen.agoMs = now() - ended;
        } else {
            seen.ranMs = now() - shell.beganMs;
        }
        int exit = emulator.getLastCommandExitCode();
        if (over && is.marks && exit != TerminalEmulator.COMMAND_EXIT_CODE_UNKNOWN) seen.exit = exit;
        return seen;
    }

    /** What {@link #awaitCalled} came back for. */
    enum Came { ENDED, ASKS, SAID, TIME, GONE }

    /** Waits until what runs in {@code pane} has ended, has a question, or printed {@code text} (null for none), or {@code waitMs}. */
    @NonNull
    Came awaitCalled(long owner, int pane, @Nullable String text, long waitMs, @NonNull BooleanSupplier cancelled) {
        OwnTime time = new OwnTime(now());
        long until = now() + waitMs, askedAt = 0L;
        AssistantTextWatch watch = text == null ? null : new AssistantTextWatch(text);
        while (true) {
            long answered = askedAt;
            Came came = onMain(() -> {
                Shell shell = running(owner, pane);
                if (shell == null) return Came.GONE;
                AssistantCommandEnd.Look is = lookNow(shell);
                TerminalEmulator emulator = shell.session.getEmulator();
                if (watch != null && emulator != null && watch.finds(emulator, !is.busy(), () -> printed(shell, is), now())) return Came.SAID;
                if (!is.busy()) return Came.ENDED;
                return AssistantCommandEnd.asks(is) && now() - Math.max(shell.standsSince, answered) >= AssistantCommandEnd.ASKS_MS ? Came.ASKS : Came.TIME;
            });
            boolean asks = asksUser(owner);
            if (came != null && came != Came.TIME && !(asks && came == Came.ASKS)) return came;
            if (time.at(now(), asks) >= until || cancelled.getAsBoolean() || !sleep(LOOK_MS)) return Came.TIME;
            if (asks) askedAt = now();
        }
    }

    /** What the last command of {@code pane} printed, all of it that is kept; its last {@code lines} lines when it ran none. */
    @NonNull
    String printedBy(long owner, int pane, int lines) {
        String text = onMain(() -> {
            Shell shell = running(owner, pane);
            if (shell == null) return "";
            return shell.command == null ? AssistantShellText.tail(shell.session.getEmulator(), lines) : printed(shell, lookNow(shell));
        });
        return text == null ? "" : text;
    }

    @NonNull
    private static String printed(@NonNull Shell shell, @NonNull AssistantCommandEnd.Look is) {
        TerminalEmulator emulator = shell.session.getEmulator();
        if (emulator == null || shell.command == null || shell.began == null) return "";
        // A program that fills the screen (htop, vim) prints nothing to keep: what it shows is all there is.
        if (emulator.isAlternateBufferActive()) return AssistantShellText.tail(emulator, emulator.mRows);
        return AssistantShellText.output(emulator, shell.command, !is.busy(), is.marks, shell.began.words(), PRINTED_ROWS);
    }

    /**
     * Ends the terminal {@code pane} with what runs in it; false when it is the user's: shared by them, or taken to
     * a Workspace and at work there on something of theirs.
     */
    boolean stop(long owner, int pane) {
        return Boolean.TRUE.equals(onMain(() -> {
            Shell shell = running(owner, pane);
            Host host = hostRef.get();
            if (shell == null || host == null || shell.usersOwn()) return false;
            AssistantCommandEnd.Look is = lookNow(shell);
            if (owner > 0 && shell.moved && is.busy() && (shell.began == null || is.endedSince(shell.began))) return false;
            host.closeShell(shell.session);
            if (pane == 0) shells.remove(owner);
            else panes.get(owner).set(pane - 1, null);
            return true;
        }));
    }

    /** Takes the user to the terminal {@code pane}, in a Workspace; false when it is gone or nothing can be shown now. */
    boolean reveal(long owner, int pane) {
        return Boolean.TRUE.equals(onMain(() -> {
            Shell shell = running(owner, pane);
            Host host = hostRef.get();
            return shell != null && host != null && host.openInWorkspace(shell.session);
        }));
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
        is.alive = shell.session.isRunning() && !shell.takenBack;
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
        // The user may have started anything in theirs, before it was shared as well.
        is.idle = front == null ? null : shell.usersOwn() ? (Boolean) (host.shellAt(front) != null) : (Boolean) (front == shell.front);
        return is;
    }

    @NonNull
    @Override
    public Result build(long chatId, @NonNull String name, @NonNull List<String> commands, @NonNull BooleanSupplier cancelled) {
        full.remove(chatId);
        long until = now() + READY_MS;
        List<Shell> made = null;
        while (made == null) {
            made = onMain(() -> startNow(chatId, name, commands.size()));
            if (made == null && (full.contains(chatId) || cancelled.getAsBoolean() || now() >= until || !sleep(LOOK_MS))) {
                return Result.problem(full.contains(chatId) ? FULL : NOT_READY);
            }
        }
        List<Shell> started = made;
        List<Shell> placed = new ArrayList<>();
        AssistantCommandEnd.Look[] typedAt = new AssistantCommandEnd.Look[commands.size()];
        AssistantCommandEnd[] ends = new AssistantCommandEnd[commands.size()];
        try {
            // Before any is seen: their first line is not for the user.
            for (Shell each : started) if (!waitReady(each, until, cancelled)) return Result.problem(cancelled.getAsBoolean() ? STOPPED : NOT_READY);
            long uid = 0L;
            for (int i = 0; i < started.size() && !cancelled.getAsBoolean(); i++) {
                Shell shell = started.get(i);
                long in = uid;
                Long now = onMain(() -> placeNow(chatId, shell, in, name));
                if (now == null || now == 0L) break;
                uid = now;
                placed.add(shell);
                if (!sleep(PANE_MS) || cancelled.getAsBoolean()) break;
                AssistantCommandEnd.Look before = look(shell);
                if (before == null || !before.alive) continue;
                typedAt[i] = before;
                ends[i] = new AssistantCommandEnd(before, now());
                String command = commands.get(i);
                onMain(() -> {
                    if (cancelled.getAsBoolean()) return false;
                    shell.typed(command);
                    shell.begins(command, before);
                    shell.going = before;
                    shell.session.getEmulator().paste(command);
                    shell.session.write("\r");
                    return true;
                });
            }
        } finally {
            onMain(() -> {
                Host host = hostRef.get();
                for (Shell each : started) {
                    if (!building.remove(each)) continue;
                    if (host != null) host.killShell(each.session);
                    else each.session.finishIfRunning();
                }
                return true;
            });
        }
        if (placed.isEmpty()) return Result.problem(cancelled.getAsBoolean() ? STOPPED : NOT_READY);
        long drawn = now() + DRAWN_MS;
        // Why a pane's line did not run.
        String[] lost = new String[commands.size()];
        while (now() < drawn && !cancelled.getAsBoolean() && sleep(LOOK_MS)) {
            for (int i = 0; i < placed.size(); i++) {
                AssistantCommandEnd.Look is = ends[i] == null ? null : look(placed.get(i));
                if (is == null || !is.alive) continue;
                AssistantCommandEnd.Verdict verdict = ends[i].at(is, now());
                if (verdict == AssistantCommandEnd.Verdict.UNFINISHED) lost[i] = UNFINISHED;
                else if (verdict == AssistantCommandEnd.Verdict.ENDED && is.refused(typedAt[i], commands.get(i))) lost[i] = REFUSED;
                else if (verdict != AssistantCommandEnd.Verdict.ENDED) continue;
                ends[i] = null;
                if (lost[i] != null) dropLine(placed.get(i), is);
            }
        }
        return told(chatId, name, placed, commands, lost, cancelled.getAsBoolean());
    }

    /** {@code count} shells for a Workspace, or null with none started. Main thread. */
    @Nullable
    private List<Shell> startNow(long chatId, @NonNull String workspace, int count) {
        Host host = hostRef.get();
        if (host == null || !host.shellsReady()) return null;
        List<Shell> made = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            TerminalSession session = host.createShell(false, null, null, null);
            if (session == null) {
                full.add(chatId);
                for (Shell each : made) host.killShell(each.session);
                return null;
            }
            Shell shell = new Shell(session);
            shell.workspace = workspace;
            shell.names.add(workspace);
            made.add(shell);
        }
        for (Shell each : made) each.session.write(FIRST_LINE);
        building.addAll(made);
        return made;
    }

    /** Puts {@code shell} in its Workspace, the user's from then on; the Workspace's uid, or 0. Main thread. */
    private long placeNow(long chatId, @NonNull Shell shell, long uid, @NonNull String name) {
        Host host = hostRef.get();
        long in = host == null || !shell.session.isRunning() ? 0L : host.addToWorkspace(shell.session, uid, name);
        if (in == 0L) return 0L;
        building.remove(shell);
        shell.moved = true;
        // What the chat opens with launcherctl next goes to the same Workspace.
        com.termux.app.terminal.AgentPaneRegistry.getInstance().note(AssistantBash.caller(chatId), shell.session.mHandle);
        List<Shell> all = panes.computeIfAbsent(chatId, id -> new ArrayList<>());
        all.add(shell);
        shell.number = all.size();
        return in;
    }

    /** What the panes of a new Workspace show, each with its number and its room. */
    @NonNull
    private Result told(long chatId, @NonNull String name, @NonNull List<Shell> placed, @NonNull List<String> commands,
                        @NonNull String[] lost, boolean stopped) {
        StringBuilder out = new StringBuilder("Workspace \"").append(name).append("\" is open.");
        if (stopped) out.append(" The user stopped it with ").append(placed.size()).append(" of ").append(commands.size()).append(" panes.");
        else if (placed.size() < commands.size()) {
            out.append(" It was closed meanwhile: only ").append(placed.size()).append(" of ").append(commands.size()).append(" panes were opened.");
        }
        for (int i = 0; i < placed.size(); i++) {
            Shell shell = placed.get(i);
            String command = commands.get(i), why = lost[i];
            String pane = onMain(() -> {
                int number = shell.number;
                TerminalEmulator emulator = shell.session.getEmulator();
                if (!shell.session.isRunning() || emulator == null) return "\n\nPane " + number + ": " + command + "\nIt was closed.";
                AssistantCommandEnd.Look is = lookNow(shell);
                boolean over = shell.going != null && !is.busy() && (!is.marks || is.endedSince(shell.going));
                int exit = emulator.getLastCommandExitCode();
                // What still runs is what the Workspace is for: the end of the answer does not end it, a Stop meanwhile does.
                if (over || !stopped) shell.going = null;
                String shows = AssistantShellText.tail(emulator, emulator.mRows);
                return "\n\nPane " + number + " (" + emulator.mColumns + " columns, " + emulator.mRows + " rows): " + command
                    + "\n" + (why != null ? why : !over ? "Running." : exit == TerminalEmulator.COMMAND_EXIT_CODE_UNKNOWN ? "Ended." : "Ended with exit code " + exit + ".")
                    + " It shows:\n" + shows.substring(Math.max(0, shows.length() - PANE_CHARS_MOST));
            });
            out.append(pane == null ? "" : pane);
        }
        return new Result(out.toString(), null, false);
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
