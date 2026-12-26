package com.termux.app.terminal;

import androidx.annotation.NonNull;

import com.termux.terminal.TerminalContent;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds keyboard-addressable URLs, paths, hashes, and source line references. */
final class TerminalHintsModel {

    static final int MAX_HINTS = 36;
    /** How many rows are read at a time, from the bottom of the screen up: a few screens. */
    static final int BLOCK_ROWS = 256;
    private static final String LABELS = "asdfghjklqwertyuiopzxcvbnm1234567890";

    enum Type { URL, LINE, PATH, HASH }

    static final class Hint {
        final char label;
        final Type type;
        final String value;

        Hint(char label, Type type, String value) {
            this.label = label;
            this.type = type;
            this.value = value;
        }
    }

    private static final Pattern URL = Pattern.compile(
        "(?i)(?:\\b(?:https?|ftps?|mailto|tel|sms|geo):[^\\s<>\\\"']+)");
    private static final Pattern LINE = Pattern.compile(
        "(?<![\\w])(?:(?:~?/|\\.{1,2}/)?[\\w.@%+=~-]+(?:/[\\w.@%+=~-]+)*|"
            + "[\\w.@%+=~-]+\\.[A-Za-z0-9]{1,12}):\\d+(?::\\d+)?");
    private static final Pattern PATH = Pattern.compile(
        "(?<![\\w])(?:(?:~?/|\\.{1,2}/)[\\w.@%+,=:~-]+(?:/[\\w.@%+,=:~-]+)*|"
            + "[\\w.@%+=~-]+(?:/[\\w.@%+,=:~-]+)+|"
            + "[\\w.@%+=~-]+\\.(?:java|kt|kts|py|js|ts|tsx|jsx|go|rs|c|cc|cpp|h|hpp|"
            + "sh|bash|zsh|fish|md|txt|json|ya?ml|toml|xml|gradle|properties))",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern HASH = Pattern.compile(
        "(?<![A-Fa-f0-9])[A-Fa-f0-9]{7,64}(?![A-Fa-f0-9])");

    private TerminalHintsModel() {}

    /**
     * The hints nearest the end of what a terminal holds: each value once, labelled from its last
     * appearance backwards. It is read a block of whole lines at a time from the bottom up, and only
     * until the labels run out, so what a long history costs is the few screens that fill them.
     */
    @NonNull
    static List<Hint> extract(@NonNull TerminalContent content) {
        List<Hint> hints = new ArrayList<>();
        Set<String> values = new HashSet<>();
        int oldest = -content.historyRows();
        int end = content.screenRows();
        while (end > oldest && hints.size() < MAX_HINTS) {
            int top = Math.max(oldest, end - BLOCK_ROWS);
            while (top > oldest && continues(content, top)) top--;
            addHints(content.text(0, top, content.columns(), end - 1, true, true), hints, values);
            end = top;
        }
        return hints;
    }

    /** Whether {@code row} goes on with the line of the row above it. */
    private static boolean continues(TerminalContent content, int row) {
        return content.text(0, row - 1, content.columns(), row, true, true).indexOf('\n') < 0;
    }

    /** Adds the hints of {@code text}, which lies above the text of those already there. */
    private static void addHints(String text, List<Hint> hints, Set<String> values) {
        List<Candidate> candidates = new ArrayList<>();
        // The types in order of priority: a match that touches an earlier type's is a part of it
        // (/example inside https://example) and is left out.
        BitSet taken = new BitSet(text.length());
        collect(text, LINE, Type.LINE, taken, candidates);
        collect(text, URL, Type.URL, taken, candidates);
        collect(text, PATH, Type.PATH, taken, candidates);
        collect(text, HASH, Type.HASH, taken, candidates);
        Collections.sort(candidates, Comparator.comparingInt((Candidate c) -> c.start).reversed());
        for (Candidate candidate : candidates) {
            if (hints.size() == MAX_HINTS) return;
            if (!values.add(candidate.type + "\u0000" + candidate.value)) continue;
            hints.add(new Hint(LABELS.charAt(hints.size()), candidate.type, candidate.value));
        }
    }

    private static void collect(String text, Pattern pattern, Type type, BitSet taken,
                                List<Candidate> output) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            String value = trimTrailingPunctuation(matcher.group());
            int start = matcher.start(), end = start + value.length();
            if (value.isEmpty() || anyTaken(taken, start, end)) continue;
            taken.set(start, end);
            output.add(new Candidate(type, value, start));
        }
    }

    private static boolean anyTaken(BitSet taken, int start, int end) {
        for (int i = start; i < end; i++) if (taken.get(i)) return true;
        return false;
    }

    private static String trimTrailingPunctuation(String value) {
        while (!value.isEmpty()) {
            char last = value.charAt(value.length() - 1);
            if (last == '.' || last == ',' || last == ';' || last == ')' || last == ']')
                value = value.substring(0, value.length() - 1);
            else break;
        }
        return value;
    }

    private static final class Candidate {
        final Type type;
        final String value;
        final int start;

        Candidate(Type type, String value, int start) {
            this.type = type;
            this.value = value;
            this.start = start;
        }
    }
}
