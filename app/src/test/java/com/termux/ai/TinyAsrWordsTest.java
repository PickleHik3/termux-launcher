package com.termux.ai;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The lean towards the user's own words: gained piece by piece, given back by a word left unfinished. */
public class TinyAsrWordsTest {
    private static final String[] PIECES = {"", ".", "▁", "▁T", "▁t", "er", "mux", "▁house", "m", "ux", "é"};
    private static final int[] ALL = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
    private static final float NONE = 0f, CLOSE = 0.0001f;

    private static TinyAsrWords of(String... words) {
        return TinyAsrWords.of(Arrays.asList(words), PIECES, ALL);
    }

    private static float gained(TinyAsrWords words, int... pieces) {
        int state = 0;
        float total = 0f;
        for (int piece : pieces) {
            total += words.gain(state, piece);
            state = words.move(state, piece);
        }
        return total - words.unfinished(state);
    }

    @Test
    public void aFinishedWordKeepsWhatItGainedAndAnUnfinishedOneGivesItBack() {
        TinyAsrWords words = of("Termux");
        assertNotNull(words);
        assertTrue(gained(words, 3, 5, 6) > 3f);
        assertEquals(NONE, gained(words, 3, 5), CLOSE);
        assertEquals("left for another word", NONE, gained(words, 3, 5, 1), CLOSE);
        assertEquals(gained(words, 3, 5, 6), gained(words, 7, 3, 5, 6, 1), CLOSE);
        assertEquals("begun twice, said once", gained(words, 3, 5, 6), gained(words, 3, 5, 3, 5, 6), CLOSE);
    }

    @Test
    public void leaningAsksForEveryPieceAtOnceWhatGainSaysOfEach() {
        TinyAsrWords words = of("Termux", "mux house", "ter ter");
        int[] some = {0, 1, 3, 4, 5, 6, 8, 9};
        float[] scores = {-1f, -2f, -3f, -4f, -5f, -6f, -7f, -8f}, out = new float[some.length];
        int[][] places = {{}, {3}, {3, 5}, {4, 5, 4}, {3, 5, 6}, {4, 5, 4, 5}};
        for (int[] before : places) {
            int state = 0;
            for (int piece : before) state = words.move(state, piece);
            words.lean(state, scores, some, out);
            assertEquals("nothing written", scores[0], out[0], 0f);
            for (int k = 1; k < some.length; k++) {
                assertEquals(Arrays.toString(before) + " then " + some[k], scores[k] + words.gain(state, some[k]), out[k], CLOSE);
            }
        }
    }

    @Test
    public void aWordIsHeardInSmallLettersAndWithACapitalToo() {
        TinyAsrWords words = of("termux");
        assertTrue(gained(words, 4, 5, 6) > 3f);
        assertTrue(gained(words, 3, 5, 6) > 3f);
    }

    @Test
    public void whatCannotBeWrittenOrIsOnePieceIsLeftOut() {
        assertNull(of("Привет"));
        assertNull("the model has a piece for it", of("house"));
        assertNull(of("  "));
        assertNull(TinyAsrWords.of(Collections.<String>emptyList(), PIECES, ALL));
        assertNull("not this language's pieces", TinyAsrWords.of(Arrays.asList("Termux"), PIECES, new int[] {0, 1, 2}));
    }

    @Test
    public void aWordIsSpelledInTheFewestPieces() {
        java.util.Map<String, Integer> ids = new java.util.HashMap<>();
        for (int i = 1; i < PIECES.length; i++) ids.put(PIECES[i], i);
        List<Integer> termux = TinyAsrWords.spell("Termux", ids, 6);
        assertEquals(Arrays.asList(3, 5, 6), termux);
        assertEquals(Arrays.asList(3, 5, 6, 7), TinyAsrWords.spell("Termux  house", ids, 6));
    }

    /** The search writes an own word over a likelier one that sounds alike. */
    @Test
    public void theSearchPrefersAnOwnWordWhenItIsClose() {
        String[] pieces = {"", "▁ca", "fé", "fe"};
        TinyAsrSearch.Graph graph = new TinyAsrSearch.Graph() {
            private int step;

            @Override
            public float[][] state(int[] lastPieces, float[][] before) {
                return new float[][] {{0f}};
            }

            @Override
            public void join(int step, float[][] states) {
                this.step = step;
            }

            @Override
            public float piece(int row, int id) {
                return step == 0 ? (id == 1 ? 9 : 0) : id == 3 ? 5 : id == 2 ? 4 : 0;
            }

            @Override
            public float move(int row, int steps) {
                throw new AssertionError();
            }

            @Override
            public int moves() {
                return 0;
            }
        };
        int[] all = {0, 1, 2, 3};
        TinyAsrWords words = TinyAsrWords.of(Arrays.asList("café"), pieces, all);
        assertEquals(Arrays.asList(1, 3), TinyAsrSearch.search(graph, 2, all, 2, 4, null).pieces);
        assertEquals(Arrays.asList(1, 2), TinyAsrSearch.search(graph, 2, all, 2, 4, words).pieces);
    }
}
