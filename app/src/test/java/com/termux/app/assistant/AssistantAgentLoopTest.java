package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.FeatureRequest;
import com.termux.app.assistant.agent.AgentPrompt;
import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.assistant.agent.tools.ReadTool;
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
import java.util.concurrent.atomic.AtomicLong;

/** An online model answered as an agent, through the engine: real files, a real shell, a model the test writes. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantAgentLoopTest {
    /** The replies, one a request: a String is words, a String[] is {words, tool, arguments}. */
    private final List<Object> replies = new ArrayList<>();
    private final List<JSONObject> bodies = new ArrayList<>();
    private final AssistantApprovals approvals = new AssistantApprovals();
    private final List<String> asked = new ArrayList<>();
    private AssistantApprovals.Answer word = AssistantApprovals.Answer.RUN;
    private final AtomicLong clock = new AtomicLong(1000);
    private boolean agentOn = true;
    private File home;
    private File db;
    private AssistantChatStore store;
    private AssistantEngine engine;
    private long chat;

    @Before
    public void setUp() throws Exception {
        File cache = ApplicationProvider.getApplicationContext().getCacheDir();
        db = new File(cache, "agent_" + System.nanoTime() + ".db");
        home = new File(cache, "home_" + System.nanoTime()).getCanonicalFile();
        assertTrue(home.mkdirs());
        store = new AssistantChatStore(db);
        ChatTransport transport = (body, sink) -> {
            bodies.add(new JSONObject(body));
            Object reply = replies.remove(0);
            return new ChatTransport.Call() {
                @Override public void cancel() { }

                @Override public void await() throws Exception {
                    if (reply instanceof String) {
                        sink.onEvent(FeatureRequest.Event.of(delta(new JSONObject().put("content", reply))));
                    } else {
                        String[] call = (String[]) reply;
                        if (!call[0].isEmpty()) sink.onEvent(FeatureRequest.Event.of(delta(new JSONObject().put("content", call[0]))));
                        sink.onEvent(FeatureRequest.Event.of(delta(new JSONObject().put("tool_calls", new JSONArray().put(
                            new JSONObject().put("index", 0).put("id", "call" + bodies.size())
                                .put("function", new JSONObject().put("name", call[1]).put("arguments", call[2])))))));
                    }
                    sink.onEvent(FeatureRequest.Event.done());
                }
            };
        };
        engine = new AssistantEngine(store, transport, () -> 4096, Runnable::run, Runnable::run, Runnable::run,
            clock::get, null, new AssistantCards(), () -> "remote/claude-sonnet");
        engine.setTerminal(null, approvals);
        ToolRegistry tools = new ToolRegistry().add(new ReadTool()).add(new WriteTool()).add(new BashTool((command, directory) ->
            new ProcessBuilder("/bin/sh", "-c", command).directory(directory).redirectErrorStream(true).start()));
        engine.setAgent(new AssistantAgent(tools, home, () -> agentOn, () -> ApprovalMode.AUTO, () -> null,
            (folder, model) -> new AgentPrompt.Place("Launcher", "Android", "sh", "/usr", home.getPath(), folder.getPath(), "today", model),
            model -> 100_000));
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) {
                AssistantJob job = engine.liveJob(messageId);
                if (job == null || job.isEmpty() || job.last().state != AssistantJob.State.ASKING) return;
                asked.add(job.last().command);
                approvals.answer(messageId, job.steps.size(), word);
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

    private AssistantMessage answer() {
        List<AssistantMessage> all = store.messages(chat);
        return all.get(all.size() - 1);
    }

    private static String text(File file) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void itWorksInTheChatsFolderAndTheChatKeepsWhatItDid() throws Exception {
        replies.add(new String[] {"I'll write it.", "write", "{\"path\":\"hello.sh\",\"content\":\"echo hi from script\\n\"}"});
        replies.add(new String[] {"", "bash", "{\"command\":\"sh hello.sh\"}"});
        replies.add("It prints a greeting.");

        assertTrue(engine.send(chat, "make a hello script and run it"));

        AssistantMessage answer = answer();
        assertEquals(AssistantMessage.STATE_COMPLETE, answer.state);
        assertEquals("I'll write it.\n\nIt prints a greeting.", answer.text);
        assertEquals("echo hi from script\n", text(new File(home, ".assistant/chats/" + chat + "/hello.sh")));
        AssistantJob job = AssistantJob.fromJson(answer.job);
        assertEquals(2, job.steps.size());
        assertEquals("write hello.sh", job.steps.get(0).command);
        assertEquals("sh hello.sh", job.steps.get(1).command);
        assertEquals(AssistantJob.State.DONE, job.steps.get(1).state);
        assertEquals("hi from script\n", job.steps.get(1).output);
        assertTrue("nothing in the chat's folder asks in Auto", asked.isEmpty());
        // The model's own window, its plain tools, and a prompt that says where it is.
        assertEquals(3, bodies.get(0).getJSONArray("tools").length());
        String system = bodies.get(0).getJSONArray("messages").getJSONObject(0).getString("content");
        assertTrue(system.contains(".assistant/chats/" + chat));
        assertTrue(system.contains("claude-sonnet"));

        // The next question is sent with what the tools returned, read back from the store.
        replies.add("Yes.");
        assertTrue(engine.send(chat, "did it work?"));
        JSONArray sent = bodies.get(3).getJSONArray("messages");
        assertEquals("tool", sent.getJSONObject(5).getString("role"));
        assertEquals("hi from script\n", sent.getJSONObject(5).getString("content"));
        assertEquals("It prints a greeting.", sent.getJSONObject(6).getString("content"));
        assertEquals("did it work?", sent.getJSONObject(7).getString("content"));
    }

    @Test
    public void whatWouldDeleteTheUsersFileWaitsForTheirWordAndANoLeavesIt() throws Exception {
        File theirs = new File(home, "notes.txt");
        java.nio.file.Files.write(theirs.toPath(), "mine".getBytes(StandardCharsets.UTF_8));
        word = AssistantApprovals.Answer.REFUSE;
        replies.add(new String[] {"", "bash", "{\"command\":\"rm ~/notes.txt\"}"});
        replies.add("I did not delete it.");

        assertTrue(engine.send(chat, "tidy up"));

        assertEquals(List.of("rm ~/notes.txt"), asked);
        assertTrue(theirs.exists());
        AssistantJob job = AssistantJob.fromJson(answer().job);
        assertEquals(AssistantJob.State.REFUSED, job.steps.get(0).state);
        JSONArray sent = bodies.get(1).getJSONArray("messages");
        assertTrue(sent.getJSONObject(3).getString("content").startsWith("The user did not allow this."));
    }

    @Test
    public void allowForThisChatHoldsForTheRestOfIt() throws Exception {
        File theirs = new File(home, "a.txt");
        java.nio.file.Files.write(theirs.toPath(), "a".getBytes(StandardCharsets.UTF_8));
        word = AssistantApprovals.Answer.ALLOW_CHAT;
        replies.add(new String[] {"", "write", "{\"path\":\"~/a.txt\",\"content\":\"b\"}"});
        replies.add(new String[] {"", "write", "{\"path\":\"~/a.txt\",\"content\":\"c\"}"});
        replies.add("Done.");

        assertTrue(engine.send(chat, "change it twice"));

        assertEquals(1, asked.size());
        assertEquals("c", text(theirs));

        // A yes to changing their files is no yes to deleting them.
        replies.add(new String[] {"", "bash", "{\"command\":\"rm ~/a.txt\"}"});
        replies.add("Gone.");
        assertTrue(engine.send(chat, "now delete it"));
        assertEquals(List.of("write ~/a.txt", "rm ~/a.txt"), asked);
    }

    @Test
    public void anAnswerMadeAgainForgetsWhatTheFirstDid() throws Exception {
        replies.add(new String[] {"", "bash", "{\"command\":\"echo first\"}"});
        replies.add("One.");
        assertTrue(engine.send(chat, "go"));
        replies.add("Two.");

        assertTrue(engine.retry(answer().id));

        JSONArray sent = bodies.get(2).getJSONArray("messages");
        assertEquals(2, sent.length());
        assertEquals("Two.", answer().text);
        assertTrue(AssistantJob.fromJson(answer().job).isEmpty());
    }

    @Test
    public void switchedOffAnOnlineModelIsAnsweredAsBefore() throws Exception {
        agentOn = false;
        replies.add("Hello.");
        assertTrue(engine.send(chat, "hi"));
        assertFalse(bodies.get(0).has("tools"));
        assertEquals("Hello.", answer().text);
    }
}
