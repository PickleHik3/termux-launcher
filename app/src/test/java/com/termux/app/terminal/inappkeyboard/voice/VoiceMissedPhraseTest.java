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
        assertEquals("…", missed.missed(CLOSED));
        assertNotNull(missed.open());
        assertEquals("three", missed.heard("three"));
        assertNull(missed.open());
        assertEquals("a later one is a first again", "…", missed.missed(CLOSED));
    }

    @Test
    public void aGapBeforeTheFirstWordsComesWithThem() {
        assertEquals("", missed.missed(CLOSED));
        assertEquals("… two", missed.heard("two"));
        assertEquals("three", missed.heard("three"));
    }

    @Test
    public void twoInARowEndIt() {
        missed.heard("one");
        missed.missed(CLOSED);
        assertNull(missed.missed(CLOSED));
        assertNotNull(missed.open());
    }

    @Test
    public void aPhraseWithoutSpeechCountsAsHeard() {
        missed.heard("one");
        missed.missed(CLOSED);
        assertEquals("", missed.heard(""));
        assertEquals("…", missed.missed(CLOSED));
    }

    @Test
    public void aRefusalThatWouldComeAgainEndsItAtOnce() throws Exception {
        for (int lasting : new int[] {400, 401, 403, 404}) assertTrue(status(lasting).lasting);
        for (int passing : new int[] {408, 409, 429, 500, 503}) assertFalse(status(passing).lasting);
        assertNull(missed.missed(status(401)));
    }
}
