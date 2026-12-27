package com.termux.app.assistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AssistantAskTest {
    @Test
    public void aQuestionAsksHoweverItIsPut() {
        for (String text : new String[] {"how do I hide an app", "What is tlstore?", "Hey, where did my apps go",
                "can I use a mouse", "explain Overview", "can you tell me how to split a pane",
                "I want to know why it stops", "the text is too small, where do I change it?",
                "what\u2019s a pane", "hey how do I hide an app", "ok so how do I split a pane",
                "and how do I undo that", "Please, how do I hide an app?", "please tell me how to hide an app"}) {
            assertTrue(text, AssistantAsk.isQuestion(text));
        }
    }

    @Test
    public void aRequestIsNotAQuestionThoughItEndsLikeOne() {
        for (String text : new String[] {"make the text bigger", "can you make the text bigger?",
                "please turn on dark mode", "it's too bright, could you turn on dark mode?",
                "why is it so bright? can you turn on dark mode", "help me make the text bigger",
                "can I have dark mode", "hey can you turn on dark mode?", "please do turn on dark mode",
                "ok dark mode, please", "I want a blinking cursor", "my eyes hurt at night",
                "Kannst du den Text gr\u00f6\u00dfer machen?", ""}) {
            assertFalse(text, AssistantAsk.isQuestion(text));
        }
    }
}
