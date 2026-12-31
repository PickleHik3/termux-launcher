package com.termux.app.assistant;

import androidx.annotation.NonNull;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The first line of what an answer says at its end, plain, or the last it said on its way: for a place with a line or two. */
final class FirstWords {

    private static final Pattern LEADS = Pattern.compile("^(?:#{1,6}|>|[-*+]|\\d{1,3}[.)])\\s+");
    private static final Pattern LINK = Pattern.compile("!?\\[([^\\]]*)\\]\\([^)]*\\)");
    private static final Pattern SENTENCE = Pattern.compile("[.!?:…。！？](?=\\s|$)");
    private static final Pattern MARKS = Pattern.compile("\\*\\*|__|`");

    private FirstWords() {
    }

    /** "" where it says nothing in words. */
    @NonNull
    static String of(@NonNull String text) {
        boolean code = false;
        for (String line : text.split("\n")) {
            String said = line.trim();
            if (said.startsWith("```")) {
                code = !code;
                continue;
            }
            // A rule, or a table's: no words.
            if (code || said.isEmpty() || said.startsWith("|") || said.matches("[-*_=\\s]+")) continue;
            String plain = plain(said);
            if (!plain.isEmpty()) return plain;
        }
        return "";
    }

    /** The last paragraph of {@code text}, which may still be being written: only its whole sentences. "" for none. */
    @NonNull
    static String last(@NonNull String text) {
        String last = "";
        boolean code = false;
        int end = text.lastIndexOf('\n');
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String said = lines[i].trim();
            if (said.startsWith("```")) {
                code = !code;
                continue;
            }
            if (code || said.isEmpty() || said.startsWith("|") || said.matches("[-*_=\\s]+")) continue;
            String plain = plain(said);
            // The line being written ends where its last sentence does.
            if (i == lines.length - 1 && end < text.length() - 1) plain = whole(plain);
            if (!plain.isEmpty()) last = plain;
        }
        return last;
    }

    @NonNull
    private static String whole(@NonNull String line) {
        int end = 0;
        for (Matcher each = SENTENCE.matcher(line); each.find(); ) end = each.end();
        return line.substring(0, end).trim();
    }

    @NonNull
    private static String plain(@NonNull String said) {
        return MARKS.matcher(LINK.matcher(LEADS.matcher(said).replaceFirst("")).replaceAll("$1")).replaceAll("").trim();
    }
}
