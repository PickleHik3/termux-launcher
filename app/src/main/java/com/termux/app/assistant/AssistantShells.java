package com.termux.app.assistant;

import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.CommandShell.Seen;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.terminal.HostedFloatSlot;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * The shells behind {@link AssistantTerminal}: one a chat, started by its first command and living
 * in the terminal service like any other. A new chat's shell takes the place of the others that sit
 * at their prompt, so chats leave no row of shells behind. The activity lends what it alone can do
 * ({@link Host}); a call waits a moment for one to be there. State is the main thread's.
 *
 * <p>This knows whose each terminal is: which chat's, by what name, shared by the user or in a Workspace.
 * How a command is run in one is {@link CommandShell}'s.
 */
public final class AssistantShells implements AssistantTerminal, AssistantTerminalStage.Shells, AssistantAway.Shells {

    /** What the shells need from the activity. All on the main thread. */
    public interface Host extends CommandShell.Foreground {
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

    private static final long LOOK_MS = CommandShell.LOOK_MS;
    /** How long a new shell gets for its start-up files, which may be slow, and the first line after them. */
    private static final long READY_MS = 20_000L;
    /** From one pane of a new Workspace to the next, so that each is seen to come, and has its size before its command. */
    private static final long PANE_MS = 450L;
    /** What the programs of a new Workspace get to draw themselves before their panes are read. */
    private static final long DRAWN_MS = 3_500L;
    static final String NONE_OPEN = "Your terminal is not open. terminal_run opens it.";
    static final String FULL = "Another terminal could not be opened: the user may have as many open as the launcher allows. "
        + "Nothing ran. Tell them; closing some may help.";
    /** Stands for the chat that begins with the question being written. */
    static final long NEW_CHAT = -1L;
    /** Of a shared terminal, what goes with a question. */
    private static final int SHARED_LINES = 120;

    private static final AssistantShells SHARED = new AssistantShells(new Handler(Looper.getMainLooper()));

    private final Handler main;
    private final MainCalls calls;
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

    /** A shell somebody works in, and whose it is. */
    private static final class Shell {
        @NonNull final CommandShell at;
        @NonNull final TerminalSession session;
        /** The name of the Workspace it was set up in, or of the user's terminal; null for a chat's own. */
        @Nullable String workspace;
        /** Every such name the chat worked in it under, since a terminal is called what runs in it. */
        final Set<String> names = new java.util.HashSet<>();
        /** A terminal of the user's, shared with the chat; where it stands. */
        @Nullable OpenTerminal shared;
        /** Its pane's number, from 1; 0 for a chat's own. */
        int number;
        /** What whoever works in it calls it ({@link NamedTerminals}); null for one that was given no name. */
        @Nullable String name;

        Shell(@NonNull CommandShell at) {
            this.at = at;
            session = at.session;
        }

        /** The user took it to a Workspace, or it began there: it is typed in still, but it is the user's to close. */
        boolean moved() {
            return at.isUsersToo();
        }

        boolean usersOwn() {
            return shared != null;
        }
    }

    private WeakReference<Host> hostRef = new WeakReference<>(null);
    /** What runs in a shell, as the activity on screen now can tell. */
    private final CommandShell.Foreground foreground = new CommandShell.Foreground() {
        @Override @Nullable
        public Integer inFront(@NonNull TerminalSession shell) {
            Host host = hostRef.get();
            return host == null ? null : host.inFront(shell);
        }

        @Override @Nullable
        public String shellAt(int pid) {
            Host host = hostRef.get();
            return host == null ? null : host.shellAt(pid);
        }
    };
    @Nullable private Runnable opened;
    /** The page shows what is shared: a terminal of the user's got another name or closed. */
    @Nullable private Runnable sharedChanged;
    /** The chats whose last shell was refused: as many are open as there may be. */
    private final java.util.Set<Long> full = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Whether a chat is being answered. */
    @NonNull private volatile java.util.function.LongPredicate atWork = chatId -> false;

