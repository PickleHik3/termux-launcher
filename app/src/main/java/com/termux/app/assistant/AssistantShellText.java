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
    /** How far up {@link #lastSaid} looks. */
    private static final int ROWS_LOOKED_AT = 6;

    private AssistantShellText() {
    }

    /**
     * What {@code command}, the last one typed, printed. {@code ended}: the shell is at a new
     * prompt, which is left out. A shell that marks no prompts ({@code marks}) gives its last lines,
     * from the command on where it is found behind {@code prompt}, the line it was typed on.
     */
    @NonNull
    static String output(@NonNull TerminalEmulator emulator, @NonNull String command, boolean ended,
                         boolean marks, @NonNull String prompt) {
        return output(emulator, command, ended, marks, prompt, ROWS_MOST);
    }

    /** The same with {@code most} rows of it, the last ones. */
    @NonNull
    static String output(@NonNull TerminalEmulator emulator, @NonNull String command, boolean ended,
                         boolean marks, @NonNull String prompt, int most) {
        TerminalContent content = emulator.getContent();
        int bottom = content.screenRows() - 1;
        int until = bottom;
        int from = marks ? emulator.findPromptRow(bottom + 1, true) : Integer.MIN_VALUE;
        if (ended && from != Integer.MIN_VALUE) {
            until = from - 1;
            from = emulator.findPromptRow(from, true);
        }
        boolean marked = from != Integer.MIN_VALUE;
        int first = Math.max(-content.historyRows(), until - most + 1);
        boolean cut = marked && from < first;
        if (!marked || cut) from = first;
        if (until < from) return "";
        String text = content.text(0, from, content.columns(), until, true, false);
        // Its own line went out at the top: all that is left is output.
        return cut ? trimmed(text) : withoutCommand(text, command, marked, ended, prompt);
    }

    /** What the line {@code command} was typed on is known by. */
    @NonNull
    private static String start(@NonNull String command) {
        String first = command.trim().split("\n")[0].trim();
        return first.length() > 24 ? first.substring(0, 24) : first;
    }

    /** The screen, and over it what scrolled off since the row {@code index} ({@link TerminalContent#rowIndex}) was the last. */
    @NonNull
    static String sinceRow(@NonNull TerminalEmulator emulator, long index) {
        TerminalContent content = emulator.getContent();
        int least = -content.historyRows();
        int from = (int) Math.max(least, Math.min(index - content.rowIndex(0), 0L));
        while (from > least && content.row(from - 1).getLineWrap()) from--;
        return content.text(0, from, content.columns(), content.screenRows() - 1, true, false);
    }

    /** {@code text} after the line {@code command} was typed on; a command of several lines takes as many. */
    @NonNull
    private static String withoutCommand(@NonNull String text, @NonNull String command, boolean atTop, boolean ended,
                                         @NonNull String prompt) {
        String[] lines = text.split("\n", -1);
        String[] typed = command.trim().split("\n");
        String start = start(command);
        int at = -1;
        if (atTop) {
            for (int i = 0; i < Math.min(PROMPT_LINES_MOST, lines.length) && at < 0; i++) {
                if (lines[i].contains(start)) at = i;
            }
            if (at < 0) at = 0;
        } else {
            // What it printed may hold the command's words as well.
            for (int i = lines.length - 1; i >= 0 && at < 0; i--) {
                String line = lines[i].trim();
                if (line.startsWith(prompt) && line.indexOf(start, prompt.length()) >= 0) at = i;
            }
            for (int i = lines.length - 1; i >= 0 && at < 0; i--) if (lines[i].contains(start)) at = i;
            if (at < 0) return trimmed(text);
        }
        int next = Math.min(lines.length, at + typed.length), end = lines.length;
        if (!atTop && ended) {
            // No mark says where the new prompt is: it is the last line, and reads as the one before the command did.
            while (end > next && lines[end - 1].trim().isEmpty()) end--;
            String again = lines[at].substring(0, lines[at].indexOf(start)).trim();
            if (end > next && !again.isEmpty() && lines[end - 1].trim().equals(again)) end--;
        }
        return trimmed(String.join("\n", java.util.Arrays.asList(lines).subList(next, end)));
    }

    /** Where the cursor stands: its row, counted from the first line kept, and the text of that line. */
    static final class Place {
        final long row;
        @NonNull final String line;

        Place(long row, @NonNull String line) {
            this.row = row;
            this.line = line;
        }
    }

    @NonNull
    static Place cursor(@NonNull TerminalEmulator emulator) {
        TerminalContent content = emulator.getContent();
        return new Place(content.historyRows() + (long) emulator.getCursorRow(), row(content, emulator.getCursorRow()));
    }

    @NonNull
    private static String row(@NonNull TerminalContent content, int row) {
        return content.text(0, row, content.columns(), row, false, false).trim();
    }

    /** What stands from {@code place} on, {@code most} lines of it; a full-screen program's whole screen. */
    @NonNull
    static String since(@NonNull TerminalEmulator emulator, @NonNull Place place, int most) {
        TerminalContent content = emulator.getContent();
        if (emulator.isAlternateBufferActive()) return tail(emulator, most);
        int bottom = content.screenRows() - 1;
        int least = Math.max(-content.historyRows(), bottom - most + 1);
        int from = (int) Math.min(place.row - content.historyRows(), emulator.getCursorRow());
        // With the history full its first line moves too, and the place is further up than counted.
        while (from >= least && !row(content, from).startsWith(place.line)) from--;
        return trimmed(content.text(0, Math.max(from, least), content.columns(), bottom, true, false));
    }

    /** The last line a program printed, over the prompt when the shell is at one; "" for none. In letters any font has. */
    @NonNull
    static String lastSaid(@NonNull TerminalEmulator emulator) {
        TerminalContent content = emulator.getContent();
        int until = content.screenRows() - 1;
        if (!emulator.isShellIntegrationCommandRunning()) {
            int prompt = emulator.hasShellIntegration() ? emulator.findPromptRow(until + 1, true) : Integer.MIN_VALUE;
            until = (prompt == Integer.MIN_VALUE ? emulator.getCursorRow() : prompt) - 1;
        }
        for (int row = until, least = Math.max(-content.historyRows(), Math.min(until, emulator.getCursorRow()) - ROWS_LOOKED_AT); row >= least; row--) {
            String said = row(content, row).replaceAll("\\p{Co}+", "").trim();
            if (said.length() > 1) return said;
        }
        return "";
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
