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
import com.termux.app.assistant.agent.AgentPrompt;
import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.shared.termux.settings.registry.InMemorySettingStore;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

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

/** An online model working in the Assistant's terminal as an agent, through the engine: asked first, told what came of it. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantTerminalLoopTest {

    /** The replies, one a request: a String is the answer, a String[] {tool, arguments} is a call. */
    private final List<Object> replies = new ArrayList<>();
    private final List<JSONObject> bodies = new ArrayList<>();
    private final List<String> typed = new ArrayList<>();
    private boolean ownIsBash;
    private final AssistantApprovals approvals = new AssistantApprovals();
    private final List<Boolean> asked = new ArrayList<>();
    private final List<AssistantTerminal.Shared> shares = new ArrayList<>();
    private AssistantApprovals.Answer word = AssistantApprovals.Answer.RUN;
    private AssistantTerminal.Result result = new AssistantTerminal.Result("ok", 0, false);
    private final AtomicLong clock = new AtomicLong(1000);
    private Runnable whileRunning = () -> { };
    private int cancels;
    private Runnable whileAsked = () -> ConversationFakes.stopAll(this.engine);
    private String model = "remote/openai/gpt-oss-120b";
    private File file;
    private AssistantChatStore store;
    private final InMemorySettingStore memory =
        new InMemorySettingStore();
    private final SettingsRegistry registry =
        new SettingsRegistry(which -> memory,
            SettingDeclarations.ALL);
    private AssistantEngine engine;
    private AssistantAgent agent;
    private File home;
    private long chat;

    @Before
    public void setUp() {
        file = new File(ApplicationProvider.getApplicationContext().getCacheDir(), "job_" + System.nanoTime() + ".db");
        store = new AssistantChatStore(file);
        ChatTransport transport = (body, sink) -> {
            bodies.add(new JSONObject(body));
            Object reply = replies.remove(0);
            if (reply instanceof Runnable) {
                ((Runnable) reply).run();
                reply = "never read";
            }
            Object says = reply;
            return new ChatTransport.Call() {
                @Override public void cancel() {
                    cancels++;
                }

                @Override public void await() throws Exception {
                    if (says instanceof FeatureRequest.Event) {
                        sink.onEvent((FeatureRequest.Event) says);
                        sink.onEvent(FeatureRequest.Event.done());
                        return;
                    }
                    if (says instanceof String[] && ((String[]) says).length > 2) {
                        sink.onEvent(FeatureRequest.Event.of(delta(new JSONObject().put("content", ((String[]) says)[2]))));
                    }
                    sink.onEvent(says instanceof String ? FeatureRequest.Event.of(delta(new JSONObject().put("content", says)))
                        : call((String[]) says));
                    sink.onEvent(FeatureRequest.Event.done());
                }
            };
        };
        engine = new AssistantEngine(store, transport, () -> 8192, Runnable::run, Runnable::run, Runnable::run,
            clock::get, () -> registry, new AssistantCards(), () -> model);
        AssistantTerminal terminal = new AssistantTerminal() {
            @NonNull @Override public Result run(long id, int pane, @NonNull String command, long ms, @NonNull BooleanSupplier cancelled) {
                typed.add((pane == 0 ? "" : pane + ": ") + command);
                whileRunning.run();
                return result;
            }

            @NonNull @Override public Result build(long id, @NonNull String name, @NonNull List<String> commands, @NonNull BooleanSupplier cancelled) {
                typed.add(name + ": " + commands);
                return result;
            }

            @Override public boolean reaches(long id, int pane) {
                return typed.lastIndexOf("su") > typed.lastIndexOf("exit");
            }

            @NonNull @Override public String shellName() {
                return "fish";
            }

            @Override public boolean ownIsBash() {
                return ownIsBash;
            }

            @Override public String workspaceOf(long id, int pane) {
                return pane == 1 ? "Show" : pane == 2 && !shares.isEmpty() ? "~/site" : null;
            }

            @Override public boolean isShared(long id, int pane) {
                return pane == 2;
            }

            @Override public boolean callsUpHistory(long id, int pane) {
                return true;
            }

            @NonNull @Override public List<Shared> shared(long id) {
                return shares;
            }

            @Override public void beginChat(long id) {
                typed.add("begin");
            }

            @NonNull @Override public Result type(long id, int pane, @NonNull String keys, @NonNull BooleanSupplier cancelled) {
                typed.add(keys);
                return result;
            }

            @NonNull @Override public Result read(long id, int pane, int lines, long waitMs, @NonNull BooleanSupplier cancelled) {
                return result;
            }

            @Override public void interrupt(long id) {
                // Once, as the real one.
                if (!typed.contains("interrupt")) typed.add("interrupt");
            }

            @Override public void endChat(long id) {
                typed.add("end");
            }

            @Override public void endAllChats() {
                typed.add("end all");
            }
        };
        engine.setTerminal(terminal, approvals);
        home = new File(ApplicationProvider.getApplicationContext().getCacheDir(), "home_" + System.nanoTime());
        ToolRegistry tools = new ToolRegistry().add(new BashTool((command, directory) -> {
            throw new java.io.IOException("not in this test: " + command);
        }, null));
        AssistantTerminalTools.addTo(tools, terminal);
        agent = new AssistantAgent(tools, home, () -> ApprovalMode.ASK, () -> null,
            (folder, name) -> new AgentPrompt.Place("Launcher", "Android", "bash", "/usr", home.getPath(), folder.getPath(), "today", name),
            name -> 100_000);
        engine.setAgent(agent);
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) {
                AssistantJob job = engine.liveJob(chatId);
                boolean asks = job != null && !job.isEmpty() && job.last().state == AssistantJob.State.ASKING;
                if (asks) {
                    asked.add(true);
                    if (word == null) whileAsked.run();
                    else approvals.answer(messageId, job.steps.size(), word);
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
        return new String[]{AssistantTerminalTools.RUN, new JSONObject().put("command", command).toString()};
    }

    private AssistantMessage ask(String question, Object... answers) {
        replies.clear();
        replies.addAll(java.util.Arrays.asList(answers));
        // As if it had looked for them already.
        agent.activated(chat).addAll(AssistantTerminalTools.NAMES);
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

    /** The next request goes to the service chosen by then, which knows nothing of the old one's model. */
    @Test
    public void aServiceChosenWhileACommandWaitedIsAskedForItsOwnModel() throws Exception {
        whileRunning = () -> model = "remote/other/small";
        assertEquals("Done.", ask("fix the links", run("npm run links"), "Done.").text);
        assertEquals("remote/openai/gpt-oss-120b", bodies.get(0).getString("model"));
        assertEquals("remote/other/small", bodies.get(1).getString("model"));
    }

    /** The yes was for the service they went to first. */
    @Test
    public void aSummaryIsNotSentOnToAServiceChosenMeanwhile() throws Exception {
        Boolean[] sends = {true};
        engine.setMissed(new AssistantMissedSource(ApplicationProvider.getApplicationContext()) {
            @Override Boolean sends() { return sends[0]; }
        });
        store.appendMessage(chat, AssistantMessage.ROLE_USER, "What did I miss?", AssistantMessage.STATE_COMPLETE, 1L);
        long summary = store.appendMessage(chat, AssistantMessage.ROLE_ASSISTANT, "Sara waits for you", AssistantMessage.STATE_COMPLETE, 1L);
        store.setCard(summary, new AssistantMissed(AssistantMissed.Kind.SUMMARY, new ArrayList<>(), new ArrayList<>()).toJson());
        whileRunning = () -> sends[0] = null;
        AssistantMessage answer = ask("fix the links", run("npm run links"), "Done.");
        assertTrue(bodies.get(0).toString(), bodies.get(0).toString().contains("Sara"));
        assertEquals(1, bodies.size());
        assertEquals(AssistantMessage.STATE_STOPPED, answer.state);
        assertEquals("What ran stays on its card", 1, ran(AssistantJob.fromJson(answer.job)));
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
        // The server may have been started again with tools since.
        clock.addAndGet(AssistantEngine.REFUSAL_HOLDS_MS);
        ask("and now?", "Yes.");
        assertTrue(bodies.get(3).has("tools"));
    }

    /** Asked again from the start, the answer would not know what the commands did. */
    @Test
    public void aRefusalInTheMiddleOfTheWorkKeepsWhatWasDone() throws Exception {
        FeatureRequest.Event refused = FeatureRequest.Event.of(new JSONObject()
            .put("error", new JSONObject().put("code", TaiRemoteClient.NO_TOOLS).put("message", "no tools"))
            .put("tai", new JSONObject().put(TaiRemoteClient.REMOTE, true).put("_statusCode", 404)));
        AssistantMessage answer = ask("fix the links", run("npm run links"), refused);
        assertEquals(AssistantMessage.STATE_ERROR, answer.state);
        assertEquals(1, ran(AssistantJob.fromJson(answer.job)));
        assertEquals(2, bodies.size());
        ask("go on", "Yes.");
        assertTrue(bodies.get(2).has("tools"));
    }

    @Test
    public void aWorkspaceIsSetUpOnOneYesAndItsPanesAreReachedByNumber() throws Exception {
        String[] build = {AssistantTerminalTools.BUILD, "{\"name\":\"Show\",\"commands\":[\"btop\",\"cmatrix\"]}"};
        AssistantMessage answer = ask("make a dashboard", build,
            new String[]{AssistantTerminalTools.RUN, "{\"command\":\"touch h\",\"pane\":1}"},
            new String[]{AssistantTerminalTools.RUN, "{\"command\":\"touch h\",\"pane\":2}"}, "There you go.");
        assertEquals(java.util.Arrays.asList("Show: [btop, cmatrix]", "1: touch h"), typed);
        assertEquals(2, asked.size());
        assertTrue(lastToolResult(3).startsWith("Pane 2 is not there"));
        AssistantJob job = AssistantJob.fromJson(answer.job);
        assertEquals("btop\ncmatrix", job.steps.get(0).command);
        assertTrue(job.steps.get(0).builds());
        assertEquals("Show", job.steps.get(1).workspace);
        assertEquals(1, job.steps.get(1).pane);
        assertEquals("Each pane's command ran", 3, ran(job));
    }

    private String sent(int body) throws Exception {
        return bodies.get(body).getJSONArray("messages").toString();
    }

    @Test
    public void whatASharedTerminalShowsGoesWithTheQuestionAndIsNotKept() throws Exception {
        shares.add(new AssistantTerminal.Shared(2, "~/site", "ERR! missing script: buidl", false));
        ask("why does this fail?", "A typo.");
        assertTrue(sent(0), sent(0).contains("why does this fail?") && sent(0).contains("missing script: buidl"));
        shares.clear();
        ask("thanks", "Welcome.");
        assertFalse(sent(1), sent(1).contains("buidl"));
        shares.add(new AssistantTerminal.Shared(2, "~/site", "ERR! missing script: buidl", false));
        model = "gemma-4-e2b-it";
        ask("and now?", "I can't see it.");
        assertFalse("The page shows nothing shared with a model on the phone", sent(2).contains("buidl"));
    }

    /** The page showed it as shared when the question was asked; from then on it does not. */
    @Test
    public void aModelFoundToTakeNoToolsStillSeesWhatWasSharedForThatQuestion() throws Exception {
        shares.add(new AssistantTerminal.Shared(2, "~/site", "missing script", false));
        FeatureRequest.Event refused = FeatureRequest.Event.of(new JSONObject()
            .put("error", new JSONObject().put("code", TaiRemoteClient.NO_TOOLS).put("message", "no tools"))
            .put("tai", new JSONObject().put(TaiRemoteClient.REMOTE, true).put("_statusCode", 404)));
        assertTrue(engine.worksInTerminals());
        ask("why?", refused, "A typo.");
        assertTrue(sent(1).contains("missing script"));
        assertFalse(engine.worksInTerminals());
        ask("sure?", "Yes.");
        assertFalse(sent(2).contains("missing script"));
    }

    @Test
    public void allowingItsOwnTerminalDoesNotAllowTheUsers() throws Exception {
        shares.add(new AssistantTerminal.Shared(2, "~/site", "", false));
        word = AssistantApprovals.Answer.ALLOW_CHAT;
        String[] inTheirs = {AssistantTerminalTools.RUN, "{\"command\":\"touch c\",\"pane\":2}"};
        ask("look", run("touch a"), run("touch b"), inTheirs, inTheirs, "Done.");
        assertEquals(2, asked.size());
        // Even ctrl+c: what runs there may be theirs.
        engine.takenBack(chat, 2);
        ask("stop it", new String[]{AssistantTerminalTools.TYPE, "{\"text\":\"ctrl+c\",\"pane\":2}"}, "Done.");
        assertEquals(3, asked.size());
    }

    /** The user would say yes to one command and bash would run another. */
    @Test
    public void aWordTheUsersShellTakesFromItsHistoryIsNotTyped() throws Exception {
        shares.add(new AssistantTerminal.Shared(2, "~/site", "", false));
        ask("run it", new String[]{AssistantTerminalTools.RUN, "{\"command\":\"sudo !!\",\"pane\":2}"}, "No.");
        assertTrue(lastToolResult(1).startsWith("Nothing ran"));
        assertTrue(asked.isEmpty() && typed.isEmpty());
        for (String safe : new String[]{"[ a != b ]", "! true", "echo hi!", "awk '!seen[$0]++' keys.md"})
            assertFalse(safe, AssistantTerminalTools.mayCallUpHistory(safe));
        for (String not : new String[]{"^build^clean", "echo !rm", "echo \"it's !rm 'x'\"", "echo '\\'!rm", "echo 'a'!rm"})
            assertTrue(not, AssistantTerminalTools.mayCallUpHistory(not));
    }

    @Test
    public void sharedScreensLeaveRoomForTheQuestion() {
        String line = "drwx 漢字 0123456789\n";
        String full = new String(new char[600]).replace("\0", line);
        List<AssistantTerminal.Shared> two = java.util.Arrays.asList(
            new AssistantTerminal.Shared(2, "a", full, false), new AssistantTerminal.Shared(3, "b", full + "last", true));
        String shown = AssistantTerminalTools.shown(two, 4096);
        assertTrue(shown.endsWith("last\n]"));
        assertTrue("" + ContextFitter.estimateTokens(shown), ContextFitter.estimateTokens(shown) < 4096 * 6 / 10);
        assertNull(AssistantTerminalTools.shown(new ArrayList<>(), 4096));
    }

    /** The card shows a line for each pane: a command of two would read as another one. */
    @Test
    public void aWorkspaceWithAPaneTheCardCannotShowIsNotSetUp() throws Exception {
        for (String commands : new String[]{"[\"btop\\nrm -r x\"]", "[\"\"]", "[]", "[\"a\",\"a\",\"a\",\"a\",\"a\",\"a\",\"a\"]", "[\"ls \\u202e\"]"}) {
            ask("make a dashboard", new String[]{AssistantTerminalTools.BUILD, "{\"name\":\"Show\",\"commands\":" + commands + "}"}, "No.");
            assertTrue(commands, lastToolResult(bodies.size() - 1).startsWith("Nothing was opened"));
        }
        assertTrue(typed.isEmpty() && asked.isEmpty());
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
        ask("a", run("touch a"), run("touch b"), "done");
        assertEquals(2, asked.size());
        word = AssistantApprovals.Answer.ALLOW_CHAT;
        ask("b", run("touch a"), run("touch b"), "done");
        ask("c", run("touch a"), "done");
        assertEquals(3, asked.size());
        chat = store.createChat(2);
        ask("d", run("touch a"), "done");
        assertEquals(4, asked.size());
    }

    @Test
    public void aRefusedCommandNeverRuns() throws Exception {
        word = AssistantApprovals.Answer.REFUSE;
        AssistantMessage answer = ask("clean up", run("rm -r notes"), "I did not remove anything.");
        assertTrue(typed.isEmpty());
        assertTrue(lastToolResult(1).startsWith("The user did not allow this."));
        assertEquals(0, ran(AssistantJob.fromJson(answer.job)));
    }

    @Test
    public void stopWhileItAsksRunsNothingAndSendsNothingMore() throws Exception {
        word = null;
        AssistantMessage answer = ask("clean up", run("rm -r notes"), "never sent");
        assertFalse(typed.contains("rm -r notes"));
        assertEquals(1, bodies.size());
        assertEquals(AssistantMessage.STATE_STOPPED, answer.state);
    }

    @Test
    public void stopWhileACommandRunsInterruptsIt() throws Exception {
        result = new AssistantTerminal.Result("serving", null, true);
        whileRunning = () -> ConversationFakes.stopAll(engine);
        AssistantMessage answer = ask("serve it", run("npm start"), "never sent");
        assertEquals(java.util.Arrays.asList("npm start", "interrupt"), typed);
        assertEquals(1, bodies.size());
        assertEquals(AssistantJob.State.STOPPED, AssistantJob.fromJson(answer.job).last().state);
    }

    /** Most of a long command's life is spent here: handed back as running, with the model reading or thinking. */
    @Test
    public void stopWhileTheModelThinksEndsWhatItLeftRunning() throws Exception {
        result = new AssistantTerminal.Result("compiling", null, true);
        ask("build it", run("make"), (Runnable) () -> ConversationFakes.stopAll(engine));
        assertEquals(java.util.Arrays.asList("make", "interrupt"), typed);
        assertEquals("The request that was just going out ends too", 1, cancels);
    }

    @Test
    public void stopLeavesWhatAnEarlierAnswerStarted() throws Exception {
        approvalsForAll();
        typed.clear();
        result = new AssistantTerminal.Result("serving", null, true);
        ask("serve it", run("npm start"), "It serves.");
        ask("thanks", (Runnable) () -> ConversationFakes.stopAll(engine));
        assertFalse(typed.contains("interrupt"));
    }

    /** Phone control's switch holds in a terminal too, where the way to the phone's screen was opened a line before. */
    @Test
    public void theScreenIsNotUsedByHandWhilePhoneControlIsOff() throws Exception {
        approvalsForAll();
        typed.clear();
        ask("tap it", run("su"), run("input tap 1 2"), run("exit"), run("input tap 1 2"), "Done.");
        assertTrue(lastToolResult(bodies.size() - 3).contains("Phone control"));
        assertEquals(java.util.Arrays.asList("su", "exit", "input tap 1 2"), typed);
    }

    @Test
    public void whatTheCardCannotShowIsNeverTyped() throws Exception {
        approvalsForAll();
        typed.clear();
        ask("tidy up", run("echo \u202Egpj.exe"), new String[]{AssistantTerminalTools.TYPE, new JSONObject().put("text", "\u0012rm").toString()},
            new String[]{AssistantTerminalTools.TYPE, new JSONObject().put("text", "rm n\t").toString()}, run("echo a\tb \uD83D\uDC69\u200D\uD83D\uDCBB\npwd"), "Done.");
        assertTrue(lastToolResult(bodies.size() - 4).contains("U+202E"));
        assertTrue(lastToolResult(bodies.size() - 3).contains("U+0012"));
        assertTrue(lastToolResult(bodies.size() - 2).contains("a tab"));
        assertEquals(java.util.Collections.singletonList("echo a\tb \uD83D\uDC69\u200D\uD83D\uDCBB\npwd"), typed);
    }

    /** The commands that ran, so not the ones refused or still asked about. */
    private static int ran(AssistantJob job) {
        int n = 0;
        for (AssistantJob.Step step : job.steps) {
            if (step.state != AssistantJob.State.REFUSED && step.state != AssistantJob.State.ASKING) n += step.builds() ? step.command.split("\n").length : 1;
        }
        return n;
    }

    @Test
    public void aLineTheShellNeverRanIsNotCountedAsRun() throws Exception {
        approvalsForAll();
        result = AssistantTerminal.Result.problem("The command line was not finished.");
        AssistantJob job = AssistantJob.fromJson(ask("say it", run("echo 'open"), "It was open.").job);
        assertEquals(0, ran(job));
        assertEquals("", job.last().output);
        assertTrue(lastToolResult(bodies.size() - 1).contains("not finished"));
    }

    @Test
    public void aWordIsForTheCommandItWasReadOn() {
        approvals.open(9, 1);
        assertFalse(approvals.answer(9, 2, AssistantApprovals.Answer.RUN));
        assertTrue(approvals.answer(9, 1, AssistantApprovals.Answer.RUN));
        assertFalse(approvals.answer(9, 1, AssistantApprovals.Answer.RUN));
    }

    @Test
    public void allChatsDeletedWhileACommandWaitsLeavesTheAssistantFree() throws Exception {
        word = null;
        whileAsked = () -> engine.deleteAllChats(false);
        replies.addAll(java.util.Arrays.asList(run("rm -r notes"), "never sent"));
        agent.activated(chat).addAll(AssistantTerminalTools.NAMES);
        assertTrue(engine.send(chat, "clean up"));
        assertFalse(ConversationFakes.answers(engine));
        assertEquals("at once, and what is there of each after its rows", java.util.Arrays.asList("end all", "end"), typed);
        assertTrue(store.listChats(null).isEmpty());
        // What the stopped command came to is kept nowhere.
        assertTrue(store.agentSteps(chat).isEmpty());
    }

    /** Stop waits for nobody, and a command takes its time to die: until then it writes. */
    @Test
    public void whatADeletedChatsCommandWritesAsItDiesIsRemovedToo() throws Exception {
        engine.setStorage(new AssistantStorage(store, home, null, null, id -> engine.generatingChats().contains(id)), plan -> { });
        File made = new File(home, ".assistant/chats/" + chat);
        whileRunning = () -> {
            engine.deleteChat(chat, true);
            try {
                Thread.sleep(500);
                assertTrue(made.isDirectory() || made.mkdirs());
                java.nio.file.Files.write(new File(made, "a.o").toPath(), new byte[9]);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        };
        replies.addAll(java.util.Arrays.asList(run("mkdir a"), "never sent"));
        agent.activated(chat).addAll(AssistantTerminalTools.NAMES);
        assertTrue(engine.send(chat, "build it"));
        assertTrue(typed.toString(), typed.contains("mkdir a"));
        for (int i = 0; i < 50 && new File(made, "a.o").exists(); i++) Thread.sleep(100);
        assertFalse(new File(made, "a.o").exists());
    }

    @Test
    public void theNextQuestionKnowsWhatRanBefore() throws Exception {
        ask("make it", run("mkdir site"), "Made.");
        ask("and now?", "Nothing left.");
        assertTrue(sent(2), sent(2).contains("mkdir site") && sent(2).contains("(exit code 0)"));
        String offered = bodies.get(2).getJSONArray("tools").toString();
        assertTrue("in the shell the user has", offered.contains("Its shell is fish"));
    }

    @Test
    public void withABashOfItsOwnOnlyAPaneNeedsTheUsersSyntax() throws Exception {
        ownIsBash = true;
        ask("make it", run("mkdir site"), "Made.");
        String offered = bodies.get(1).getJSONArray("tools").toString();
        assertTrue(offered, offered.contains("The shell of a pane is fish"));
    }

    @Test
    public void anOnDeviceModelIsOfferedNoTerminal() {
        model = "gemma-4-e2b-it";
        ask("list my files", "I can't do that here.");
        assertFalse(bodies.get(0).toString().contains(AssistantTerminalTools.RUN));
    }

    @Test
    public void ctrlCNeedsNoWord() throws Exception {
        ask("stop it", new String[]{AssistantTerminalTools.TYPE, "{\"text\":\"ctrl+c\"}"}, "Stopped.");
        assertTrue(asked.isEmpty());
        assertEquals(java.util.Collections.singletonList("\u0003"), typed);
        assertTrue(engine.generatingChats().isEmpty());
    }

    /** The card is all the user has to go by, for a program as for the terminal. */
    @Test
    public void aProgramWithACharacterTheCardCannotShowIsNotAskedAbout() throws Exception {
        ask("tidy up", new String[]{"bash", new JSONObject().put("command", "rm ~/a\u202Egpj.exe").toString()}, "Done.");
        assertTrue(lastToolResult(1), lastToolResult(1).contains("U+202E"));
        assertTrue(asked.isEmpty());
    }

    /** What the answer did so far is too much for a model on the phone, and the service was just left. */
    @Test
    public void aLocalModelChosenWhileACommandWaitedEndsTheAnswer() throws Exception {
        whileRunning = () -> model = "gemma-4-e2b-it";
        AssistantMessage answer = ask("fix the links", run("npm run links"), "Done.");
        assertEquals(AssistantMessage.STATE_STOPPED, answer.state);
        assertEquals(1, bodies.size());
    }

    private void approvalsForAll() {
        word = AssistantApprovals.Answer.ALLOW_CHAT;
    }
}