    AssistantShells(@NonNull Handler main) {
        this.main = main;
        calls = new MainCalls(main);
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
                if (each.name != null) endings.put(owned.getKey() + " " + each.name, each.at.closing(ENDING_ROWS));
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
        Shell shell = new Shell(CommandShell.ofUser(terminal.shell, foreground, calls));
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
            each.at.takeBack();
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
            Integer front = shell == null ? null : foreground.inFront(shell.session);
            return front == null || !"fish".equals(foreground.shellAt(front));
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
                    emulator == null ? "" : AssistantShellText.tail(emulator, SHARED_LINES), each.at.works() != CommandShell.Works.NOTHING));
            }
            return found;
        });
        return all == null ? java.util.Collections.emptyList() : all;
    }

    /** Whether {@code shell} is the Assistant's: such a shell is never adopted as a window. Main thread. */
    public boolean owns(@Nullable TerminalSession shell) {
        for (Shell each : building) if (each.session == shell) return true;
        for (Shell each : shells.values()) if (each.session == shell) return !each.moved();
        for (List<Shell> all : panes.values()) {
            for (Shell each : all) if (each != null && each.session == shell && each.name != null) return !each.moved();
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
        for (Shell each : shells.values()) if (each.session == shell) each.at.giveToUser();
        for (List<Shell> all : panes.values()) for (Shell each : all) if (each != null && each.session == shell) each.at.giveToUser();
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
            for (Shell each : named) if (each != null && each.name != null && !each.moved()) host.killShell(each.session);
        }
        endOwn(chatId);
    }

    /** Ends the chat's own shell; the Workspaces it set up stay known to it. */
    private void endOwn(long chatId) {
        Shell shell = shells.remove(chatId);
        Host host = hostRef.get();
        if (shell != null && host != null && !shell.moved()) host.killShell(shell.session);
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
            Thread thread = new Thread(() -> next.carry(paper(chatId, next), before), "assistant-shown");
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

    @NonNull
    private ShellPaper paper(long chatId, @NonNull AssistantShown of) {
        return new ShellPaper(() -> {
            Shell shell = open(chatId, of::isDropped);
            return shell == null ? null : shell.at;
        }, of, calls);
    }

    /** {@code chatId} as whoever has something run in {@code shell}. */
    @NonNull
    private CommandShell.Caller caller(long chatId, @NonNull Shell shell, @NonNull BooleanSupplier cancelled) {
        return new CommandShell.Caller() {
            @Override
            public boolean cancelled() {
                return cancelled.getAsBoolean();
            }

            @Override
            public boolean asksUser() {
                AssistantAgentTurn answer = AssistantAgentTurn.live(chatId);
                return answer != null && answer.asksWithin();
            }

            @Override @NonNull
            public Risk let() {
                AssistantAgentTurn answer = AssistantAgentTurn.live(chatId);
                return answer == null ? Risk.READ : answer.let();
            }

            @Override
            public void typed() {
                if (shell.name != null) workedIn.put(chatId, new Worked(shell.name, shell.number));
            }
        };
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

    /** See {@link CommandShell#run}. */
    @NonNull
    private <T> T run(long chatId, int pane, @NonNull String command, long timeoutMs, boolean patient, @NonNull BooleanSupplier cancelled,
                      @NonNull java.util.function.Function<Result, T> then) {
        waitForPrograms(chatId, pane, cancelled);
        Shell shell = pane == 0 ? open(chatId, cancelled) : onMain(() -> running(chatId, pane));
        if (shell != null) return shell.at.run(command, timeoutMs, patient, caller(chatId, shell, cancelled), then);
        Shell there = onMain(() -> running(chatId, pane));
        return then.apply(Result.problem(there == null && pane == 0 && full.contains(chatId) ? FULL
            : there == null || cancelled.getAsBoolean() ? CommandShell.NOT_READY : there.at.whyNotReady()));
    }

    @Override
    public boolean reaches(long chatId, int pane) {
        return Boolean.TRUE.equals(onMain(() -> {
            Shell shell = running(chatId, pane);
            return shell != null && shell.at.reaches();
        }));
    }

    @NonNull
    @Override
    public Result type(long chatId, int pane, @NonNull String keys, @NonNull BooleanSupplier cancelled) {
        waitForPrograms(chatId, pane, cancelled);
        Shell shell = onMain(() -> running(chatId, pane));
        return shell == null ? Result.problem(NONE_OPEN) : shell.at.type(keys, caller(chatId, shell, cancelled));
    }

    @NonNull
    @Override
    public Result read(long chatId, int pane, int lines, long waitMs, @NonNull BooleanSupplier cancelled) {
        waitForPrograms(chatId, pane, cancelled);
        Shell shell = onMain(() -> running(chatId, pane));
        return shell == null ? Result.problem(NONE_OPEN) : shell.at.read(lines, waitMs, caller(chatId, shell, cancelled));
    }

    @Override
    public void interrupt(long chatId) {
        onMain(() -> {
            List<Shell> all = new ArrayList<>(panes.getOrDefault(chatId, java.util.Collections.emptyList()));
            Shell own = running(chatId);
            if (own != null) all.add(own);
            for (Shell shell : all) if (shell != null && shell.session.isRunning()) shell.at.interrupt();
            return true;
        });
    }

    /** Ctrl+C for the command {@code owner} runs in {@code pane}. */
    void interrupt(long owner, int pane) {
        onMain(() -> {
            Shell shell = running(owner, pane);
            if (shell != null) shell.at.interrupt();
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
        return shell.at.waitReady(until, cancelled) ? shell : null;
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
                for (Shell one : each.getValue()) if (one != null && one.name != null && !one.moved()) found.put(one, each.getKey());
            }
            found.entrySet().removeIf(each ->
                each.getValue() == chatId || needsShell(each.getValue()) || !each.getKey().at.isUnused());
            return found;
        });
        if (idle == null) return;
        for (Map.Entry<Shell, Long> each : idle.entrySet()) {
            Shell unused = each.getKey();
            long id = each.getValue();
            if (unused.at.leftSomething()) continue;
            onMain(() -> {
                // It may have been asked something meanwhile.
                if (needsShell(id)) return false;
                if (unused.name == null) {
                    if (shells.get(id) == unused) endOwn(id);
                    return true;
                }
                Host host = hostRef.get();
                if (host != null && !unused.moved()) host.killShell(unused.session);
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
        shell = new Shell(CommandShell.started(session, foreground, calls, own, false));
        shells.put(chatId, shell);
        // While no pane shows it, launcherctl in it speaks for the chat.
        com.termux.app.terminal.AgentPaneRegistry.getInstance().note(AssistantBash.caller(chatId), session.mHandle);
        shell.at.begin();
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
        return opened.at.waitReady(until, cancelled) ? opened.number : NONE_READY;
    }

    static final int NONE_READY = -1, NO_ROOM = -2;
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
        Shell shell = new Shell(CommandShell.started(session, foreground, calls, own, true));
        shell.name = shell.workspace = name;
        shell.names.add(name);
        if (owner <= 0) shell.at.giveToUser();
        List<Shell> all = panes.computeIfAbsent(owner, id -> new ArrayList<>());
        all.add(shell);
        shell.number = all.size();
        if (owner > 0) com.termux.app.terminal.AgentPaneRegistry.getInstance().note(AssistantBash.caller(owner), session.mHandle);
        shell.at.begin();
        return shell;
    }

    /** Whose terminal the shell {@code handle} is, while it is a chat's own or one with a name; 0 for nobody's. */
    long ownerOf(@NonNull String handle) {
        Long owner = onMain(() -> {
            for (Map.Entry<Long, Shell> each : shells.entrySet()) {
                if (!each.getValue().moved() && handle.equals(each.getValue().session.mHandle)) return each.getKey();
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
                return new Behind(each.getValue(), shell.moved() && shell.at.works() != CommandShell.Works.COMMAND, shell.at.let());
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
            if (own != null && (own.at.wasUsed() || own.at.works() != CommandShell.Works.NOTHING)) found.add(seenNow(own));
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
        Seen seen = shell.at.seen();
        seen.name = shell.name != null ? shell.name : shell.number == 0 ? OWN : String.valueOf(shell.number);
        seen.shared = shell.usersOwn();
        seen.placed = shell.moved();
        if (shell.usersOwn() && seen.command == null) seen.command = shell.workspace;
        return seen;
    }

    /** See {@link CommandShell#await}: gone too once it is no longer {@code owner}'s {@code pane}. */
    @NonNull
    CommandShell.Came awaitCalled(long owner, int pane, @Nullable String text, long waitMs, @NonNull BooleanSupplier cancelled) {
        long until = now() + waitMs;
        java.util.Optional<Shell> found;
        // No answer from a busy main thread is not a terminal that is gone.
        while ((found = onMain(() -> java.util.Optional.ofNullable(running(owner, pane)))) == null) {
            if (cancelled.getAsBoolean() || now() >= until || !sleep(CommandShell.LOOK_MS)) return CommandShell.Came.TIME;
        }
        if (!found.isPresent()) return CommandShell.Came.GONE;
        Shell shell = found.get();
        return shell.at.await(text, Math.max(0L, until - now()), caller(owner, shell, cancelled),
            () -> running(owner, pane) == shell);
    }

    /** What the last command of {@code pane} printed, all of it that is kept; its last {@code lines} lines when it ran none. */
    @NonNull
    String printedBy(long owner, int pane, int lines) {
        String text = onMain(() -> {
            Shell shell = running(owner, pane);
            return shell == null ? "" : shell.at.printed(lines);
        });
        return text == null ? "" : text;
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
            if (owner > 0 && shell.moved() && shell.at.works() == CommandShell.Works.OTHER) return false;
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
    @Override
    public Result build(long chatId, @NonNull String name, @NonNull List<String> commands, @NonNull BooleanSupplier cancelled) {
        full.remove(chatId);
        long until = now() + READY_MS;
        List<Shell> made = null;
        while (made == null) {
            made = onMain(() -> startNow(chatId, name, commands.size()));
            if (made == null && (full.contains(chatId) || cancelled.getAsBoolean() || now() >= until || !sleep(LOOK_MS))) {
                return Result.problem(full.contains(chatId) ? FULL : CommandShell.NOT_READY);
            }
        }
        List<Shell> started = made;
        List<Shell> placed = new ArrayList<>();
        List<CommandShell.Line> lines = new ArrayList<>();
        try {
            // Before any is seen: their first line is not for the user.
            for (Shell each : started) if (!each.at.waitReady(until, cancelled)) return Result.problem(cancelled.getAsBoolean() ? CommandShell.STOPPED : CommandShell.NOT_READY);
            long uid = 0L;
            for (int i = 0; i < started.size() && !cancelled.getAsBoolean(); i++) {
                Shell shell = started.get(i);
                long in = uid;
                Long now = onMain(() -> placeNow(chatId, shell, in, name));
                if (now == null || now == 0L) break;
                uid = now;
                placed.add(shell);
                CommandShell.Line line = shell.at.line(commands.get(i));
                lines.add(line);
                if (!sleep(PANE_MS) || cancelled.getAsBoolean()) break;
                line.start(cancelled);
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
        if (placed.isEmpty()) return Result.problem(cancelled.getAsBoolean() ? CommandShell.STOPPED : CommandShell.NOT_READY);
        long drawn = now() + DRAWN_MS;
        while (now() < drawn && !cancelled.getAsBoolean() && sleep(LOOK_MS)) {
            for (CommandShell.Line each : lines) each.look();
        }
        return told(name, placed, lines, commands.size(), cancelled.getAsBoolean());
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
            Shell shell = new Shell(CommandShell.started(session, foreground, calls, false, true));
            shell.workspace = workspace;
            shell.names.add(workspace);
            made.add(shell);
        }
        for (Shell each : made) each.at.begin();
        building.addAll(made);
        return made;
    }

    /** Puts {@code shell} in its Workspace, the user's from then on; the Workspace's uid, or 0. Main thread. */
    private long placeNow(long chatId, @NonNull Shell shell, long uid, @NonNull String name) {
        Host host = hostRef.get();
        long in = host == null || !shell.session.isRunning() ? 0L : host.addToWorkspace(shell.session, uid, name);
        if (in == 0L) return 0L;
        building.remove(shell);
        shell.at.giveToUser();
        // What the chat opens with launcherctl next goes to the same Workspace.
        com.termux.app.terminal.AgentPaneRegistry.getInstance().note(AssistantBash.caller(chatId), shell.session.mHandle);
        List<Shell> all = panes.computeIfAbsent(chatId, id -> new ArrayList<>());
        all.add(shell);
        shell.number = all.size();
        return in;
    }

    /** What the panes of a new Workspace show, each with its number and its room. */
    @NonNull
    private Result told(@NonNull String name, @NonNull List<Shell> placed, @NonNull List<CommandShell.Line> lines, int asked, boolean stopped) {
        StringBuilder out = new StringBuilder("Workspace \"").append(name).append("\" is open.");
        if (stopped) out.append(" The user stopped it with ").append(placed.size()).append(" of ").append(asked).append(" panes.");
        else if (placed.size() < asked) {
            out.append(" It was closed meanwhile: only ").append(placed.size()).append(" of ").append(asked).append(" panes were opened.");
        }
        for (int i = 0; i < placed.size(); i++) {
            Shell shell = placed.get(i);
            CommandShell.Line line = lines.get(i);
            String pane = onMain(() -> "\n\nPane " + shell.number + line.told(stopped));
            out.append(pane == null ? "" : pane);
        }
        return new Result(out.toString(), null, false);
    }

    @Nullable
    private <T> T onMain(@NonNull java.util.concurrent.Callable<T> work) {
        return calls.call(work);
    }

    private static long now() {
        return MainCalls.now();
    }

    private static boolean sleep(long ms) {
        return MainCalls.sleep(ms);
    }
}
