package com.termux.app.assistant;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.face.BotDirector;
import com.termux.app.terminal.HostedFloatSlot;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

/**
 * Opens the running answer's terminal in the chat, under its command, and has the face watch it. It opens where the model
 * asks for it, or the user: work goes on without it, named in the chat. One the model opened closes a moment after the
 * job; one the user opened stays. Closed by hand, it stays closed for that answer. Main thread.
 */
final class AssistantTerminalStage {

    /** The chats' shells, as the page needs them. */
    interface Shells {
        @Nullable TerminalSession shellOf(long chatId);

        /** Whether what the chat's program prints shows in its shell, or will once that is ready; when not, the page shows it. */
        boolean takesPrograms(long chatId);

        /** Whether some of what it printed is still on its way there. */
        boolean isPrinting(long chatId);

        /** Told when a chat's shell has just been started, or what {@link #takesPrograms} says has changed; null to stop. */
        void setOpened(@Nullable Runnable opened);

        /** Draws a shell in {@code slot}; false when a Workspace has it. */
        boolean show(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot);

        /** Takes it out again; it runs on. */
        void hide(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot);
    }

    /** Where the face has to look to see a point of the terminal's view: cells right and down of straight ahead. */
    interface Gaze {
        void to(float x, float y, @NonNull float[] out);
    }

    /** The finished job stays in view this long. */
    static final long LINGER_MS = 2400L;
    private static final int LINGERS_MOST = 5;
    /** How often the face looks at the screen again while a command runs. */
    static final long LOOK_MS = 300L;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AssistantTerminalWindow window;
    private final BotDirector bot;
    private final Shells shells;
    private final Runnable changed;
    private final AssistantWatch watch;
    private final float[] gaze = new float[2];
    private final Runnable look = this::look;
    private final Runnable close = this::closeLater;

    private boolean shown, open;
    /** The open chat, the answer that works, and the one the terminal stands in. */
    private long chatId, messageId, at;
    /** The answer the user closed the window in; and whether the user opened the one that is. */
    private long dismissed;
    private boolean usersWish;
    private int lingered;
    private boolean working, elsewhere;
    @Nullable private AssistantJob job;

    AssistantTerminalStage(@NonNull AssistantTerminalWindow window, @NonNull BotDirector bot, @NonNull Shells shells,
                           @NonNull Gaze gazeAt, @NonNull Runnable changed) {
        this.window = window;
        this.bot = bot;
        this.shells = shells;
        this.changed = changed;
        watch = new AssistantWatch(new AssistantWatch.Face() {
            @Override public void lookAt(float col, float row) {
                TerminalEmulator screen = screen();
                if (screen == null) return;
                gazeAt.to(window.textX(screen, col), window.textY(screen, row), gaze);
                bot.lookAt(gaze[0], gaze[1]);
            }

            @Override public void lookUp() {
                bot.lookUp();
            }

            @Override public void show(@NonNull BotDirector.Bearing bearing) {
                bot.setBearing(bearing);
            }
        });
    }

    @Nullable
    private TerminalEmulator screen() {
        TerminalSession shell = window.shell();
        return shell == null ? null : shell.getEmulator();
    }

    void onShown() {
        shown = true;
        shells.setOpened(() -> main.post(() -> {
            if (!working) return;
            render(chatId, messageId, job);
            changed.run();
        }));
    }

    void onHidden() {
        shown = false;
        shells.setOpened(null);
        main.removeCallbacks(close);
        close();
        letShellGo();
    }

    /** The open chat, and the answer being written in it with what it has done in the terminal; 0 and null for none. */
    void render(long openChat, long answer, @Nullable AssistantJob job) {
        if (!shown) return;
        if (openChat != chatId) {
            chatId = openChat;
            usersWish = false;
            if (open) close();
        }
        AssistantJob.Step step = answer == 0L || job == null ? null : job.last();
        if (step == null) {
            if (working) end();
            // The wish was for that window; the next answer's is its own.
            if (!open) usersWish = false;
            return;
        }
        messageId = answer;
        this.job = job;
        working = true;
        main.removeCallbacks(close);
        main.removeCallbacks(look);
        // What it does in a Workspace is seen there.
        elsewhere = step.workspace != null;
        if (elsewhere) return;
        if (worksInTerminal() && (usersWish || job.isShown() && dismissed != answer) && !open) open();
        if (!open) return;
        if (worksInTerminal()) at = answer;
        window.setFolder(folderOf(step));
        watch.onStep(step, screen(), now());
        // Between two commands too: the model may read on what still runs.
        if (step.state != AssistantJob.State.ASKING) main.postDelayed(look, LOOK_MS);
    }

