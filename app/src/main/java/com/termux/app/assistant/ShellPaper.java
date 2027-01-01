package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TextStyle;

import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;

/**
 * The chat's own shell as what a program prints is laid on: it stands at its prompt and knows nothing
 * of it, and is given an Enter after it for the next prompt. Nothing else is ever typed for a program.
 */
final class ShellPaper implements AssistantShown.Paper {

    private final Supplier<CommandShell> opens;
    private final AssistantShown of;
    private final MainCalls main;
    @Nullable private CommandShell shell;
    private long typedMs;

    /** {@code opens}: the chat's shell at its prompt, null when there can be none; may block. */
    ShellPaper(@NonNull Supplier<CommandShell> opens, @NonNull AssistantShown of, @NonNull MainCalls main) {
        this.opens = opens;
        this.of = of;
        this.main = main;
    }

    @Override
    public boolean open() {
        CommandShell at = opens.get();
        if (at == null || !at.standsEmpty()) return false;
        shell = at;
        return Boolean.TRUE.equals(main.call(() -> {
            typedMs = at.session.getLastTypedUptimeMs();
            if (of.isDropped()) return false;
            at.session.setShellWaits(true);
            return true;
        }));
    }

    @Override
    public boolean print(@NonNull String text) {
        return Boolean.TRUE.equals(main.call(() -> {
            if (!untouched()) return left();
            lay(text);
            return true;
        }));
    }

    @Override
    public boolean begin(@NonNull String command) {
        return Boolean.TRUE.equals(main.call(() -> {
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
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        shell.session.printToScreen(bytes, bytes.length);
    }

    @Override
    public void close(@Nullable Integer exit, long ms) {
        boolean next = Boolean.TRUE.equals(main.call(() -> {
            if (!untouched()) return left();
            boolean whole = shell.session.getEmulator().getCursorCol() == 0;
            // The shell begins the line of its next prompt itself.
            lay("\033[0m" + (whole ? "" : "\r\n") + TerminalStep.foot(exit, ms));
            shell.session.write("\r");
            return true;
        }));
        if (!next || !MainCalls.sleep(CommandShell.LOOK_MS)) return;
        // At its next prompt it may draw that again.
        main.call(this::left);
        shell.settle();
    }

    /** False, for whoever asks whether the shell is still this program's to print on. */
    private boolean left() {
        shell.session.setShellWaits(false);
        return false;
    }

    /** The user may have taken it to a Workspace meanwhile; once they type there it is left alone. */
    private boolean untouched() {
        TerminalSession session = shell.session;
        return !of.isDropped() && session.isRunning() && session.getEmulator() != null && session.getLastTypedUptimeMs() == typedMs;
    }
}
