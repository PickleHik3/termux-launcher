package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.termux.app.assistant.agent.AgentCompaction;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** A chat summed up because the user asked. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantCompactTest extends AgentHarness {
    private final List<Boolean> ended = new ArrayList<>();

    @Before
    public void setUp() {
        // Little stays word for word, so a short chat has an older part.
        agent.asking(() -> new AgentCompaction.Settings(true, 16_384, 10, 0), java.util.Collections::emptyMap);
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) { }
            @Override public void onChatsChanged() { }
            @Override public void onCompacted(long chatId, boolean done) { ended.add(done); }
        });
    }

    private void ask(String question, String answered) {
        replies.add(says(answered));
        assertTrue(engine.send(chat, question));
    }

    private String body(int i) throws Exception {
        return bodies.get(i).getJSONArray("messages").getJSONObject(1).getString("content");
    }

    @Test
    public void theOlderPartIsTheSummaryFromThenOnAndTheNextSummaryBringsItUpToDate() throws Exception {
        ask("first", "one");
        ask("second", "two");
        replies.add(says("SUMMARY ONE"));

        assertTrue(engine.compact(chat, "mind the paths"));

        assertEquals(List.of(true), ended);
        assertTrue(body(2), body(2).contains("first"));
        assertTrue(body(2).endsWith("Additional focus: mind the paths"));
        assertFalse(body(2).contains("<previous-summary>"));
        assertEquals("two", answer().text);
        ask("third", "three");
        assertFalse(sent(3).toString().contains("first"));
        assertTrue(bodies.get(3).toString().contains("SUMMARY ONE"));
        assertTrue(sent(3).toString().contains("assistant: two"));

        replies.add(says("SUMMARY TWO"));
        assertTrue(engine.compact(chat, null));
        String asked = body(4);
        assertTrue(asked, asked.contains("<previous-summary>\nSUMMARY ONE\n</previous-summary>"));
        assertTrue(asked.contains("third") || asked.contains("two"));
        assertFalse("the old summary is not told as talk", asked.substring(0, asked.indexOf("</conversation>")).contains("SUMMARY ONE"));
        ask("fourth", "four");
        assertTrue(sent(5).toString().contains("SUMMARY TWO"));
        assertFalse(sent(5).toString().contains("SUMMARY ONE"));
    }

    @Test
    public void stopOrAFailureLeavesTheChatAsItWas() throws Exception {
        ask("first", "one");
        ask("second", "two");
        replies.add(says("HALF").during(() -> {
            assertTrue(engine.isGenerating(chat));
            assertFalse(engine.send(chat, "meanwhile"));
            assertFalse(engine.steer(chat, "meanwhile"));
            assertFalse(engine.compact(chat, null));
            engine.stop(chat);
        }));
        engine.compact(chat, null);
        replies.add(fails());
        engine.compact(chat, null);

        assertEquals(List.of(false, false), ended);
        assertFalse(engine.isGenerating(chat));
        ask("third", "three");
        assertEquals("user: first", sent(bodies.size() - 1).get(0));
    }

    @Test
    public void thereIsNothingToSumUpInAnEmptyChatOrForAModelThatIsNoAgent() {
        engine.compact(chat, null);
        ask("first", "one");
        model = "gemma";
        engine.compact(chat, null);

        assertEquals(List.of(false, false), ended);
        assertEquals(1, bodies.size());
    }
}
