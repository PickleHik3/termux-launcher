package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.assistant.agent.AgentImage;
import com.termux.app.assistant.agent.AgentSteer;
import com.termux.app.assistant.agent.AgentTranscript;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** What the user sends into an answer, without a model or an engine: a real store, and a chat that writes down what it is told. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class SentQuestionsTest {
    private static final List<File> NONE = Collections.emptyList();
    private static final List<File> UNREADABLE = List.of(new File("/nowhere/at/all.png"));

    private final class Chat implements SentQuestions.Chat {
        final List<String> rejected = new ArrayList<>();
        final List<String> handled = new ArrayList<>();
        final List<String> given = new ArrayList<>();
        /** What happens while the extensions look. */
        Runnable looking;
        boolean extensions;
        boolean stopped;

        @Nullable @Override public List<AgentImage> copies(@NonNull List<File> files) {
            return files.isEmpty() ? new ArrayList<>() : null;
        }

        @Nullable @Override public SentQuestions.Heard hear(@NonNull String text) {
            if (looking != null) looking.run();
            return extensions ? new SentQuestions.Heard(text.startsWith("!"), text.replace("?", "")) : null;
        }

        @Nullable @Override public String expand(@NonNull String text) {
            return text.startsWith("/") ? "all of " + text : null;
        }

        @Override public boolean stopped() {
            return stopped;
        }

        @Override public void rejected(@NonNull String text, @NonNull List<File> files) {
            rejected.add(text);
        }

        @Override public void handled(@NonNull String text) {
            handled.add(text);
        }

        @Override public void given(long messageId, @NonNull String text) {
            given.add(text);
        }

        @Override public void held(long waiting) {
            assertEquals(AssistantMessage.STATE_WAITING, store.message(waiting).state);
        }

        @Override public void changed() {
        }
    }

    private final Chat chat = new Chat();
    /** The work left for later, until a test does it. */
    private final ArrayDeque<Runnable> later = new ArrayDeque<>();
    private File file;
    private AssistantChatStore store;
    private long id;
    private long answer;
    private SentQuestions sent;

    @Before
    public void setUp() {
        file = new File(ApplicationProvider.<Application>getApplicationContext().getCacheDir(), "sent_" + System.nanoTime() + ".db");
        store = new AssistantChatStore(file);
        begin();
    }

    private void begin() {
        id = store.createChat(1);
        store.appendMessage(id, AssistantMessage.ROLE_USER, "go", AssistantMessage.STATE_COMPLETE, 1);
        answer = store.appendMessage(id, AssistantMessage.ROLE_ASSISTANT, "", AssistantMessage.STATE_STREAMING, 1);
        sent = new SentQuestions(store, id, true, chat, later::add, () -> 2L);
    }

    private void work() {
        while (!later.isEmpty()) later.remove().run();
    }

    private void keep(AgentSteer steer) {
        sent.kept(answer, AgentTranscript.steered(steer.typed, steer.images));
    }

    private static List<String> texts(List<AssistantEngine.Sent> sent) {
        List<String> out = new ArrayList<>();
        for (AssistantEngine.Sent each : sent) out.add(each.text);
        return out;
    }

    /** The held questions of the chat, once the process has begun anew. */
    private List<String> heldAfterARestart() {
        store.close();
        store = new AssistantChatStore(file);
        List<String> out = new ArrayList<>();
        List<AssistantMessage> all = store.messages(id);
        for (int i = 2; i < all.size(); i++) if (all.get(i).isUser()) out.add(all.get(i).text);
        return out;
    }

    @Test
    public void theModelGetsACommandAsWhatItStandsForAndTheChatKeepsWhatWasTyped() {
        assertTrue(sent.add("/review", NONE));
        AgentSteer steer = sent.next().get(0);
        assertEquals("all of /review", steer.text);
        assertEquals("/review", steer.typed);
        keep(steer);
        assertEquals(List.of("/review"), chat.given);
        work();
        assertTrue(heldAfterARestart().isEmpty());
    }

    @Test
    public void oneTheModelHasOnlyBeenGivenIsHeldAfterARestart() {
        sent.add("so?", NONE);
        work();
        assertEquals(1, sent.next().size());
        assertTrue("the user cannot have it back", sent.takeAllBack().isEmpty());
        assertEquals(List.of("so?"), heldAfterARestart());
    }

    @Test
    public void anAnswerThatEndsWhileTheExtensionsLookHoldsWhatTheyLookAt() {
        chat.extensions = true;
        chat.looking = () -> sent.end();
        sent.add("so?", NONE);
        assertTrue(sent.next().isEmpty());
        work();
        assertEquals(List.of("so?"), heldAfterARestart());
        assertTrue("they are to see it yet", store.inputDue(store.messages(id).get(2).id));
    }

    @Test
    public void whatTheExtensionsSaidOnceTheAnswerWasStoppedCountsForNothing() {
        chat.extensions = true;
        chat.looking = () -> chat.stopped = true;
        sent.add("so?", NONE);
        assertTrue(sent.next().isEmpty());
        assertEquals(List.of("so?"), texts(sent.waiting()));
    }

    @Test
    public void oneWhosePictureCannotBeReadIsTheUsersAgainWhicheverComesFirst() {
        sent.add("look", UNREADABLE);
        work();
        assertEquals(List.of("look"), chat.rejected);
        assertTrue(sent.isEmpty());
        sent.add("and this", UNREADABLE);
        assertTrue(sent.next().isEmpty());
        sent.add("and that", UNREADABLE);
        sent.end();
        work();
        assertEquals(List.of("look", "and this", "and that"), chat.rejected);
        assertTrue(heldAfterARestart().isEmpty());
    }

    @Test
    public void whatWasSentBeforeItClosedStaysForItsEnd() {
        sent.add("so?", NONE);
        sent.close();
        assertFalse(sent.add("too late", NONE));
        assertEquals(List.of("so?"), texts(sent.waiting()));
        sent.end();
        work();
        assertEquals(List.of("so?"), heldAfterARestart());
    }

    @Test
    public void theNewestOfTwoAlikeIsTakenBack() {
        sent.add("so?", NONE);
        sent.add("and?", NONE);
        sent.add("so?", NONE);
        assertEquals("so?", sent.takeBack("so?").text);
        assertEquals(List.of("so?", "and?"), texts(sent.waiting()));
        assertNull(sent.takeBack("never sent"));
    }

    /** The answer failed before a word to the second: it is asked before the one that was still waiting, and is in the chat once. */
    @Test
    public void whatAFailedAnswerSaidNothingToIsAskedNext() throws Exception {
        for (String text : new String[] {"first", "second"}) {
            assertTrue(sent.add(text, NONE));
            keep(sent.next().get(0));
        }
        assertTrue(sent.add("third", NONE));
        List<String> kept = store.agentSteps(id).get(answer);
        sent.askNext(answer, kept.subList(1, 2));
        assertEquals(List.of("second", "third"), texts(sent.waiting()));
        sent.askNext(answer, kept.subList(1, 2));
        assertEquals("once", List.of("second", "third"), texts(sent.waiting()));
        assertEquals("their waiting answers", 2, sent.end().size());
        work();
        assertEquals(kept.subList(0, 1), store.agentSteps(id).get(answer));
        assertEquals(List.of("second", "third"), heldAfterARestart());
    }

    @Test
    public void whatAnAnswerMadeAnewWasAskedIsAskedAgainAndShownToNoExtension() throws Exception {
        chat.extensions = true;
        store.appendAgentStep(id, answer, new JSONObject().put("role", "assistant").put("content", "words").toString());
        store.appendAgentStep(id, answer, AgentTranscript.steered("!as it was", Collections.emptyList()).toString());
        sent.askAgain(answer);
        assertEquals("!as it was", sent.next().get(0).typed);
        assertTrue(chat.handled.isEmpty());
    }

    /** Whatever happens in whatever order, a question ends with exactly one: its model, the user, an extension or the chat. */
    @Test
    public void noQuestionIsEverLostOrInTwoPlaces() throws Exception {
        for (int seed = 0; seed < 150; seed++) {
            Random random = new Random(seed);
            begin();
            chat.given.clear();
            chat.handled.clear();
            chat.rejected.clear();
            chat.extensions = random.nextBoolean();
            chat.stopped = false;
            List<String> asked = new ArrayList<>(), back = new ArrayList<>();
            ArrayDeque<AgentSteer> given = new ArrayDeque<>();
            chat.looking = () -> {
                if (random.nextInt(4) == 0) back.addAll(texts(sent.takeAllBack()));
            };
            for (int step = 0; step < 25; step++) {
                switch (random.nextInt(7)) {
                    case 0:
                    case 1:
                        // The extensions say another text than was typed where there is a question mark.
                        String text = (random.nextInt(5) == 0 ? "!" : "") + "question " + asked.size();
                        assertTrue(sent.add(text, random.nextInt(6) == 0 ? UNREADABLE : NONE));
                        asked.add(text);
                        break;
                    case 2:
                        if (!later.isEmpty()) later.remove().run();
                        break;
                    case 3:
                        given.addAll(sent.next());
                        break;
                    case 4:
                        if (!given.isEmpty()) keep(given.remove());
                        break;
                    case 5:
                        if (asked.isEmpty()) break;
                        AssistantEngine.Sent one = sent.takeBack(asked.get(random.nextInt(asked.size())));
                        if (one != null) back.add(one.text);
                        break;
                    default:
                        if (random.nextInt(4) == 0) back.addAll(texts(sent.takeAllBack()));
                }
            }
            // The loop keeps what it was given before it asks for more, or the process ends with it.
            boolean dies = random.nextBoolean();
            if (!dies) while (!given.isEmpty()) keep(given.remove());
            // It fails, before a word to the last few it kept.
            List<String> kept = store.agentSteps(id).get(answer);
            if (!dies && kept != null && random.nextBoolean()) {
                List<String> unanswered = new ArrayList<>(kept.subList(random.nextInt(kept.size() + 1), kept.size()));
                for (String step : unanswered) assertTrue(chat.given.remove(new JSONObject(step).getString("content")));
                sent.askNext(answer, unanswered);
                assertEquals(kept.size() - unanswered.size(), store.agentSteps(id).getOrDefault(answer, List.of()).size());
            }
            sent.end();
            work();
            List<String> ends = new ArrayList<>(back);
            ends.addAll(chat.given);
            ends.addAll(chat.handled);
            ends.addAll(chat.rejected);
            ends.addAll(heldAfterARestart());
            List<String> unwritten = new ArrayList<>();
            // Given before it was ever written down, as in the moment before a process dies: nothing holds that one.
            if (dies) for (AgentSteer each : given) if (!ends.contains(each.typed)) unwritten.add(each.typed);
            ends.addAll(unwritten);
            Collections.sort(ends);
            Collections.sort(asked);
            assertEquals("seed " + seed, asked, ends);
            assertFalse("seed " + seed, sent.add("too late", NONE));
        }
    }

    @Test
    public void aStepKeptWithoutAQuestionStillStandsInTheAnswer() throws Exception {
        sent.kept(answer, new JSONObject().put("role", "user").put("content", "from nowhere"));
        assertEquals(1, store.agentSteps(id).get(answer).size());
    }
}
