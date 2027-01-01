package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** A question sent into the answer being written. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantSteeringTest extends AgentHarness {
    private final List<String> states = new ArrayList<>();

    private List<String> rows() {
        List<String> out = new ArrayList<>();
        for (AssistantMessage m : store.messages(chat)) out.add(m.role + " " + m.state + " " + m.text);
        return out;
    }

    private List<String> waiting() {
        List<String> out = new ArrayList<>();
        for (AssistantEngine.Sent each : engine.queued(chat)) out.add(each.text);
        return out;
    }

    private Runnable steering(String text) {
        return () -> {
            assertTrue(engine.steer(chat, text));
            assertEquals(List.of(text), waiting());
        };
    }

    @Test
    public void itReachesTheModelAfterTheStepItIsAtAndStaysThereWhenTheChatIsReadAgain() throws Exception {
        replies.add(calls("bash", "{\"command\":\"echo one\"}").during(steering("also say two")));
        replies.add(says("One and two."));

        assertTrue(engine.send(chat, "say one"));

        List<String> now = sent(1);
        assertEquals(List.of("user: say one", "assistant:  [bash]", "tool: one", "user: also say two"), trimmed(now));
        assertEveryCallHasOneResult(1);
        assertTrue(waiting().isEmpty());
        assertEquals(List.of("user complete say one", "assistant complete One and two."), rows());
        assertEquals("also say two", engine.steered(answer().id).get(0).text);
        assertEquals(0, engine.steered(answer().id).get(0).at);
        assertEquals("after the one step", 1, engine.steeredIn(chat).get(answer().id).get(0).steps);

        replies.add(says("Yes."));
        assertTrue(engine.send(chat, "done?"));
        assertEquals(List.of("user: say one", "assistant:  [bash]", "tool: one", "user: also say two", "assistant: One and two.",
            "user: done?"), trimmed(sent(2)));
    }

    private static List<String> trimmed(List<String> sent) {
        List<String> out = new ArrayList<>();
        for (String line : sent) out.add(line.replace("\n", " ").trim());
        return out;
    }

    @Test
    public void aModelThatAnsweredInWordsGoesOnWithWhatWaits() throws Exception {
        replies.add(says("First.").during(steering("and more")));
        replies.add(says("More."));

        assertTrue(engine.send(chat, "go"));

        assertEquals(List.of("user: go", "assistant: First.", "user: and more"), sent(1));
        assertEquals(List.of("user complete go", "assistant complete First.\n\nMore."), rows());
        assertEquals("First.".length(), engine.steered(answer().id).get(0).at);
        replies.add(says("Ok."));
        engine.send(chat, "next");
        assertEquals(List.of("user: go", "assistant: First.", "user: and more", "assistant: More.", "user: next"), sent(2));
    }

    @Test
    public void anAnswerThatFailsFirstLeavesItAsAHeldQuestion() throws Exception {
        replies.add(fails().during(steering("still this")));
        replies.add(says("Here."));

        assertTrue(engine.send(chat, "go"));

        assertEquals("assistant error ", rows().get(1));
        assertEquals("user complete still this", rows().get(2));
        assertEquals("assistant complete Here.", rows().get(3));
        assertTrue(waiting().isEmpty());
    }

    /** The model had the question, and the connection went before a word to it. */
    @Test
    public void oneThatWasSentInAndGotNoWordIsAskedOnceMoreAfterTheFailure() throws Exception {
        replies.add(calls("bash", "{\"command\":\"echo one\"}").during(steering("and this")));
        replies.add(fails());
        replies.add(fails());

        assertTrue(engine.send(chat, "go"));

        assertEquals(List.of("user complete go", "assistant error ", "user complete and this", "assistant error "), rows());
        assertEquals("asked once more, and no third time", 3, bodies.size());
        assertTrue("it stands in the chat once", engine.steeredIn(chat).isEmpty());
        assertTrue(waiting().isEmpty());
    }

    @Test
    public void oneThatGotAWordStaysWhereItIs() throws Exception {
        replies.add(calls("bash", "{\"command\":\"echo one\"}").during(steering("and this")));
        Reply cut = says("It is");
        cut.after = () -> { };
        cut.error = fails().error;
        replies.add(cut);

        assertTrue(engine.send(chat, "go"));

        assertEquals(List.of("user complete go", "assistant error It is"), rows());
        assertEquals("and this", engine.steered(answer().id).get(0).text);
    }

    /** Two wait behind the failure. */
    @Test
    public void aStopWhileTheFirstOfThemIsAnsweredAsksNoMore() throws Exception {
        replies.add(calls("bash", "{\"command\":\"echo one\"}").during(() -> {
            assertTrue(engine.steer(chat, "first"));
            assertTrue(engine.steer(chat, "second"));
        }));
        replies.add(fails());
        replies.add(says("Fir").during(() -> engine.stop(chat)));

        assertTrue(engine.send(chat, "go"));

        assertEquals(List.of("user complete go", "assistant error ", "user complete first", "assistant stopped ", "user complete second",
            "assistant stopped "), rows());
        assertEquals(3, bodies.size());
    }

    /** Asked again without tools, an answer takes no questions: what went into the first try is asked after it. */
    @Test
    public void anAnswerMadeAgainWithoutToolsLosesNoQuestion() throws Exception {
        replies.add(says("Let me see.").during(steering("and this")));
        replies.add(refusesTools().during(steering("then that")));
        for (String words : new String[] {"One.", "Two.", "Three."}) replies.add(says(words));

        assertTrue(engine.send(chat, "go"));

        assertEquals(List.of("user complete go", "assistant complete Let me see.\n\nOne.", "user complete and this", "assistant complete Two.",
            "user complete then that", "assistant complete Three."), rows());
        assertTrue(waiting().isEmpty());
    }

    @Test
    public void stopLeavesItAsAHeldQuestionAndNoCallWithoutAResult() throws Exception {
        replies.add(calls("bash", "{\"command\":\"echo one\"}", "bash", "{\"command\":\"echo two\"}").during(() -> {
            steering("instead").run();
            engine.stop(chat);
        }));
        replies.add(says("Instead."));

        assertTrue(engine.send(chat, "go"));

        assertEquals("assistant stopped ", rows().get(1));
        assertEquals("user complete instead", rows().get(2));
        assertEquals("assistant complete Instead.", rows().get(3));
        assertEquals(2, bodies.size());
        assertEveryCallHasOneResult(1);
    }

    @Test
    public void wordsStoppedAfterAStepStayForTheNextQuestion() throws Exception {
        Reply last = says("Half a thought");
        last.after = () -> engine.stop(chat);
        last.error = com.termux.ai.FeatureRequest.Event.error("generation_cancelled", "The generation was cancelled.");
        replies.add(calls("bash", "{\"command\":\"echo one\"}"));
        replies.add(last);
        engine.send(chat, "go");
        assertEquals("assistant stopped Half a thought", rows().get(1));

        replies.add(says("Yes."));
        engine.send(chat, "go on");
        assertEquals(List.of("user: go", "assistant:  [bash]", "tool: one", "assistant: Half a thought", "user: go on"),
            trimmed(sent(2)));
    }

    @Test
    public void aStoppedAnswerTakesNothingMore() {
        replies.add(says("Words.").during(() -> {
            engine.stop(chat);
            assertFalse(engine.steer(chat, "too late"));
        }));

        engine.send(chat, "go");

        assertEquals(2, rows().size());
    }

    @Test
    public void whatWaitedWhenTheProcessEndedIsAHeldQuestion() {
        replies.add(says("One."));
        engine.send(chat, "go");
        store.addSteer(chat, "lost?", null, 2);
        store.close();

        store = new AssistantChatStore(db);

        assertEquals("user complete lost?", rows().get(2));
        assertEquals("assistant waiting ", rows().get(3));
        store.close();
        store = new AssistantChatStore(db);
        assertEquals("once only", 4, rows().size());
    }

    @Test
    public void whatIsTakenBackNeverReachesTheModel() throws Exception {
        replies.add(calls("bash", "{\"command\":\"echo one\"}").during(() -> {
            steering("never mind").run();
            assertEquals("never mind", engine.takeAllBack(chat).get(0).text);
        }));
        replies.add(says("One."));

        engine.send(chat, "go");

        assertFalse(bodies.get(1).toString().contains("never mind"));
        assertEquals(2, rows().size());
        store.close();
        store = new AssistantChatStore(db);
        assertEquals(2, rows().size());
    }

    @Test
    public void oneOfThoseThatWaitIsTakenBackAlone() throws Exception {
        replies.add(calls("bash", "{\"command\":\"echo one\"}").during(() -> {
            assertTrue(engine.steer(chat, "plum jam"));
            assertTrue(engine.steer(chat, "fig roll"));
            assertNull(engine.takeBack(chat, "third"));
            assertEquals("plum jam", engine.takeBack(chat, "plum jam").text);
            assertEquals(List.of("fig roll"), waiting());
        }));
        replies.add(says("One."));

        engine.send(chat, "go");

        assertFalse(bodies.get(1).toString().contains("plum jam"));
        assertTrue(bodies.get(1).toString().contains("fig roll"));
        assertNull("its model has it", engine.takeBack(chat, "fig roll"));
        store.close();
        store = new AssistantChatStore(db);
        assertEquals(2, rows().size());
    }

    @Test
    public void thereIsNothingToSteerWithoutAnAgentsAnswer() throws Exception {
        assertFalse(engine.steer(chat, "nobody answers"));
        model = "gemma";
        replies.add(says("Local.").during(() -> states.add(String.valueOf(engine.steer(chat, "guided")))));
        engine.send(chat, "go");
        assertEquals(List.of("false"), states);
    }

    @Test
    public void anAnswerMadeAgainIsAskedWhatWasSteeredIntoTheFirst() throws Exception {
        replies.add(says("First.").during(steering("in French")));
        replies.add(says("Premier."));
        engine.send(chat, "go");
        replies.add(says("Encore."));

        assertTrue(engine.retry(answer().id));

        assertEquals(List.of("user: go\n\nin French"), sent(2));
        assertEquals("Encore.", answer().text);
        assertEquals(1, engine.steered(answer().id).size());
    }
}
