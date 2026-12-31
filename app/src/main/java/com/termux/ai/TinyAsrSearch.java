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

    /** A piece of text and the 40 ms step it began at. */
    static final class Piece {
        final int id;
        final int step;

        Piece(int id, int step) {
            this.id = id;
            this.step = step;
        }
    }

    /** A text, piece by piece; one object per distinct text, so equal texts meet. */
    private static final class Node {
        @Nullable final Node before;
        final int id;
        private final HashMap<Integer, Node> next = new HashMap<>();
        @Nullable float[][] state;

        Node(@Nullable Node before, int id) {
            this.before = before;
            this.id = id;
        }

        @NonNull
        Node then(int id) {
            Node node = next.get(id);
            if (node == null) next.put(id, node = new Node(this, id));
            return node;
        }
    }

    private static final class Path {
        @Nullable final Path before;
        final int step;

        Path(@Nullable Path before, int step) {
            this.before = before;
            this.step = step;
        }
    }

    private static final class Candidate {
        final Node text;
        @Nullable final Path path;
        float score;

        Candidate(@NonNull Node text, @Nullable Path path, float score) {
            this.text = text;
            this.path = path;
            this.score = score;
        }
    }

    private TinyAsrSearch() {}

    /** The best text of a sound of {@code steps} encoded steps, written with the pieces {@code allowed}. */
    @NonNull
    static List<Piece> search(@NonNull Graph graph, int steps, @NonNull int[] allowed, int context, int beam) {
        if (steps <= 0) return Collections.emptyList();
        int width = Math.max(1, Math.min(BEAM, beam));
        boolean moving = graph.moves() > 0;
        float[] far = moving ? new float[graph.moves()] : new float[] {Float.NEGATIVE_INFINITY, 0f};
        float[] scores = new float[allowed.length];
        float[] pairs = new float[width * far.length];
        List<Map<Node, Candidate>> waiting = new ArrayList<>(steps);
        for (int i = 0; i < steps; i++) waiting.add(new LinkedHashMap<>());
        Map<Node, Candidate> done = new LinkedHashMap<>();
        offer(waiting.get(0), new Node(null, NOTHING), null, 0f);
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
                    int[] top = best(scores, width);
                    Arrays.fill(pairs, Float.NEGATIVE_INFINITY);
                    for (int a = 0; a < top.length; a++) {
                        for (int d = 0; d < far.length; d++) {
                            // Nothing written and nowhere gone is no step at all.
                            if (allowed[top[a]] != NOTHING || d != 0) pairs[a * far.length + d] = scores[top[a]] + far[d];
                        }
                    }
                    for (int p : best(pairs, width)) {
                        if (pairs[p] == Float.NEGATIVE_INFINITY) continue;
                        int id = allowed[top[p / far.length]];
                        int to = i + p % far.length;
                        Map<Node, Candidate> place = to == i ? stay : to < steps ? waiting.get(to) : done;
                        if (id == NOTHING) offer(place, c.text, c.path, c.score + pairs[p]);
                        else offer(place, c.text.then(id), new Path(c.path, i), c.score + pairs[p]);
                    }
                }
                now = stay;
            }
            Map<Node, Candidate> next = i + 1 < steps ? waiting.get(i + 1) : done;
            for (Candidate c : now.values()) offer(next, c.text, c.path, c.score);
        }
        List<Candidate> end = best(done.values(), 1);
        if (end.isEmpty()) return Collections.emptyList();
        ArrayList<Piece> out = new ArrayList<>();
        Node text = end.get(0).text;
        for (Path path = end.get(0).path; path != null && text != null; path = path.before, text = text.before) {
            out.add(new Piece(text.id, path.step));
        }
        Collections.reverse(out);
        return out;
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
    private static void offer(@NonNull Map<Node, Candidate> place, @NonNull Node text, @Nullable Path path, float score) {
        Candidate old = place.get(text);
        if (old == null) place.put(text, new Candidate(text, path, score));
        else old.score = (float) (Math.max(old.score, score) + Math.log1p(Math.exp(-Math.abs(old.score - score))));
    }

    @NonNull
    private static List<Candidate> best(@NonNull Collection<Candidate> all, int count) {
        List<Candidate> sorted = new ArrayList<>(all);
        sorted.sort((a, b) -> Float.compare(b.score, a.score));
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
