package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.termux.app.assistant.link.CodingAgent;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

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
    private AssistantApprovals approvals;
    private AssistantAnswers answers;
    private Conversation c;

    @Before
    public void setUp() {
        store = new ConversationFakes.Store();
        runner = new ConversationFakes.Runner();
        memory = new ConversationFakes.Memory();
        observer = new ConversationFakes.Observer();
        io = new ConversationFakes.Queue();
        main = new ConversationFakes.Queue();
        approvals = new AssistantApprovals();
        answers = ConversationFakes.answers(runner, approvals);
        // As in the app: before the page hears anything.
        runner.addListener(answers);
        c = new Conversation(store, runner, answers, memory, () -> 4096, io, main, () -> 5000L);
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

    // ------------------------------------------------------------------ into the answer being written

    @Test public void aQuestionGoesIntoTheAnswerBeingWrittenAndWaitsThereForItsModel() {
        long a = chatWith("fix it", "");
        runner.steers = true;
        runner.answering(a, 2L);
        c.attach();
        c.open(a);
        settle();
        c.reload();
        io.runAll();
        c.send("links too");
        assertEquals("before anything is read again", Collections.singletonList("links too"), texts(c.snapshot().queued));
        main.runAll();
        assertEquals("nor does an older reading take it away", Collections.singletonList("links too"), texts(c.snapshot().queued));
        settle();
        assertEquals("steer " + a + " links too", runner.calls.get(runner.calls.size() - 1));
        assertEquals("ok links too", observer.sent.get(0));
        assertEquals(Collections.singletonList("links too"), texts(c.snapshot().queued));
        assertTrue("it is no question of its own", c.snapshot().pending.isEmpty());
        runner.delivers();
        settle();
        assertTrue(c.snapshot().queued.isEmpty());
        assertEquals("links too", c.snapshot().steered.get(2L).get(0).text);
        c.newChat();
        assertTrue(c.snapshot().steered.isEmpty());
    }

    /** Its model takes the first just as the second is sent: until the first is read in its place, it is not gone. */
    @Test public void aSecondOneTakesNoneAwayThatWaits() {
        long a = chatWith("fix it", "");
        runner.steers = true;
        runner.answering(a, 2L);
        c.attach();
        c.open(a);
        settle();
        c.send("one");
        settle();
        runner.delivers();
        c.send("two");
        assertEquals(Arrays.asList("one", "two"), texts(c.snapshot().queued));
        settle();
        assertEquals(Collections.singletonList("two"), texts(c.snapshot().queued));
        assertEquals("one", c.snapshot().steered.get(2L).get(0).text);
    }

    @Test public void whatWaitsIsTakenBackOneByOneOrAll() {
        long a = chatWith("fix it", "");
        runner.steers = true;
        runner.answering(a, 2L);
        c.attach();
        c.open(a);
        settle();
        for (String text : new String[] {"one", "two", "three"}) c.send(text);
        assertNotNull(c.takeBack("two"));
        assertNull(c.takeBack("two"));
        settle();
        assertEquals(Arrays.asList("one", "three"), texts(c.snapshot().queued));
        assertEquals(Arrays.asList("one", "three"), texts(c.takeAllBack()));
    }

    private static List<String> texts(List<AssistantEngine.Sent> sent) {
        List<String> out = new ArrayList<>();
        for (AssistantEngine.Sent each : sent) out.add(each.text);
        return out;
    }

    @Test public void picturesGoWithTheirQuestionAlsoIntoAnAnswer() {
        long a = chatWith("fix it", "");
        List<java.io.File> pictures = Collections.singletonList(new java.io.File("/p/shot"));
        c.setModelReady(true);
        runner.steers = true;
        runner.answering(a, 2L);
        c.attach();
        c.open(a);
        settle();
        c.send("like this", pictures);
        settle();
        assertEquals("steer " + a + " like this +shot", runner.calls.get(runner.calls.size() - 1));
        assertEquals(pictures, c.snapshot().queued.get(0).images);
        assertEquals("they come back with it", pictures, c.takeBack("like this").images);
        runner.ends();
        c.send("and this", pictures);
        settle();
        assertEquals("send " + a + " and this +shot", runner.calls.get(runner.calls.size() - 1));
    }

    // ------------------------------------------------------------------ the folder it works in

    @Test public void aFolderGivenBeforeTheFirstQuestionIsTheNewChatsBeforeItIsAnswered() {
        c.setModelReady(true);
        c.attach();
        settle();
        c.setFolder("/home/site");
        assertEquals("/home/site", c.snapshot().folder);
        c.send("what is here");
        settle();
        long made = c.openChatId();
        List<String> asked = new ArrayList<>(runner.calls);
        asked.removeIf(call -> !call.startsWith("folder ") && !call.startsWith("send "));
        assertEquals(Arrays.asList("folder " + made + " /home/site", "send " + made + " what is here"), asked);
        assertEquals("/home/site", c.snapshot().folder);
        c.newChat();
        assertNull("the next one has its own", c.snapshot().folder);

        runner.refusesFolders = true;
        c.setFolder("/gone");
        c.send("and here");
        settle();
        assertEquals("said, and asked all the same", 1, observer.foldersRefused);
        assertTrue(runner.calls.contains("send " + c.openChatId() + " and here"));
    }

    @Test public void theOpenChatsFolderIsReadAndChangedAndARefusalIsSaid() {
        long a = chatWith("fix it", "Done.");
        runner.folders.put(a, "/home/site");
        c.attach();
        c.open(a);
        settle();
        assertEquals("/home/site", c.snapshot().folder);
        c.setFolder(null);
        settle();
        assertNull(c.snapshot().folder);
        runner.refusesFolders = true;
        c.setFolder("/gone");
        settle();
        assertNull(c.snapshot().folder);
        assertEquals(1, observer.foldersRefused);
    }

    /** A question meant for the sandbox is never answered outside it. */
    @Test public void aNewChatIsInTheSandboxBeforeItsFirstQuestionOrNotAskedAtAll() {
        c.setModelReady(true);
        c.attach();
        settle();
        c.setSandbox(true);
        assertTrue(c.snapshot().sandbox);
        c.send("what is here");
        settle();
        long made = c.openChatId();
        assertTrue(runner.calls.indexOf("sandbox " + made + " true") < runner.calls.indexOf("send " + made + " what is here"));
        assertTrue(runner.calls.contains("sandbox " + made + " true"));
        assertTrue(c.snapshot().sandbox);
        c.setSandbox(false);
        settle();
        assertFalse(c.snapshot().sandbox);

        c.newChat();
        assertFalse("the next one starts outside", c.snapshot().sandbox);
        runner.sandboxRefused = true;
        c.setSandbox(true);
        int calls = runner.calls.size();
        c.send("and here");
        settle();
        assertFalse(runner.calls.subList(calls, runner.calls.size()).toString().contains("send "));
    }

    @Test public void anAgentThatWasPickedHasTheNewChatsAndNoOther() {
        long old = chatWith("hello", "hi");
        runner.store = store;
        c.setModelReady(false);
        c.attach();
        c.open(old);
        settle();
        c.setNext(new AgentPick(CodingAgent.CLAUDE, null, null));
        assertNull("one that has begun stays whose it is", c.snapshot().agent);

        c.newChat();
        c.setSandbox(true);
        c.setNext(new AgentPick(CodingAgent.CODEX, null, null));
        assertFalse("no agent runs in there", c.snapshot().sandbox);
        assertEquals(CodingAgent.CODEX, c.snapshot().agent.kind);
        assertTrue(c.snapshot().agent.usersOwn());
        c.setFolder("/home/app");
        c.send("fix it");
        settle();
        long made = c.openChatId();
        assertTrue(runner.calls + "", runner.calls.indexOf("begin codex /home/app") >= 0 && runner.calls.contains("send " + made + " fix it"));
        assertEquals(CodingAgent.CODEX, c.snapshot().agent.kind);
        assertEquals("/home/app", c.snapshot().folder);

        c.newChat();
        assertEquals("and the next one too", CodingAgent.CODEX, c.snapshot().agent.kind);
        c.setNext(null);
        assertNull(c.snapshot().agent);
        c.open(made);
        settle();
        assertEquals(CodingAgent.CODEX, c.snapshot().agent.kind);
    }

    @Test public void aChatWithAnAgentGoesOnWithAnotherOfItsModelsOnly() {
        runner.store = store;
        c.attach();
        settle();
        c.setNext(new AgentPick(CodingAgent.CODEX, "gpt-one", "low"));
        assertEquals("gpt-one", c.snapshot().agent.model);
        c.send("fix it");
        settle();
        long made = c.openChatId();
        assertEquals("low", runner.agents.get(made).effort);

        c.setAgentPick(new AgentPick(CodingAgent.CODEX, "gpt-two", "high"));
        settle();
        assertEquals("gpt-two", c.snapshot().agent.model);
        assertEquals("high", c.snapshot().agent.effort);
        assertEquals(new AgentPick(CodingAgent.CODEX, "gpt-two", "high"), runner.agents.get(made).pick());

        c.setAgentPick(new AgentPick(CodingAgent.CLAUDE, "opus", null));
        settle();
        assertEquals("another agent has none of what was said in it", "gpt-two", runner.agents.get(made).model);
    }

    /** It would go on in the wrong folder for good. */
    @Test public void anAgentWhoseFolderIsGoneIsNotAsked() {
        runner.store = store;
        runner.refusesFolders = true;
        c.attach();
        settle();
        c.setNext(new AgentPick(CodingAgent.CLAUDE, null, null));
        c.setFolder("/gone");
        c.send("fix it");
        settle();
        assertEquals(1, observer.foldersRefused);
        assertFalse(runner.calls + "", runner.calls.toString().contains("send "));
        assertTrue(c.openChatId() <= 0L);
    }

    @Test public void anAnswerThatTakesNothingLeavesTheQuestionForAfterIt() {
        long a = chatWith("fix it", "");
        runner.answering(a, 2L);
        c.attach();
        c.open(a);
        settle();
        c.send("and then");
        assertEquals("hold " + a + " and then", runner.calls.get(runner.calls.size() - 1));
        store.append(a, AssistantMessage.ROLE_USER, "and then", AssistantMessage.STATE_COMPLETE);
        store.append(a, AssistantMessage.ROLE_ASSISTANT, "", AssistantMessage.STATE_WAITING);
        c.reload();
        settle();
        assertEquals(Conversation.Waits.What.THIS_ANSWER, c.snapshot().waits.what);
        // One that waits already is asked first.
        runner.steers = true;
        c.send("and last");
        assertEquals("hold " + a + " and last", runner.calls.get(runner.calls.size() - 1));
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
    }

    /** Called over a Workspace before its page was ever on screen: a new chat, and the one before can be gone back to. */
    @Test public void aNewChatBeforeThePageWasShownStaysNew() {
        long before = chatWith("one", "two");
        memory.saved = before;
        c.restore();
        assertEquals(before, c.openChatId());
        c.newChat();
        c.attach();
        assertNothingLeftOver();
        assertEquals(-1L, c.openChatId());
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
        c.delete(Collections.singleton(c.openChatId()), false);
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

    @Test public void stopTellsTheEngineWhichChat() {
        long id = chatWith("one");
        c.open(id);
        settle();
        runner.answering(id, 77);
        c.stop();
        assertEquals("stop " + id, runner.calls.get(0));
    }

    /**
     * An answer whose end could not be stored (a full disk, say) stays streaming in the store with nobody
     * writing it. The page asks at every render, and every reading renders: it is read again once.
     */
    @Test public void anAnswerTheStoreKeepsCallingStreamingIsReadAgainOnceNotAtEveryRender() {
        long id = chatWith("one");
        store.append(id, AssistantMessage.ROLE_ASSISTANT, "partial", AssistantMessage.STATE_STREAMING);
        c.attach();
        c.open(id);
        settle();
        int read = store.reads;
        for (int render = 0; render < 10; render++) {
            c.rereadStale(c.snapshot());
            settle();
        }
        assertEquals(read + 1, store.reads);
    }

    /** Written again, by a retry say, and left so a second time: it is read again once more. */
    @Test public void aStaleAnswerWrittenAgainAndLeftSoIsReadAgainOnceMore() {
        long id = chatWith("one");
        long answer = store.append(id, AssistantMessage.ROLE_ASSISTANT, "partial", AssistantMessage.STATE_STREAMING);
        c.attach();
        c.open(id);
        settle();
        c.rereadStale(c.snapshot());
        settle();
        runner.answering(id, answer);
        c.rereadStale(c.snapshot());
        settle();
        runner.generating = false;
        int read = store.reads;
        for (int render = 0; render < 10; render++) {
            c.rereadStale(c.snapshot());
            settle();
        }
        assertEquals(read + 1, store.reads);
    }

    @Test public void aStreamedFrameOfTheOpenAnswerAsksForARedrawNotAReload() {
        long id = chatWith("one");
        long answer = store.append(id, AssistantMessage.ROLE_ASSISTANT, "", AssistantMessage.STATE_STREAMING);
        c.attach();
        c.open(id);
        settle();
        runner.answering(id, answer);
        runner.emitMessage(id, answer);
        settle();
        observer.changes.clear();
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
        // It may be that of an agent the open chat started.
        settle();
        assertTrue(observer.changes.isEmpty());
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
        // That one says how the answers stand, page or none.
        assertEquals(Collections.singletonList(answers), runner.listeners);
        c.attach();
        assertEquals(2, runner.listeners.size());
        c.detach();
        assertEquals(Collections.singletonList(answers), runner.listeners);
    }

    // -------------------------------------------------------------------------- delete and undo

    @Test public void undoBringsTheDeletedOpenChatBack() {
        long a = chatWith("one", "two");
        c.open(a);
        settle();
        c.delete(Collections.singleton(a), false);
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
        c.delete(Collections.singleton(a), false);
        settle();
        assertTrue(store.chats.containsKey(a));
        c.commitDelete();
        settle();
        assertNull(store.chats.get(a));
        assertFalse(c.undoDelete(a));
    }

    @Test public void aChatsFilesGoOnlyWhereTheUserTickedThem() {
        long a = chatWith("one", "two");
        long b = chatWith("x", "y");
        long back = chatWith("stays", "here");
        c.delete(Collections.singleton(a), true);
        assertTrue("not before Undo is over", runner.gone.isEmpty());
        // The next delete ends the first one's Undo, and has a tick of its own.
        c.delete(Collections.singleton(b), false);
        settle();
        assertEquals(Collections.singletonList(a + " with files"), runner.gone);
        c.delete(Collections.singleton(back), true);
        assertTrue(c.undoDelete(back));
        c.commitDelete();
        settle();
        assertEquals(java.util.Arrays.asList(a + " with files", String.valueOf(b)), runner.gone);
        assertTrue(store.chats.containsKey(back));
    }

    /** It comes back to the list, so nobody lets go of what they keep of it. */
    @Test public void aChatThatCannotBeDeletedKeepsWhatIsItsOwn() {
        long goes = chatWith("one", "two"), stays = chatWith("x", "y");
        store.stuck = stays;
        c.delete(new java.util.LinkedHashSet<>(java.util.Arrays.asList(goes, stays)), true);
        c.commitDelete();
        settle();
        assertEquals(Collections.singletonList(goes + " with files"), runner.gone);
        assertEquals(Collections.singletonList(stays), listedNow());
    }

    @Test public void theListsLeaveOutTheChatWaitingToBeDeleted() {
        long a = chatWith("one", "two");
        long b = chatWith("x", "y");
        c.delete(Collections.singleton(a), false);
        c.loadChats("", false);
        settle();
        assertEquals(Collections.singletonList(b), listed());
        assertTrue(observer.list.anyChats);
    }

    @Test public void aListPreviewIsTheLatestAnswerOrTheQuestion() {
        long a = chatWith("what is up", "the sky");
        long b = chatWith("only a question");
        c.loadChats("", false);
        settle();
        assertEquals("the sky", observer.list.previews.get(a).text);
        assertEquals("only a question", observer.list.previews.get(b).text);
        c.loadChats("sky", false);
        settle();
        assertTrue(observer.list.previews.get(a).match);
    }

    // ------------------------------------------------------ the older chats, on a page of their own

    private List<Long> listed() {
        List<Long> ids = new ArrayList<>();
        for (AssistantChat each : observer.list.found) ids.add(each.id);
        return ids;
    }

    private int older() {
        return observer.list.older;
    }

    /** The newest first, as the list has them. */
    private List<Long> chats(int n) {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < n; i++) ids.add(0, chatWith("question " + i, "answer"));
        return ids;
    }

    private void load(String query, boolean history) {
        c.loadChats(query, history);
        settle();
    }

    @Test public void theListHoldsTheNewestFifteenAndHistoryTheOthers() {
        List<Long> all = chats(15);
        load("", false);
        assertEquals(all, listed());
        assertEquals("nothing older, no way to it", 0, older());
        all.addAll(0, chats(2));
        load("", false);
        assertEquals(all.subList(0, 15), listed());
        assertEquals(2, older());
        load("", true);
        assertEquals(all.subList(15, 17), listed());
    }

    @Test public void aSearchFromTheListLooksInEveryChatAndFromHistoryInTheOlderOnes() {
        List<Long> all = chats(17);
        load("question", false);
        assertEquals(all, listed());
        assertEquals(0, older());
        load("question", true);
        assertEquals(all.subList(15, 17), listed());
    }

    @Test public void clearingHistoryLeavesTheListAndUndoBringsAllOfItBack() {
        List<Long> all = chats(18), past = all.subList(15, 18);
        c.open(past.get(1));
        settle();
        runner.answering(past.get(2), 55);
        c.delete(past, false);
        assertEquals("the open chat was one of them", -1L, c.openChatId());
        assertTrue("and one was being answered", runner.calls.contains("stop " + past.get(2)));
        load("", false);
        assertEquals(all.subList(0, 15), listed());
        assertEquals(0, older());
        load("", true);
        assertTrue(listed().isEmpty());
        assertTrue(c.undoDelete(past.get(0)));
        settle();
        assertEquals((long) past.get(1), c.openChatId());
        load("", true);
        assertEquals(past, listed());
        c.delete(past, false);
        c.commitDelete();
        settle();
        assertEquals(15, store.chats.size());
    }

    /** Seen on an emulator: a deleted chat's two agents came up in the list, and one that worked would have gone on. */
    @Test public void theAgentsAChatStartedGoAndComeBackWithIt() {
        long a = chatWith("one", "two");
        long agent = chatWith("make it", "made"), other = chatWith("x", "y");
        store.startedBy.put(agent, a);
        c.open(agent);
        settle();
        runner.answering(agent, 55);
        c.delete(Collections.singleton(a), true);
        settle();
        assertTrue("it no longer works", runner.calls.contains("stop " + agent));
        assertTrue(c.isDeleted(agent));
        assertEquals("nor is it on the page", -1L, c.openChatId());
        assertEquals(Collections.singletonList(other), listedNow());
        assertTrue(c.undoDelete(a));
        settle();
        assertEquals(java.util.Arrays.asList(other, agent, a), listedNow());
        assertEquals(agent, c.openChatId());
        c.delete(Collections.singleton(a), true);
        settle();
        c.commitDelete();
        settle();
        assertEquals(Collections.singleton(other), store.chats.keySet());
        assertEquals(java.util.Arrays.asList(a + " with files", agent + " with files"), runner.gone);
    }

    /** The user's next step may come before the store was asked for them, and a chat may start one as it is deleted. */
    @Test public void anAgentNotYetKnownOfGoesWithItsChatToo() {
        long a = chatWith("one", "two"), agent = chatWith("make it", "made"), late = chatWith("more", "made");
        store.startedBy.put(agent, a);
        c.delete(Collections.singleton(a), false);
        assertTrue(c.undoDelete(a));
        settle();
        assertFalse("it came back before", c.isDeleted(agent));
        c.delete(Collections.singleton(a), false);
        settle();
        store.startedBy.put(late, a);
        c.commitDelete();
        settle();
        assertTrue(store.chats.isEmpty());
        assertEquals(java.util.Arrays.asList(String.valueOf(a), String.valueOf(agent), String.valueOf(late)), runner.gone);
    }

    private List<Long> listedNow() {
        load("", false);
        return listed();
    }

    /** What the two pages show together, as they are read one after the other. */
    private List<Long> bothPages() {
        load("", false);
        List<Long> ids = listed();
        int older = older();
        assertTrue(ids.size() <= 15 && (older == 0 || ids.size() == 15));
        load("", true);
        assertEquals("the History row counts what its page lists", older, listed().size());
        ids.addAll(listed());
        return ids;
    }

    @Test public void anyMixOfDeletesUndosAndOpensLosesNothingElse() {
        for (int seed = 0; seed < 40; seed++) {
            setUp();
            Random random = new Random(seed);
            List<Long> left = chats(22), waiting = new ArrayList<>(), before = left;
            long open = -1L, openBefore = -1L;
            for (int step = 0; step < 25; step++) {
                String at = "seed " + seed + " step " + step;
                int kind = random.nextInt(6);
                if (kind <= 1 && !left.isEmpty()) {
                    before = left;
                    openBefore = open;
                    waiting = new ArrayList<>();
                    for (long id : left) if (random.nextInt(5) == 0) waiting.add(id);
                    if (waiting.isEmpty()) waiting.add(left.get(0));
                    left = new ArrayList<>(before);
                    left.removeAll(waiting);
                    c.delete(waiting, false);
                    if (waiting.contains(open)) open = -1L;
                } else if (kind <= 3 && !waiting.isEmpty()) {
                    assertTrue(at, c.undoDelete(waiting.get(0)));
                    left = before;
                    if (waiting.contains(openBefore)) open = openBefore;
                    waiting = new ArrayList<>();
                } else if (kind == 4 && !left.isEmpty()) {
                    // Undo does not open the deleted one over this one.
                    openBefore = -1L;
                    open = left.get(random.nextInt(left.size()));
                    c.open(open);
                } else if (kind == 5) {
                    waiting = new ArrayList<>();
                    c.commitDelete();
                }
                settle();
                assertEquals(at, left, bothPages());
                assertEquals(at, open, c.openChatId());
                assertEquals(at, left.size() + waiting.size(), store.chats.size());
            }
        }
    }

    // ------------------------------------------------- deleting the chat that is answering

    @Test public void deletingTheChatThatIsAnsweringStopsItsAnswer() {
        long a = chatWith("one", "two");
        c.open(a);
        settle();
        runner.answering(a, 55);
        c.delete(Collections.singleton(a), false);
        assertTrue(runner.calls.contains("stop " + a));
    }

    @Test public void deletingAnotherChatLeavesTheAnswerRunning() {
        long a = chatWith("one", "two");
        long b = chatWith("x", "y");
        c.open(a);
        settle();
        runner.answering(a, 55);
        c.delete(Collections.singleton(b), false);
        assertFalse(runner.calls.toString().contains("stop"));
    }

    @Test public void aNewChatBeginsUntilItsQuestionIsOut() {
        c.setModelReady(true);
        assertFalse(c.snapshot().beginning);
        c.send("hi");
        assertTrue(c.snapshot().beginning);
        settle();
        assertFalse(c.snapshot().beginning);
        assertEquals("ok hi", observer.sent.get(0));
        c.send("and then");
        assertFalse("this one is there already", c.snapshot().beginning);
    }

    // ------------------------------------------------------ undo once something new started

    @Test public void undoAfterSomethingNewBeganLeavesThePageToIt() {
        c.setModelReady(true);
        long b = chatWith("x", "y");
        for (Runnable begins : new Runnable[] {() -> c.send("hi"), () -> c.newChat(), () -> c.open(b)}) {
            long a = chatWith("one", "two");
            c.open(a);
            settle();
            c.delete(Collections.singleton(a), false);
            begins.run();
            settle();
            long now = c.openChatId();
            assertTrue(now != a);
            assertTrue(c.undoDelete(a));
            settle();
            assertEquals("the newer chat stays open", now, c.openChatId());
            assertEquals(now, memory.saved);
            assertTrue("and the old one is back in the list", bothPages().contains(a));
        }
    }

    @Test public void undoOfAChatThatWasNotOpenStillWorksAfterASend() {
        c.setModelReady(true);
        long a = chatWith("one", "two");
        long b = chatWith("x", "y");
        c.open(b);
        settle();
        c.delete(Collections.singleton(a), false);
        c.send("more");
        assertTrue(c.undoDelete(a));
        assertEquals(b, c.openChatId());
    }

    // ------------------------------------------------------ another chat is answering

    @Test public void aSendGoesOutWhileAnotherChatIsAnswering() {
        c.setModelReady(true);
        long a = chatWith("one", "two");
        long b = chatWith("x", "y");
        c.open(a);
        settle();
        runner.answering(b, 90);
        c.send("mine");
        assertEquals("send " + a + " mine", runner.calls.get(runner.calls.size() - 1));
        assertEquals(Collections.singletonList("ok mine"), observer.sent);
    }

    @Test public void theOtherChatsAnswerIsNotShownAsRunningHere() {
        long a = chatWith("one", "two");
        long b = chatWith("x", "y");
        c.open(a);
        settle();
        runner.answering(b, 90);
        assertFalse(c.snapshot().generatingHere);
        runner.answering(a, 91);
        assertTrue(c.snapshot().generatingHere);
    }

    // ------------------------------------------------------------ rejected after accepted

    @Test public void aQuestionTheEngineCouldNotStoreLeavesNoBubbleAndGoesBack() {
        c.setModelReady(true);
        long a = chatWith("one", "two");
        c.attach();
        c.open(a);
        settle();
        c.send("lost");
        assertEquals(Collections.singletonList("lost"), c.snapshot().pending);
        observer.sent.clear();
        runner.emitRejected(a, "lost");
        assertTrue(c.snapshot().pending.isEmpty());
        assertEquals(Collections.singletonList("refused lost"), observer.sent);
    }

    @Test public void aHeldQuestionTheEngineCouldNotStoreGoesBack() {
        c.setModelReady(false);
        long a = chatWith("one", "two");
        c.attach();
        c.open(a);
        settle();
        c.send("held");
        observer.sent.clear();
        runner.emitRejected(a, "held");
        assertTrue(c.snapshot().pending.isEmpty());
        assertEquals(Collections.singletonList("refused held"), observer.sent);
    }

    @Test public void aHandledQuestionLosesItsBubbleAndIsNotHandedBack() {
        c.setModelReady(true);
        long a = chatWith("one", "two");
        c.attach();
        c.open(a);
        settle();
        c.send("handled");
        observer.sent.clear();
        assertEquals(1, c.snapshot().pending.size());
        runner.emitHandled(a, "handled");
        settle();
        assertTrue(c.snapshot().pending.isEmpty());
        assertTrue(observer.sent.isEmpty());
    }

    @Test public void aRejectionForAnotherChatIsIgnored() {
        c.setModelReady(true);
        long a = chatWith("one", "two");
        c.attach();
        c.open(a);
        settle();
        c.send("kept");
        observer.sent.clear();
        runner.emitRejected(a + 9, "kept");
        assertEquals(Collections.singletonList("kept"), c.snapshot().pending);
        assertTrue(observer.sent.isEmpty());
    }

    // ------------------------------------------------------------- held while the page is away

    @Test public void aQuestionHeldForTheModelKeepsAskingForItsReadiness() {
        c.setModelReady(false);
        long a = chatWith("one", "two");
        c.open(a);
        settle();
        assertFalse(c.awaitingModel());
        c.send("later");
        assertTrue(c.awaitingModel());
        c.setModelReady(true);
        assertFalse(c.awaitingModel());
        assertEquals("ready true", runner.calls.get(runner.calls.size() - 1));
    }

    @Test public void aQuestionHeldOnlyBecauseTheChatsAnswerRunsDoesNotAwaitTheModel() {
        c.setModelReady(true);
        long a = chatWith("one", "two");
        c.open(a);
        settle();
        runner.answering(a, 90);
        c.send("later");
        assertEquals("hold " + a + " later", runner.calls.get(runner.calls.size() - 1));
        assertFalse(c.awaitingModel());
    }

    // ------------------------------------------------------------------ another chat's answer

    /** An agent's line in the chat that gave it work: what it does now, and after that how it went. */
    @Test public void anAgentThatBrokeOffIsSaidSoWhereItWasGivenWork() {
        long agent = chatWith("build it", ""), here = chatWith("hi", "");
        memory.saved = here;
        c.attach();
        settle();
        runner.answering(here, 90);
        runner.alsoAnswering(agent, 77, AssistantJob.NONE);
        runner.emitMessage(agent, 77);
        settle();
        assertEquals(Conversation.Work.WORKS, c.snapshot().work.get(agent));
        runner.alsoAnswering(-1L, 0L, null);
        runner.offWork.put(agent, Conversation.Work.FAILED);
        runner.emitMessage(agent, 77);
        settle();
        assertEquals("with the chat still being answered", Conversation.Work.FAILED, c.snapshot().work.get(agent));
        assertNull("the list of chats says it in its own words", c.work().get(agent));
        // It is told to go on, and finds no place: it was never at work in between.
        runner.offWork.put(agent, Conversation.Work.WAITS);
        runner.emitMessage(agent, 78);
        settle();
        assertEquals(Conversation.Work.WAITS, c.snapshot().work.get(agent));
        runner.ends();
        runner.emitMessage(here, 90);
        c.open(agent);
        settle();
        runner.offWork.clear();
        c.open(here);
        assertTrue("nothing is left of it", c.snapshot().work.isEmpty());
        settle();
        assertTrue(c.snapshot().work.isEmpty());
    }

    /** Nothing on the open chat shows it otherwise, and the other one waits until somebody says a word. */
    @Test public void thePageHearsThatAnotherChatWaitsForTheUser() {
        long other = chatWith("build it");
        long here = chatWith("hi");
        memory.saved = here;
        c.attach();
        settle();
        runner.answering(other, 77);
        runner.job = AssistantJob.NONE.with("make", AssistantJob.State.ASKING, null, 0, false);
        approvals.open(77, 1);
        observer.changes.clear();
        runner.emitMessage(other, 77);
        settle();
        assertEquals(java.util.Arrays.asList(Conversation.Change.LISTS, Conversation.Change.STREAMED), observer.changes);
        assertEquals("its text is no answer of this chat's", 0L, c.snapshot().generatingId);
        runner.emitMessage(other, 77);
        settle();
        assertEquals("told once", 2, observer.changes.size());
        assertEquals(Conversation.Work.ASKS, c.snapshot().work.get(other));
        assertTrue(answers.answer(77, 1, AssistantApprovals.Answer.RUN));
        assertEquals("the word is enough", 4, observer.changes.size());
        assertEquals(Conversation.Work.WORKS, c.snapshot().work.get(other));
        runner.job = runner.job.lastBecame(AssistantJob.State.RUNNING, null, "");
        runner.emitMessage(other, 77);
        settle();
        assertEquals("the answer goes on, which is no news", 4, observer.changes.size());
    }

    /** With their yes the question goes from the page, before the answer's thread has heard of it. */
    @Test public void theOpenChatsQuestionGoesWithTheUsersWord() {
        long here = chatWith("build it");
        long answer = store.append(here, AssistantMessage.ROLE_ASSISTANT, "", AssistantMessage.STATE_STREAMING);
        memory.saved = here;
        c.attach();
        runner.answering(here, answer);
        runner.job = AssistantJob.NONE.with("make", AssistantJob.State.ASKING, null, 0, false);
        approvals.open(answer, 1);
        runner.emitMessage(here, answer);
        settle();
        assertEquals("make", c.snapshot().asked.what.command);
        observer.changes.clear();
        assertTrue(answers.answer(answer, 1, AssistantApprovals.Answer.REFUSE));
        assertNull(c.snapshot().asked);
        assertTrue("it is drawn again", observer.changes.contains(Conversation.Change.STREAMED));
        assertTrue(c.snapshot().generatingHere);
        c.detach();
        observer.changes.clear();
        approvals.open(answer, 2);
        runner.job = runner.job.with("make", AssistantJob.State.ASKING, null, 0, false);
        answers.onMessageChanged(here, answer);
        assertTrue("a page that is away hears nothing", observer.changes.isEmpty());
    }

    @Test public void aWaitingQuestionNamesTheChatThatHasTheModel() {
        long other = chatWith("build it");
        long here = chatWith("hi");
        store.append(here, AssistantMessage.ROLE_ASSISTANT, "", AssistantMessage.STATE_WAITING);
        runner.waits = new Conversation.Waits(Conversation.Waits.What.ANSWER, other);
        c.open(here);
        settle();
        assertEquals(other, c.snapshot().waits.chatId);
        assertEquals(store.chat(other).title, c.snapshot().waitsTitle);
    }

    /** Seen on an emulator: between the end and the store's read, the answer stood as "Stopped" without its last words. */
    @Test public void anAnswerThatJustEndedKeepsItsPictureUntilTheStoreWasRead() {
        long here = chatWith("hi");
        long answer = store.append(here, AssistantMessage.ROLE_ASSISTANT, "", AssistantMessage.STATE_STREAMING);
        c.open(here);
        settle();
        runner.answering(here, answer);
        c.attach();
        settle();
        assertFalse(c.snapshot().ending);
        runner.ends();
        assertTrue(c.snapshot().ending);
        c.reload();
        settle();
        assertFalse("a process that died mid-answer leaves it so, and that is shown", c.snapshot().ending);
    }

    // ------------------------------------------------------------------ an agent's chat

    @Test public void anAgentsChatNeedsNoModelOfTheAssistants() {
        long parent = chatWith("fix it", "On it."), child = chatWith("run the tests", "Done.");
        runner.agents.put(child, new StartedAgent(child, com.termux.app.assistant.link.CodingAgent.CODEX, "tests", null, null, "s1", parent));
        c.attach();
        c.setModelReady(false);
        c.open(child);
        settle();
        assertEquals("tests", c.snapshot().agent.name);
        assertEquals("Chat " + parent, c.snapshot().startedIn);
        c.send("once more");
        settle();
        assertEquals("it goes at once", "send " + child + " once more", runner.calls.get(runner.calls.size() - 1));
        c.open(parent);
        assertNull("nothing of it stands in the next chat while that is read", c.snapshot().agent);
        settle();
        assertNull(c.snapshot().agent);
        assertNull(c.snapshot().startedIn);
        c.send("and mine");
        settle();
        assertFalse("the Assistant's waits for its model", runner.calls.contains("send " + parent + " and mine"));
    }
}
