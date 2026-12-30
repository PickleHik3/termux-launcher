package com.termux.app.assistant;

import androidx.annotation.NonNull;

import com.termux.terminal.TerminalEmulator;

import java.util.function.Supplier;

/**
 * Looks for a text in what a command prints while it runs ({@code launcherctl wait --for}). A look comes every tenth
 * of a second on the main thread, for minutes, so each reads only the screen and what scrolled off it since the last.
 * An earlier command's words, or the command's own line, may stand there as well: where the text is seen, all that the
 * command printed is read, which decides.
 */
final class AssistantTextWatch {
    /** All it printed is read this often at most. */
    private static final long WHOLE_MS = 500L;

    @NonNull private final String text;
    /** What the last look read. */
    @NonNull private String seen = "";
    /** The row the cursor was in at the last look, counted from the first the terminal ever had; -1 before that. */
    private long row = -1L;
    private long wholeMs;
    /** The text was seen, and whose it is has not been read yet. */
    private boolean maybe;

    AssistantTextWatch(@NonNull String text) {
        this.text = text;
    }

    /** Whether the command has printed the text by now. {@code whole} reads all it printed; {@code over}: it has ended. */
    boolean finds(@NonNull TerminalEmulator emulator, boolean over, @NonNull Supplier<String> whole, long nowMs) {
        boolean first = row < 0L;
        if (!first) {
            String now = AssistantShellText.sinceRow(emulator, row);
            if (!now.equals(seen)) maybe |= now.contains(text);
            seen = now;
        }
        row = emulator.getContent().rowIndex(emulator.getCursorRow());
        if (!over && !first && (!maybe || nowMs - wholeMs < WHOLE_MS)) return false;
        maybe = false;
        wholeMs = nowMs;
        return whole.get().contains(text);
    }
}
