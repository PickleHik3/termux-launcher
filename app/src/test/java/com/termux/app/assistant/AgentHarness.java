package com.termux.app.assistant;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.FeatureRequest;
import com.termux.app.assistant.agent.AgentPrompt;
import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.assistant.agent.tools.EditTool;
import com.termux.app.assistant.agent.tools.LsTool;
import com.termux.app.assistant.agent.tools.ReadTool;
import com.termux.app.assistant.agent.tools.WriteTool;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The engine answering as an agent, on one thread: a real store, real files and a real shell, and a
 * model that says what the test wrote for it.
 */
abstract class AgentHarness {
    /** One reply of the model: what happens while it is awaited, then its words, calls or error. */
    static final class Reply {
        String words = "";
        /** What the model thinks before it says anything. */
        String thinks = "";
        /** How long it takes over that. */
        long thinksMs;
        /** Each {@code {tool, arguments}}. */
        final List<String[]> calls = new ArrayList<>();
        Runnable during;
        /** Run once the words are out, before what ends the reply. */
        Runnable after;
        FeatureRequest.Event error;

        Reply during(Runnable during) {
            this.during = during;
            return this;
        }
    }

    static Reply says(String words) {
        Reply reply = new Reply();
        reply.words = words;
        return reply;
    }

    static Reply calls(String... toolAndArguments) {
        Reply reply = new Reply();
        for (int i = 0; i < toolAndArguments.length; i += 2) reply.calls.add(new String[] {toolAndArguments[i], toolAndArguments[i + 1]});
        return reply;
    }

    /** What a server says whose model takes no tools. */
    static Reply refusesTools() throws JSONException {
        Reply reply = new Reply();
        reply.error = FeatureRequest.Event.of(new JSONObject()
            .put("error", new JSONObject().put("code", com.termux.ai.TaiRemoteClient.NO_TOOLS).put("message", "no tools"))
            .put("tai", new JSONObject().put(com.termux.ai.TaiRemoteClient.REMOTE, true).put("_statusCode", 404)));
        return reply;
    }

    static Reply fails() {
        Reply reply = new Reply();
        reply.error = FeatureRequest.Event.error("unauthorized", "no");
        return reply;
    }

    final List<Reply> replies = new ArrayList<>();
    final List<JSONObject> bodies = new ArrayList<>();
    final AssistantApprovals approvals = new AssistantApprovals();
    final List<String> asked = new ArrayList<>();
    AssistantApprovals.Answer word = AssistantApprovals.Answer.RUN;
    ApprovalMode mode = ApprovalMode.AUTO;
    String model = "remote/claude-sonnet";
    final AtomicLong clock = new AtomicLong(1000);
    final AssistantCards cards = new AssistantCards();
    File home;
    File db;
    AssistantChatStore store;
    AssistantEngine engine;
    AssistantAgent agent;
    long chat;

    /** The tools the model is offered; a test adds its own. */
    ToolRegistry tools() {
        return new ToolRegistry().add(new ReadTool()).add(new WriteTool()).add(new EditTool()).add(new LsTool())
            .add(new BashTool((command, directory) ->
                new ProcessBuilder("/bin/sh", "-c", command).directory(directory).redirectErrorStream(true).start(), null));
    }

    @Before
    public void setUpHarness() throws Exception {
        File cache = ApplicationProvider.<Application>getApplicationContext().getCacheDir();
        db = new File(cache, "harness_" + System.nanoTime() + ".db");
        home = new File(cache, "harness_home_" + System.nanoTime()).getCanonicalFile();
        if (!home.mkdirs()) throw new IllegalStateException();
        store = new AssistantChatStore(db);
        engine = engine(store);
        chat = store.createChat(1);
    }

