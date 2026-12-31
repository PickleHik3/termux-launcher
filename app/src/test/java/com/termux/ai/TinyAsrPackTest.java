package com.termux.ai;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

/** Which language a pack picks, which pieces it may write, and how pieces become text. */
public class TinyAsrPackTest {
    /** Two shared pieces, then blocks of three for en, ru and uk; only uk owns the letter ґ. */
    private static TinyAsrPack pack(boolean firstForAll) throws Exception {
        JSONObject runtime = new JSONObject().put("context", 2).put("shared", 2).put("lang_size", 3).put("n_langs", 3)
            .put("first_block_all", firstForAll ? 1 : 0);
        JSONObject text = new JSONObject().put("lang.0", "en").put("lang.1", "ru").put("lang.2", "uk-UA").put("lang.2.own", "ґ");
        JSONArray tokens = new JSONArray(Arrays.asList("", ".", "▁go", "od", "s", "▁да", "ґа", "т", "▁ґ", "о", "к"));
        return new TinyAsrPack(new JSONObject().put("runtime_config", runtime).put("text_config", text), tokens);
    }

    @Test
    public void aLanguageIsFoundByItsCodeThenWithoutItsRegion() throws Exception {
        TinyAsrPack pack = pack(true);
        assertEquals(1, pack.languageIndex("ru"));
        assertEquals(0, pack.languageIndex("en-GB"));
        assertEquals(2, pack.languageIndex("uk"));
        assertEquals(2, pack.languageIndex("UK_ua"));
        assertEquals(-1, pack.languageIndex("de"));
        assertEquals(-1, pack.languageIndex(null));
        assertEquals(-1, pack.languageIndex(" "));
    }

    @Test
    public void aLanguageWritesItsOwnPiecesAndNoOtherLanguagesLetters() throws Exception {
        assertArrayEquals(new int[] {0, 1, 2, 3, 4}, pack(true).allowed(0, 11));
        assertArrayEquals("ru: the first block, its own, without ґ", new int[] {0, 1, 2, 3, 4, 5, 7}, pack(true).allowed(1, 11));
        assertArrayEquals(new int[] {0, 1, 2, 3, 4, 8, 9, 10}, pack(true).allowed(2, 11));
        assertArrayEquals("a pack that keeps the first block to itself", new int[] {0, 1, 8, 9, 10}, pack(false).allowed(2, 11));
        assertArrayEquals("no piece the joiner does not score", new int[] {0, 1, 2, 3, 4, 8}, pack(true).allowed(2, 9));
    }

    @Test
    public void piecesBecomeWords() throws Exception {
        List<TinyAsrSearch.Piece> found = Arrays.asList(new TinyAsrSearch.Piece(2, 0), new TinyAsrSearch.Piece(3, 1),
            new TinyAsrSearch.Piece(5, 4), new TinyAsrSearch.Piece(1, 6));
        assertEquals("good да.", pack(true).text(found));
    }
}
