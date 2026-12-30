package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.app.assistant.agent.tools.EarlierFiles;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;

/** A change the Assistant made to a file is taken back from its step. */
@RunWith(RobolectricTestRunner.class)
public class AssistantEarlierTest extends AgentHarness {
    private static final String EDIT = "{\"path\":\"~/a.txt\",\"edits\":[{\"oldText\":\"one\",\"newText\":\"two\"}]}";
    private File root;
    private File file;

    @Before
    public void setUp() throws Exception {
        root = new File(home, "earlier");
        engine.setEarlier(new EarlierFiles(root));
        file = new File(home, "a.txt");
        write(file, "one\n");
    }

    private AssistantJob did(String tool, String arguments) {
        replies.add(calls(tool, arguments));
        replies.add(says("Done."));
        engine.send(chat, "go");
        return answer().job();
    }

    private int kept() {
        String[] names = new File(root, String.valueOf(chat)).list();
        return names == null ? 0 : names.length;
    }

    private EarlierFiles.Outcome swap() {
        EarlierFiles.Outcome[] told = new EarlierFiles.Outcome[1];
        engine.swapEarlier(chat, answer().id, 0, (outcome, of) -> told[0] = outcome);
        return told[0];
    }

    @Test
    public void aChangeGoesBackAndComesAgain() throws Exception {
        AssistantJob.Step step = did("edit", EDIT).steps.get(0);
        assertEquals("two\n", text(file));
        assertEquals(file.getPath(), step.earlier.path);
        assertFalse(step.earlier.isBack);
        assertEquals(EarlierFiles.Outcome.BACK, swap());
        assertEquals("one\n", text(file));
        assertTrue("kept with the answer", answer().job().steps.get(0).earlier.isBack);
        assertEquals(EarlierFiles.Outcome.BACK, swap());
        assertEquals("two\n", text(file));
        assertFalse(answer().job().steps.get(0).earlier.isBack);
        write(file, "mine\n");
        assertEquals(EarlierFiles.Outcome.BACK_OVER_NEWER, swap());
        assertEquals("one\n", text(file));
        swap();
        assertEquals("mine\n", text(file));
    }

    @Test
    public void aNewChatFromThereCanTakeItBackToo() throws Exception {
        did("edit", EDIT);
        long fork = engine.fork(chat, answer().id);
        store.deleteChat(chat);
        new AssistantStorage(store, home, null, root, id -> false).clearGone(AssistantStorage.Kind.CHATS);
        EarlierFiles.Outcome[] told = new EarlierFiles.Outcome[1];
        engine.swapEarlier(fork, store.messages(fork).get(1).id, 0, (outcome, of) -> told[0] = outcome);
        assertEquals(EarlierFiles.Outcome.BACK, told[0]);
        assertEquals("one\n", text(file));
    }

    @Test
    public void onlyWhatWroteOverAFileCanGoBack() throws Exception {
        assertNull("a new file", did("write", "{\"path\":\"~/new.txt\",\"content\":\"x\"}").steps.get(0).earlier);
        assertNull("one that failed", did("edit", EDIT.replace("one", "three")).steps.get(0).earlier);
        mode = ApprovalMode.ASK;
        word = AssistantApprovals.Answer.REFUSE;
        assertNull("one that was refused", did("edit", EDIT).steps.get(0).earlier);
        assertEquals("nothing is kept for these", 0, kept());
        word = AssistantApprovals.Answer.RUN;
        assertEquals(file.getPath(), did("write", "{\"path\":\"~/a.txt\",\"content\":\"x\"}").steps.get(0).earlier.path);
        assertEquals("asked about or not, once", 1, kept());
    }

    @Test
    public void whatIsKeptIsPartOfTheChatAndGoesWithIt() {
        AssistantStorage storage = new AssistantStorage(store, home, null, root, id -> false);
        long before = storage.read().bytes(AssistantStorage.Kind.CHATS);
        did("edit", EDIT);
        assertTrue(storage.read().bytes(AssistantStorage.Kind.CHATS) >= before + 4);
        storage.clearGone(AssistantStorage.Kind.CHATS);
        assertEquals("the chat is there", 1, kept());
        store.deleteChat(chat);
        storage.clearGone(AssistantStorage.Kind.CHATS);
        assertEquals(0, kept());
        assertFalse(new File(root, String.valueOf(chat)).exists());
    }
}
