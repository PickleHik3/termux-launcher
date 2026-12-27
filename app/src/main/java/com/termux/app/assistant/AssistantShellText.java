package com.termux.app.assistant;

import androidx.annotation.NonNull;

import com.termux.terminal.TerminalContent;
import com.termux.terminal.TerminalEmulator;

/** What a terminal's last command printed, read between the shell's prompts. Read on the main thread. */
final class AssistantShellText {

    /** The most rows of a command's output that are read: its end. */
    static final int ROWS_MOST = 400;
    /** The rows a prompt may take before the command, as the two-line ones do. */
    private static final int PROMPT_LINES_MOST = 4;

    private AssistantShellText() {
    }

    /**
     * What {@code command}, the last one typed, printed. {@code ended}: the shell is at a new
     * prompt, which is left out. A shell that marks no prompts gives its last lines, from the
     * command on where it is found.
     */
    @NonNull
    static String output(@NonNull TerminalEmulator emulator, @NonNull String command, boolean ended) {
        TerminalContent content = emulator.getContent();
        int bottom = content.screenRows() - 1;
        int until = bottom;
        int from = emulator.findPromptRow(bottom + 1, true);
        if (ended && from != Integer.MIN_VALUE) {
            until = from - 1;
            from = emulator.findPromptRow(from, true);
        }
        boolean marked = from != Integer.MIN_VALUE;
        int first = Math.max(-content.historyRows(), until - ROWS_MOST + 1);
        boolean cut = marked && from < first;
        if (!marked || cut) from = first;
        if (until < from) return "";
        String text = content.text(0, from, content.columns(), until, true, false);
        // Its own line went out at the top: all that is left is output.
        return cut ? trimmed(text) : withoutCommand(text, command, marked, ended);
    }

    /** {@code text} after the line {@code command} was typed on; a command of several lines takes as many. */
    @NonNull
    private static String withoutCommand(@NonNull String text, @NonNull String command, boolean atTop, boolean ended) {
        String[] lines = text.split("\n", -1);
        String[] typed = command.trim().split("\n");
        String start = typed[0].trim();
        if (start.length() > 24) start = start.substring(0, 24);
        int at = -1;
        if (atTop) {
            for (int i = 0; i < Math.min(PROMPT_LINES_MOST, lines.length) && at < 0; i++) {
                if (lines[i].contains(start)) at = i;
            }
            if (at < 0) at = 0;
        } else {
            for (int i = lines.length - 1; i >= 0 && at < 0; i--) if (lines[i].contains(start)) at = i;
            if (at < 0) return trimmed(text);
        }
        int next = Math.min(lines.length, at + typed.length), end = lines.length;
        if (!atTop && ended) {
            // No mark says where the new prompt is: it is the last line, and reads as the one before the command did.
            while (end > next && lines[end - 1].trim().isEmpty()) end--;
            String prompt = lines[at].substring(0, lines[at].indexOf(start)).trim();
            if (end > next && !prompt.isEmpty() && lines[end - 1].trim().equals(prompt)) end--;
        }
        return trimmed(String.join("\n", java.util.Arrays.asList(lines).subList(next, end)));
    }

    /** The cursor's row, counted from the first line kept. */
    static long cursorRow(@NonNull TerminalEmulator emulator) {
        return emulator.getContent().historyRows() + (long) emulator.getCursorRow();
    }

    /** What stands from {@code row} ({@link #cursorRow}) on, {@code most} lines of it; a full-screen program's whole screen. */
    @NonNull
    static String since(@NonNull TerminalEmulator emulator, long row, int most) {
        TerminalContent content = emulator.getContent();
        int bottom = content.screenRows() - 1;
        long from = row - content.historyRows();
        if (emulator.isAlternateBufferActive() || from > emulator.getCursorRow()) return tail(emulator, most);
        int first = (int) Math.max(from, Math.max(-content.historyRows(), bottom - most + 1));
        return trimmed(content.text(0, first, content.columns(), bottom, true, false));
    }

    /** The last {@code count} lines with something under them. */
    @NonNull
    static String tail(@NonNull TerminalEmulator emulator, int count) {
        TerminalContent content = emulator.getContent();
        int bottom = content.screenRows() - 1;
        int from = Math.max(-content.historyRows(), bottom - count - content.screenRows() + 1);
        String[] lines = trimmed(content.text(0, from, content.columns(), bottom, true, false)).split("\n");
        int first = Math.max(0, lines.length - count);
        return String.join("\n", java.util.Arrays.asList(lines).subList(first, lines.length));
    }

    /** Without blank lines at either end or spaces at a line's. */
    @NonNull
    private static String trimmed(@NonNull String text) {
        return text.replaceAll("[ \\t]+(?=\n|$)", "").replaceAll("^\n+|\n+$", "");
    }
}
