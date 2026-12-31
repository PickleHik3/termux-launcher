package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.assistant.link.CodingAgent;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Whose turn it is, without a model: an answer is made when the test runs its chat's thread. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AnswerTurnsTest {
    private static final String ONLINE = "remote/claude-sonnet", PHONE = "gemma";
    private static final int MOST_ONLINE = 2;

    private AssistantChatStore store;
    /** Each a thread that has yet to run. */
    private final ArrayDeque<Runnable> threads = new ArrayDeque<>();
    private final List<Long> made = new ArrayList<>();
    private AnswerTurns turns;

    @Before
    public void setUp() {
        store = new AssistantChatStore(new File(ApplicationProvider.<Application>getApplicationContext().getCacheDir(), "turns_" + System.nanoTime() + ".db"));
        turns = new AnswerTurns(threads::add, MOST_ONLINE, g -> {
            made.add(g.live.messageId());
            turns.end(g);
        });
    }

    private Generation answer(long chat, long message) {
        LiveAnswer live = new LiveAnswer(store, () -> 1L, () -> { });
        live.storedAs(message);
        return new Generation(chat, null, message, store, live, g -> null, g -> null);
    }

    private Generation agents(long chat, long message) {
        Generation g = answer(chat, message);
        g.other = new StartedAgent(chat, CodingAgent.CLAUDE, "one", null, null, null, 0L);
        return g;
    }

    private static AssistantMessage waiting(long chat, long message) {
        return new AssistantMessage(message, chat, AssistantMessage.ROLE_ASSISTANT, "", AssistantMessage.STATE_WAITING, null, 1);
    }

    private static List<AssistantMessage> chats(long... chats) {
        List<AssistantMessage> out = new ArrayList<>();
        for (long chat : chats) out.add(waiting(chat, chat * 10));
        return out;
    }

    private List<Long> next(@Nullable String model, List<AssistantMessage> waiting) {
        List<Long> told = new ArrayList<>();
        for (AssistantMessage each : turns.next(waiting, model, w -> answer(w.chatId, w.id))) told.add(each.id);
        return told;
    }

    @Test
    public void asManyBeginAsThereArePlacesAndTheRestIsToldOnce() {
        assertEquals(List.of(30L, 40L), next(ONLINE, chats(1, 2, 3, 4)));
        assertEquals(List.of(1L, 2L), turns.chats());
        assertEquals("those know it already", List.of(), next(ONLINE, chats(3, 4)));
        assertEquals(Conversation.Waits.What.PLACE, turns.waits(30).what);
        threads.remove().run();
        next(ONLINE, chats(3, 4));
        assertEquals("the oldest is next", List.of(2L, 3L), turns.chats());
    }

    @Test
    public void thePhoneAnswersOneChatAndAnAgentHasAPlaceOfItsOwn() {
        turns.setMostAgents(1);
        next(PHONE, chats(1, 2));
        assertEquals(List.of(1L), turns.chats());
        assertEquals(1L, turns.waits(20).chatId);
        Generation agent = agents(5, 50), another = agents(6, 60);
        assertTrue(turns.begin(agent) && turns.place(agent, PHONE));
        assertTrue(turns.begin(another));
        assertFalse(turns.place(another, PHONE));
        assertTrue(turns.putOff(another));
        assertEquals("the phone's is not what it waits for", Conversation.Waits.What.PLACE, turns.waits(60).what);
    }

    @Test
    public void aStoppedAnswerGivesUpItsChatAtOnceAndItsThreadWhenItHasEnded() {
        Generation first = answer(1, 10), second = answer(1, 11);
        assertTrue(turns.begin(first));
        assertFalse("one at a time", turns.begin(second));
        assertEquals(first, turns.stop(1, false));
        assertNull(turns.in(1));
        assertTrue("it has not ended", turns.works(1));
        assertTrue(turns.begin(second));
        assertEquals("both on one thread", 1, threads.size());
        threads.remove().run();
        assertEquals(List.of(10L, 11L), made);
        assertFalse(turns.works(1));
    }

    @Test
    public void nothingBeginsInAChatThatIsSetAsideOrHalted() {
        turns.setAside(List.of(1L), true);
        assertNull(turns.stop(2, true));
        assertTrue("it is at no work", turns.halt(3));
        next(ONLINE, chats(1, 2, 3, 4));
        assertEquals(List.of(4L), turns.chats());
        turns.setAside(List.of(1L), false);
        turns.resume(2);
        next(ONLINE, chats(1, 2, 3));
        assertEquals(List.of(4L, 1L), turns.chats());
    }

    @Test
    public void oneThatWasStoppedBeforeItFoundItsPlaceIsNotPutOff() {
        Generation g = answer(1, 10);
        turns.begin(g);
        turns.stop(1, false);
        assertTrue("it needs none", turns.place(g, PHONE));
        assertFalse(turns.putOff(g));
        assertTrue("no other begins until it ended", next(ONLINE, chats(1)).isEmpty() && turns.chats().isEmpty());
    }

    @Test
    public void whatWaitsForTheModelWaitsForNoPlace() {
        next(PHONE, chats(1, 2));
        turns.setModelReady(false);
        assertEquals(Conversation.Waits.What.MODEL, turns.waits(20).what);
    }

    /** Whatever comes in whatever order: no more at work than there are places, one of a chat, and none is lost. */
    @Test
    public void placesAreNeverOvertakenAndEveryQuestionIsAnsweredOnce() {
        for (int seed = 0; seed < 200; seed++) {
            Random random = new Random(seed);
            threads.clear();
            made.clear();
            setUp();
            List<AssistantMessage> waits = new ArrayList<>();
            Map<Long, Generation> begun = new HashMap<>();
            long message = 0;
            for (int step = 0; step < 60 || !waits.isEmpty() || !threads.isEmpty(); step++) {
                long chat = 1 + random.nextInt(5);
                switch (step < 60 ? random.nextInt(5) : 3 + random.nextInt(2)) {
                    case 0:
                    case 1:
                        waits.add(waiting(chat, ++message));
                        break;
                    case 2:
                        turns.stop(chat, false);
                        break;
                    case 3:
                        turns.next(waits, ONLINE, w -> {
                            Generation g = answer(w.chatId, w.id);
                            begun.put(w.id, g);
                            return g;
                        });
                        waits.removeIf(w -> turns.isPlaced(begun.getOrDefault(w.id, answer(0, 0))));
                        break;
                    default:
                        if (!threads.isEmpty()) threads.remove().run();
                }
                assertTrue("seed " + seed, turns.chats().size() <= MOST_ONLINE);
            }
            assertEquals("seed " + seed, message, made.size());
            assertEquals("seed " + seed, message, made.stream().distinct().count());
            assertTrue("seed " + seed, turns.chats().isEmpty());
        }
    }
}
