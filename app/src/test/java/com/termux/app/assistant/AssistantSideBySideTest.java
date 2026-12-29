package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.FeatureRequest;
import com.termux.app.assistant.agent.AgentPrompt;
import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.tools.WriteTool;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/**
 * Chats answered at once, on real threads. The model is scripted by the question: "talk X" says a word and
 * goes on once X is let go, "drag X" does so and ends no sooner when stopped; "slow X" and "told X" hold the
 * thread that stops them until their own has long ended, the second telling an error as an online service
 * does; "write X" changes the user's
 * file X, which asks first, and "late X" is stopped just as it has asked for that.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantSideBySideTest {
    private final Map<String, CountDownLatch> gates = new ConcurrentHashMap<>();
    private final AssistantApprovals approvals = new AssistantApprovals();
    private final ExecutorService stream = Executors.newCachedThreadPool(), control = Executors.newSingleThreadExecutor(),
        main = Executors.newSingleThreadExecutor();
    /** Work handed to the three and not yet ended: a thread of the engine's hands on more before it ends. */
    private final AtomicInteger owed = new AtomicInteger();
    private volatile String model = "remote/one";
    private File home;
    private File db;
    private AssistantChatStore store;
    private AssistantEngine engine;

    @Before
    public void setUp() throws Exception {
        File cache = ApplicationProvider.getApplicationContext().getCacheDir();
        db = new File(cache, "side_" + System.nanoTime() + ".db");
        home = new File(cache, "side_home_" + System.nanoTime()).getCanonicalFile();
        assertTrue(home.mkdirs());
        store = new AssistantChatStore(db);
        engine = new AssistantEngine(store, this::start, () -> 4096, counted(stream), counted(control), counted(main), System::currentTimeMillis, null,
            new AssistantCards(), () -> model);
        engine.setTerminal(null, approvals);
        engine.setAgent(new AssistantAgent(new ToolRegistry().add(new WriteTool()), home, () -> ApprovalMode.AUTO, () -> null,
            (folder, model) -> new AgentPrompt.Place("Launcher", "Android", "sh", "/usr", home.getPath(), folder.getPath(), "today", model),
            model -> 100_000));
    }

    /**
     * A stopped answer's threads go on for a moment, and tell `main` what they did: the three close once none
     * of them owes anything, or that work would meet a closed executor and a closed store.
     */
    @After
    public void tearDown() throws Exception {
        Set<Long> stopped = new HashSet<>();
        until("the engine rests", () -> {
            for (long chat : engine.generatingChats()) if (stopped.add(engine.generatingMessageId(chat))) engine.stop(chat);
            for (CountDownLatch gate : gates.values()) gate.countDown();
            return owed.get() == 0 && engine.generatingChats().isEmpty();
        });
        for (ExecutorService each : new ExecutorService[] {stream, control, main}) each.shutdownNow();
        store.close();
        //noinspection ResultOfMethodCallIgnored
        db.delete();
    }

    private Executor counted(Executor to) {
        return work -> {
            owed.incrementAndGet();
            to.execute(() -> {
                try {
                    work.run();
                } finally {
                    owed.decrementAndGet();
                }
            });
        };
    }

    private CountDownLatch gate(String name) {
        return gates.computeIfAbsent(name, n -> new CountDownLatch(1));
    }

    private ChatTransport.Call start(@NonNull String body, @NonNull FeatureRequest.Sink sink) throws Exception {
        JSONArray messages = new JSONObject(body).getJSONArray("messages");
        JSONObject last = messages.getJSONObject(messages.length() - 1);
        boolean worked = "tool".equals(last.getString("role"));
        String[] asked = {"", ""};
        for (int i = 0; i < messages.length(); i++) {
            if ("user".equals(messages.getJSONObject(i).getString("role"))) asked = messages.getJSONObject(i).getString("content").split(" ");
        }
        String does = asked[0], what = asked[1];
        CountDownLatch cancelled = new CountDownLatch(1);
        return new ChatTransport.Call() {
            @Override public void cancel() {
                cancelled.countDown();
                if (!"drag".equals(does)) gate(what).countDown();
                if ("slow".equals(does) || "told".equals(does)) {
                    try {
                        Thread.sleep(300);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            }

            @Override public void await() throws Exception {
                if (worked) {
                    sink.onEvent(FeatureRequest.Event.text("wrote " + what));
                } else if ("write".equals(does) || "late".equals(does)) {
                    JSONObject call = new JSONObject().put("index", 0).put("id", "call").put("function", new JSONObject().put("name", "write")
                        .put("arguments", new JSONObject().put("path", "~/" + what).put("content", "new").toString()));
                    sink.onEvent(FeatureRequest.Event.of(new JSONObject().put("choices", new JSONArray().put(new JSONObject()
                        .put("delta", new JSONObject().put("tool_calls", new JSONArray().put(call)))))));
                } else {
                    sink.onEvent(FeatureRequest.Event.text("about "));
                    gate(what).await();
                    if (cancelled.getCount() == 0) {
                        if ("told".equals(does)) {
                            sink.onEvent(FeatureRequest.Event.error("generation_cancelled", "The generation was cancelled."));
                            sink.onEvent(FeatureRequest.Event.done());
                        }
                        return;
                    }
                    sink.onEvent(FeatureRequest.Event.text(what));
                }
                sink.onEvent(FeatureRequest.Event.done());
                if ("late".equals(does)) {
                    long chat = engine.generatingChats().get(0);
                    engine.stop(chat);
                    until("stopped", () -> is(chat, AssistantMessage.STATE_STOPPED));
                }
            }
        };
    }

    private static void until(String what, BooleanSupplier done) throws InterruptedException {
        for (long end = System.currentTimeMillis() + 20_000L; System.currentTimeMillis() < end; Thread.sleep(5)) if (done.getAsBoolean()) return;
        throw new AssertionError("never: " + what);
    }

    private AssistantMessage answer(long chat) {
        List<AssistantMessage> all = store.messages(chat);
        return all.isEmpty() ? null : all.get(all.size() - 1);
    }

    private boolean is(long chat, String state) {
        AssistantMessage answer = answer(chat);
        return answer != null && !answer.isUser() && state.equals(answer.state);
    }

    private long ask(String question) {
        long chat = store.createChat(1);
        assertTrue(engine.send(chat, question));
        return chat;
    }

    private boolean speaks(long chat) {
        String live = engine.liveText(engine.generatingMessageId(chat));
        return live != null && !live.isEmpty();
    }

    private boolean asks(long chat) {
        AssistantJob job = engine.liveJob(engine.generatingMessageId(chat));
        return job != null && job.asks();
    }

    private Conversation.Waits.What waitsFor(long chat) {
        return engine.waits(answer(chat).id).what;
    }

    private void theirs(String name) throws Exception {
        Files.write(new File(home, name).toPath(), "old".getBytes(StandardCharsets.UTF_8));
    }

    private String text(String name) throws Exception {
        return new String(Files.readAllBytes(new File(home, name).toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void twoChatsAreAnsweredAtOnceAndStopEndsOnlyItsOwn() throws Exception {
        long a = ask("talk sun"), b = ask("talk moon"), c = ask("talk rain");
        until("all speak", () -> speaks(a) && speaks(b) && speaks(c));
        assertFalse("a chat has one answer at a time", engine.send(b, "talk more"));
        engine.stop(b);
        assertFalse(engine.isGenerating(b));
        until("stopped", () -> is(b, AssistantMessage.STATE_STOPPED));
        assertEquals("about", answer(b).text.trim());
        assertTrue(engine.isGenerating(a) && engine.isGenerating(c));
        gate("rain").countDown();
        until("the last asked ends first", () -> is(c, AssistantMessage.STATE_COMPLETE));
        assertEquals("about rain", answer(c).text);
        gate("sun").countDown();
        until("ended", () -> is(a, AssistantMessage.STATE_COMPLETE));
        assertEquals("about sun", answer(a).text);
    }

    private void stopWins(String question) throws Exception {
        long chat = ask(question);
        until("it speaks", () -> speaks(chat));
        engine.stop(chat);
        until("ended", () -> !store.messages(chat).isEmpty() && !AssistantMessage.STATE_STREAMING.equals(answer(chat).state));
        control.submit(() -> { }).get();
        assertEquals(AssistantMessage.STATE_STOPPED, answer(chat).state);
        org.junit.Assert.assertNull(answer(chat).errorCode);
        assertEquals("about", answer(chat).text.trim());
    }

    @Test
    public void aStoppedAnswerIsStoredAsStoppedWhenItsOwnThreadEndsItFirst() throws Exception {
        stopWins("slow sun");
    }

    @Test
    public void aStoppedAnswerIsNoErrorWhenItsServiceSaysTheRequestWasCancelled() throws Exception {
        stopWins("told moon");
    }

    @Test
    public void aYesForAChatReachesNoOther() throws Exception {
        theirs("a.txt");
        theirs("b.txt");
        long a = ask("write a.txt"), b = ask("write b.txt");
        until("both ask", () -> asks(a) && asks(b));
        assertTrue(approvals.answer(engine.generatingMessageId(a), 1, AssistantApprovals.Answer.ALLOW_CHAT));
        until("the one goes on", () -> is(a, AssistantMessage.STATE_COMPLETE));
        assertEquals("new", text("a.txt"));
        assertTrue("the other still waits for its own", asks(b));
        assertEquals("old", text("b.txt"));
        // The answer is stored a moment before the chat has let it go.
        until("let go", () -> !engine.isGenerating(a));
        assertTrue(engine.send(a, "write b.txt"));
        until("allowed for its chat", () -> is(a, AssistantMessage.STATE_COMPLETE) && store.messages(a).size() == 4);
        assertTrue(asks(b));
    }

    @Test
    public void onThePhoneTheNextQuestionWaitsForTheAnswerThatHasTheModel() throws Exception {
        model = "gemma";
        long a = ask("talk sun");
        until("it speaks", () -> speaks(a));
        long b = ask("talk moon");
        until("it waits", () -> is(b, AssistantMessage.STATE_WAITING) && waitsFor(b) == Conversation.Waits.What.ANSWER);
        assertEquals(a, engine.waits(answer(b).id).chatId);
        assertFalse(engine.isGenerating(b));
        // Before the model changes it has to be done looking for a place, or it may find one with the other.
        until("it has looked", () -> ((ThreadPoolExecutor) stream).getActiveCount() == 1);
        control.submit(() -> { }).get();
        // An online model needs none of the phone's memory.
        model = "remote/one";
        long c = ask("talk rain");
        until("beside it", () -> speaks(c));
        model = "gemma";
        engine.stop(a);
        until("its turn", () -> speaks(b));
        gate("moon").countDown();
        until("answered", () -> is(b, AssistantMessage.STATE_COMPLETE));
        assertEquals("about moon", answer(b).text);
    }

    @Test
    public void pastTheMostChatsAtOnceTheNextWaitsForAPlaceOrForTheUserWhoHoldsOne() throws Exception {
        theirs("a.txt");
        long[] chats = new long[AssistantEngine.MOST_ONLINE];
        for (int i = 0; i < chats.length; i++) {
            long chat = chats[i] = ask("talk " + i);
            until("it speaks", () -> speaks(chat));
        }
        long next = ask("write a.txt");
        until("it waits", () -> is(next, AssistantMessage.STATE_WAITING) && waitsFor(next) == Conversation.Waits.What.PLACE);
        gate("1").countDown();
        until("the free place is taken", () -> asks(next));
        long after = ask("talk last");
        until("one waits for the user", () -> is(after, AssistantMessage.STATE_WAITING) && waitsFor(after) == Conversation.Waits.What.USER);
        assertEquals(next, engine.waits(answer(after).id).chatId);
        assertTrue(approvals.answer(engine.generatingMessageId(next), 1, AssistantApprovals.Answer.REFUSE));
        until("then it goes", () -> speaks(after));
    }

    @Test
    public void whatAStepSaidDoesNotUndoAStop() throws Exception {
        long chat = ask("late a.txt");
        until("stopped", () -> is(chat, AssistantMessage.STATE_STOPPED));
        long stopped = answer(chat).id;
        // It is answered once the one before it has let go.
        assertTrue(engine.send(chat, "talk sun"));
        until("the next speaks", () -> speaks(chat));
        assertEquals(AssistantMessage.STATE_STOPPED, store.message(stopped).state);
    }

    /** The question's turn came while the stopped answer before it was still ending: Stop holds for it too. */
    @Test
    public void aStoppedQuestionIsNotBegunAgain() throws Exception {
        long chat = ask("drag sun");
        until("it speaks", () -> speaks(chat));
        assertTrue(engine.hold(chat, "talk moon"));
        until("held", () -> is(chat, AssistantMessage.STATE_WAITING));
        engine.stop(chat);
        until("the held one is next", () -> engine.isGenerating(chat));
        engine.stop(chat);
        // As when another chat's answer ends.
        engine.setModelReady(true);
        control.submit(() -> { }).get();
        assertFalse(engine.isGenerating(chat));
        gate("sun").countDown();
        until("stopped", () -> is(chat, AssistantMessage.STATE_STOPPED));
        assertEquals("", answer(chat).text);
    }
}
