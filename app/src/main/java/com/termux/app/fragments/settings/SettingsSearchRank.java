package com.termux.app.fragments.settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * How well a Settings search matches one entry: the one ranking, read by the search that ships
 * ({@code TrmxSettingsSearch}) and by {@link SettingsSearchIndex}'s own. Pure text in, a rank out.
 * Every argument is lower case already.
 */
public final class SettingsSearchRank {

    /** No match. */
    public static final int NONE = -1;
    /** The title is the query. */
    public static final int TITLE = 0;
    /** The title starts with the query. */
    public static final int TITLE_START = 1;
    /** A later word of the title starts with the query. */
    public static final int WORD_START = 2;
    /** The query is somewhere in the title. */
    public static final int IN_TITLE = 3;
    /** Every word of the query is in the title or in the entry's other words. */
    public static final int IN_WORDS = 4;

    /** A plural shorter than this is left alone: "gps", "bus". */
    private static final int MIN_PLURAL_LENGTH = 4;

    private SettingsSearchRank() {}

    /**
     * The query without its plural "s", or null when it is no plural worth trying. Call once per
     * search and hand it to {@link #of}.
     */
    @Nullable
    public static String singularOf(@NonNull String query) {
        if (query.length() < MIN_PLURAL_LENGTH || !query.endsWith("s") || query.endsWith("ss")) return null;
        return query.substring(0, query.length() - 1);
    }

    /**
     * The rank of an entry for {@code query}, {@link #TITLE} best.
     *
     * @param otherWords what else finds the entry: its summary and the words people use for it
     * @param singular   {@link #singularOf} of {@code query}
     * @param queryWords {@code query} split on spaces; all must match for {@link #IN_WORDS}
     */
    public static int of(@NonNull String title, @NonNull String otherWords, @NonNull String query,
                         @Nullable String singular, @NonNull String[] queryWords) {
        int rank = inTitle(title, query);
        // A plural also finds its singular, as a whole word only: "corners" finds Corner radius
        // where the title starts with it, and "keys" does not find Keyboard.
        if (singular != null && rank != TITLE && rank != TITLE_START) {
            int whole = wholeWord(title, singular);
            if (whole != NONE && (rank == NONE || whole < rank)) rank = whole;
        }
        if (rank != NONE) return rank;
        for (String word : queryWords) {
            if (!title.contains(word) && !otherWords.contains(word)) return NONE;
        }
        return IN_WORDS;
    }

    private static int inTitle(@NonNull String title, @NonNull String query) {
        if (title.equals(query)) return TITLE;
        if (title.startsWith(query)) return TITLE_START;
        if (title.contains(" " + query)) return WORD_START;
        if (title.contains(query)) return IN_TITLE;
        return NONE;
    }

    /** {@link #TITLE_START} or {@link #WORD_START} where {@code word} stands in the title as a whole word. */
    private static int wholeWord(@NonNull String title, @NonNull String word) {
        int at = title.indexOf(word);
        while (at >= 0) {
            int end = at + word.length();
            boolean startsWord = at == 0 || title.charAt(at - 1) == ' ';
            boolean endsWord = end == title.length() || !Character.isLetterOrDigit(title.charAt(end));
            if (startsWord && endsWord) return at == 0 ? TITLE_START : WORD_START;
            at = title.indexOf(word, at + 1);
        }
        return NONE;
    }
}
