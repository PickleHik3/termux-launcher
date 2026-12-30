package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;

/** What a file change shows the user of itself: a few lines, marked as going or coming. */
final class Preview {
    /** The most a card shows of one change; the rest is in the file once it is made. */
    static final int MOST_CHARS = 700;
    /** The most of what is saved for every later chat: the user reads all of it before it is. The card scrolls. */
    static final int LASTING_CHARS = 16_000;
    private static final int MOST_LINES = 6, MOST_CHANGED = 12;

    private Preview() {
    }

    /** The first lines of {@code text}, each after {@code mark}, and a line saying how many more there are. */
    @NonNull
    static String lines(@NonNull String mark, @NonNull String text) {
        return lines(mark, text, MOST_LINES);
    }

    /** Every line of {@code text}, each after {@code mark}. */
    @NonNull
    static String all(@NonNull String mark, @NonNull String text) {
        return lines(mark, text, Integer.MAX_VALUE);
    }

    /** What {@code now} changes about {@code old}, without the lines that stay. */
    @NonNull
    static String change(@NonNull String old, @NonNull String now) {
        java.util.List<String> lines = LineDiff.of(old, now).lines;
        if (lines.size() <= MOST_CHANGED) return String.join("\n", lines);
        return String.join("\n", lines.subList(0, MOST_CHANGED)) + "\n" + lines.get(MOST_CHANGED).substring(0, 2)
            + "… " + (lines.size() - MOST_CHANGED) + " more lines";
    }

    private static String lines(String mark, String text, int most) {
        String[] lines = text.split("\n", -1);
        int count = lines.length > 0 && lines[lines.length - 1].isEmpty() ? lines.length - 1 : lines.length;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < count && i < most; i++) {
            if (i > 0) out.append('\n');
            out.append(mark).append(lines[i]);
        }
        if (count > most) out.append('\n').append(mark).append("… ").append(count - most).append(" more lines");
        return out.toString();
    }

    @NonNull
    static String cut(@NonNull String text) {
        return text.length() <= MOST_CHARS ? text : text.substring(0, MOST_CHARS) + " …";
    }

    /** {@link #cut} for what is saved for every later chat, saying how much is not shown. */
    @NonNull
    static String lasting(@NonNull String text) {
        return text.length() <= LASTING_CHARS ? text
            : text.substring(0, LASTING_CHARS) + "\n… " + (text.length() - LASTING_CHARS) + " more characters, not shown";
    }
}
