package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.FeatureRequest;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The conversation over the real store and engine (a scripted transport): the rules as the app meets them. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class ConversationEngineTest {
    private File file;
    private AssistantChatStore store;
    private AssistantEngine engine;
    private Conversation c;
    private final ConversationFakes.Queue stream = new ConversationFakes.Queue();
    private final List<String> bodies = new ArrayList<>();
    private final ConversationFakes.Memory memory = new ConversationFakes.Memory();

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        file = new File(context.getCacheDir(), "conversation_test_" + System.nanoTime() + ".db");
        store = new AssistantChatStore(file);
        ChatTransport transport = new ChatTransport() {
            @NonNull @Override public Call start(@NonNull String body, @NonNull FeatureRequest.Sink sink) {
                bodies.add(body);
                return new Call() {
                    @Override public void cancel() { }

                    @Override public void await() throws Exception {
                        sink.onEvent(FeatureRequest.Event.text("answer " + bodies.size()));
                        sink.onEvent(FeatureRequest.Event.text("", "stop"));
                        sink.onEvent(FeatureRequest.Event.done());
                    }
                };
            }
        };
        engine = new AssistantEngine(store, transport, () -> 4096, stream, Runnable::run, Runnable::run, () -> 1000L);
        AssistantAnswers answers = new AssistantAnswers(() -> engine, AssistantApprovals.shared(), System::currentTimeMillis);
        engine.addListener(answers);
        c = new Conversation(store, engine, answers, memory, () -> 4096, Runnable::run, Runnable::run, () -> 1000L);
    }

    @After
    public void tearDown() {
        store.close();
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    @Test public void aSendWaitsForTheChatsAnswerAndGoesOutWhenItEnds() {
        long a = store.createChat(1);
        c.setModelReady(true);
        c.attach();
        c.open(a);
        // Its stream has not run yet.
        assertTrue(engine.send(a, "first"));
        assertTrue(ConversationFakes.answers(engine));
        c.send("second");
        assertEquals("kept as a waiting question", AssistantMessage.STATE_WAITING, store.messages(a).get(1).state);
        assertEquals(0, bodies.size());
        stream.runAll();
        assertFalse(ConversationFakes.answers(engine));
        List<AssistantMessage> all = store.messages(a);
        assertEquals(4, all.size());
        for (AssistantMessage m : all) assertEquals(AssistantMessage.STATE_COMPLETE, m.state);
        assertEquals(2, bodies.size());
    }

    @Test public void aQuestionHeldForTheModelGoesOutOnceReadyEvenWithTheConversationDetached() {
        long a = store.createChat(1);
        c.setModelReady(false);
        c.attach();
        c.open(a);
        c.send("held");
        assertEquals(AssistantMessage.STATE_WAITING, store.messages(a).get(1).state);
        c.detach();
        c.setModelReady(true);
        stream.runAll();
        assertEquals("answer 1", store.messages(a).get(1).text);
    }

    @Test public void deletingTheAnsweringChatStopsItsAnswerAndStartsTheNext() {
        long a = store.createChat(1);
        c.setModelReady(true);
        c.attach();
        c.open(a);
        c.send("question");
        assertTrue(ConversationFakes.answers(engine));
        c.delete(Collections.singleton(a), false);
        assertFalse("the answer was stopped at once", ConversationFakes.answers(engine));
        c.commitDelete();
        stream.runAll();
        assertTrue(store.chat(a) == null);
    }

    @Test public void aDeletedChatThatWaitsForItsTurnGetsItOnlyAfterUndo() {
        c.attach();
        for (boolean undone : new boolean[] {true, false}) {
            long a = store.createChat(1), b = store.createChat(2), other = store.createChat(3);
            c.setModelReady(false);
            for (long chat : new long[] {a, b}) {
                c.open(chat);
                c.send("question");
            }
            bodies.clear();
            c.setModelReady(true);
            assertEquals("the phone's model answers one chat", Collections.singletonList(a), engine.generatingChats());
            c.delete(Arrays.asList(a, b), false);
            stream.runAll();
            assertEquals("the place it left went to no deleted chat", 0, bodies.size());
            if (undone) c.undoDelete(a);
            else c.commitDelete();
            stream.runAll();
            assertEquals(undone ? 1 : 0, bodies.size());
            c.open(other);
            c.send("another");
            stream.runAll();
            assertEquals("the next question finds the place free", AssistantMessage.STATE_COMPLETE, store.messages(other).get(1).state);
        }
    }

    @Test public void aQuestionForAGoneChatIsHandedBack() {
        long a = store.createChat(1);
        c.setModelReady(true);
        c.attach();
        c.open(a);
        store.deleteChat(a);
        final List<String> back = new ArrayList<>();
        c.setObserver(new ConversationFakes.Observer() {
            @Override public void onSent(@NonNull String text, @NonNull List<java.io.File> images, boolean accepted) {
                super.onSent(text, images, accepted);
                back.add((accepted ? "ok " : "refused ") + text);
            }
        });
        c.send("anyone there");
        stream.runAll();
        assertEquals("refused anyone there", back.get(back.size() - 1));
        assertTrue(c.snapshot().pending.isEmpty());
    }
}
