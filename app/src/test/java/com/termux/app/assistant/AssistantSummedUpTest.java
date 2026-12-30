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

import java.util.List;

/** A chat whose older part is summed up before a question, once it is long enough. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantSummedUpTest extends AgentHarness {
    private boolean due;

    @Before
    public void setUp() {
        // Due at any length once asked for; little stays word for word, so a short chat has an older part.
        agent.asking(() -> new AgentCompaction.Settings(true, 16_384, 10, due ? 40 : 0), java.util.Collections::emptyMap);
    }

    private void ask(String question, String answered) {
        replies.add(says(answered));
        assertTrue(engine.send(chat, question));
    }

    private String body(int i) throws Exception {
        return bodies.get(i).getJSONArray("messages").getJSONObject(1).getString("content");
    }

    /** The same, after the request for a summary that answers {@code summary}. */
    private void askWhenDue(String summary, String question, String answered) {
        due = true;
        replies.add(says(summary));
        ask(question, answered);
        due = false;
    }

    @Test
    public void theOlderPartIsTheSummaryFromThenOnAndTheNextSummaryBringsItUpToDate() throws Exception {
        ask("first", "one");
        ask("second", "two");
        askWhenDue("SUMMARY ONE", "third", "three");

        assertTrue(body(2), body(2).contains("first"));
        assertFalse(body(2).contains("<previous-summary>"));
        assertEquals("three", answer().text);
        assertFalse(sent(3).toString().contains("first"));
        assertTrue(bodies.get(3).toString().contains("SUMMARY ONE"));

        askWhenDue("SUMMARY TWO", "fourth", "four");
        String asked = body(4);
        assertTrue(asked, asked.contains("<previous-summary>\nSUMMARY ONE\n</previous-summary>"));
        assertTrue(asked.contains("third") || asked.contains("two"));
        assertFalse("the old summary is not told as talk", asked.substring(0, asked.indexOf("</conversation>")).contains("SUMMARY ONE"));
        ask("fifth", "five");
        assertTrue(sent(6).toString().contains("SUMMARY TWO"));
        assertFalse(sent(6).toString().contains("SUMMARY ONE"));
    }

    @Test
    public void aFailedSummaryLeavesTheChatAsItWas() throws Exception {
        ask("first", "one");
        ask("second", "two");
        due = true;
        replies.add(fails());
        ask("third", "three");
        due = false;
        assertEquals("three", answer().text);
        ask("fourth", "four");
        assertEquals("user: first", sent(bodies.size() - 1).get(0));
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
        askWhenDue("SUMMARY: Sara asks about 8 pm", "third", "three");

        sends[0] = false;
        ask("fourth", "four");
        String without = bodies.get(bodies.size() - 1).toString();
        assertFalse(without, without.contains("Sara"));
        assertTrue("the chat is there without its summary", without.contains("zebra"));

        // A summary made without them stands in for them from then on.
        askWhenDue("SUMMARY without", "fifth", "five");
        assertFalse(bodies.get(bodies.size() - 2).toString().contains("Sara"));
        ask("sixth", "six");
        String after = bodies.get(bodies.size() - 1).toString();
        assertTrue(after, after.contains("SUMMARY without"));
        assertFalse(after, after.contains("zebra"));
    }
}
