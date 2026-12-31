package com.termux.app.assistant;

import androidx.annotation.NonNull;

import java.util.regex.Pattern;

/** The first line of what an answer says at its end, plain: for a place with one line to say how it went. */
final class FirstWords {

    private static final Pattern LEADS = Pattern.compile("^(?:#{1,6}|>|[-*+]|\\d{1,3}[.)])\\s+");
    private static final Pattern LINK = Pattern.compile("!?\\[([^\\]]*)\\]\\([^)]*\\)");
    private static final Pattern MARKS = Pattern.compile("\\*\\*|__|`");

    private FirstWords() {
    }

    /** Of {@code text} what comes after its first {@code from} characters, which were there before the last step; "" for nothing. */
    @NonNull
    static String of(@NonNull String text, int from) {
        boolean code = false;
        for (String line : text.substring(Math.min(from, text.length())).split("\n")) {
            String said = line.trim();
            if (said.startsWith("```")) {
                code = !code;
                continue;
            }
            // A rule, or a table's: no words.
            if (code || said.isEmpty() || said.startsWith("|") || said.matches("[-*_=\\s]+")) continue;
            String plain = MARKS.matcher(LINK.matcher(LEADS.matcher(said).replaceFirst("")).replaceAll("$1")).replaceAll("").trim();
            if (!plain.isEmpty()) return plain;
        }
        return "";
    }
}
