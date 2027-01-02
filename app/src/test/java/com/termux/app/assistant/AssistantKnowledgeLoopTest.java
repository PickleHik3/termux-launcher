package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.database.sqlite.SQLiteDatabase;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.FeatureRequest;
import com.termux.app.assistant.agent.AgentPrompt;
import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.knowledge.AgentKnowledge;
import com.termux.app.assistant.agent.knowledge.AgentMemory;
import com.termux.app.assistant.agent.knowledge.ProjectTrust;
import com.termux.app.assistant.agent.tools.RememberTool;
import com.termux.app.assistant.agent.tools.WriteTool;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/** Commands, memory and what is saved for later chats, through the engine. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantKnowledgeLoopTest {
    /** The replies, one a request: a String is words, a String[] is {tool, arguments}. */
    private final List<Object> replies = new ArrayList<>();
    private final List<JSONObject> bodies = new ArrayList<>();
    private final AssistantApprovals approvals = new AssistantApprovals();
    private final List<String> asked = new ArrayList<>();
    private final List<Boolean> once = new ArrayList<>();
    private final AtomicBoolean remembering = new AtomicBoolean(true);
    private final AtomicLong clock = new AtomicLong(1000);
    private File home;
    private File db;
    private AssistantChatStore store;
    private AssistantEngine engine;
    private AgentKnowledge knowledge;
    private long chat;

    @Before
    public void setUp() throws Exception {
        File cache = ApplicationProvider.getApplicationContext().getCacheDir();
        db = new File(cache, "knowledge_" + System.nanoTime() + ".db");
        home = new File(cache, "home_" + System.nanoTime()).getCanonicalFile();
        assertTrue(home.mkdirs());
        store = new AssistantChatStore(db);
        ChatTransport transport = (body, sink) -> {
            bodies.add(new JSONObject(body));
            Object reply = replies.remove(0);
            return new ChatTransport.Call() {
                @Override public void cancel() { }

                @Override public void await() throws Exception {
                    if (reply instanceof Runnable) {
                        ((Runnable) reply).run();
                        sink.onEvent(FeatureRequest.Event.of(delta(new JSONObject().put("content", "One moment."))));
                    } else if (reply instanceof String) {
                        sink.onEvent(FeatureRequest.Event.of(delta(new JSONObject().put("content", reply))));
                    } else {
                        String[] call = (String[]) reply;
                        sink.onEvent(FeatureRequest.Event.of(delta(new JSONObject().put("tool_calls", new JSONArray().put(
                            new JSONObject().put("index", 0).put("id", "call" + bodies.size())
                                .put("function", new JSONObject().put("name", call[0]).put("arguments", call[1])))))));
                    }
                    sink.onEvent(FeatureRequest.Event.done());
                }
            };
        };
        engine = new AssistantEngine(store, transport, () -> 4096, Runnable::run, Runnable::run, Runnable::run,
            clock::get, null, new AssistantCards(), () -> "remote/claude-sonnet");
        engine.setTerminal(null, approvals);
        knowledge = new AgentKnowledge(home, new ProjectTrust(store), new AgentMemory(home, remembering::get));
        ToolRegistry tools = new ToolRegistry().add(new WriteTool()).add(new RememberTool(knowledge.memory()));
        engine.setAgent(new AssistantAgent(tools, home, () -> ApprovalMode.FULL, () -> null,
            (folder, model) -> new AgentPrompt.Place("Launcher", "Android", "sh", "/usr", home.getPath(), folder.getPath(), "today", model),
            model -> 100_000).knowing(knowledge, store));
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) {
                AssistantJob job = engine.liveJob(chatId);
                if (job == null || job.isEmpty() || job.last().state != AssistantJob.State.ASKING) return;
                asked.add(job.last().command);
                once.add(job.last().yes == AssistantJob.Yes.ONCE);
                approvals.answer(messageId, job.steps.size(), AssistantApprovals.Answer.ALLOW_CHAT);
            }

            @Override public void onChatsChanged() { }
        });
        chat = store.createChat(1);
    }

    @After
    public void tearDown() {
        store.close();
        //noinspection ResultOfMethodCallIgnored
        db.delete();
    }

    private static JSONObject delta(JSONObject delta) throws JSONException {
        return new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("delta", delta)));
    }

    private void file(String name, String text) throws Exception {
        File file = new File(home, name);
        file.getParentFile().mkdirs();
        java.nio.file.Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private JSONArray sent(int request) throws JSONException {
        return bodies.get(request).getJSONArray("messages");
    }

    private String system(int request) throws JSONException {
        return sent(request).getJSONObject(0).getString("content");
    }

    private String said(int request, int message) throws JSONException {
        return sent(request).getJSONObject(message).getString("content");
    }

    @Test
    public void aCommandIsStoredAsTypedAndSentAsItsExpansionEveryTime() throws Exception {
        file(".assistant/prompts/review.md", "---\ndescription: d\n---\nReview $1 with care.");
        replies.add("Done.");
        engine.send(chat, "/review parser.c");

        assertEquals("/review parser.c", store.messages(chat).get(0).text);
        assertEquals("Review parser.c with care.", said(0, 1));

        // The template changed: the question stays what the model was told then.
        file(".assistant/prompts/review.md", "Something else.");
        replies.add("More.");
        engine.send(chat, "and now?");
        assertEquals("Review parser.c with care.", said(1, 1));
        assertEquals("and now?", said(1, 3));
    }

    /** An update of the app never deletes anything: a store from before the limit has no time set. */
    @Test
    public void oldOutputGoesOnlyWhereATimeIsSet() throws Exception {
        file(".assistant/output/77/1-bash-1.txt", "long ago");
        File old = new File(home, ".assistant/output/77/1-bash-1.txt");
        assertTrue(old.setLastModified(1000));
        clock.set(TimeUnit.DAYS.toMillis(8));
        try (SQLiteDatabase direct = SQLiteDatabase.openDatabase(db.getPath(), null, 0)) {
            direct.delete("harness_switches", "name = 'keep_days'", null);
        }
        replies.add("Hello.");
        engine.send(chat, "hi");
        assertTrue(old.exists());
        try (SQLiteDatabase direct = SQLiteDatabase.openDatabase(db.getPath(), null, 0)) {
            direct.execSQL("INSERT INTO harness_switches (name, turned_on) VALUES ('keep_days', 30)");
        }
        replies.add("Hello again.");
        engine.send(chat, "hi");
        assertFalse(old.exists());
    }

    @Test
    public void aPathThatNamesNoCommandIsAnOrdinaryQuestion() throws Exception {
        replies.add("A folder.");
        engine.send(chat, "/sdcard/x what is that?");
        assertEquals("/sdcard/x what is that?", said(0, 1));
    }

    @Test
    public void aChatKeepsTheMemoryItStartedWith() throws Exception {
        file(".assistant/memory.md", "- likes tea\n");
        replies.add("Hello.");
        engine.send(chat, "hi");
        assertTrue(system(0).contains("<memory>"));
        assertTrue(system(0).contains("- likes tea"));

        file(".assistant/memory.md", "- likes coffee\n");
        replies.add("Again.");
        engine.send(chat, "hi again");
        assertEquals(system(0), system(1));

        long other = store.createChat(2);
        replies.add("Hello.");
        engine.send(other, "hi");
        assertTrue(system(2).contains("- likes coffee"));
        assertFalse(system(2).contains("- likes tea"));

        remembering.set(false);
        replies.add("Without.");
        engine.send(chat, "and?");
        assertFalse(system(3).contains("<memory>"));
    }

    @Test
    public void nothingIsAddedToThePromptWhenThereIsNothingToSay() throws Exception {
        replies.add("Hello.");
        engine.send(chat, "hi");
        for (String section : new String[]{"<memory>", "<project_context>", "<skills>"}) assertFalse(system(0).contains(section));
    }

    /** In Full mode, and though the user said yes for the whole chat. */
    @Test
    public void whatIsKeptForLaterChatsIsAskedAboutEveryTime() throws Exception {
        replies.add(new String[]{"remember", "{\"action\":\"add\",\"text\":\"likes tea\"}"});
        replies.add(new String[]{"write", "{\"path\":\"AGENTS.md\",\"content\":\"one\\n\"}"});
        replies.add(new String[]{"write", "{\"path\":\"AGENTS.md\",\"content\":\"two\\n\"}"});
        replies.add(new String[]{"write", "{\"path\":\"notes.txt\",\"content\":\"three\\n\"}"});
        replies.add("Kept.");
        engine.send(chat, "remember that I like tea");

        assertEquals(3, asked.size());
        assertEquals("remember\n+ likes tea", asked.get(0));
        assertTrue(asked.get(2).contains("+ two"));
        assertEquals("[true, true, true]", once.toString());
        assertEquals("[likes tea]", knowledge.memory().entries().toString());
    }

    @Test
    public void aCommandIsWrittenOutAsItWasTyped() throws Exception {
        file(".assistant/prompts/review.md", "---\ndescription: d\n---\nReview $1 with care.");
        replies.add("Done.");
        engine.send(chat, "/review parser.c");
        String written = engine.export(chat, AssistantChatExport.Format.MARKDOWN);
        assertTrue(written, written.contains("/review parser.c"));
        assertFalse(written, written.contains("with care"));
    }

    @Test
    public void aSteeredCommandIsExpandedLikeASentOneAndKeptAsTyped() throws Exception {
        file(".assistant/prompts/review.md", "---\ndescription: d\n---\nReview $1 with care.");
        replies.add((Runnable) () -> assertTrue(engine.steer(chat, "/review b.c")));
        replies.add("Reviewed.");
        engine.send(chat, "hello");
        String sent = bodies.get(1).getJSONArray("messages").toString();
        assertTrue(sent, sent.contains("Review b.c with care."));
        assertFalse(sent, sent.contains("/review"));
        AssistantMessage answer = store.messages(chat).get(1);
        assertEquals("/review b.c", engine.steered(answer.id).get(0).text);
        assertTrue(engine.export(chat, AssistantChatExport.Format.MARKDOWN).contains("/review b.c"));
        // Read again, the model is told the same as before.
        replies.add("Yes.");
        engine.send(chat, "and?");
        assertTrue(bodies.get(2).toString().contains("Review b.c with care."));
    }
}
