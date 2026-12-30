package com.termux.app.assistant;

import androidx.annotation.NonNull;

import com.termux.terminal.TerminalContent;
import com.termux.terminal.TerminalEmulator;

/**
 * Looks for a text in what a command prints while it runs ({@code launcherctl wait --for}). A look comes every tenth
 * of a second on the main thread, for minutes, so each reads the screen and what scrolled off it since the last, and
 * nothing when the terminal stands as it did. The one look at everything is the first, and that at the end.
 */
final class AssistantTextWatch {
    /** A command of several lines is told from its output only in a read of everything, which is made this often. */
    private static final long WHOLE_MS = 1_000L;

    @NonNull private final String text;
    @NonNull private String stands = "";
    /** The row the last look ended at, counted from the first the terminal ever had; -1 before the first look. */
    private long row = -1L;
    private long wholeMs;

    AssistantTextWatch(@NonNull String text) {
        this.text = text;
    }

    /** Whether {@code command} has printed the text by now. {@code whole} reads all it printed; {@code over}: it has ended. */
    boolean finds(@NonNull TerminalEmulator emulator, @NonNull String command, boolean over,
                  @NonNull java.util.function.Supplier<String> whole, long nowMs) {
        if (over || row < 0L || emulator.isAlternateBufferActive()) {
            wholeMs = nowMs;
            look(emulator);
            return whole.get().contains(text);
        }
        boolean lines = command.indexOf('\n') >= 0;
        if (lines && nowMs - wholeMs < WHOLE_MS) return false;
        long since = row;
        if (!look(emulator)) return false;
        if (lines) {
            wholeMs = nowMs;
            return whole.get().contains(text);
        }
        // The line it was typed on may still be in view, and holds the words of "echo ready".
        String typed = AssistantShellText.start(command);
        for (String line : AssistantShellText.sinceRow(emulator, since).split("\n")) {
            if (line.contains(text) && !line.contains(typed)) return true;
        }
        return false;
    }

    /** Notes how the terminal stands; false when as before. */
    private boolean look(@NonNull TerminalEmulator emulator) {
        TerminalContent content = emulator.getContent();
        row = content.rowIndex(emulator.getCursorRow());
        String now = row + " " + emulator.getCursorCol() + " " + AssistantShellText.tail(emulator, 1);
        boolean moved = !now.equals(stands);
        stands = now;
        return moved;
    }
}
