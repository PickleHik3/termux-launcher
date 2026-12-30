package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.termux.app.assistant.usage.ContextUsage;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** How full a chat is, for any chat and any model: the card has a number without being asked for one. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantContextUsageTest extends AgentHarness {
    @Test
    public void aChatNotBegunTakesWhatGoesWithItsFirstQuestion() {
        ContextUsage none = engine.contextUsage(-1L);
        assertEquals(100_000, none.windowTokens);
        assertTrue("the prompt and the tools", none.usedTokens > 0);
        replies.add(says("one two three four five six seven eight nine ten"));
        engine.send(chat, "first");
        assertTrue(engine.contextUsage(chat).usedTokens > none.usedTokens);
    }

    @Test
    public void aLocalModelsChatFillsItsWindowAndNoMore() {
        model = "gemma";
        assertEquals(0, engine.contextUsage(-1L).usedTokens);
        replies.add(says("words"));
        engine.send(chat, "hello");
        ContextUsage now = engine.contextUsage(chat);
        assertEquals(4096, now.windowTokens);
        assertEquals(ContextFitter.estimateTokens("hello") + ContextFitter.estimateTokens("words"), now.usedTokens);
        replies.add(says("words"));
        engine.send(chat, "word ".repeat(9_000));
        assertEquals(100, engine.contextUsage(chat).percent());
        assertEquals(4096, engine.contextUsage(chat).usedTokens);
        model = null;
        assertNull(engine.contextUsage(chat));
    }
}
