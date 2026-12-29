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
    private final List<AssistantEngine.Compacted> ended = new ArrayList<>();

    @Before
    public void setUp() {
        // Little stays word for word, so a short chat has an older part.
        agent.asking(() -> new AgentCompaction.Settings(true, 16_384, 10, 0), java.util.Collections::emptyMap);
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) { }
            @Override public void onChatsChanged() { }
            @Override public void onCompacted(long chatId, AssistantEngine.Compacted how) { ended.add(how); }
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

        assertEquals(List.of(AssistantEngine.Compacted.DONE), ended);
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

        assertEquals(List.of(AssistantEngine.Compacted.FAILED, AssistantEngine.Compacted.FAILED), ended);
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

        assertEquals(List.of(AssistantEngine.Compacted.NOTHING, AssistantEngine.Compacted.NOTHING), ended);
        assertEquals(1, bodies.size());
    }

    /** Seen by the review: a full chat was said to have nothing to sum up while four others were being answered. */
    @Test
    public void aChatThatFindsNoPlaceIsNotSaidToHaveNothingToSumUp() {
        ask("first", "one");
        ask("second", "two");
        answering(AssistantEngine.MOST_ONLINE, () -> engine.compact(chat, null));
        assertEquals(List.of(AssistantEngine.Compacted.FAILED), ended);
    }

    /** {@code then} while {@code chats} others are being answered. */
    private void answering(int chats, Runnable then) {
        if (chats == 0) {
            then.run();
            return;
        }
        replies.add(says("yes").during(() -> answering(chats - 1, then)));
        assertTrue(engine.send(store.createChat(chats), "well?"));
    }

    @Test
    public void aSummaryMadeWithTheNotificationsIsNotSentOnceTheUserForbidsThem() throws Exception {
        Boolean[] sends = {true};
        engine.setMissed(new AssistantMissedSource(androidx.test.core.app.ApplicationProvider.getApplicationContext()) {
            @Override boolean access() { return true; }
            @Override Boolean sends() { return sends[0]; }
            @Override void told(java.util.Set<String> seen) { }

            @androidx.annotation.NonNull @Override AssistantMissed.Picked read(boolean all) {
                return AssistantMissed.pick(java.util.Collections.singletonList(
                    new com.termux.app.launcher.widget.builtin.NotificationsWidgetData.Item(
                        "k", "p.messages", "Messages", "Sara", "Does 8 pm work?", 500L, null, 0, true)),
                    "p.own", java.util.Collections.emptySet());
            }
        });
        ask("zebra", "one");
        ask("What did I miss?", "Now: Sara waits for you\n1: Sara asks about 8 pm");
        ask("second", "two");
        replies.add(says("SUMMARY: Sara asks about 8 pm"));
        assertTrue(engine.compact(chat, null));

        sends[0] = false;
        ask("third", "three");
        String without = bodies.get(bodies.size() - 1).toString();
        assertFalse(without, without.contains("Sara"));
        assertTrue("the chat is there without its summary", without.contains("zebra"));

        // A summary made without them stands in for them from then on.
        replies.add(says("SUMMARY without"));
        assertTrue(engine.compact(chat, null));
        assertFalse(bodies.get(bodies.size() - 1).toString().contains("Sara"));
        ask("fourth", "four");
        String after = bodies.get(bodies.size() - 1).toString();
        assertTrue(after, after.contains("SUMMARY without"));
        assertFalse(after, after.contains("zebra"));
    }
}
