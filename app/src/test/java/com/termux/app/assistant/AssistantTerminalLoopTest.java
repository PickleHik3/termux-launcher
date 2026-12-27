package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.FeatureRequest;
import com.termux.ai.TaiRemoteClient;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/** An online model working in the Assistant's terminal, through the engine: asked first, told what came of it. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantTerminalLoopTest {

    /** The replies, one a request: a String is the answer, a String[] {tool, arguments} is a call. */
    private final List<Object> replies = new ArrayList<>();
    private final List<JSONObject> bodies = new ArrayList<>();
    private final List<String> typed = new ArrayList<>();
    private final AssistantApprovals approvals = new AssistantApprovals();
    private final List<Boolean> asked = new ArrayList<>();
    private AssistantApprovals.Answer word = AssistantApprovals.Answer.RUN;
    private AssistantTerminal.Result result = new AssistantTerminal.Result("ok", 0, false);
    private Runnable whileRunning = () -> { };
    private String model = "remote/openai/gpt-oss-120b";
    private File file;
    private AssistantChatStore store;
    private AssistantEngine engine;
    private long chat;

    @Before
    public void setUp() {
        file = new File(ApplicationProvider.getApplicationContext().getCacheDir(), "job_" + System.nanoTime() + ".db");
        store = new AssistantChatStore(file);
        ChatTransport transport = (body, sink) -> {
            bodies.add(new JSONObject(body));
            Object reply = replies.remove(0);
            return new ChatTransport.Call() {
                @Override public void cancel() { }

                @Override public void await() throws Exception {
                    if (reply instanceof FeatureRequest.Event) {
                        sink.onEvent((FeatureRequest.Event) reply);
                        sink.onEvent(FeatureRequest.Event.done());
                        return;
                    }
                    if (reply instanceof String[] && ((String[]) reply).length > 2) {
                        sink.onEvent(FeatureRequest.Event.of(delta(new JSONObject().put("content", ((String[]) reply)[2]))));
                    }
                    sink.onEvent(reply instanceof String ? FeatureRequest.Event.of(delta(new JSONObject().put("content", reply)))
                        : call((String[]) reply));
                    sink.onEvent(FeatureRequest.Event.done());
                }
            };
        };
        engine = new AssistantEngine(store, transport, () -> 8192, Runnable::run, Runnable::run, Runnable::run,
            new AtomicLong(1000)::get, null, new AssistantCards(), () -> model);
        engine.setTerminal(new AssistantTerminal() {
            @NonNull @Override public Result run(long id, @NonNull String command, long ms, @NonNull BooleanSupplier cancelled) {
                typed.add(command);
                whileRunning.run();
                return result;
            }

            @NonNull @Override public Result type(long id, @NonNull String keys, @NonNull BooleanSupplier cancelled) {
                typed.add(keys);
                return result;
            }

            @NonNull @Override public Result read(long id, int lines, long waitMs, @NonNull BooleanSupplier cancelled) {
                return result;
            }

            @Override public void interrupt(long id) {
                typed.add("interrupt");
            }

            @Override public void endChat(long id) {
                typed.add("end");
            }
        }, approvals);
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) {
                AssistantJob job = engine.liveJob(messageId);
                boolean asks = job != null && !job.isEmpty() && job.last().state == AssistantJob.State.ASKING;
                if (asks) {
                    asked.add(true);
                    if (word == null) engine.stop();
                    else approvals.answer(messageId, word);
                }
            }

            @Override public void onChatsChanged() { }
        });
        chat = store.createChat(1);
    }

    @After
    public void tearDown() {
        store.close();
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    private static JSONObject delta(JSONObject delta) throws Exception {
        return new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("index", 0)
            .put("delta", delta).put("finish_reason", JSONObject.NULL)));
    }

    private static FeatureRequest.Event call(String[] call) throws Exception {
        return FeatureRequest.Event.of(delta(new JSONObject().put("tool_calls", new JSONArray().put(new JSONObject()
            .put("index", 0).put("id", "c1").put("type", "function")
            .put("function", new JSONObject().put("name", call[0]).put("arguments", call[1]))))));
    }

    private static String[] run(String command) throws Exception {
        return new String[]{"run_command", new JSONObject().put("command", command).toString()};
    }

    private AssistantMessage ask(String question, Object... answers) {
        replies.clear();
        replies.addAll(java.util.Arrays.asList(answers));
        assertTrue(engine.send(chat, question));
        List<AssistantMessage> all = store.messages(chat);
        return all.get(all.size() - 1);
    }

    private String lastToolResult(int body) throws Exception {
        JSONArray messages = bodies.get(body).getJSONArray("messages");
        JSONObject last = messages.getJSONObject(messages.length() - 1);
        assertEquals("tool", last.getString("role"));
        return last.getString("content");
    }

    /** Such a model could not answer anything here before: every request offers it tools. */
    @Test
    public void aModelThatTakesNoToolsIsAskedAgainWithoutThem() throws Exception {
        FeatureRequest.Event refused = FeatureRequest.Event.of(new JSONObject()
            .put("error", new JSONObject().put("code", TaiRemoteClient.NO_TOOLS).put("message", "no tools"))
            .put("tai", new JSONObject().put(TaiRemoteClient.REMOTE, true).put("_statusCode", 404)));
        AssistantMessage answer = ask("hello", refused, "Hi.");
        assertEquals("Hi.", answer.text);
        assertEquals(AssistantMessage.STATE_COMPLETE, answer.state);
        assertTrue(bodies.get(0).has("tools"));
        assertFalse(bodies.get(1).has("tools"));
        assertEquals("It is known from then on", "Yes.", ask("still there?", "Yes.").text);
        assertFalse(bodies.get(2).has("tools"));
    }

    @Test
    public void whatItSaysBeforeACommandStaysInTheAnswer() throws Exception {
        String[] first = run("npm run links");
        AssistantMessage answer = ask("fix the links", new String[]{first[0], first[1], "Let me look."},
            run("sed -i s/a/b/ keys.md"), "Fixed.");
        assertEquals("Let me look.\n\nFixed.", answer.text);
        assertEquals("Let me look.", bodies.get(1).getJSONArray("messages")
            .getJSONObject(bodies.get(1).getJSONArray("messages").length() - 2).getString("content"));
    }

    @Test
    public void aCommandIsAskedAboutRunAndItsResultReachesTheAnswer() throws Exception {
        result = new AssistantTerminal.Result("2 broken links", 1, false);
        AssistantMessage answer = ask("fix the links", run("npm run links"), "Two links were broken.");
        assertEquals(java.util.Collections.singletonList("npm run links"), typed);
        assertEquals(1, asked.size());
        assertEquals("2 broken links\n(exit code 1)", lastToolResult(1));
        assertEquals("Two links were broken.", answer.text);
        assertEquals(AssistantMessage.STATE_COMPLETE, answer.state);
        AssistantJob.Step step = AssistantJob.fromJson(answer.job).last();
        assertEquals("npm run links", step.command);
        assertTrue(step.failed());
        assertEquals("2 broken links", step.output);
    }

    @Test
    public void runIsForOneCommandAndAllowIsForThisChatOnly() throws Exception {
        ask("a", run("ls"), run("pwd"), "done");
        assertEquals(2, asked.size());
        word = AssistantApprovals.Answer.ALLOW_CHAT;
        ask("b", run("ls"), run("pwd"), "done");
        ask("c", run("ls"), "done");
        assertEquals(3, asked.size());
        chat = store.createChat(2);
        ask("d", run("ls"), "done");
        assertEquals(4, asked.size());
    }

    @Test
    public void aRefusedCommandNeverRuns() throws Exception {
        word = AssistantApprovals.Answer.REFUSE;
        AssistantMessage answer = ask("clean up", run("rm -r notes"), "I did not remove anything.");
        assertTrue(typed.isEmpty());
        assertTrue(lastToolResult(1).startsWith("The user did not allow this."));
        assertEquals(0, AssistantJob.fromJson(answer.job).ran());
    }

    @Test
    public void stopWhileItAsksRunsNothingAndSendsNothingMore() throws Exception {
        word = null;
        AssistantMessage answer = ask("clean up", run("rm -r notes"), "never sent");
        assertTrue(typed.isEmpty());
        assertEquals(1, bodies.size());
        assertEquals(AssistantMessage.STATE_STOPPED, answer.state);
    }

    @Test
    public void stopWhileACommandRunsInterruptsIt() throws Exception {
        result = new AssistantTerminal.Result("serving", null, true);
        whileRunning = engine::stop;
        AssistantMessage answer = ask("serve it", run("npm start"), "never sent");
        assertEquals(java.util.Arrays.asList("npm start", "interrupt"), typed);
        assertEquals(1, bodies.size());
        assertEquals(AssistantJob.State.STOPPED, AssistantJob.fromJson(answer.job).last().state);
    }

    @Test
    public void theNextQuestionKnowsWhatRanBefore() throws Exception {
        ask("make it", run("mkdir site"), "Made.");
        ask("and now?", "Nothing left.");
        assertTrue(bodies.get(2).getJSONArray("messages").getJSONObject(0).getString("content")
            .contains("- mkdir site (exit code 0)"));
    }

    @Test
    public void aModelThatNeverStopsIsAskedToAnswer() throws Exception {
        approvalsForAll();
        Object[] answers = new Object[AssistantTerminalTurn.MAX_ROUNDS + 1];
        java.util.Arrays.fill(answers, run("ls"));
        answers[answers.length - 1] = "Enough.";
        assertEquals("Enough.", ask("loop", answers).text);
        assertFalse(bodies.get(bodies.size() - 1).has("tools"));
    }

    @Test
    public void anOnDeviceModelIsOfferedNoTerminal() {
        model = "gemma-4-e2b-it";
        ask("list my files", "I can't do that here.");
        assertFalse(bodies.get(0).toString().contains("run_command"));
    }

    @Test
    public void oldOutputIsLeftOutBeforeTheNewest() throws Exception {
        JSONArray messages = new JSONArray();
        for (int i = 0; i < 9; i++) {
            messages.put(new JSONObject().put("role", "tool").put("content", new String(new char[6000]).replace('\0', 'x')));
        }
        AssistantTerminalTurn.trimOldOutput(messages);
        assertEquals(AssistantTerminalTurn.OLD_OUTPUT, messages.getJSONObject(0).getString("content"));
        assertEquals(6000, messages.getJSONObject(8).getString("content").length());
        assertEquals(6000, messages.getJSONObject(3).getString("content").length());
    }

    @Test
    public void ctrlCNeedsNoWord() throws Exception {
        ask("stop it", new String[]{"type_in_terminal", "{\"text\":\"ctrl+c\"}"}, "Stopped.");
        assertTrue(asked.isEmpty());
        assertEquals(java.util.Collections.singletonList("\u0003"), typed);
        assertNull(engine.liveJob(1));
    }

    private void approvalsForAll() {
        word = AssistantApprovals.Answer.ALLOW_CHAT;
    }
}
