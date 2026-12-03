package com.termux.app.assistant.mood;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MoodTagGateTest {

    @Test
    public void asksByDefaultAndTheListStartsEmpty() {
        assertEquals(0, MoodTagGate.GATED.length);
        assertTrue(MoodTagGate.asks("gemma-3n-e2b"));
        assertTrue(MoodTagGate.asks("remote/gpt-x"));
    }

    @Test
    public void aNullOrEmptyIdAsks() {
        assertTrue(MoodTagGate.asks(null));
        assertTrue(MoodTagGate.asks(""));
        assertTrue(MoodTagGate.asks(null, new String[]{"a"}));
    }

    @Test
    public void aListedIdIsNotAsked() {
        String[] gated = {"small-one"};
        assertFalse(MoodTagGate.asks("small-one", gated));
        assertTrue(MoodTagGate.asks("big-one", gated));
    }
}
