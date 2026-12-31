package com.termux.app.terminal.inappkeyboard.voice;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** Which of a phrase's words are settled while it is still being spoken. */
public class VoiceDraftTest {

    private static String settled(String before, String now) {
        return now.substring(0, VoiceDraft.agreed(before, now));
    }

    @Test
    public void wholeWordsTwoHearingsAgreeOnAreSettled() {
        assertEquals("", settled("", "Open the"));
        assertEquals("Open the", settled("Open the", "Open the door"));
        assertEquals("Open", settled("Open the", "Open then door"));
        assertEquals("Open the", settled("Open the do", "Open the dog"));
        assertEquals("Open the door", settled("Open the door", "Open the door"));
        assertEquals("Open the", settled("Open the door", "Open the"));
        assertEquals("", settled("Open", "Often"));
    }

    @Test
    public void aLanguageWithoutSpacesSettlesSignBySign() {
        assertEquals("今日は", settled("今日は天", "今日は電気"));
        assertEquals("", settled("今", "明日"));
    }

    @Test
    public void eachPhraseStartsAfreshAndKeepsItsLanguageOnceSure() {
        VoiceDraft draft = new VoiceDraft();
        assertEquals(0, draft.heard(1, "Open the", "en-ru-uk:en", 900));
        assertNull("too short to be sure", draft.voiceFor(1));
        assertEquals(8, draft.heard(1, "Open the door", "en-ru-uk:en", 2_100));
        assertEquals("en-ru-uk:en", draft.voiceFor(1));
        assertEquals("Open the", draft.settledOf(1));
        assertEquals("", draft.settledOf(2));
        assertNull(draft.voiceFor(2));
        assertEquals("the next phrase", 0, draft.heard(2, "Open the door", null, 900));
    }
}
