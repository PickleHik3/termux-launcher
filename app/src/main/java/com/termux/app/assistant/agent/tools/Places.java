package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where a piece of text stands in a file, for {@code edit}. A model is shown a file without its {@code \r}, and writes
 * a quote or a dash its own way, so what is not found as it is written is looked for with those told apart no more. What
 * is found is always a span of the file itself: nothing around it changes.
 */
final class Places {
    /** Nothing stands there. */
    static final int NONE = -1;
    /** It stands in more places than one. */
    static final int MANY = -2;

    private final String text;
    /** {@link #text} as each looser look sees it; made when first needed. */
    private final Loose[] loose = new Loose[2];

    Places(@NonNull String text) {
        this.text = text;
    }

    /** One look at the text: its signs, and where in the file each begins and ends. */
    private static final class Loose {
        final StringBuilder signs = new StringBuilder();
        final int[] starts;
        final int[] ends;

        Loose(String of, boolean alike) {
            starts = new int[of.length()];
            ends = new int[of.length()];
            for (int i = 0; i < of.length(); i++) {
                char c = of.charAt(i);
                int from = i;
                if (c == '\r' && i + 1 < of.length() && of.charAt(i + 1) == '\n') c = of.charAt(++i);
                if (alike) {
                    c = plain(c);
                    // Spaces at the end of a line are seen by nobody.
                    if (c == '\n') while (signs.length() > 0 && blank(signs.charAt(signs.length() - 1))) signs.setLength(signs.length() - 1);
                }
                starts[signs.length()] = from;
                ends[signs.length()] = i + 1;
                signs.append(c);
            }
        }
    }

    private static boolean blank(char c) {
        return c == ' ' || c == '\t';
    }

    private static char plain(char c) {
        switch (c) {
            case '\u2018': case '\u2019': case '\u201A': case '\u201B':
                return '\'';
            case '\u201C': case '\u201D': case '\u201E': case '\u201F':
                return '"';
            case '\u2010': case '\u2011': case '\u2012': case '\u2013': case '\u2014': case '\u2015': case '\u2212':
                return '-';
            default:
                return c == '\u00A0' || c >= '\u2002' && c <= '\u200A' || c == '\u202F' || c == '\u205F' || c == '\u3000' ? ' ' : c;
        }
    }

    /** The span of {@code old} as {@code {start, end}}; a start of {@link #NONE} or {@link #MANY} where there is not one. */
    @NonNull
    int[] of(@NonNull String old) {
        int[] exact = in(text, old, null);
        if (exact[0] != NONE) return exact;
        for (int i = 0; i < loose.length; i++) {
            boolean alike = i == 1;
            String sought = new Loose(old, alike).signs.toString();
            if (sought.trim().isEmpty()) continue;
            if (loose[i] == null) loose[i] = new Loose(text, alike);
            int[] found = in(loose[i].signs.toString(), sought, loose[i]);
            if (found[0] != NONE) return found;
        }
        return exact;
    }

    private static int[] in(String text, String old, @Nullable Loose loose) {
        int at = text.indexOf(old);
        if (at < 0) return new int[]{NONE, NONE};
        if (text.indexOf(old, at + 1) >= 0) return new int[]{MANY, MANY};
        int last = at + old.length();
        if (loose != null) return new int[]{loose.starts[at], loose.ends[last - 1]};
        // A line's end is taken whole, though only the half of it was named.
        return new int[]{at > 0 && text.charAt(at) == '\n' && text.charAt(at - 1) == '\r' ? at - 1 : at, last};
    }

    /** {@code now} with the line ends the file has where it goes in. */
    @NonNull
    String fitted(@NonNull String now, int at) {
        int line = text.indexOf('\n', at);
        if (line < 0) line = text.lastIndexOf('\n');
        return line > 0 && text.charAt(line - 1) == '\r' ? now.replace("\r\n", "\n").replace("\n", "\r\n") : now;
    }
}
