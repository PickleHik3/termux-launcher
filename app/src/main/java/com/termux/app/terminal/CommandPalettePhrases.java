package com.termux.app.terminal;

import androidx.annotation.NonNull;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * How strongly a typed query names a plain-language phrase: an action's synonyms, a setting's
 * words, a guide section's "asked as" lines. Strict on purpose: a weak match shows nothing.
 * Words found apart in a sentence have to be more than half of it, so two words somewhere in a
 * long one are not a match; a single word has to be at least half of the phrase it starts. Words
 * are compared without case or accents, by their beginnings, so a word still being typed counts.
 * Pure, so it is unit-tested without the app.
 */
final class CommandPalettePhrases {

    static final int NONE = 0;
    /** Every word of the query is in the phrase, or the whole phrase is in the query. */
    static final int WORDS = 1;
    /** The query is how the phrase starts. */
    static final int START = 2;
    /** The query is the phrase. */
    static final int EXACT = 3;

    /** Shorter queries name too much to be a phrase. */
    static final int MIN_QUERY_LETTERS = 4;

    /** Words that say nothing about what is meant, in the app's six languages. */
    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
        ("a an the is are my me i you your it its this that of to do does can could how what "
            + "please why when where so than for with from and or if be been there then very "
            + "some any get cant dont isnt wont doesnt "
            + "o os um uma de da das dos meu minha como "
            + "le la les un une des du mon ma mes comment je "
            + "el los las una del mi mis "
            + "der die das ein eine mein meine wie ich "
            + "как мой моя мои мне я").split(" ")));

    private CommandPalettePhrases() {}

    /** The words of {@code text} that carry meaning: lower case, accents dropped. */
    @NonNull
    static List<String> words(@NonNull String text) {
        // "can't" is one word, not "can" and a "t" that begins "text".
        String folded = Normalizer.normalize(
            text.toLowerCase(Locale.ROOT).replaceAll("n['’]t\\b", "nt"), Normalizer.Form.NFD);
        List<String> words = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        for (int i = 0; i <= folded.length(); i++) {
            char c = i < folded.length() ? folded.charAt(i) : ' ';
            if (Character.getType(c) == Character.NON_SPACING_MARK) continue;
            if (Character.isLetterOrDigit(c)) {
                word.append(c);
            } else if (word.length() > 0) {
                String done = word.toString();
                if (!STOP_WORDS.contains(done)) words.add(done);
                word.setLength(0);
            }
        }
        return words;
    }

    private static int letters(@NonNull List<String> words) {
        int letters = 0;
        for (String word : words) letters += word.length();
        return letters;
    }

    /** The strength of {@code query} against one {@code phrase}, both from {@link #words}. */
    static int score(@NonNull List<String> query, @NonNull List<String> phrase) {
        if (query.isEmpty() || phrase.isEmpty() || letters(query) < MIN_QUERY_LETTERS) return NONE;
        if (query.equals(phrase)) return EXACT;
        if ((query.size() >= 2 || phrase.size() <= 2) && startsAs(query, phrase)) return START;
        // One word alone names a phrase only by being how it starts, which the line above tried.
        if (query.size() >= 2 && query.size() * 2 > phrase.size() && allBegin(query, phrase))
            return WORDS;
        // "my text is too small" holds the whole of "too small".
        if (phrase.size() >= 2 && query.containsAll(phrase)) return WORDS;
        return NONE;
    }

    /** The best {@link #score} over {@code phrases}. */
    static int best(@NonNull List<String> query, @NonNull List<List<String>> phrases) {
        int best = NONE;
        for (List<String> phrase : phrases) best = Math.max(best, score(query, phrase));
        return best;
    }

    /** Whether {@code wanted} is how {@code word} begins; a plural also finds its singular. */
    static boolean begins(@NonNull String word, @NonNull String wanted) {
        return word.startsWith(wanted) || (wanted.length() == word.length() + 1
            && word.length() >= 3 && wanted.endsWith("s") && wanted.startsWith(word));
    }

    private static boolean startsAs(@NonNull List<String> query, @NonNull List<String> phrase) {
        if (query.size() > phrase.size()) return false;
        for (int i = 0; i < query.size(); i++)
            if (!begins(phrase.get(i), query.get(i))) return false;
        return true;
    }

    /** Whether each query word begins a different word of {@code words}; one letter begins none. */
    static boolean allBegin(@NonNull List<String> query, @NonNull List<String> words) {
        boolean[] taken = new boolean[words.size()];
        for (String wanted : query) {
            int found = -1;
            for (int i = 0; i < words.size(); i++) {
                if (taken[i] || !begins(words.get(i), wanted)) continue;
                if (words.get(i).equals(wanted)) {
                    found = i;
                    break;
                }
                if (found < 0 && wanted.length() > 1) found = i;
            }
            if (found < 0) return false;
            taken[found] = true;
        }
        return true;
    }

    /** Whether the query's words begin words of {@code text} one right after the other. */
    static boolean beginRun(@NonNull List<String> query, @NonNull List<String> text) {
        for (int at = 0; at + query.size() <= text.size(); at++) {
            if (startsAs(query, text.subList(at, text.size()))) return true;
        }
        return false;
    }

    /** Each of {@code texts} as its words, the ones without any left out. */
    @NonNull
    static List<List<String>> phrases(@NonNull Iterable<String> texts) {
        List<List<String>> phrases = new ArrayList<>();
        for (String text : texts) {
            List<String> words = words(text);
            if (!words.isEmpty()) phrases.add(words);
        }
        return phrases;
    }
}
