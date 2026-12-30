package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.ArrayDeque;
import java.util.Collections;

/** What the main thread asks of the engine touches no disk on it: it is all done on the engine's own thread. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantOffMainTest extends AgentHarness {
    private final ArrayDeque<Runnable> later = new ArrayDeque<>();

    private AssistantEngine queued() {
        AssistantEngine engine = new AssistantEngine(store, (body, sink) -> new ChatTransport.Call() {
            @Override public void cancel() { }

            @Override public void await() { }
        }, () -> 4096, Runnable::run, later::add, Runnable::run, clock::get, null, cards, () -> model);
        engine.setAgent(agent);
        return engine;
    }

    private void runAll() {
        while (!later.isEmpty()) later.poll().run();
    }

    @Test
    public void retryReadsAndWritesNothingOnTheCallersThread() {
        replies.add(says("One."));
        engine.send(chat, "go");
        long first = answer().id;
        AssistantEngine other = queued();
        store.close();
        File moved = new File(db.getPath() + ".away");
        assertTrue(db.renameTo(moved));
        // Were the store read now, it would be a new and empty one.
        assertTrue(other.retry(first));
        assertFalse(db.exists());
        assertTrue(moved.renameTo(db));
        assertEquals("One.", answer().text);
        runAll();
        assertFalse("One.".equals(answer().text));
    }

    @Test
    public void deletingEveryChatAndAChatsFilesAreDoneLater() throws Exception {
        replies.add(says("One."));
        engine.send(chat, "go");
        File folder = agent.folder(chat);
        assertTrue(folder.isDirectory() || folder.mkdirs());
        AssistantEngine other = queued();

        other.chatDeleted(chat, false);
        assertTrue(folder.exists());
        runAll();
        assertFalse(folder.exists());

        other.deleteAllChats(false);
        assertEquals(1, store.listChats(null).size());
        runAll();
        assertEquals(Collections.emptyList(), store.listChats(null));
    }
}
