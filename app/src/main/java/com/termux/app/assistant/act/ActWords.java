package com.termux.app.assistant.act;

import androidx.annotation.NonNull;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The words of {@code assets/assistant/act-words.txt}, and whether a text has one of them. */
public final class ActWords {
    public enum Kind { SEND, CALL, BUY, DELETE, SET, YES, SEARCH, CLOSED }

    private final Map<Kind, List<String>> words = new EnumMap<>(Kind.class);

    public ActWords(@NonNull Reader from) throws IOException {
        for (Kind kind : Kind.values()) words.put(kind, new ArrayList<>());
        try (BufferedReader in = new BufferedReader(from)) {
            for (String line; (line = in.readLine()) != null; ) {
                int colon = line.indexOf(':');
                if (line.startsWith("#") || colon < 0) continue;
                List<String> into = words.get(Kind.valueOf(line.substring(0, colon).trim().toUpperCase(Locale.ROOT)));
                for (String word : line.substring(colon + 1).split(",")) {
                    if (into != null && !word.trim().isEmpty() && !into.contains(word.trim())) into.add(word.trim());
                }
            }
        }
    }

    /** Whether one of them stands in {@code text}: as a word of its own, or anywhere in a script that has no spaces. */
    public boolean in(@NonNull Kind kind, @NonNull String text) {
        String in = text.toLowerCase(Locale.ROOT);
        for (String word : words.get(kind)) {
            for (int at = in.indexOf(word); at >= 0; at = in.indexOf(word, at + 1)) {
                if (unspaced(word.charAt(0)) || ends(in, at - 1) && ends(in, at + word.length())) return true;
            }
        }
        return false;
    }

    private static boolean ends(String in, int at) {
        return at < 0 || at >= in.length() || !Character.isLetter(in.charAt(at)) && Character.getType(in.charAt(at)) != Character.NON_SPACING_MARK
            && Character.getType(in.charAt(at)) != Character.COMBINING_SPACING_MARK;
    }

    private static boolean unspaced(char c) {
        Character.UnicodeScript script = Character.UnicodeScript.of(c);
        return script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA
            || script == Character.UnicodeScript.HANGUL;
    }
}
