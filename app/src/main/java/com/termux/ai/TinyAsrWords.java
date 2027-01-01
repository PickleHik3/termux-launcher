// The method is ContextGraph's of github.com/dkaraush/tinyasr (context.rs), Apache License 2.0.
// See THIRD_PARTY_NOTICES.md.
package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The user's own words as {@link TinyAsrSearch} leans towards them: each piece that carries on one of
 * the words makes a text a little likelier, and what was gained is taken back when the word is not
 * finished. An Aho-Corasick automaton over piece ids; a text's place in it is a {@code state}, 0 to begin.
 */
final class TinyAsrWords {
    /** How much likelier (in log chance) each piece of an own word is taken to be; the source's value for a beam of 4. */
    private static final float GAIN = 1.3f;
    private static final int MAX_PIECES = 12;
    private static final char WORD_START = '▁';

    private static final class Node {
        final Map<Integer, Integer> next = new HashMap<>();
        int fallback;
        /** Gained so far for a word not finished yet. */
        float pending;
        /** Gained for good on coming here: a word ends. */
        float kept;
        boolean end;
    }

    private final List<Node> nodes = new ArrayList<>();

    private TinyAsrWords(@NonNull Collection<List<Integer>> words) {
        nodes.add(new Node());
        for (List<Integer> word : words) {
            int at = 0;
            for (int piece : word) {
                Integer next = nodes.get(at).next.get(piece);
                if (next == null) {
                    next = nodes.size();
                    nodes.add(new Node());
                    nodes.get(at).next.put(piece, next);
                }
                at = next;
            }
            nodes.get(at).end = true;
        }
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(0);
        while (!queue.isEmpty()) {
            int from = queue.remove();
            for (Map.Entry<Integer, Integer> edge : nodes.get(from).next.entrySet()) {
                Node node = nodes.get(edge.getValue());
                float gained = nodes.get(from).pending + GAIN;
                if (node.end) node.kept = gained;
                else node.pending = gained;
                node.fallback = from == 0 ? 0 : move(nodes.get(from).fallback, edge.getKey());
                queue.add(edge.getValue());
            }
        }
    }

    /**
     * The automaton for {@code words}, spelled with the {@code allowed} ones of {@code pieces}: each as
     * written, in small letters and with capitals at its words' starts. Null when none can be spelled; a
     * word that is one piece is left out, for the model knows it already.
     */
    @Nullable
    static TinyAsrWords of(@NonNull Collection<String> words, @NonNull String[] pieces, @NonNull int[] allowed) {
        Map<String, Integer> ids = new HashMap<>();
        int longest = 0;
        for (int id : allowed) {
            if (id == 0 || id == TinyAsrPack.LANGUAGE_MARK || pieces[id].isEmpty() || pieces[id].startsWith("<")) continue;
            ids.putIfAbsent(pieces[id], id);
            longest = Math.max(longest, pieces[id].length());
        }
        Set<List<Integer>> spelled = new LinkedHashSet<>();
        for (String word : words) {
            String clean = word.trim();
            if (clean.isEmpty()) continue;
            String small = clean.toLowerCase(Locale.ROOT);
            for (String form : new LinkedHashSet<>(Arrays.asList(clean, small, capitals(small)))) {
                List<Integer> found = spell(form, ids, longest);
                if (found != null && found.size() >= 2 && found.size() <= MAX_PIECES) spelled.add(found);
            }
        }
        return spelled.isEmpty() ? null : new TinyAsrWords(spelled);
    }

    /** The state after {@code piece}. */
    int move(int state, int piece) {
        for (int at = state; ; at = nodes.get(at).fallback) {
            Integer next = nodes.get(at).next.get(piece);
            if (next != null) return next;
            if (at == 0) return 0;
        }
    }

    /** What writing {@code piece} at {@code state} gains, or loses where it leaves a word unfinished. */
    float gain(int state, int piece) {
        int next = move(state, piece);
        return nodes.get(next).pending + nodes.get(next).kept - nodes.get(state).pending;
    }

    /**
     * {@link #gain} of every piece at once, added to its score: {@code out[k] = scores[k] + gain(state, pieces[k])},
     * with {@code pieces} in rising order and piece 0, which writes nothing, left as it is. Only the pieces that
     * carry on a word are looked up, a few among thousands; every other one loses the same.
     */
    void lean(int state, @NonNull float[] scores, @NonNull int[] pieces, @NonNull float[] out) {
        float lost = nodes.get(state).pending;
        for (int k = 0; k < scores.length; k++) out[k] = scores[k] - lost;
        if (pieces.length > 0 && pieces[0] == 0) out[0] = scores[0];
        for (int at = state; ; at = nodes.get(at).fallback) {
            for (int piece : nodes.get(at).next.keySet()) {
                int k = Arrays.binarySearch(pieces, piece);
                if (k >= 0) out[k] = scores[k] + gain(state, piece);
            }
            if (at == 0) return;
        }
    }

    /** What a text that ends at {@code state} gained for a word it did not finish. */
    float unfinished(int state) {
        return nodes.get(state).pending;
    }

    /** {@code phrase} in the fewest pieces, among those the likeliest (lowest ids); null when it cannot be written. */
    @Nullable
    static List<Integer> spell(@NonNull String phrase, @NonNull Map<String, Integer> ids, int longest) {
        List<Integer> out = new ArrayList<>();
        for (String word : phrase.split("\\s+")) {
            if (word.isEmpty()) continue;
            String text = WORD_START + word;
            int n = text.length();
            int[] count = new int[n + 1], from = new int[n + 1], piece = new int[n + 1];
            long[] sum = new long[n + 1];
            Arrays.fill(count, Integer.MAX_VALUE);
            count[0] = 0;
            for (int i = 0; i < n; i++) {
                if (count[i] == Integer.MAX_VALUE) continue;
                for (int j = i + 1; j <= Math.min(n, i + longest); j++) {
                    Integer id = ids.get(text.substring(i, j));
                    if (id == null) continue;
                    int pieces = count[i] + 1;
                    if (pieces < count[j] || pieces == count[j] && sum[i] + id < sum[j]) {
                        count[j] = pieces;
                        sum[j] = sum[i] + id;
                        from[j] = i;
                        piece[j] = id;
                    }
                }
            }
            if (count[n] == Integer.MAX_VALUE) return null;
            int start = out.size();
            for (int at = n; at > 0; at = from[at]) out.add(start, piece[at]);
        }
        return out;
    }

    @NonNull
    private static String capitals(@NonNull String text) {
        StringBuilder out = new StringBuilder();
        boolean start = true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            out.append(start ? Character.toTitleCase(c) : c);
            start = Character.isWhitespace(c);
        }
        return out.toString();
    }
}
