package com.termux.app.assistant;

import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.FeatureRequest;
import com.termux.app.assistant.agent.AgentPrompt;
import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.assistant.agent.tools.ReadTool;
import com.termux.app.assistant.agent.tools.WriteTool;
import com.termux.app.assistant.extensions.AssistantExtensions;
import com.termux.app.assistant.extensions.ExtensionStore;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** The engine with its agent and the extensions, a model the test writes and a shell that only says what it was given. */
public abstract class ExtensionHarness {
    /** A String is words; a String[] is {tool, arguments, tool, arguments…}; a Runnable runs and the next one replies. */
    protected final List<Object> replies = new ArrayList<>();
    protected final List<JSONObject> bodies = new ArrayList<>();
    protected final List<String> ran = new ArrayList<>();
    protected final List<String> asked = new ArrayList<>();
    protected final List<Boolean> once = new ArrayList<>();
    protected AssistantApprovals.Answer word = AssistantApprovals.Answer.RUN;
    protected ApprovalMode mode = ApprovalMode.AUTO;
    protected File home;
    protected AssistantChatStore store;
    protected AssistantEngine engine;
    AssistantAgent agent;
    protected AssistantExtensions extensions;
    protected long chat;
    private File db;
    private final AssistantApprovals approvals = new AssistantApprovals();
    private final Map<String, String> enabled = new HashMap<>();
    private final Map<String, String> changed = new HashMap<>();

    protected final ExtensionStore enabledStore = new ExtensionStore() {
        @NonNull @Override public Map<String, String> enabled() { return new HashMap<>(enabled); }
        @NonNull @Override public Map<String, String> changed() { return new HashMap<>(changed); }
        @Override public void enable(@NonNull String path, @NonNull String hash) { changed.remove(path); enabled.put(path, hash); }
        @Override public void disable(@NonNull String path) { changed.remove(path); enabled.remove(path); }
        @Override public void changed(@NonNull String path) { enabled.remove(path); changed.put(path, "changed"); }
    };

    /** The host the extensions of this test run in. */
    @NonNull
    protected abstract AssistantExtensions.Hosts hosts();

    protected long idleMs() {
        return AssistantExtensions.IDLE_MS;
    }

    @Before
    public void start() throws Exception {
        File cache = ApplicationProvider.<Application>getApplicationContext().getCacheDir();
        db = new File(cache, "extensions_" + System.nanoTime() + ".db");
        home = new File(cache, "home_" + System.nanoTime()).getCanonicalFile();
        assertTrue(home.mkdirs());
        store = new AssistantChatStore(db);
        ChatTransport transport = (body, sink) -> {
            bodies.add(new JSONObject(body));
            return new ChatTransport.Call() {
                @Override public void cancel() { }

                @Override public void await() throws Exception {
                    Object reply = replies.remove(0);
                    if (reply instanceof Runnable) {
                        ((Runnable) reply).run();
                        reply = replies.remove(0);
                    }
                    if (reply instanceof String) {
                        sink.onEvent(FeatureRequest.Event.of(delta(new JSONObject().put("content", reply))));
                    } else {
                        String[] calls = (String[]) reply;
                        for (int i = 0; i < calls.length; i += 2) {
                            sink.onEvent(FeatureRequest.Event.of(delta(new JSONObject().put("tool_calls", new JSONArray().put(
                                new JSONObject().put("index", i / 2).put("id", "call" + bodies.size() + "_" + i / 2)
                                    .put("function", new JSONObject().put("name", calls[i]).put("arguments", calls[i + 1])))))));
                        }
                    }
                    sink.onEvent(FeatureRequest.Event.done());
                }
            };
        };
        engine = new AssistantEngine(store, transport, () -> 4096, Runnable::run, Runnable::run, Runnable::run,
            new AtomicLong(1000)::get, null, new AssistantCards(), () -> "remote/claude-sonnet");
        engine.setTerminal(null, approvals);
        // A shell that runs nothing: what would have run is all a test wants to see.
        ToolRegistry tools = new ToolRegistry().add(new ReadTool()).add(new WriteTool()).add(new BashTool((command, directory) -> {
            ran.add(command);
            return new ProcessBuilder("/bin/sh", "-c", "echo ran").redirectErrorStream(true).start();
        }, null));
        agent = new AssistantAgent(tools, home, () -> mode, () -> null,
            (folder, model) -> new AgentPrompt.Place("Launcher", "Android", "sh", "/usr", home.getPath(), folder.getPath(), "today", model),
            model -> 100_000);
        engine.setAgent(agent);
        extensions = new AssistantExtensions(store, home, enabledStore, hosts(), engine.extensionsApp(), idleMs());
        engine.setExtensions(extensions);
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) {
                AssistantJob job = engine.liveJob(chatId);
                if (job == null || job.isEmpty() || job.last().state != AssistantJob.State.ASKING) return;
                asked.add(job.last().command);
                once.add(job.last().yes == AssistantJob.Yes.ONCE);
                approvals.answer(messageId, job.steps.size(), word);
            }

            @Override public void onChatsChanged() { }
        });
        chat = store.createChat(1);
    }

    @After
    public void end() {
        extensions.close();
        store.close();
        //noinspection ResultOfMethodCallIgnored
        db.delete();
    }

    /** Writes an extension into the Assistant's folder and enables it. */
    protected File enable(String name, String source) throws Exception {
        File file = write(".assistant/extensions/" + name, source);
        extensions.enable(file);
        return file;
    }

    protected File write(String path, String source) throws Exception {
        File file = new File(home, path);
        assertTrue(file.getParentFile().isDirectory() || file.getParentFile().mkdirs());
        java.nio.file.Files.write(file.toPath(), source.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    protected AssistantMessage answer() {
        List<AssistantMessage> all = store.messages(chat);
        return all.get(all.size() - 1);
    }

    /** What the model was told the newest calls came to. */
    protected String lastResult() throws JSONException {
        JSONArray messages = bodies.get(bodies.size() - 1).getJSONArray("messages");
        for (int i = messages.length() - 1; i >= 0; i--) {
            if (messages.getJSONObject(i).optString("role").equals("tool")) return messages.getJSONObject(i).getString("content");
        }
        return null;
    }

    private static JSONObject delta(JSONObject delta) throws JSONException {
        return new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("delta", delta)));
    }
}