    /** A new engine over {@code store}, as a process that begins has one. */
    AssistantEngine engine(AssistantChatStore store) {
        ChatTransport transport = (body, sink) -> {
            bodies.add(new JSONObject(body));
            if (replies.isEmpty()) throw new AssertionError("A request the test did not expect: " + body);
            Reply reply = replies.remove(0);
            return new ChatTransport.Call() {
                @Override public void cancel() { }

                @Override public void await() throws Exception {
                    if (reply.during != null) reply.during.run();
                    if (!reply.thinks.isEmpty()) {
                        sink.onEvent(FeatureRequest.Event.of(delta(new JSONObject().put("reasoning_content", reply.thinks.substring(0, 1)))));
                        clock.addAndGet(reply.thinksMs);
                        sink.onEvent(FeatureRequest.Event.of(delta(new JSONObject().put("reasoning_content", reply.thinks.substring(1)))));
                    }
                    if (reply.error != null && reply.after == null) {
                        sink.onEvent(reply.error);
                    } else {
                        if (!reply.words.isEmpty()) sink.onEvent(FeatureRequest.Event.of(delta(new JSONObject().put("content", reply.words))));
                        if (reply.after != null) reply.after.run();
                        if (reply.error != null) sink.onEvent(reply.error);
                        for (int i = 0; i < reply.calls.size(); i++) {
                            sink.onEvent(FeatureRequest.Event.of(delta(new JSONObject().put("tool_calls", new JSONArray().put(
                                new JSONObject().put("index", i).put("id", "call" + bodies.size() + "_" + i).put("function",
                                    new JSONObject().put("name", reply.calls.get(i)[0]).put("arguments", reply.calls.get(i)[1])))))));
                        }
                    }
                    sink.onEvent(FeatureRequest.Event.done());
                }
            };
        };
        AssistantEngine engine = new AssistantEngine(store, transport, () -> 4096, Runnable::run, Runnable::run, Runnable::run,
            clock::get, null, cards, () -> model);
        engine.setTerminal(null, approvals);
        agent = new AssistantAgent(tools(), home, () -> mode, () -> null,
            (folder, served) -> new AgentPrompt.Place("Launcher", "Android", "sh", "/usr", home.getPath(), folder.getPath(), "today", served),
            served -> 100_000);
        engine.setAgent(agent);
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) {
                AssistantJob job = engine.liveJob(chatId);
                if (job == null || job.isEmpty() || job.last().state != AssistantJob.State.ASKING) return;
                asked.add(job.last().command);
                approvals.answer(messageId, job.steps.size(), word);
            }

            @Override public void onChatsChanged() { }
        });
        return engine;
    }

    @After
    public void tearDownHarness() {
        store.close();
        //noinspection ResultOfMethodCallIgnored
        db.delete();
    }

    static JSONObject delta(JSONObject delta) throws JSONException {
        return new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("delta", delta)));
    }

    AssistantMessage answer() {
        List<AssistantMessage> all = store.messages(chat);
        return all.get(all.size() - 1);
    }

    /** The messages of request {@code i} but the system prompt, as {@code role: content}; calls by their names. */
    List<String> sent(int i) throws JSONException {
        JSONArray messages = bodies.get(i).getJSONArray("messages");
        List<String> out = new ArrayList<>();
        for (int m = 1; m < messages.length(); m++) {
            JSONObject message = messages.getJSONObject(m);
            JSONArray made = message.optJSONArray("tool_calls");
            StringBuilder line = new StringBuilder(message.getString("role")).append(": ").append(message.optString("content"));
            for (int c = 0; made != null && c < made.length(); c++) {
                line.append(" [").append(made.getJSONObject(c).getJSONObject("function").getString("name")).append(']');
            }
            out.add(line.toString().trim());
        }
        return out;
    }

    /** Every call of request {@code i} has exactly one result right after its answer. */
    void assertEveryCallHasOneResult(int i) throws JSONException {
        JSONArray messages = bodies.get(i).getJSONArray("messages");
        List<String> open = new ArrayList<>();
        for (int m = 1; m < messages.length(); m++) {
            JSONObject message = messages.getJSONObject(m);
            if ("tool".equals(message.getString("role"))) {
                org.junit.Assert.assertTrue("a result nobody asked for", open.remove(message.getString("tool_call_id")));
                continue;
            }
            org.junit.Assert.assertTrue("calls without a result: " + open, open.isEmpty());
            JSONArray made = message.optJSONArray("tool_calls");
            for (int c = 0; made != null && c < made.length(); c++) open.add(made.getJSONObject(c).getString("id"));
        }
        org.junit.Assert.assertTrue("calls without a result: " + open, open.isEmpty());
    }

    void write(File file, String text) throws Exception {
        java.nio.file.Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    @NonNull
    static String text(File file) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }
}
