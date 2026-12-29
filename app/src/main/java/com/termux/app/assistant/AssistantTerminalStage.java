package com.termux.app.assistant;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.face.BotDirector;
import com.termux.app.assistant.face.DotSheetView;
import com.termux.app.terminal.HostedFloatSlot;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;


/**
 * Opens the window in the AI page's sheet on the running answer's terminal, and has the small face
 * watch it. It opens where the model asks for it, or the user: work goes on without it, named in the
 * chat. One the model opened closes a moment after the job; one the user opened stays. Closed by
 * hand, or by a scroll of the chat, it stays closed for that answer. Main thread.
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

    /** The finished job stays in view this long. */
    static final long LINGER_MS = 2400L;
    private static final int LINGERS_MOST = 5;
    /** How often the face looks at the screen again while a command runs. */
    static final long LOOK_MS = 300L;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final DotSheetView sheet;
    private final AssistantTerminalWindow window;
    private final BotDirector bot;
    private final Shells shells;
    private final Runnable changed;
    private final AssistantWatch watch;
    private final float[] gaze = new float[2];
    private final Runnable look = this::look;
    private final Runnable close = this::closeLater;

    private boolean shown, wasShown;
    /** What {@link #canShow} last found of the window. */
    private boolean toldInView;
    private long chatId, messageId;
    /** The answer the user closed the window in; and whether the user opened the one that is. */
    private long dismissed;
    private boolean usersWish;
    private int lingered;
    private boolean working, elsewhere;
    @Nullable private AssistantJob job;

    AssistantTerminalStage(@NonNull DotSheetView sheet, @NonNull AssistantTerminalWindow window, @NonNull BotDirector bot,
                           @NonNull Shells shells, @NonNull Runnable changed) {
        this.sheet = sheet;
        this.window = window;
        this.bot = bot;
        this.shells = shells;
        this.changed = changed;
        watch = new AssistantWatch(new AssistantWatch.Face() {
            @Override public void lookAt(float col, float row) {
                TerminalEmulator screen = screen();
                if (screen == null) return;
                AssistantTerminalStage.this.sheet.lookTo(window.textX(screen, col), window.textY(screen, row), gaze);
                bot.lookAt(gaze[0], gaze[1]);
            }

            @Override public void lookUp() {
                bot.lookUp();
            }

            @Override public void show(@NonNull BotDirector.Bearing bearing) {
                bot.setBearing(bearing);
            }
        });
        sheet.setWindowView(window);
        sheet.setWindowListener(new DotSheetView.WindowListener() {
            @Override public void onWindowSettled(boolean open) {
                onSettled(open);
            }

            @Override public void onWindowRoomChanged() {
                // Turned upright with the command still running: the window comes back.
                if (working) render(chatId, messageId, job);
                changed.run();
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
        // What the page finds running when it comes is shown as it is: it began while nobody looked.
        wasShown = false;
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
        close(false);
    }

    /** The open chat, and the answer being written in it with what it has done in the terminal; 0 and null for none. */
    void render(long openChat, long answer, @Nullable AssistantJob job) {
        if (!shown) return;
        boolean first = !wasShown;
        wasShown = true;
        if (openChat != chatId) {
            chatId = openChat;
            usersWish = false;
            if (sheet.isWindowOpen()) close(!first);
        }
        AssistantJob.Step step = answer == 0L || job == null ? null : job.last();
        if (step == null) {
            if (working) end();
            // The wish was for that window; the next answer's is its own.
            if (!sheet.isWindowOpen()) usersWish = false;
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
        if (worksInTerminal() && (usersWish || job.isShown() && dismissed != answer) && !sheet.isWindowOpen()) open(!first);
        if (!sheet.isWindowOpen()) return;
        window.setFolder(folderOf(step));
        sheet.followText();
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

    /** Whether the window can be opened on what this answer does now. */
    boolean canShow(long answer) {
        toldInView = sheet.isWindowInView();
        return working && !elsewhere && messageId == answer && !sheet.isWindowOpen()
            && sheet.hasWindowRoom() && worksInTerminal() && shells.shellOf(chatId) != null;
    }

    /** Whether what the newest step prints is seen in the window, or would be once that is opened. */
    boolean takes(long answer) {
        return job != null && isInTerminal(job.last()) && (sheet.isWindowOpen() || canShow(answer));
    }

    /** The user wants to see it. */
    void show() {
        usersWish = true;
        dismissed = 0L;
        if (working) render(chatId, messageId, job);
        changed.run();
    }

    /** The user is done with it, or reads on in the chat: the face takes it back. */
    void dismiss() {
        usersWish = false;
        if (!sheet.isWindowOpen()) return;
        dismissed = messageId;
        main.removeCallbacks(close);
        bot.setBearing(null);
        watch.forget();
        sheet.closeWindow(true);
        changed.run();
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

    private void open(boolean moving) {
        TerminalSession shell = shells.shellOf(chatId);
        // The step is told of a moment before its shell is started: that is told as well.
        if (shell == null || !sheet.hasWindowRoom() || !shells.show(shell, window)) return;
        window.setShell(shell);
        sheet.openWindow(moving);
        changed.run();
    }

    /** A short answer may end before its shell has started: what it ran is seen first. */
    private void closeLater() {
        if (++lingered <= LINGERS_MOST && shells.isPrinting(chatId)) main.postDelayed(close, LINGER_MS);
        else close(true);
    }

    private void end() {
        lingered = 0;
        working = false;
        messageId = 0L;
        main.removeCallbacks(look);
        if (!sheet.isWindowOpen()) {
            bot.setBearing(null);
            return;
        }
        watch.onEnd();
        if (!usersWish) main.postDelayed(close, LINGER_MS);
    }

    private void close(boolean moving) {
        working = false;
        messageId = 0L;
        main.removeCallbacks(look);
        main.removeCallbacks(close);
        bot.setBearing(null);
        watch.forget();
        if (window.shell() == null) return;
        sheet.closeWindow(moving);
        changed.run();
    }

    /** The shell went to a Workspace: the page lets go of it at once. */
    void letGo() {
        usersWish = false;
        close(false);
    }

    private void onSettled(boolean open) {
        if (open || sheet.isWindowOpen()) return;
        // Also with no room left for it, the phone on its side: the large face watches nothing.
        bot.setBearing(null);
        watch.forget();
        TerminalSession shell = window.shell();
        window.setShell(null);
        if (shell != null) shells.hide(shell, window);
    }

    private void look() {
        TerminalEmulator screen = screen();
        if (screen == null || !shown || !working) return;
        sheet.followText();
        // A keyboard may have taken its room, or given it back.
        if (toldInView != sheet.isWindowInView()) changed.run();
        watch.look(screen, now());
        main.postDelayed(look, LOOK_MS);
    }

    private static long now() {
        return SystemClock.uptimeMillis();
    }
}
