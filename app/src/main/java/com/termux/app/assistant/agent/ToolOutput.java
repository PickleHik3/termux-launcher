package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;

/**
 * The cut every tool makes of what it returns, so one call cannot fill the model's window. A long
 * text keeps its start and its end, where a program says what it is and what went wrong.
 */
public final class ToolOutput {
    /** The most characters of one result. */
    public static final int MOST_CHARS = 30_000;
    /** The most lines of one result. */
    public static final int MOST_LINES = 2000;

    private ToolOutput() {
    }

    /** {@code text}, or its first fifth and its end with a line between saying how much was left out. */
    @NonNull
    public static String headAndTail(@NonNull String text, int mostChars) {
        if (text.length() <= mostChars) return text;
        int head = mostChars / 5;
        int tail = mostChars - head;
        int headEnd = text.lastIndexOf('\n', head);
        if (headEnd < head / 2) headEnd = head;
        int tailStart = text.indexOf('\n', text.length() - tail);
        if (tailStart < 0 || tailStart > text.length() - tail / 2) tailStart = text.length() - tail;
        return text.substring(0, headEnd) + "\n[... " + (tailStart - headEnd) + " characters left out ...]"
            + (text.charAt(tailStart) == '\n' ? "" : "\n") + text.substring(tailStart);
    }

    /** One line no longer than {@code most}, for lists of matches. */
    @NonNull
    public static String line(@NonNull String line, int most) {
        return line.length() <= most ? line : line.substring(0, most) + " …";
    }
}
