package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;

/** What a file change shows the user of itself: a few lines, marked as going or coming. */
final class Preview {
    /** The most a card shows of one change; the rest is in the file once it is made. */
    static final int MOST_CHARS = 700;
    private static final int MOST_LINES = 6;

    private Preview() {
    }

    /** The first lines of {@code text}, each after {@code mark}, and a line saying how many more there are. */
    @NonNull
    static String lines(@NonNull String mark, @NonNull String text) {
        String[] lines = text.split("\n", -1);
        int count = lines.length > 0 && lines[lines.length - 1].isEmpty() ? lines.length - 1 : lines.length;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < count && i < MOST_LINES; i++) {
            if (i > 0) out.append('\n');
            out.append(mark).append(lines[i]);
        }
        if (count > MOST_LINES) out.append('\n').append(mark).append("… ").append(count - MOST_LINES).append(" more lines");
        return out.toString();
    }

    @NonNull
    static String cut(@NonNull String text) {
        return text.length() <= MOST_CHARS ? text : text.substring(0, MOST_CHARS) + " …";
    }
}
