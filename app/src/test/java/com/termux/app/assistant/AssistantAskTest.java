package com.termux.app.assistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AssistantAskTest {
    @Test
    public void aQuestionAsksHoweverItIsPut() {
        for (String text : new String[] {"how do I hide an app", "What is tlstore?", "Hey, where did my apps go",
                "can I use a mouse", "explain Overview", "can you tell me how to split a pane",
                "I want to know why it stops", "the keyboard is gone?", "what\u2019s a pane"}) {
            assertTrue(text, AssistantAsk.isQuestion(text));
        }
    }

    @Test
    public void aRequestIsNotAQuestionThoughItEndsLikeOne() {
        for (String text : new String[] {"make the text bigger", "can you make the text bigger?",
                "please turn on dark mode", "could you turn the bell off?", "I want a blinking cursor",
                "light theme please", "my eyes hurt at night", ""}) {
            assertFalse(text, AssistantAsk.isQuestion(text));
        }
    }
}
