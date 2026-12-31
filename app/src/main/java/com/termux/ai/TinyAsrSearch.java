// Ported for Termux Launcher from TinyAsr.kt of github.com/john-rocky/LiteRT-Models (tinyasr), Apache License 2.0.
// See THIRD_PARTY_NOTICES.md.
package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * TinyASR's beam search over one encoded sound. Every candidate is a text with its own place in the
 * sound: at a place the joiner scores the next piece (0 is "nothing here") and how many 40 ms steps to
 * move on, and candidates that reach one place with the same text are joined. A beam of 1 is greedy.
 */
final class TinyAsrSearch {
    static final int BEAM = 4;
    /** Pieces written at one place, at most. */
    private static final int ROUNDS = 6;
    private static final int NOTHING = 0;

    /** The two small graphs the search asks. */
    interface Graph {
        /** What the decoder remembers after the last pieces of a text, oldest first (0 = none), and the text before it. */
        @NonNull
        float[][] state(@NonNull int[] lastPieces, @Nullable float[][] before);

        /** Scores {@code states.length} (at most {@link #BEAM}) texts at one step of the sound. */
        void join(int step, @NonNull float[][] states);

        /** The last {@link #join}'s score of piece {@code id} for the text at {@code row}. */
        float piece(int row, int id);

        /** The last {@link #join}'s score of moving on by {@code steps}. */
        float move(int row, int steps);

        /** How many moves there are; 0 when the pack always moves by one step after nothing. */
        int moves();
    }

    /** What was heard, and how likely it is (a log chance, without what the user's own words added). */
    static final class Result {
        static final Result NOTHING_HEARD = new Result(Collections.emptyList(), 0f);
        /** The ids of the text's pieces. */
        @NonNull final List<Integer> pieces;
        final float score;

        Result(@NonNull List<Integer> pieces, float score) {
            this.pieces = pieces;
            this.score = score;
        }
    }

    /** A text, piece by piece; one object per distinct text, so equal texts meet. */
    private static final class Node {
        @Nullable final Node before;
        final int id;
        private final HashMap<Integer, Node> next = new HashMap<>();
        @Nullable float[][] state;
        /** The text's place in the user's own words, and what it gained by them. */
        final int place;
        final float gained;

        Node(@Nullable Node before, int id, int place, float gained) {
            this.before = before;
            this.id = id;
            this.place = place;
            this.gained = gained;
        }

        @NonNull
        Node then(int id, @Nullable TinyAsrWords words) {
            Node node = next.get(id);
            if (node == null) {
                next.put(id, node = words == null ? new Node(this, id, 0, 0f)
                    : new Node(this, id, words.move(place, id), gained + words.gain(place, id)));
            }
            return node;
        }
    }

    private static final class Candidate {
        final Node text;
        float score;

        Candidate(@NonNull Node text, float score) {
            this.text = text;
            this.score = score;
        }
    }

    private TinyAsrSearch() {}

