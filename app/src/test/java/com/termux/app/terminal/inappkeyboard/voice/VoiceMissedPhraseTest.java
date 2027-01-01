package com.termux.app.terminal.inappkeyboard.voice;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** One phrase that fails leaves a mark and the dictation goes on; two in a row end it. */
public class VoiceMissedPhraseTest {
    private static final VoiceInputSession.Failure CLOSED = new VoiceInputSession.Failure("tai_runtime_crashed", "closed");
    private final VoiceMissedPhrase missed = new VoiceMissedPhrase();

    private static VoiceInputSession.Failure status(int status) throws Exception {
        return VoiceInputSession.Failure.of(new JSONObject().put("error", "x").put("_statusCode", status));
    }

    @Test
    public void aGapStandsBetweenTheWordsAroundIt() {
        assertEquals("one", missed.heard("one"));
        assertEquals("…", missed.missed(CLOSED, ""));
        assertFalse(missed.ends());
        assertNotNull(missed.toTell());
        assertEquals("three", missed.heard("three"));
        assertNull(missed.toTell());
        assertEquals("a later one is a first again", "…", missed.missed(CLOSED, ""));
        assertFalse(missed.ends());
    }

    @Test
    public void aGapBeforeTheFirstWordsIsShownUntilItComesWithThem() {
        assertEquals("", missed.lead());
        assertEquals("", missed.missed(CLOSED, ""));
        assertEquals("… ", missed.lead());
        assertEquals("… two", missed.heard("two"));
        assertEquals("", missed.lead());
        assertEquals("three", missed.heard("three"));
    }

    @Test
    public void whatWasCertainOfAMissedPhraseStays() {
        assertEquals("The cabbage …", missed.missed(CLOSED, "The cabbage"));
        assertFalse(missed.ends());
        assertEquals("", missed.lead());
        assertEquals("All nouns", missed.heard("All nouns"));
        assertEquals("even in …", missed.missed(CLOSED, "even in"));
        assertEquals("the words of the one that ends it stay too", "the middle", missed.missed(CLOSED, "the middle"));
        assertTrue(missed.ends());
    }

    @Test
    public void twoInARowEndIt() {
        missed.heard("one");
        missed.missed(CLOSED, "");
        assertEquals("", missed.missed(CLOSED, ""));
        assertTrue(missed.ends());
        assertNotNull(missed.toTell());
    }

    @Test
    public void aPhraseWithoutSpeechCountsAsHeard() {
        missed.heard("one");
        missed.missed(CLOSED, "");
        assertEquals("", missed.heard(""));
        assertNull("the text shows the gap", missed.toTell());
        assertEquals("…", missed.missed(CLOSED, ""));
        assertFalse(missed.ends());
    }

    @Test
    public void aFailureNothingInTheTextShowsIsStillToldOf() {
        missed.missed(CLOSED, "");
        assertEquals("", missed.heard(""));
        assertNotNull(missed.toTell());
        assertEquals("… two", missed.heard("two"));
        assertNull(missed.toTell());
    }

    @Test
    public void aRefusalThatWouldComeAgainEndsItAtOnce() throws Exception {
        for (int lasting : new int[] {400, 401, 403, 404}) assertTrue(status(lasting).lasting);
        for (int passing : new int[] {408, 409, 429, 500, 503}) assertFalse(status(passing).lasting);
        assertEquals("", missed.missed(status(401), ""));
        assertTrue(missed.ends());
    }
}
