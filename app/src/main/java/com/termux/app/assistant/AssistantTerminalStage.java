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
 * Opens the window in the AI page's sheet while the running answer works in its terminal, and has
 * the small face watch it: the sheet opens with the first command, stays while the job goes on, and
 * closes a moment after it. Main thread.
 */
final class AssistantTerminalStage {

    /** The chats' shells, as the page needs them. */
    interface Shells {
        @Nullable TerminalSession shellOf(long chatId);

        /** Told when a chat's shell has just been started; null to stop. */
        void setOpened(@Nullable Runnable opened);

        /** Draws a shell in {@code slot}; false when a Workspace has it. */
        boolean show(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot);

        /** Takes it out again; it runs on. */
        void hide(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot);
    }

    /** The finished job stays in view this long. */
    static final long LINGER_MS = 2400L;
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
    private final Runnable close = () -> close(true);

    private boolean shown, wasShown;
    /** What {@link #shows} last said of the window. */
    private boolean toldInView;
    private long chatId, messageId;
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
            if (working) render(chatId, messageId, job);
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
            if (sheet.isWindowOpen()) close(!first);
        }
        AssistantJob.Step step = answer == 0L || job == null ? null : job.last();
        if (step == null) {
            if (working) end();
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
        if (job.ran() > 0 && !sheet.isWindowOpen()) open(!first);
        if (!sheet.isWindowOpen()) return;
        sheet.followText();
        watch.onStep(step, screen(), now());
        // Between two commands too: the model may read on what still runs.
        if (step.state != AssistantJob.State.ASKING) main.postDelayed(look, LOOK_MS);
    }

    /** Whether the window shows the job of this answer; {@link #changed} runs when that is no longer so. */
    boolean shows(long answer) {
        toldInView = sheet.isWindowInView();
        return working && !elsewhere && messageId == answer && toldInView;
    }

    private void open(boolean moving) {
        TerminalSession shell = shells.shellOf(chatId);
        // The step is told of a moment before its shell is started: that is told as well.
        if (shell == null || !sheet.hasWindowRoom() || !shells.show(shell, window)) return;
        window.setShell(shell);
        sheet.openWindow(moving);
        changed.run();
    }

    private void end() {
        working = false;
        messageId = 0L;
        main.removeCallbacks(look);
        if (!sheet.isWindowOpen()) {
            bot.setBearing(null);
            return;
        }
        watch.onEnd();
        main.postDelayed(close, LINGER_MS);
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
