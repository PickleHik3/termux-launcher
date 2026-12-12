package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;

/** The conversation's rules, over in-memory ports: no SQLite, no model, no views. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class ConversationTest {
    private ConversationFakes.Store store;
    private ConversationFakes.Runner runner;
    private ConversationFakes.Memory memory;
    private ConversationFakes.Observer observer;
    private ConversationFakes.Queue io;
    private ConversationFakes.Queue main;
    private Conversation c;

    @Before
    public void setUp() {
        store = new ConversationFakes.Store();
        runner = new ConversationFakes.Runner();
        memory = new ConversationFakes.Memory();
        observer = new ConversationFakes.Observer();
        io = new ConversationFakes.Queue();
        main = new ConversationFakes.Queue();
        c = new Conversation(store, runner, memory, () -> 4096, io, main, () -> 5000L);
        c.setObserver(observer);
    }

    private void settle() {
        for (int i = 0; i < 20 && (!io.work.isEmpty() || !main.work.isEmpty()); i++) {
            io.runAll();
            main.runAll();
        }
    }

    private long chatWith(String... texts) {
        long id = store.add("Chat " + store.nextId);
        for (int i = 0; i < texts.length; i++) {
            store.append(id, i % 2 == 0 ? AssistantMessage.ROLE_USER : AssistantMessage.ROLE_ASSISTANT, texts[i],
                AssistantMessage.STATE_COMPLETE);
        }
        return id;
    }

    // ------------------------------------------------------------------ opening and loading

    @Test public void theSavedChatOpensOnceOnTheFirstAttach() {
        long a = chatWith("hi", "hello");
        memory.saved = a;
        c.attach();
        settle();
        assertEquals(a, c.snapshot().chatId);
        assertEquals(2, c.snapshot().messages.size());
        assertEquals("Chat " + a, c.snapshot().title);
        c.newChat();
        settle();
        c.detach();
        c.attach();
        settle();
        assertEquals("a second attach does not bring the old chat back", -1L, c.snapshot().chatId);
    }

    @Test public void aLoadThatLandsAfterTheChatChangedIsDropped() {
        long a = chatWith("one", "two");
        long b = chatWith("three", "four", "five");
        c.open(a);
        c.open(b);
        settle();
        assertEquals(b, c.snapshot().chatId);
        assertEquals(3, c.snapshot().messages.size());
    }

    @Test public void aChatDeletedElsewhereReadsBackAsAnEmptyOne() {
        long a = chatWith("one", "two");
        c.open(a);
        settle();
        store.deleteChat(a);
        c.reload();
        settle();
        assertEquals(-1L, c.snapshot().chatId);
        assertEquals(-1L, memory.saved);
        assertTrue(c.snapshot().messages.isEmpty());
    }

    // --------------------------------------------------------------- one reset for every way out

    private void withOpenChatAndAQuestionJustSent(long id) {
        c.setModelReady(true);
        c.open(id);
        settle();
        c.send("a question");
        assertEquals("the question shows before the store has it", Collections.singletonList("a question"),
            c.snapshot().pending);
    }

    private void assertNothingLeftOver() {
        Conversation.Snapshot s = c.snapshot();
        assertTrue(s.messages.isEmpty());
        assertTrue("no ghost bubble", s.pending.isEmpty());
        assertEquals(-1, s.cutIndex);
        assertEquals("", s.title);
        assertFalse(s.hasThread());
    }

    @Test public void newChatLeavesNothingOfTheLastOne() {
        withOpenChatAndAQuestionJustSent(chatWith("one", "two"));
        c.newChat();
        assertNothingLeftOver();
        assertEquals(-1L, memory.saved);
    }

    @Test public void openingAnotherChatLeavesNothingOfTheLastOne() {
        withOpenChatAndAQuestionJustSent(chatWith("one", "two"));
        long other = chatWith("x", "y");
        c.open(other);
        Conversation.Snapshot s = c.snapshot();
        assertEquals(other, s.chatId);
        assertTrue(s.pending.isEmpty());
        assertTrue(s.messages.isEmpty());
        assertEquals("", s.title);
        assertEquals(other, memory.saved);
    }

    @Test public void deletingTheOpenChatLeavesNothingOfIt() {
        withOpenChatAndAQuestionJustSent(chatWith("one", "two"));
        c.delete(c.openChatId());
        assertNothingLeftOver();
        assertEquals(-1L, memory.saved);
    }

    @Test public void aChatGoneFromTheStoreLeavesNothingOfIt() {
        long id = chatWith("one", "two");
        withOpenChatAndAQuestionJustSent(id);
        store.deleteChat(id);
        c.reload();
        settle();
        assertNothingLeftOver();
    }

    @Test public void theChoiceIsSavedOncePerSwitch() {
        long a = chatWith("one", "two");
        c.open(a);
        assertEquals(1, memory.saves);
        c.newChat();
        assertEquals(2, memory.saves);
    }

    // -------------------------------------------------------------------------------- sending

    @Test public void aQuestionWithNoChatMakesOneAndIsSentIntoIt() {
        c.setModelReady(true);
        c.send("hello");
        settle();
        long id = c.openChatId();
        assertTrue(id > 0);
        assertEquals(id, memory.saved);
        assertEquals("send " + id + " hello", runner.calls.get(runner.calls.size() - 1));
        assertEquals(Collections.singletonList("hello"), c.snapshot().pending);
        assertEquals(Collections.singletonList("ok hello"), observer.sent);
    }

    @Test public void aChatThatCannotBeMadeHandsTheTextBack() {
        store.refuseCreate = true;
        c.send("hello");
        settle();
        assertEquals(Collections.singletonList("refused hello"), observer.sent);
        assertEquals(-1L, c.openChatId());
    }

    @Test public void aQuestionTheEngineRefusesGoesBackAndIsNotShownAsSent() {
        c.setModelReady(true);
        runner.accept = false;
        c.open(chatWith("one", "two"));
        settle();
        c.send("again");
        assertEquals(Collections.singletonList("refused again"), observer.sent);
        assertTrue(c.snapshot().pending.isEmpty());
    }

    @Test public void theEngineHearsTheModelIsReadyBeforeItIsAsked() {
        c.setModelReady(true);
        c.open(chatWith("one", "two"));
        settle();
        runner.calls.clear();
        c.send("q");
        assertEquals(Arrays.asList("ready true", "send 1 q"), runner.calls);
    }

    @Test public void aQuestionIsHeldWhileTheModelIsNotReady() {
        c.setModelReady(false);
        c.open(chatWith("one", "two"));
        settle();
        c.send("q");
        assertEquals("hold 1 q", runner.calls.get(runner.calls.size() - 1));
        assertTrue("a held question shows from the store, not as a sent one", c.snapshot().pending.isEmpty());
    }

    @Test public void aQuestionBehindAWaitingOneIsHeldToo() {
        c.setModelReady(true);
        long id = chatWith("one", "two");
        store.append(id, AssistantMessage.ROLE_USER, "held", AssistantMessage.STATE_COMPLETE);
        store.append(id, AssistantMessage.ROLE_ASSISTANT, "", AssistantMessage.STATE_WAITING);
        c.open(id);
        settle();
        c.send("next");
        assertEquals("hold " + id + " next", runner.calls.get(runner.calls.size() - 1));
    }

    @Test public void pendingQuestionsClearOnceTheStoreHoldsThem() {
        c.setModelReady(true);
        long id = chatWith("one", "two");
        c.open(id);
        settle();
        c.send("three");
        store.append(id, AssistantMessage.ROLE_USER, "three", AssistantMessage.STATE_COMPLETE);
        store.append(id, AssistantMessage.ROLE_ASSISTANT, "", AssistantMessage.STATE_STREAMING);
        c.reload();
        settle();
        assertTrue(c.snapshot().pending.isEmpty());
        assertEquals(4, c.snapshot().messages.size());
    }

    // -------------------------------------------------------------- stop, retry and engine events

    @Test public void stopNotesTheAnswerBeforeTheEngineIsToldToStop() {
        runner.answering(1, 77);
        c.stop();
        assertTrue(c.wasStopped(77));
        assertEquals(Collections.emptyList(), runner.beforeStop);
        assertEquals("stop", runner.calls.get(0));
    }

    @Test public void retryForgetsWhatEndedTheAnswer() {
        c.noteStopped(5);
        c.noteFailed(5);
        c.forgetEnd(5);
        assertFalse(c.wasStopped(5));
        assertFalse(c.hasFailed(5));
    }

    @Test public void aStreamedFrameOfTheOpenAnswerAsksForARedrawNotAReload() {
        long id = chatWith("one");
        long answer = store.append(id, AssistantMessage.ROLE_ASSISTANT, "", AssistantMessage.STATE_STREAMING);
        c.attach();
        c.open(id);
        settle();
        observer.changes.clear();
        runner.answering(id, answer);
        runner.emitMessage(id, answer);
        assertEquals(Collections.singletonList(Conversation.Change.STREAMED), observer.changes);
        assertTrue(io.work.isEmpty());
    }

    @Test public void aChangeInAnotherChatIsIgnored() {
        long id = chatWith("one", "two");
        c.attach();
        c.open(id);
        settle();
        observer.changes.clear();
        runner.emitMessage(id + 5, 9);
        assertTrue(observer.changes.isEmpty());
        assertTrue(io.work.isEmpty());
    }

    @Test public void theChatListsAreReadAgainWhenChatsChange() {
        c.attach();
        settle();
        observer.changes.clear();
        runner.emitChats();
        assertTrue(observer.changes.contains(Conversation.Change.LISTS));
        assertFalse("a reload of the open chat is queued", io.work.isEmpty());
    }

    @Test public void theEngineIsListenedToOnlyWhileAttached() {
        c.attach();
        assertEquals(1, runner.listeners.size());
        c.detach();
        assertEquals(0, runner.listeners.size());
    }

    // -------------------------------------------------------------------------- delete and undo

    @Test public void undoBringsTheDeletedOpenChatBack() {
        long a = chatWith("one", "two");
        c.open(a);
        settle();
        c.delete(a);
        assertEquals(-1L, c.openChatId());
        assertTrue(c.undoDelete(a));
        settle();
        assertEquals(a, c.openChatId());
        assertEquals(2, c.snapshot().messages.size());
        assertEquals(a, memory.saved);
    }

    @Test public void aDeletedChatIsRemovedFromStorageOnlyWhenCommitted() {
        long a = chatWith("one", "two");
        long b = chatWith("x", "y");
        c.open(b);
        settle();
        c.delete(a);
        settle();
        assertTrue(store.chats.containsKey(a));
        c.commitDelete();
        settle();
        assertNull(store.chats.get(a));
        assertFalse(c.undoDelete(a));
    }

    @Test public void theListsLeaveOutTheChatWaitingToBeDeleted() {
        long a = chatWith("one", "two");
        long b = chatWith("x", "y");
        c.delete(a);
        c.loadChats("");
        c.loadRecent();
        settle();
        assertEquals(1, observer.recent.size());
        assertEquals(b, observer.recent.get(0).id);
        for (AssistantChatGroups.Item item : observer.list.items) {
            if (item.chat != null) assertTrue(item.chat.id != a);
        }
        assertTrue(observer.list.anyChats);
    }

    @Test public void aListPreviewIsTheLatestAnswerOrTheQuestion() {
        long a = chatWith("what is up", "the sky");
        long b = chatWith("only a question");
        c.loadChats("");
        settle();
        assertEquals("the sky", observer.list.previews.get(a).text);
        assertEquals("only a question", observer.list.previews.get(b).text);
        c.loadChats("sky");
        settle();
        assertTrue(observer.list.previews.get(a).match);
    }
}
