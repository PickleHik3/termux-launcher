package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.DockAssistant.State;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** What the large widget reads from the chats: only when one stands, and never one chat's words for another's. */
public class AssistantDockFactsTest {
    private final ArrayDeque<Runnable> io = new ArrayDeque<>();
    private final List<String> read = new ArrayList<>();
    private int told;
    private final AssistantDockFacts facts = new AssistantDockFacts(new AssistantDockFacts.Chats() {
        @NonNull @Override public String asked(long chat) {
            read.add("asked " + chat);
            return " question " + chat + "\n";
        }

        @NonNull @Override public String broke(long chat) {
            read.add("broke " + chat);
            return "offline";
        }

        @Override public long next() { return 9L; }
    }, io::add, Runnable::run, () -> told++);

    private void reads() {
        while (!io.isEmpty()) io.poll().run();
    }

    @Test
    public void nothingIsReadUntilAWidgetHasRoomForIt() {
        facts.show(3L, State.WORKS);
        reads();
        assertEquals(new ArrayList<String>(), read);
        facts.want(true);
        reads();
        assertEquals("question 3", facts.asked());
        assertEquals(9L, facts.next());
        assertEquals(1, told);
    }

    @Test
    public void anotherChatsQuestionIsNeverShown() {
        facts.want(true);
        facts.show(3L, State.WORKS);
        Runnable late = io.pollLast();
        facts.show(4L, State.WORKS);
        assertEquals("", facts.asked());
        reads();
        late.run();
        assertEquals("question 4", facts.asked());
        facts.show(0L, State.REST);
        reads();
        assertEquals("", facts.asked());
    }

    @Test
    public void whyItBrokeOffIsReadOnlyThen() {
        facts.want(true);
        facts.show(3L, State.WORKS);
        reads();
        assertEquals("", facts.broke());
        facts.show(3L, State.FAILED);
        reads();
        assertEquals("offline", facts.broke());
        facts.show(3L, State.WORKS);
        reads();
        assertEquals("", facts.broke());
    }
}
