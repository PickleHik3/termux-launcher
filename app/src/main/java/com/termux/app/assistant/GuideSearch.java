package com.termux.app.assistant;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Word matching over the guide index (BM25): which sections a question's words point at. A
 * section's headings count three times and its "asked as" lines twice, since a question shares
 * their words more often than the text's. Built per help turn from the index; nothing keeps it.
 */
final class GuideSearch {
    private static final double K1 = 1.2;
    private static final double B = 0.75;
    private static final int HEADING_WEIGHT = 3;
    private static final int ASKED_WEIGHT = 2;
    /** Words too common to say a message is about the launcher; left out of {@link #relevance}. */
    private static final java.util.Set<String> STOP_WORDS = new java.util.HashSet<>(java.util.Arrays.asList((
        "a an the is are was be to of in on at for with and or but it its this that these those i me my "
            + "you your we our they them he she how what which who whom where when why do does did can "
            + "could would should will shall may might there here so if then than from by as about into "
            + "up down out just not no yes s t m ve re ll d want make get let like some any all more "
            + "most very too also am have has had tell please way thing things").split(" ")));

    /** One section a search found, by its place in the index. */
    static final class Hit {
        final int section;
        final double score;

        Hit(int section, double score) {
            this.section = section;
            this.score = score;
        }
    }

    private final List<Map<String, Integer>> counts;
    private final int[] lengths;
    private final Map<String, Integer> documents = new HashMap<>();
    private final double averageLength;

    GuideSearch(@NonNull GuideIndex index) {
        int n = index.sections.size();
        counts = new ArrayList<>(n);
        lengths = new int[n];
        long total = 0;
        for (int i = 0; i < n; i++) {
            GuideIndex.Section section = index.sections.get(i);
            Map<String, Integer> tf = new HashMap<>();
            int length = add(tf, section.label(), HEADING_WEIGHT)
                + add(tf, section.text, 1)
                + add(tf, String.join(" ", section.asked), ASKED_WEIGHT);
            for (String word : tf.keySet()) documents.merge(word, 1, Integer::sum);
            counts.add(tf);
            lengths[i] = length;
            total += length;
        }
        averageLength = n == 0 ? 1.0 : Math.max(1.0, (double) total / n);
    }

    /**
     * How strongly {@code query} points at any one section, its common words left out: how sure a
     * message is about the launcher at all. Chat ("thanks", "how are you") scores 0.
     */
    double relevance(@NonNull String query) {
        List<String> words = new ArrayList<>();
        for (String word : words(query)) if (!STOP_WORDS.contains(word)) words.add(word);
        List<Hit> best = search(words, 1);
        return best.isEmpty() ? 0.0 : best.get(0).score;
    }

    /** The best {@code limit} sections for {@code query}, best first; none when no word matches. */
    @NonNull
    List<Hit> search(@NonNull String query, int limit) {
        return search(words(query), limit);
    }

    @NonNull
    private List<Hit> search(@NonNull List<String> words, int limit) {
        List<Hit> hits = new ArrayList<>();
        int n = counts.size();
        for (int i = 0; i < n; i++) {
            Map<String, Integer> tf = counts.get(i);
            double score = 0.0;
            for (String word : words) {
                Integer f = tf.get(word);
                if (f == null) continue;
                int df = documents.get(word);
                double idf = Math.log(1.0 + (n - df + 0.5) / (df + 0.5));
                score += idf * f * (K1 + 1.0) / (f + K1 * (1.0 - B + B * lengths[i] / averageLength));
            }
            if (score > 0.0) hits.add(new Hit(i, score));
        }
        // Stable: equal scores keep the guide's order.
        hits.sort((a, b) -> Double.compare(b.score, a.score));
        return hits.size() > limit ? new ArrayList<>(hits.subList(0, limit)) : hits;
    }

    private static int add(@NonNull Map<String, Integer> tf, @NonNull String text, int weight) {
        List<String> words = words(text);
        for (String word : words) tf.merge(word, weight, Integer::sum);
        return words.size() * weight;
    }

    /** Lower-case runs of letters and digits. */
    @NonNull
    static List<String> words(@NonNull String text) {
        List<String> out = new ArrayList<>();
        String lower = text.toLowerCase(Locale.ROOT);
        int start = -1;
        for (int i = 0; i <= lower.length(); i++) {
            boolean word = i < lower.length() && isWordChar(lower.charAt(i));
            if (word && start < 0) start = i;
            else if (!word && start >= 0) {
                out.add(lower.substring(start, i));
                start = -1;
            }
        }
        return out;
    }

    private static boolean isWordChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
    }
}
