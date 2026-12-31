package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** TinyASR's search over a made-up model whose best text is known. */
public class TinyAsrSearchTest {
    private static final int[] ALL = {0, 1, 2, 3};

    /** Scores by the step and by the last piece written; the state is just that piece. */
    private abstract static class Fake implements TinyAsrSearch.Graph {
        int step;
        float[][] states = new float[0][];
        final List<Integer> asked = new ArrayList<>();

        abstract float score(int step, int last, int id);

        @NonNull
        @Override
        public float[][] state(@NonNull int[] lastPieces, @Nullable float[][] before) {
            assertEquals(2, lastPieces.length);
            asked.add(lastPieces[1]);
            return new float[][] {{lastPieces[1]}};
        }

        @Override
        public void join(int step, @NonNull float[][] states) {
            assertTrue(states.length >= 1 && states.length <= TinyAsrSearch.BEAM);
            this.step = step;
            this.states = states;
        }

        @Override
        public float piece(int row, int id) {
            return score(step, (int) states[row][0], id);
        }

        @Override
        public float move(int row, int steps) {
            throw new AssertionError("a pack without moves");
        }

        @Override
        public int moves() {
            return 0;
        }
    }

    private static int[] ids(List<TinyAsrSearch.Piece> found) {
        return found.stream().mapToInt(piece -> piece.id).toArray();
    }

    @Test
    public void greedyWritesTheBestPieceOfEachStep() {
        Fake graph = new Fake() {
            @Override
            float score(int step, int last, int id) {
                int[] best = {0, 2, 0, 1};
                return id == best[step] ? 5 : 0;
            }
        };
        List<TinyAsrSearch.Piece> found = TinyAsrSearch.search(graph, 4, ALL, 2, 1);
        assertArrayEquals(new int[] {2, 1}, ids(found));
        assertEquals("the step a piece began at", 1, found.get(0).step);
        assertEquals(3, found.get(1).step);
    }

    @Test
    public void aBeamFindsTheTextThatOnlyLaterProvesBetter() {
        // Step 0 slightly prefers 1; what follows 2 is certain, what follows 1 is a toss-up.
        Fake graph = new Fake() {
            @Override
            float score(int step, int last, int id) {
                if (step == 0) return id == 1 ? 2.2f : id == 2 ? 2f : -9f;
                return last == 2 ? (id == 3 ? 9f : -9f) : 0f;
            }
        };
        assertEquals(1, ids(TinyAsrSearch.search(graph, 2, ALL, 2, 1))[0]);
        assertArrayEquals(new int[] {2, 3}, ids(TinyAsrSearch.search(graph, 2, ALL, 2, 4)));
    }

    @Test
    public void movesSkipStepsAndMayStayForAnotherPiece() {
        List<Integer> joined = new ArrayList<>();
        TinyAsrSearch.Graph graph = new Fake() {
            @Override
            float score(int step, int last, int id) {
                // Two pieces at step 0, then nothing; the second is written only after the first.
                if (step == 0) return id == (last == 0 ? 1 : last == 1 ? 2 : 0) ? 9 : 0;
                return id == 0 ? 9 : 0;
            }

            @Override
            public void join(int step, @NonNull float[][] states) {
                super.join(step, states);
                joined.add(step);
            }

            @Override
            public float move(int row, int steps) {
                int last = (int) states[row][0];
                return steps == (step == 0 && last == 1 ? 3 : step == 0 && last == 0 ? 0 : 1) ? 9 : 0;
            }

            @Override
            public int moves() {
                return 4;
            }
        };
        assertArrayEquals(new int[] {1, 2}, ids(TinyAsrSearch.search(graph, 5, ALL, 2, 1)));
        assertTrue("steps 1 and 2 were passed over: " + joined, !joined.contains(1) && !joined.contains(2) && joined.contains(3));
    }

    @Test
    public void aPieceTheLanguageMayNotWriteIsNeverWritten() {
        Fake graph = new Fake() {
            @Override
            float score(int step, int last, int id) {
                return id == 3 ? 9 : id == 1 ? 1 : 0;
            }
        };
        for (int id : ids(TinyAsrSearch.search(graph, 3, new int[] {0, 1, 2}, 2, 4))) assertTrue(id != 3);
    }

    @Test
    public void theDecoderIsAskedOncePerText() {
        Fake graph = new Fake() {
            @Override
            float score(int step, int last, int id) {
                return id == 0 ? 9 : 0;
            }
        };
        TinyAsrSearch.search(graph, 50, ALL, 2, 1);
        assertEquals("fifty steps, one text", 1, graph.asked.size());
    }

    @Test
    public void noSoundIsNoText() {
        assertTrue(TinyAsrSearch.search(new Fake() {
            @Override
            float score(int step, int last, int id) {
                throw new AssertionError("nothing to ask");
            }
        }, 0, ALL, 2, 4).isEmpty());
    }
}
