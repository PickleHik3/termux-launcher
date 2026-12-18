package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * App…'s search: which of the drawer's apps a query keeps. An app is kept when every word of the
 * query starts a word of its name, or stands in its package name. Pure, so the rule is held by tests.
 */
final class DockAppSearch {

    /** What the search needs of an app: its name and its package. */
    interface Named {
        @NonNull String label();
        @NonNull String packageName();
    }

    private DockAppSearch() {}

    /** The apps of {@code all} that {@code query} keeps, in their order; all of them for no query. */
    @NonNull
    static <T extends Named> List<T> matching(@NonNull List<T> all, @Nullable String query) {
        String[] words = query == null ? new String[0] : query.trim().toLowerCase(Locale.ROOT).split("\\s+");
        if (words.length == 0 || words[0].isEmpty()) return new ArrayList<>(all);
        List<T> out = new ArrayList<>();
        for (T app : all) if (keeps(app, words)) out.add(app);
        return out;
    }

    private static boolean keeps(@NonNull Named app, @NonNull String[] words) {
        String label = app.label().toLowerCase(Locale.ROOT);
        String pkg = app.packageName().toLowerCase(Locale.ROOT);
        for (String word : words) {
            if (!startsAWord(label, word) && !startsAWord(pkg, word)) return false;
        }
        return true;
    }

    /** Whether {@code word} starts {@code text} or any word of it (after a space, dash, dot or bracket). */
    static boolean startsAWord(@NonNull String text, @NonNull String word) {
        int at = text.indexOf(word);
        while (at >= 0) {
            if (at == 0 || !Character.isLetterOrDigit(text.charAt(at - 1))) return true;
            at = text.indexOf(word, at + 1);
        }
        return false;
    }
}