    /**
     * The best text of a sound of {@code steps} encoded steps, written with the pieces {@code allowed} (in
     * rising order) and leaning towards {@code words}.
     */
    @NonNull
    static Result search(@NonNull Graph graph, int steps, @NonNull int[] allowed, int context, int beam,
                         @Nullable TinyAsrWords words) {
        if (steps <= 0) return Result.NOTHING_HEARD;
        int width = Math.max(1, Math.min(BEAM, beam));
        boolean moving = graph.moves() > 0;
        float[] far = moving ? new float[graph.moves()] : new float[] {Float.NEGATIVE_INFINITY, 0f};
        float[] scores = new float[allowed.length];
        float[] leaning = words == null ? scores : new float[allowed.length];
        float[] pairs = new float[width * far.length];
        List<Map<Node, Candidate>> waiting = new ArrayList<>(steps);
        for (int i = 0; i < steps; i++) waiting.add(new LinkedHashMap<>());
        Map<Node, Candidate> done = new LinkedHashMap<>();
        offer(waiting.get(0), new Node(null, NOTHING, 0, 0f), 0f);
        for (int i = 0; i < steps; i++) {
            Map<Node, Candidate> now = waiting.get(i);
            waiting.set(i, Collections.emptyMap());
            for (int round = 0; round < ROUNDS && !now.isEmpty(); round++) {
                Map<Node, Candidate> stay = new LinkedHashMap<>();
                List<Candidate> candidates = best(now.values(), width);
                float[][] states = new float[candidates.size()][];
                for (int n = 0; n < states.length; n++) states[n] = state(graph, candidates.get(n).text, context)[0];
                graph.join(i, states);
                for (int n = 0; n < states.length; n++) {
                    Candidate c = candidates.get(n);
                    for (int k = 0; k < scores.length; k++) scores[k] = graph.piece(n, allowed[k]);
                    logSoftmax(scores);
                    if (moving) {
                        for (int d = 0; d < far.length; d++) far[d] = graph.move(n, d);
                        logSoftmax(far);
                    }
                    if (words != null) words.lean(c.text.place, scores, allowed, leaning);
                    int[] top = best(leaning, width);
                    Arrays.fill(pairs, Float.NEGATIVE_INFINITY);
                    for (int a = 0; a < top.length; a++) {
                        for (int d = 0; d < far.length; d++) {
                            // Nothing written and nowhere gone is no step at all.
                            if (allowed[top[a]] != NOTHING || d != 0) pairs[a * far.length + d] = leaning[top[a]] + far[d];
                        }
                    }
                    for (int p : best(pairs, width)) {
                        if (pairs[p] == Float.NEGATIVE_INFINITY) continue;
                        int id = allowed[top[p / far.length]];
                        float score = c.score + scores[top[p / far.length]] + far[p % far.length];
                        int to = i + p % far.length;
                        Map<Node, Candidate> place = to == i ? stay : to < steps ? waiting.get(to) : done;
                        offer(place, id == NOTHING ? c.text : c.text.then(id, words), score);
                    }
                }
                now = stay;
            }
            Map<Node, Candidate> next = i + 1 < steps ? waiting.get(i + 1) : done;
            for (Candidate c : now.values()) offer(next, c.text, c.score);
        }
        Candidate end = null;
        for (Candidate c : done.values()) if (end == null || ended(c, words) > ended(end, words)) end = c;
        if (end == null) return Result.NOTHING_HEARD;
        List<Integer> out = new ArrayList<>();
        for (Node text = end.text; text.before != null; text = text.before) out.add(text.id);
        Collections.reverse(out);
        return new Result(out, end.score);
    }

    /** What a finished text is ranked by: its chance and what it gained, but not for a word it left unfinished. */
    private static float ended(@NonNull Candidate c, @Nullable TinyAsrWords words) {
        return c.score + c.text.gained - (words == null ? 0f : words.unfinished(c.text.place));
    }

    /** The decoder's memory after {@code text}, asked once per distinct text. */
    @NonNull
    private static float[][] state(@NonNull Graph graph, @NonNull Node text, int context) {
        if (text.state != null) return text.state;
        // The texts before were candidates themselves, so this goes back one piece at most.
        float[][] before = text.before == null ? null : state(graph, text.before, context);
        int[] last = new int[context];
        Node n = text;
        for (int i = context - 1; i >= 0 && n != null; i--, n = n.before) last[i] = n.id;
        return text.state = graph.state(last, before);
    }

    /** Adds a candidate; equal texts at one place are joined, their chances added up. */
    private static void offer(@NonNull Map<Node, Candidate> place, @NonNull Node text, float score) {
        Candidate old = place.get(text);
        if (old == null) place.put(text, new Candidate(text, score));
        else old.score = (float) (Math.max(old.score, score) + Math.log1p(Math.exp(-Math.abs(old.score - score))));
    }

    @NonNull
    private static List<Candidate> best(@NonNull Collection<Candidate> all, int count) {
        List<Candidate> sorted = new ArrayList<>(all);
        sorted.sort((a, b) -> Float.compare(b.score + b.text.gained, a.score + a.text.gained));
        return sorted.size() <= count ? sorted : sorted.subList(0, count);
    }

    /** The places of the {@code count} largest values, largest first. */
    @NonNull
    static int[] best(@NonNull float[] values, int count) {
        int[] out = new int[Math.min(count, values.length)];
        int used = 0;
        for (int i = 0; i < values.length; i++) {
            if (used == out.length && values[i] <= values[out[used - 1]]) continue;
            int k = used < out.length ? used++ : used - 1;
            while (k > 0 && values[out[k - 1]] < values[i]) {
                out[k] = out[k - 1];
                k--;
            }
            out[k] = i;
        }
        return Arrays.copyOf(out, used);
    }

    static void logSoftmax(@NonNull float[] x) {
        float most = Float.NEGATIVE_INFINITY;
        for (float v : x) most = Math.max(most, v);
        double sum = 0;
        for (float v : x) {
            if (v - most > -20f) sum += Math.exp(v - most); // the rest is too small to change the sum
        }
        float all = (float) (most + Math.log(sum));
        for (int i = 0; i < x.length; i++) x[i] -= all;
    }
}