    /** The folder {@code step} goes to, or the one the shell stands in; null for the chat's own, whose name says nothing. */
    @Nullable
    private String folderOf(@NonNull AssistantJob.Step step) {
        String goes = TerminalStep.folder(step.command);
        if (goes != null) return goes;
        TerminalSession shell = window.shell();
        String stands = shell == null || step.kind != AssistantJob.Kind.COMMAND ? null : shell.getCwd();
        if (stands == null || stands.contains("/.assistant/")) return null;
        String home = com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH;
        return stands.equals(home) ? "~" : stands.startsWith(home + "/") ? "~" + stands.substring(home.length()) : stands;
    }

    /** The answer the terminal stands in, under what that ran last; 0 while it is closed. */
    long at() {
        return open ? at : 0L;
    }

    /** Whether it can be opened on what this answer does now. */
    boolean canShow(long answer) {
        return working && !elsewhere && messageId == answer && !open && worksInTerminal() && shells.shellOf(chatId) != null;
    }

    /** Whether what the newest step prints is seen in the terminal, or would be once that is opened. */
    boolean takes(long answer) {
        return job != null && isInTerminal(job.last()) && (open || canShow(answer));
    }

    /** The user wants to see it. */
    void show() {
        usersWish = true;
        dismissed = 0L;
        if (working) render(chatId, messageId, job);
        changed.run();
    }

    /** The user is done with it. */
    void dismiss() {
        usersWish = false;
        if (!open) return;
        dismissed = messageId;
        main.removeCallbacks(close);
        shut();
    }

    /** Also what its shell is still starting for. */
    private boolean isInTerminal(@Nullable AssistantJob.Step step) {
        if (step == null || step.workspace != null || step.state == AssistantJob.State.ASKING
            || step.state == AssistantJob.State.REFUSED) return false;
        return step.kind == AssistantJob.Kind.COMMAND || step.kind == AssistantJob.Kind.PROGRAM
            && shells.takesPrograms(chatId);
    }

    private boolean worksInTerminal() {
        if (job != null) for (AssistantJob.Step step : job.steps) if (isInTerminal(step)) return true;
        return false;
    }

    private void open() {
        TerminalSession shell = shells.shellOf(chatId);
        // The step is told of a moment before its shell is started: that is told as well.
        if (shell == null) return;
        // Another chat's may still be seen going.
        if (window.shell() != shell) letShellGo();
        if (!shells.show(shell, window)) return;
        window.setShell(shell);
        open = true;
        changed.run();
    }

    /** A short answer may end before its shell has started: what it ran is seen first. */
    private void closeLater() {
        if (++lingered <= LINGERS_MOST && shells.isPrinting(chatId)) main.postDelayed(close, LINGER_MS);
        else close();
    }

    private void end() {
        lingered = 0;
        working = false;
        messageId = 0L;
        main.removeCallbacks(look);
        if (!open) {
            bot.setBearing(null);
            return;
        }
        watch.onEnd();
        if (!usersWish) main.postDelayed(close, LINGER_MS);
    }

    private void close() {
        working = false;
        messageId = 0L;
        main.removeCallbacks(look);
        main.removeCallbacks(close);
        bot.setBearing(null);
        shut();
    }

    private void shut() {
        if (!open) return;
        open = false;
        bot.setBearing(null);
        watch.forget();
        changed.run();
    }

    /** The shell went to a Workspace: the page lets go of it at once. */
    void letGo() {
        usersWish = false;
        close();
        letShellGo();
    }

    /** The chat was drawn: a terminal that has no place in it any more is let go of. Until then its picture is seen going. */
    void onDrawn() {
        if (!open) letShellGo();
    }

    private void letShellGo() {
        TerminalSession shell = window.shell();
        window.setShell(null);
        if (shell != null) shells.hide(shell, window);
    }

    private void look() {
        TerminalEmulator screen = screen();
        if (screen == null || !shown || !working || !open) return;
        watch.look(screen, now());
        main.postDelayed(look, LOOK_MS);
    }

    private static long now() {
        return SystemClock.uptimeMillis();
    }
}
