package com.termux.ai;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** What a request says to listen for, and which of several languages a sound is taken to be. */
public class SttAskTest {

    @Test
    public void voicesAndWordsAreReadFromTheRequestAndUnknownPacksAreNot() throws Exception {
        SttAsk ask = SttAsk.of(new JSONObject().put(SttAsk.REQUEST_VOICES, new JSONArray(Arrays.asList("fr-de:de", "../x:de", "ja:ja")))
            .put(SttAsk.REQUEST_AFTER, "ja:ja").put(SttAsk.REQUEST_WORDS, new JSONArray(Arrays.asList("Termux"))), "de", null, null);
        assertEquals(2, ask.voices.size());
        assertEquals("ja:ja", ask.voices.get(1).toString());
        assertEquals("ja:ja", ask.after.toString());
        assertEquals(Arrays.asList("Termux"), ask.words);
        SttAsk plain = SttAsk.of(new JSONObject(), null, "en", "x");
        assertTrue(plain.voices.isEmpty() && plain.words.isEmpty());
        assertNull(plain.after);
    }

    private static TinyAsrSttRuntime.Listener listener(String voice) {
        return new TinyAsrSttRuntime.Listener(TinyAsrPacks.Voice.parse(voice), null, null, 0);
    }

    private final TinyAsrSttRuntime.Listener en = listener("en-ru-uk:en"), de = listener("fr-de:de"), ja = listener("ja:ja");

    private static TinyAsrSttRuntime.Heard heard(TinyAsrSttRuntime.Listener by, String text, float score) {
        return new TinyAsrSttRuntime.Heard(by, text, score);
    }

    @Test
    public void theLikeliestTextWinsWithItsLengthMadeUpFor() {
        assertSame(de, TinyAsrSttRuntime.likeliest(Arrays.asList(heard(en, "good a bent", -9f), heard(de, "guten Abend", -3f)), null).by);
        // The longer text cost more steps, and says more.
        assertSame(de, TinyAsrSttRuntime.likeliest(Arrays.asList(heard(en, "good", -2f), heard(de, "guten Abend zusammen", -4f)), null).by);
        assertSame("a sign is worth two letters", ja,
            TinyAsrSttRuntime.likeliest(Arrays.asList(heard(en, "neon go", -2f), heard(ja, "日本語で", -2f)), null).by);
    }

    @Test
    public void theLanguageOfThePhraseBeforeWinsACloseCall() {
        java.util.List<TinyAsrSttRuntime.Heard> close = Arrays.asList(heard(en, "hand", -2f), heard(de, "Hand", -2.5f));
        assertSame(en, TinyAsrSttRuntime.likeliest(close, null).by);
        assertSame(de, TinyAsrSttRuntime.likeliest(close, de).by);
    }

    @Test
    public void nothingHeardNeverWinsOverWords() {
        assertSame(de, TinyAsrSttRuntime.likeliest(Arrays.asList(heard(en, "", 0f), heard(de, "ja", -6f)), en).by);
        assertSame(de, TinyAsrSttRuntime.likeliest(Arrays.asList(heard(de, "ja", -6f), heard(en, "", 0f)), en).by);
        assertEquals("", TinyAsrSttRuntime.likeliest(Arrays.asList(heard(en, "", 0f), heard(de, "", -1f)), null).text);
    }
}
