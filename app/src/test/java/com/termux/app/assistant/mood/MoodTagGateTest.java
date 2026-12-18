package com.termux.app.assistant.mood;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MoodTagGateTest {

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
