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
 * their words more often than the text's. Words match by their stem ("panes" finds "pane"), and
 * the words every question has ("how do I") count only when it has no others. An "asked as" line
 * that says what the question says adds to its section's score. Built per help turn from the
 * index; nothing keeps it.
 */
final class GuideSearch {
    private static final double K1 = 1.2;
    private static final double B = 0.75;
    private static final int HEADING_WEIGHT = 3;
    private static final int ASKED_WEIGHT = 2;
    /** What an "asked as" line with the question's very words adds, as a share of the best score its words can give. */
    private static final double ASKED_MATCH = 1.0;
    /** Words too common to say a message is about the launcher; left out of {@link #relevance}. */
    private static final java.util.Set<String> STOP_WORDS = new java.util.HashSet<>(java.util.Arrays.asList((
        "a an the is are was be to of in on at for with and or but it its this that these those i me my "
            + "you your we our they them he she how what which who whom where when why do does did can "
            + "could would should will shall may might there here so if then than from by as about into "
            + "up down out just not no yes s t m ve re ll d want make get let like some any all more "
            + "most very too also am have has had tell please way thing things hey hi hello ok okay oh well btw").split(" ")));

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
    /** Each section's "asked as" lines as the words that carry their meaning. */
    private final List<List<java.util.Set<String>>> asked;
    /** The sections a query may count for less; see {@link #weighted}. */
    @androidx.annotation.Nullable private final double[] weights;
    private final int[] lengths;
    private final Map<String, Integer> documents = new HashMap<>();
    private final double averageLength;

    GuideSearch(@NonNull GuideIndex index) {
        int n = index.sections.size();
        counts = new ArrayList<>(n);
        asked = new ArrayList<>(n);
        weights = null;
        lengths = new int[n];
        // The guide says the same few thousand words over and over: each is stemmed once.
        Map<String, String> stems = new HashMap<>();
        long total = 0;
        for (int i = 0; i < n; i++) {
            GuideIndex.Section section = index.sections.get(i);
            Map<String, Integer> tf = new HashMap<>();
            int length = add(tf, section.label(), HEADING_WEIGHT, stems)
                + add(tf, section.text, 1, stems)
                + add(tf, String.join(" ", section.asked), ASKED_WEIGHT, stems);
            for (String word : tf.keySet()) documents.merge(word, 1, Integer::sum);
            counts.add(tf);
            List<java.util.Set<String>> lines = new ArrayList<>(section.asked.size());
            for (String line : section.asked) lines.add(new java.util.HashSet<>(meaning(line, stems)));
            asked.add(lines);
            lengths[i] = length;
            total += length;
        }
        averageLength = n == 0 ? 1.0 : Math.max(1.0, (double) total / n);
    }

    private GuideSearch(@NonNull GuideSearch other, @NonNull double[] weights) {
        counts = other.counts;
        asked = other.asked;
        lengths = other.lengths;
        documents.putAll(other.documents);
        averageLength = other.averageLength;
        this.weights = weights;
    }

    /** This search with a weight for each section, by its place, which its score is multiplied by. */
    @NonNull
    GuideSearch weighted(@NonNull double[] weights) {
        return new GuideSearch(this, weights);
    }

    /**
     * How strongly {@code query} points at any one section, its common words left out: how sure a
     * message is about the launcher at all. Chat ("thanks", "how are you") scores 0.
     */
    double relevance(@NonNull String query) {
        List<Hit> best = search(meaning(query), 1);
        return best.isEmpty() ? 0.0 : best.get(0).score;
    }

    /**
     * The share of what {@code query} says that its best section has, 0 to 1, by how rare the words
     * are: a stray word ("the capital of Kuwait" finds capital letters) is a small share.
     */
    double coverage(@NonNull String query) {
        List<String> words = meaning(query);
        List<Hit> best = search(words, 1);
        if (best.isEmpty()) return 0.0;
        double has = 0.0, all = 0.0;
        for (String word : new java.util.HashSet<>(words)) {
            all += idf(word);
            if (counts.get(best.get(0).section).containsKey(word)) has += idf(word);
        }
        return has / all;
    }

    /** The best {@code limit} sections for {@code query}, best first; none when no word matches. */
    @NonNull
    List<Hit> search(@NonNull String query, int limit) {
        List<String> words = meaning(query);
        return search(words.isEmpty() ? stems(query) : words, limit);
    }

    /** The stems of {@code text}'s words, those every question has left out. */
    @NonNull
    private static List<String> meaning(@NonNull String text) {
        return meaning(text, new HashMap<>());
    }

    @NonNull
    private static List<String> meaning(@NonNull String text, @NonNull Map<String, String> stems) {
        List<String> out = new ArrayList<>();
        for (String word : words(text)) {
            if (!STOP_WORDS.contains(word)) out.add(stems.computeIfAbsent(word, GuideSearch::stem));
        }
        return out;
    }

    @NonNull
    private static List<String> stems(@NonNull String text) {
        List<String> out = words(text);
        out.replaceAll(GuideSearch::stem);
        return out;
    }

    /** {@code word} without the endings a question and the guide differ by: panes, dictated, dictation. */
    @NonNull
    static String stem(@NonNull String word) {
        String w = word;
        if (w.length() > 4 && w.endsWith("ies")) w = w.substring(0, w.length() - 3) + "y";
        else if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us")) {
            w = w.substring(0, w.length() - 1);
        }
        for (String end : new String[] {"ation", "ating", "ated", "ion", "ing", "ed", "er"}) {
            if (w.length() - end.length() >= 4 && w.endsWith(end)) {
                w = w.substring(0, w.length() - end.length());
                int n = w.length();
                if (n > 4 && w.charAt(n - 1) == w.charAt(n - 2) && "lszo".indexOf(w.charAt(n - 1)) < 0) {
                    w = w.substring(0, n - 1);
                }
                break;
            }
        }
        if (w.length() > 5 && w.endsWith("ate")) return w.substring(0, w.length() - 3);
        return w.length() > 4 && w.endsWith("e") ? w.substring(0, w.length() - 1) : w;
    }

    @NonNull
    private List<Hit> search(@NonNull List<String> words, int limit) {
        List<Hit> hits = new ArrayList<>();
        int n = counts.size();
        java.util.Set<String> wanted = new java.util.HashSet<>(words);
        double most = 0.0;
        for (String word : wanted) most += idf(word) * (K1 + 1.0);
        for (int i = 0; i < n; i++) {
            Map<String, Integer> tf = counts.get(i);
            double score = 0.0;
            for (String word : words) {
                Integer f = tf.get(word);
                if (f == null) continue;
                score += idf(word) * f * (K1 + 1.0) / (f + K1 * (1.0 - B + B * lengths[i] / averageLength));
            }
            score = (score + ASKED_MATCH * most * asked(i, wanted)) * (weights == null ? 1.0 : weights[i]);
            if (score > 0.0) hits.add(new Hit(i, score));
        }
        // Stable: equal scores keep the guide's order.
        hits.sort((a, b) -> Double.compare(b.score, a.score));
        return hits.size() > limit ? new ArrayList<>(hits.subList(0, limit)) : hits;
    }

    /**
     * {@code text} within {@code chars}: whole when it fits, else its paragraphs and list items that
     * share the most with {@code query}, in the order they stand. The best one is always in, cut if
     * it must be.
     */
    @NonNull
    String passage(@NonNull String query, @NonNull String text, int chars) {
        if (text.length() <= chars) return text;
        String[] parts = text.split("\\n\\s*\\n|\\n(?=\\s*(?:[-*|]|\\d+\\.)\\s)");
        java.util.Set<String> wanted = new java.util.HashSet<>(meaning(query));
        double[] scores = new double[parts.length];
        List<Integer> order = new ArrayList<>(parts.length);
        for (int i = 0; i < parts.length; i++) {
            order.add(i);
            java.util.Set<String> has = new java.util.HashSet<>(stems(parts[i]));
            for (String word : wanted) if (has.contains(word)) scores[i] += idf(word);
        }
        // Stable: equal paragraphs keep the guide's order, so the opening one comes first.
        order.sort((a, b) -> Double.compare(scores[b], scores[a]));
        java.util.TreeSet<Integer> kept = new java.util.TreeSet<>();
        int used = 0;
        for (int i : order) {
            if (kept.isEmpty() && parts[i].length() + 1 > chars) return parts[i].substring(0, chars - 2) + " …";
            if (used + parts[i].length() + 1 > chars) continue;
            kept.add(i);
            used += parts[i].length() + 1;
        }
        StringBuilder out = new StringBuilder(used);
        for (int i : kept) out.append(out.length() == 0 ? "" : "\n").append(parts[i]);
        return out.toString();
    }

    /**
     * How far the section's closest "asked as" line says {@code wanted}, 0 to 1; squared, so a loose
     * match adds little.
     */
    private double asked(int section, @NonNull java.util.Set<String> wanted) {
        double best = 0.0;
        for (java.util.Set<String> line : asked.get(section)) {
            double both = 0.0, either = 0.0;
            for (String word : wanted) {
                either += idf(word);
                if (line.contains(word)) both += idf(word);
            }
            for (String word : line) if (!wanted.contains(word)) either += idf(word);
            if (either > 0.0) best = Math.max(best, both / either);
        }
        return best * best;
    }

    /** How rare {@code word} is over the sections; a word none has counts as the rarest. */
    private double idf(@NonNull String word) {
        Integer df = documents.get(word);
        int d = df == null ? 0 : df;
        return Math.log(1.0 + (counts.size() - d + 0.5) / (d + 0.5));
    }

    private static int add(@NonNull Map<String, Integer> tf, @NonNull String text, int weight,
                           @NonNull Map<String, String> stems) {
        List<String> words = words(text);
        words.replaceAll(word -> stems.computeIfAbsent(word, GuideSearch::stem));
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
