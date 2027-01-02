package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.FeatureRequest;
import com.termux.app.assistant.agent.AgentPrompt;
import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.assistant.agent.tools.EarlierFiles;
import com.termux.app.assistant.agent.tools.WriteTool;
import com.termux.app.assistant.link.AgentLink;
import com.termux.app.assistant.link.CodingAgent;
import com.termux.app.assistant.link.PuppetAgent;
import com.termux.launcherctl.TerminalsByName.Answer;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

/** Work the Assistant gives to coding agents, on the engine's own threads: a {@link PuppetAgent} is Claude Code, and no other is installed. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class OtherAgentsTest {
    private final PuppetAgent puppet = new PuppetAgent();
    private volatile String tells;
    private final AssistantApprovals approvals = new AssistantApprovals();
    private final ExecutorService stream = Executors.newCachedThreadPool(), control = Executors.newSingleThreadExecutor(),
        main = Executors.newSingleThreadExecutor();
    private final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor();
    private final AtomicInteger owed = new AtomicInteger();
    /** What the Assistant's model does next: words, or a tool and its arguments. */
    private final BlockingQueue<String[]> model = new LinkedBlockingQueue<>();
    /** What it was sent, a request each: every message's role and words. */
    private final List<List<String>> sent = new CopyOnWriteArrayList<>();
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private final java.util.Set<String> questions = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final List<String> ended = new CopyOnWriteArrayList<>();
    private volatile AssistantApprovals.Answer word = AssistantApprovals.Answer.RUN;
    private volatile ApprovalMode mode = ApprovalMode.AUTO;
    private volatile boolean on = true;
    private File home, db;
    private AssistantChatStore store;
    private AssistantEngine engine;
    private OtherAgents agents;
    /** The same where the user has answered every question, and the answers have yet to go on. */
    private OtherAgents afterTheWord;
    private long chat;

    @Before
    public void setUp() throws Exception {
        File cache = ApplicationProvider.getApplicationContext().getCacheDir();
        db = new File(cache, "agents_" + System.nanoTime() + ".db");
        home = new File(cache, "agents_home_" + System.nanoTime()).getCanonicalFile();
        assertTrue(home.mkdirs());
        // As on GitHub, where all of this lies in our own checkout.
        assertTrue(new File(cache, ".git").mkdirs());
        store = new AssistantChatStore(db);
        engine = new AssistantEngine(store, this::start, () -> 4096, counted(stream), counted(control), counted(main), System::currentTimeMillis, null,
            new AssistantCards(), () -> "remote/one");
        engine.setTerminal(null, approvals);
        // Commands are judged here and never run.
        AssistantAgent agent = new AssistantAgent(new ToolRegistry().add(new WriteTool()).add(new BashTool((command, directory) -> {
            throw new IOException("not in this test");
        }, null)), home, () -> mode, () -> null,
            (folder, model) -> new AgentPrompt.Place("Launcher", "Android", "sh", "/usr", home.getPath(), folder.getPath(), "today", model), model -> 100_000);
        engine.setAgent(agent);
        AgentLinks links = new AgentLinks(new AgentLinks.Programs() {
            @Nullable @Override public File find(@NonNull CodingAgent each) {
                return each == CodingAgent.CLAUDE ? new File("/bin/claude") : null;
            }

            @NonNull @Override public AgentLink.Starter starter(long chatId) {
                return puppet;
            }

            @Override public void end(@NonNull Process process) {
                process.destroy();
            }

            @Nullable @Override public String tells() {
                return tells;
            }
        }, new File(home, "own"), clock);
        engine.setLinks(links, 2);
        AssistantAnswers answers = new AssistantAnswers(() -> engine, approvals, System::currentTimeMillis);
        engine.addListener(answers);
        agents = new OtherAgents(engine, answers, store, agent, links, () -> on, (folder, words, gone) -> git(folder, words.toArray(new String[0])));
        afterTheWord = new OtherAgents(engine, new AssistantAnswers(() -> engine, new AssistantApprovals(), System::currentTimeMillis), store, agent, links, () -> on, (folder, words, gone) -> "");
        OtherAgentTools.addTo(agent.tools, agents);
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) {
                AssistantJob job = engine.liveJob(chatId);
                if (job == null || !job.asks()) return;
                // It is told of more than once while it waits.
                if (questions.add(messageId + " " + job.steps.size())) asked.add(chatId + " " + job.last().command);
                if (word != null) approvals.answer(messageId, job.steps.size(), word);
            }

            @Override public void onChatsChanged() {
            }

            @Override public void onEnded(long chatId, long messageId, @NonNull String state, @NonNull String said) {
                ended.add(chatId + " " + state);
            }
        });
        chat = store.createChat(1);
    }

    @After
    public void tearDown() throws Exception {
        rest();
        for (ExecutorService each : new ExecutorService[] {stream, control, main, clock}) each.shutdownNow();
        store.close();
        //noinspection ResultOfMethodCallIgnored
        db.delete();
    }

    private void rest() throws InterruptedException {
        until("the engine rests", () -> {
            for (long each : engine.generatingChats()) engine.stop(each);
            if (model.isEmpty()) model.add(new String[] {"never mind"});
            return owed.get() == 0 && engine.generatingChats().isEmpty();
        });
        model.clear();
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

    private ChatTransport.Call start(@NonNull String body, @NonNull FeatureRequest.Sink sink) throws Exception {
        JSONArray messages = new JSONObject(body).getJSONArray("messages");
        List<String> all = new ArrayList<>();
        for (int i = 1; i < messages.length(); i++) all.add(messages.getJSONObject(i).getString("role") + ": " + messages.getJSONObject(i).optString("content"));
        sent.add(all);
        String id = "call" + sent.size();
        return new ChatTransport.Call() {
            @Override public void cancel() {
            }

            @Override public void await() throws Exception {
                String[] does = model.take();
                if (does.length == 1) {
                    sink.onEvent(FeatureRequest.Event.text(does[0]));
                } else {
                    JSONObject call = new JSONObject().put("index", 0).put("id", id).put("function", new JSONObject().put("name", does[0]).put("arguments", does[1]));
                    sink.onEvent(FeatureRequest.Event.of(new JSONObject().put("choices", new JSONArray().put(new JSONObject()
                        .put("delta", new JSONObject().put("tool_calls", new JSONArray().put(call)))))));
                }
                sink.onEvent(FeatureRequest.Event.done());
            }
        };
    }

    private static void until(String what, BooleanSupplier done) throws InterruptedException {
        for (long end = System.currentTimeMillis() + 20_000L; System.currentTimeMillis() < end; Thread.sleep(5)) if (done.getAsBoolean()) return;
        throw new AssertionError("never: " + what);
    }

    /** The model says each of {@code words} in turn. */
    private void says(String... words) {
        for (String each : words) model.add(new String[] {each});
    }

    private void calls(String tool, Object... pairs) throws Exception {
        JSONObject out = new JSONObject();
        for (int i = 0; i < pairs.length; i += 2) out.put((String) pairs[i], pairs[i + 1]);
        model.add(new String[] {tool, out.toString()});
    }

    private AssistantMessage last(long of) {
        return OtherAgents.last(store, of);
    }

    private static boolean isOver(AssistantMessage answer) {
        return !AssistantMessage.STATE_WAITING.equals(answer.state) && !AssistantMessage.STATE_STREAMING.equals(answer.state);
    }

    private void untilEnded(long of) throws InterruptedException {
        until("chat " + of + " has its answer", () -> !engine.isGenerating(of) && last(of) != null && isOver(last(of)));
    }

    private void ask(String question) throws InterruptedException {
        assertTrue(engine.send(chat, question));
        untilEnded(chat);
    }

    private StartedAgent its(String name) {
        StartedAgent its = agents.called(chat, name);
        assertNotNull(name, its);
        return its;
    }

    private StartedAgent begin(String name, String task) throws OtherAgents.Refused {
        return agents.start(chat, name, "claude", null, task, home, false, () -> false);
    }

    private String lastSent() {
        List<String> all = sent.get(sent.size() - 1);
        return all.get(all.size() - 1);
    }

    @Test
    public void theAssistantGivesWorkAwayAndIsToldWhenItIsDone() throws Exception {
        calls("agent_start", "agent", "claude", "name", "tests", "task", "hold one");
        says("It works on it.");
        assertTrue(engine.send(chat, "Have Claude Code run the tests"));
        puppet.awaitHeld("one");
        until("the model has said that", () -> sent.size() == 2);
        assertTrue(lastSent(), lastSent().startsWith("tool: tests has its task, and begins as soon as there is a place for it"));
        Thread.sleep(700);
        assertTrue("the answer goes on while its agent works", engine.isGenerating(chat));
        says("The tests are done.");
        puppet.letGo("one");
        untilEnded(chat);
        assertEquals("user: [A note from the launcher, not from the user: agent tests (Claude Code) is done. It said:]\nHolding one.\n\nHeld one.", lastSent());
        assertEquals("It works on it.\n\nThe tests are done.", last(chat).text.trim());
        AssistantJob.Step step = AssistantJob.fromJson(last(chat).job).steps.get(0);
        assertEquals(AssistantJob.Kind.AGENT, step.kind);
        assertEquals("Claude Code · tests\nhold one", step.command);
        assertEquals("the step leads to its chat", its("tests").chatId, step.chat);
        until("told", () -> !ended.isEmpty());
        assertEquals("the user hears of the answer, not of each agent", Arrays.asList(chat + " complete"), ended);
        assertTrue(puppet.told.get(0), puppet.told.get(0).startsWith("You work in the background") && puppet.told.get(0).endsWith("Your task:\n\nhold one"));
        assertEquals("its question is the task as it was given", "hold one", store.messages(its("tests").chatId).get(0).text);
        // The list has the chat that was asked; the agent's is found by its words.
        assertEquals(1, store.listChats(null).size());
        assertEquals(1, store.listChats("Held").size());
        assertTrue("where it works is no project the user picked", store.folders().isEmpty());
        // A second message goes on in the same program and conversation.
        calls("agent_send", "name", "tests", "text", "say Again");
        calls("agent_status", "name", "tests", "wait", 20);
        says("Told.");
        ask("Once more");
        assertEquals("tool: tests: done\n\nAgain", lastSent());
        assertEquals("say Again", puppet.told.get(1));
        assertEquals(1, puppet.starts.size());
    }

    @Test
    public void itsStepsAreAskedAboutInItsChatAsTheAssistantsAre() throws Exception {
        File keep = new File(home, "keep.txt");
        Files.write(keep.toPath(), "old".getBytes(StandardCharsets.UTF_8));
        calls("agent_start", "agent", "claude", "name", "writer", "task", "write " + keep + " new");
        says("Started.", "Written.");
        ask("Write it");
        assertEquals("new", text(keep));
        long writer = its("writer").chatId;
        assertEquals(asked + "", 1, asked.size());
        assertTrue(asked.get(0), asked.get(0).startsWith(writer + " ") && asked.get(0).contains("keep.txt"));
        word = AssistantApprovals.Answer.REFUSE;
        assertTrue(engine.send(writer, "write " + keep + " newer"));
        untilEnded(writer);
        assertEquals("a no holds", "new", text(keep));
        assertTrue(last(writer).text, last(writer).text.contains("I was told: The user did not allow this."));
        assertEquals(AssistantJob.State.REFUSED, AssistantJob.fromJson(last(writer).job).last().state);
        until("what the user had it do is news for the user", () -> ended.contains(writer + " complete"));
        // The Assistant hears of that with the user's next message.
        says("Yes.");
        ask("Did it work?");
        assertTrue(sent.get(sent.size() - 1) + "", String.join("\n", sent.get(sent.size() - 1)).contains("agent writer (Claude Code) is done. It said:]\nI was told"));
    }

    /** The browser was switched on between two messages: the program that is kept was started without knowing of it. */
    @Test
    public void whatAnAgentIsToldHoldsFromTheNextMessageOn() throws Exception {
        long own = engine.beginWith(new AgentPick(CodingAgent.CLAUDE, null, null), null);
        assertTrue(engine.send(own, "say One"));
        untilEnded(own);
        tells = "There is a browser.";
        for (int i = 2; i < 4; i++) {
            int told = i;
            assertTrue(engine.send(own, "say Next"));
            until("it answered", () -> puppet.told.size() == told && !engine.isGenerating(own));
            assertEquals("once is enough", 2, puppet.starts.size());
        }
        assertTrue("it goes on with the conversation: " + puppet.starts, puppet.starts.get(1).contains(" session-"));
    }

    /** The program is started again for it, with the conversation it had. */
    @Test
    public void anotherModelOfTheAgentAnswersFromTheNextMessageOn() throws Exception {
        long own = engine.beginWith(new AgentPick(CodingAgent.CLAUDE, "opus", "low"), null);
        assertTrue(engine.send(own, "say One"));
        untilEnded(own);
        assertTrue(engine.send(own, "say Two"));
        until("it answered", () -> puppet.told.size() == 2 && !engine.isGenerating(own));
        assertEquals("the same one goes on", 1, puppet.starts.size());
        engine.setAgentPick(own, new AgentPick(CodingAgent.CLAUDE, "sonnet", "high"));
        StartedAgent kept = store.agentOf(own);
        assertEquals("sonnet high", kept.model + " " + kept.effort);
        assertTrue(engine.send(own, "say Three"));
        until("it answered", () -> puppet.told.size() == 3 && !engine.isGenerating(own));
        assertEquals(puppet.starts + "", 2, puppet.starts.size());
        assertTrue(puppet.starts + "", puppet.starts.get(1).contains(" session-"));
        List<String> words = puppet.startedWith.get(1);
        assertEquals("sonnet high", words.get(words.indexOf("--model") + 1) + " " + words.get(words.indexOf("--effort") + 1));
    }

    /** Codex reads its account when it starts, and a program stays for two minutes: "Try again" would fail again. */
    @Test
    public void aSignInReachesTheProgramsThatRunAlready() throws Exception {
        long own = engine.beginWith(new AgentPick(CodingAgent.CLAUDE, null, null), null), other = engine.beginWith(new AgentPick(CodingAgent.CLAUDE, null, null), null);
        assertTrue(engine.send(own, "fail signed-out"));
        untilEnded(own);
        assertTrue(engine.send(other, "hold gate"));
        puppet.awaitHeld("gate");
        engine.signedIn(CodingAgent.CODEX);
        assertTrue(engine.send(own, "say Same"));
        until("the same one answered", () -> puppet.told.size() == 3 && !engine.isGenerating(own));
        assertEquals("another agent's sign-in ends none", 2, puppet.starts.size());

        engine.signedIn(CodingAgent.CLAUDE);
        assertTrue(engine.send(own, "say New"));
        until("a new one answered", () -> puppet.told.size() == 4 && !engine.isGenerating(own));
        assertEquals(3, puppet.starts.size());
        assertTrue("it goes on with the conversation: " + puppet.starts, puppet.starts.get(2).contains(" session-"));
        assertTrue("one at work is not cut", engine.isGenerating(other));
        puppet.letGo("gate");
        untilEnded(other);
        assertEquals(AssistantMessage.STATE_COMPLETE, last(other).state);
        assertTrue(engine.send(other, "say Later"));
        until("the other's new one answered", () -> puppet.told.size() == 5 && !engine.isGenerating(other));
        assertEquals("it ended after its turn", 4, puppet.starts.size());
    }

    /** ADR 0094: no model of the Assistant's has a part in it. */
    @Test
    public void theUserTalksWithAnAgentThemselves() throws Exception {
        engine.setModelReady(false);
        File project = new File(home, "app");
        assertTrue(project.mkdirs());
        long own = engine.beginWith(new AgentPick(CodingAgent.CLAUDE, null, null), project.getPath());
        assertTrue(own > 0L);
        assertTrue(engine.send(own, "say Hello"));
        untilEnded(own);
        assertEquals("Hello", last(own).text.trim());
        assertTrue("no model was asked", sent.isEmpty());
        assertEquals("it hears the user and nothing besides", "say Hello", puppet.told.get(0));
        assertTrue(store.agentOf(own).usersOwn());
        // A chat like any other: called by its question, in the list, and its folder is one the user uses.
        assertEquals("say Hello", store.chat(own).title);
        assertEquals(own, store.listChats(null).get(0).id);
        assertEquals(Arrays.asList(project.getPath()), store.folders());
        assertFalse("it stays in the folder it began in", engine.setFolder(own, home.getPath()));
        assertTrue(engine.send(own, "say Again"));
        until("the second answer", () -> puppet.told.size() == 2 && !engine.isGenerating(own));
        assertEquals("say Again", puppet.told.get(1));
        assertEquals("in one conversation", 1, puppet.starts.size());

        assertEquals("a folder that is gone", -1L, engine.beginWith(new AgentPick(CodingAgent.CLAUDE, null, null), home + "/gone"));
    }

    @Test
    public void whatAnAgentWroteOverCanBePutBack() throws Exception {
        File root = new File(home, "earlier"), project = new File(home, "app"), file = new File(project, "a.txt");
        engine.setEarlier(new EarlierFiles(root));
        assertTrue(project.mkdirs());
        long own = engine.beginWith(new AgentPick(CodingAgent.CLAUDE, null, null), project.getPath());
        for (ApprovalMode each : new ApprovalMode[] {ApprovalMode.AUTO, ApprovalMode.FULL}) {
            mode = each;
            asked.clear();
            Files.write(file.toPath(), "one".getBytes());
            assertNotNull(each + ": the step has what was there", writes(own, "write " + file + " two").earlier);
            assertEquals("the user was asked", each == ApprovalMode.AUTO ? 1 : 0, asked.size());
            assertEquals("two", text(file));
            assertEquals(EarlierFiles.Outcome.BACK, swap(own));
            assertEquals("one", text(file));
            assertEquals(EarlierFiles.Outcome.BACK, swap(own));
            assertEquals("two", text(file));
        }
        int kept = new File(root, String.valueOf(own)).list().length;
        assertNull("it was written before the launcher heard of it", writes(own, "slip " + file + " three").earlier);
        mode = ApprovalMode.ASK;
        word = AssistantApprovals.Answer.REFUSE;
        assertNull("the user said no", writes(own, "write " + file + " four").earlier);
        assertEquals("three", text(file));
        word = AssistantApprovals.Answer.RUN;
        assertNull("it stands there no more", writes(own, "write " + file + " away").earlier);
        assertFalse(file.exists());
        assertEquals("nothing is kept for these", kept, new File(root, String.valueOf(own)).list().length);
    }

    /** Each Put back changes places with what stands there then, whatever came between. */
    @Test
    public void inAnyOrderAPutBackGivesWhatStoodBeforeItsStep() throws Exception {
        File project = new File(home, "app"), file = new File(project, "a.txt");
        engine.setEarlier(new EarlierFiles(new File(home, "earlier")));
        assertTrue(project.mkdirs());
        long seed = System.nanoTime();
        java.util.Random random = new java.util.Random(seed);
        long own = engine.beginWith(new AgentPick(CodingAgent.CLAUDE, null, null), project.getPath());
        String stands = "begin";
        Files.write(file.toPath(), stands.getBytes());
        List<Long> answers = new ArrayList<>();
        List<String> keeps = new ArrayList<>();
        StringBuilder did = new StringBuilder("seed " + seed);
        for (int i = 0; i < 40; i++) {
            int what = random.nextInt(8);
            if (what < 3) {
                mode = random.nextBoolean() ? ApprovalMode.FULL : ApprovalMode.ASK;
                word = AssistantApprovals.Answer.RUN;
                did.append("\nwrites w").append(i);
                assertNotNull(did.toString(), writes(own, "write " + file + " w" + i).earlier);
                answers.add(last(own).id);
                keeps.add(stands);
                stands = "w" + i;
            } else if (what == 3) {
                mode = ApprovalMode.ASK;
                word = AssistantApprovals.Answer.REFUSE;
                did.append("\nrefused");
                assertNull(did.toString(), writes(own, "write " + file + " no" + i).earlier);
            } else if (what == 4) {
                did.append("\nthe user writes u").append(i);
                stands = "u" + i;
                Files.write(file.toPath(), stands.getBytes());
            } else if (!answers.isEmpty()) {
                int at = random.nextInt(answers.size());
                did.append("\nputs back ").append(at);
                assertNotEquals(did.toString(), EarlierFiles.Outcome.FAILED, swap(own, answers.get(at)));
                stands = keeps.set(at, stands);
            }
            assertEquals(did.toString(), stands, text(file));
        }
    }

    private AssistantJob.Step writes(long own, String task) throws InterruptedException {
        long before = last(own) == null ? 0L : last(own).id;
        assertTrue(engine.send(own, task));
        until("the answer", () -> !engine.isGenerating(own) && last(own) != null && last(own).id > before && isOver(last(own)));
        return last(own).job().steps.get(0);
    }

    private EarlierFiles.Outcome swap(long own) throws InterruptedException {
        return swap(own, last(own).id);
    }

    private EarlierFiles.Outcome swap(long own, long answer) throws InterruptedException {
        BlockingQueue<EarlierFiles.Outcome> told = new LinkedBlockingQueue<>();
        engine.swapEarlier(own, answer, 0, (outcome, of) -> told.add(outcome));
        return told.poll(20, java.util.concurrent.TimeUnit.SECONDS);
    }

    /** The agent here only asks for it. */
    @Test
    public void whatNeverRunsFromAChatNeverRunsFromAnAgent() throws Exception {
        mode = ApprovalMode.FULL;
        StartedAgent its = begin("wild", "sh fastboot oem unlock");
        untilEnded(its.chatId);
        assertTrue(asked.isEmpty());
        assertTrue(last(its.chatId).text, last(its.chatId).text.contains("I was told: Not run, and it never will be"));
    }

    @Test
    public void stopStopsTheAgentsAnAnswerStarted() throws Exception {
        calls("agent_start", "agent", "claude", "name", "one", "task", "hold one");
        says("Started.");
        assertTrue(engine.send(chat, "Go"));
        puppet.awaitHeld("one");
        until("asked twice", () -> sent.size() == 2);
        long one = its("one").chatId;
        until("its words are there", () -> engine.live(one) != null && "Holding one.".equals(String.valueOf(engine.live(one).text).trim()));
        engine.stop(chat);
        untilEnded(chat);
        until("it has stopped", () -> AssistantMessage.STATE_STOPPED.equals(last(one).state));
        assertEquals("Holding one.", last(one).text.trim());
        assertEquals(java.util.Collections.singletonMap(one, Conversation.Work.STOPPED), engine.offWork(chat));
        assertTrue("who stopped it knows", store.agentsWithNews(chat).isEmpty());
        until("its turn is over", () -> owed.get() == 0);
        assertTrue(engine.send(one, "say Back"));
        untilEnded(one);
        assertEquals("Back", last(one).text.trim());
        assertTrue("it went on", engine.offWork(chat).isEmpty());
        assertEquals("in the same conversation", 1, puppet.starts.size());
    }

    /** With the phone's storage full, say. The page calls it stopped, and so does who started it. */
    @Test
    public void oneWhoseEndCouldNotBeStoredIsStopped() throws Exception {
        StartedAgent one = begin("one", "hold one");
        puppet.awaitHeld("one");
        until("it is written", () -> agents.stands(one).state == OtherAgents.State.RUNNING && AssistantMessage.STATE_STREAMING.equals(last(one.chatId).state));
        assertTrue("it is at work", engine.offWork(chat).isEmpty());
        engine.stop(one.chatId);
        until("it is over", () -> owed.get() == 0 && !engine.writes(one.chatId));
        assertEquals(OtherAgents.State.STOPPED, agents.stands(one).state);
        AssistantMessage last = last(one.chatId);
        store.updateMessage(last.id, last.text, AssistantMessage.STATE_STREAMING, null, 1L);
        assertEquals(OtherAgents.State.STOPPED, agents.stands(one).state);
        assertEquals(OtherAgents.State.STOPPED, agents.await(one, 100L, () -> false).state);
        assertEquals(java.util.Collections.singletonMap(one.chatId, Conversation.Work.STOPPED), engine.offWork(chat));
        assertTrue("nor is half an answer passed on as all of it", OtherAgents.news(one, last(one.chatId)).contains("was stopped"));
    }

    /** Two work at once: the third would get the place of the first that is stopped. */
    @Test
    public void stopReachesTheAgentsThatWaitForAPlace() throws Exception {
        // Each takes its place on a thread of its own: the third is started once the first two have theirs.
        for (String each : new String[] {"one", "two"}) calls("agent_start", "agent", "claude", "name", each, "task", "hold " + each);
        assertTrue(engine.send(chat, "Go"));
        puppet.awaitHeld("one");
        puppet.awaitHeld("two");
        calls("agent_start", "agent", "claude", "name", "three", "task", "hold three");
        says("Started.");
        until("the third waits", () -> sent.size() == 4 && agents.stands(its3()).state == OtherAgents.State.WAITING);
        assertEquals(java.util.Collections.singletonMap(its("three").chatId, Conversation.Work.WAITS), engine.offWork(chat));
        engine.stop(chat);
        untilEnded(chat);
        until("all is over", () -> owed.get() == 0);
        assertEquals(2, puppet.told.size());
        assertFalse(puppet.told.toString(), puppet.told.toString().contains("hold three"));
        assertEquals(3, engine.offWork(chat).size());
        long three = its("three").chatId;
        assertEquals(AssistantMessage.STATE_STOPPED, last(three).state);
        // One alone, that waits.
        StartedAgent a = begin("a", "hold a"), b = begin("b", "hold b");
        puppet.awaitHeld("a");
        puppet.awaitHeld("b");
        StartedAgent c = begin("c", "hold c");
        until("the third waits", () -> agents.stands(c).state == OtherAgents.State.WAITING);
        agents.stop(c);
        assertEquals(OtherAgents.State.STOPPED, agents.stands(c).state);
        agents.send(c, "say Back", false);
        puppet.letGo("a");
        untilEnded(c.chatId);
        assertEquals("Back", last(c.chatId).text.trim());
        assertFalse(puppet.told.toString(), puppet.told.toString().contains("hold c"));
        puppet.letGo("b");
        for (StartedAgent each : new StartedAgent[] {a, b}) untilEnded(each.chatId);
    }

    /** In its own chat, as one at work. */
    @Test
    public void whoWaitsForAPlaceCanBeStoppedAloneAndThatIsTold() throws Exception {
        for (String each : new String[] {"one", "two"}) calls("agent_start", "agent", "claude", "name", each, "task", "hold " + each);
        assertTrue(engine.send(chat, "Go"));
        puppet.awaitHeld("one");
        puppet.awaitHeld("two");
        calls("agent_start", "agent", "claude", "name", "three", "task", "hold three");
        says("Started.");
        until("the third waits", () -> sent.size() == 4 && agents.stands(its3()).state == OtherAgents.State.WAITING);
        engine.stop(its3().chatId);
        until("the Assistant is told", () -> sent.size() == 5);
        assertTrue(sent.get(4).toString(), sent.get(4).get(sent.get(4).size() - 1).contains("three"));
        assertEquals(AssistantMessage.STATE_STOPPED, last(its3().chatId).state);
        says("It was stopped.", "Done.", "Done.");
        puppet.letGo("one");
        puppet.letGo("two");
        untilEnded(chat);
        assertFalse(puppet.told.toString(), puppet.told.toString().contains("hold three"));
    }

    private StartedAgent its3() {
        return agents.called(chat, "three");
    }

    /** Seen with Claude Code 2.1.358: what is sent during its closing words gets a turn of its own, after the result of the first. */
    @Test
    public void whatIsSaidDuringTheLastWordsIsAnsweredToo() throws Exception {
        long one = begin("one", "close one").chatId, two = begin("two", "close two").chatId;
        for (String each : new String[] {"one", "two"}) puppet.awaitHeld(each);
        for (long each : new long[] {one, two}) assertTrue(engine.steer(each, "say Back"));
        until("both were sent", () -> puppet.running.stream().allMatch(each -> each.waiting() == 1));
        puppet.letGo("one");
        untilEnded(one);
        assertEquals("Holding one.\n\nHeld one.\n\nBack", last(one).text.trim());
        engine.stop(two);
        untilEnded(two);
        until("all is over", () -> owed.get() == 0);
        assertEquals("after a Stop nothing more is done", 1, java.util.Collections.frequency(puppet.told, "say Back"));
    }

    /** Claude Code goes on with what came too late for a turn, in the same answer, also when that turn failed. */
    @Test
    public void aFailureItGoesOnAfterIsToldWhereItWas() throws Exception {
        long its = begin("One", "break one").chatId;
        puppet.awaitHeld("one");
        assertTrue(engine.steer(its, "say Here"));
        PuppetAgent.Its program = puppet.running.get(puppet.running.size() - 1);
        until("it was sent", () -> program.waiting() == 1);
        puppet.letGo("one");
        untilEnded(its);
        assertEquals(List.of("agent complete Holding one.  one  Here"), rows(its).subList(1, 2));
        assertEquals(2, rows(its).size());
    }

    /** It fails at that one as well: it was asked, once. */
    @Test
    public void whatTheAgentWentOnWithItselfIsNotAskedAgain() throws Exception {
        long its = begin("One", "break one").chatId;
        puppet.awaitHeld("one");
        assertTrue(engine.steer(its, "fail Again"));
        PuppetAgent.Its program = puppet.running.get(puppet.running.size() - 1);
        until("it was sent", () -> program.waiting() == 1);
        puppet.letGo("one");
        untilEnded(its);
        until("all is over", () -> owed.get() == 0);
        assertEquals(List.of("agent error Holding one.  one"), rows(its).subList(1, rows(its).size()));
        assertEquals(1, java.util.Collections.frequency(puppet.told, "fail Again"));
    }

    /** Seen with Claude Code 2.1.358, Codex 0.180 and Pi 1.12: one sent while it speaks is taken in after the step it then does. */
    @Test
    public void aStepBeforeItTookItInIsNoAnswerToIt() throws Exception {
        long its = begin("one", "late one").chatId;
        puppet.awaitHeld("one");
        until("its words are read", () -> engine.live(its) != null && String.valueOf(engine.live(its).text).contains("Holding"));
        assertTrue(engine.steer(its, "say Here"));
        PuppetAgent.Its program = puppet.running.get(puppet.running.size() - 1);
        until("it was sent", () -> program.waiting() == 1);
        puppet.letGo("one");
        until("the second has its answer", () -> !engine.isGenerating(its) && rows(its).size() == 4);
        untilEnded(its);
        assertEquals(List.of("agent error Holding one.", "user complete say Here", "agent complete Here"), rows(its).subList(1, 4));
        assertEquals("once more than the agent took it", 2, java.util.Collections.frequency(puppet.told, "say Here"));
    }

    @Test
    public void aWordAfterAStepIsAWordToIt() throws Exception {
        long its = begin("one", "after one").chatId;
        puppet.awaitHeld("one");
        assertTrue(engine.steer(its, "say Here"));
        until("it has a word", () -> engine.live(its) != null && String.valueOf(engine.live(its).text).contains("Heard say Here."));
        puppet.letGo("one");
        untilEnded(its);
        until("all is over", () -> owed.get() == 0);
        assertEquals(1, java.util.Collections.frequency(puppet.told, "say Here"));
        assertEquals(List.of("agent error Holding one.  Heard say Here."), rows(its).subList(1, rows(its).size()));
        assertEquals(1, engine.steeredIn(its).size());
    }

    private List<String> rows(long of) {
        List<String> out = new ArrayList<>();
        for (AssistantMessage m : store.messages(of)) out.add((m.isUser() ? "user " : "agent ") + m.state + " " + m.text.replace("\n", " ").trim());
        return out;
    }

    /** It was working on the first when its program went, with the second sent in and not taken, or taken and not answered. */
    @Test
    public void whatItHadNoWordForIsAskedNextWhenItFails() throws Exception {
        for (boolean taken : new boolean[] {false, true}) {
            String name = taken ? "two" : "one";
            long its = begin(name, (taken ? "drop " : "close ") + name).chatId;
            puppet.awaitHeld(name);
            until("its words are read", () -> engine.live(its) != null && String.valueOf(engine.live(its).text).contains("Holding"));
            assertTrue(engine.steer(its, "say Here"));
            PuppetAgent.Its program = puppet.running.get(puppet.running.size() - 1);
            until("it was sent", () -> program.waiting() == (taken ? 0 : 1) && !engine.steered(last(its).id).isEmpty());
            program.destroy();
            until("the second has its answer", () -> !engine.isGenerating(its) && rows(its).size() == 4);
            untilEnded(its);
            assertEquals(List.of("agent error Holding " + name + ".", "user complete say Here", "agent complete Here"), rows(its).subList(1, 4));
            assertTrue("it stands in the chat once", engine.steeredIn(its).isEmpty());
        }
    }

    @Test
    public void whatTheUserSaysWhileItWaitsReachesTheAssistant() throws Exception {
        calls("agent_start", "agent", "claude", "name", "one", "task", "hold one");
        says("Started.");
        assertTrue(engine.send(chat, "Go"));
        puppet.awaitHeld("one");
        until("asked twice", () -> sent.size() == 2);
        calls("agent_send", "name", "one", "text", "use blue");
        says("I told it.");
        assertTrue(engine.steer(chat, "It should be blue"));
        until("it heard", () -> puppet.told.contains("use blue"));
        says("All done.");
        puppet.letGo("one");
        untilEnded(chat);
        assertTrue(lastSent(), lastSent().contains("Holding one.\n\nHeard use blue.\n\nHeld one."));
        long one = its("one").chatId;
        assertEquals("what it was told stands in its chat", "use blue", engine.steered(last(one).id).get(0).text);
        assertEquals("Holding one.".length(), engine.steered(last(one).id).get(0).at);
    }

    @Test
    public void whatIsWrongIsSaidInWords() throws Exception {
        String[][] wrong = {
            {"codex", "a", "say x", "", "Codex is not installed. Installed: claude"},
            {"gemini", "a", "say x", "", "There is no agent called gemini. Installed: claude"},
            {"claude", "a b", "say x", "", "An agent's name is 1 to 32 letters"},
            {"claude", "a", " ", "", "Give it a task"},
            {"claude", "a", "say x", "nowhere", "There is no folder"},
        };
        for (String[] each : wrong) {
            calls("agent_start", "agent", each[0], "name", each[1], "task", each[2], "folder", each[3]);
            says("No.");
            ask("Go");
            assertTrue(lastSent(), lastSent().contains(each[4]));
        }
        assertTrue(agents.of(chat).isEmpty());
        StartedAgent failed = begin("bad", "fail Overloaded"), dead = begin("dead", "die Please sign in");
        untilEnded(failed.chatId);
        untilEnded(dead.chatId);
        assertEquals(AssistantMessage.STATE_ERROR, last(failed.chatId).state);
        assertEquals(Conversation.Work.FAILED, engine.offWork(chat).get(failed.chatId));
        assertEquals("Overloaded", agents.stands(failed).words);
        assertEquals("Please sign in", agents.stands(dead).words);
        says("I see.");
        ask("How are they?");
        String all = String.join("\n", sent.get(sent.size() - 1));
        assertTrue(all, all.contains("agent bad (Claude Code) failed: Overloaded]") && all.contains("agent dead (Claude Code) failed: Please sign in]"));
        assertTrue(refusal(failed.chatId, "c", home, false).startsWith("An agent that was started this way cannot start another"));
        assertTrue(refusal(chat, "bad", home, false).startsWith("You already have an agent called bad"));
        on = false;
        assertEquals(OtherAgents.OFF, refusal(chat, "d", home, false));
        // Nor is the model offered them then.
        int starts = puppet.starts.size();
        calls("agent_start", "agent", "claude", "name", "one", "task", "say x");
        says("No.");
        ask("Go");
        assertEquals(starts, puppet.starts.size());
    }

    private String refusal(long owner, String name, File folder, boolean copy) {
        try {
            agents.start(owner, name, "claude", null, "say x", folder, copy, () -> false);
            return "";
        } catch (OtherAgents.Refused e) {
            return e.why();
        }
    }

    @Test
    public void onlySoManyWorkAtOnce() throws Exception {
        StartedAgent a = begin("a", "hold a"), b = begin("b", "hold b");
        puppet.awaitHeld("a");
        puppet.awaitHeld("b");
        StartedAgent c = begin("c", "hold c");
        until("the third waits", () -> agents.stands(c).state == OtherAgents.State.WAITING);
        // They take no place of the Assistant's.
        says("Hello.");
        ask("Hi");
        assertEquals("Hello.", last(chat).text);
        puppet.letGo("a");
        puppet.awaitHeld("c");
        puppet.letGo("b");
        puppet.letGo("c");
        for (StartedAgent each : new StartedAgent[] {a, b, c}) untilEnded(each.chatId);
    }

    @Test
    public void theSecondInOneProjectGetsAWorktree() throws Exception {
        File project = new File(home, "app"), src = new File(project, "src"), a = new File(src, "a.txt");
        assertTrue(src.mkdirs());
        Files.write(a.toPath(), "one".getBytes(StandardCharsets.UTF_8));
        for (String[] each : new String[][] {{"init", "-q"}, {"add", "."}, {"commit", "-qm", "first"}}) assertNull(git(project, each));
        StartedAgent first = agents.start(chat, "first", "claude", null, "hold first", src, false, () -> false);
        puppet.awaitHeld("first");
        assertEquals(src, agents.folder(first));
        assertNull(agents.branch(first));
        // A real model names the project by its path, which the agent would follow past its copy.
        StartedAgent second = agents.start(chat, "second", "claude", null, "In " + project + ", not " + project + "-old, ~/app.py or /x" + project
            + ".\nwrite ~/app/src/a.txt two", src, false, () -> false);
        untilEnded(second.chatId);
        assertEquals("agent/second-" + second.chatId, agents.branch(second));
        assertTrue(agents.folder(second).getPath(), agents.folder(second).getPath().endsWith("/" + second.chatId + "/app/src"));
        assertEquals("one", text(a));
        assertEquals("two", text(new File(agents.folder(second), "a.txt")));
        assertEquals("its own copy is its own", new ArrayList<>(), asked);
        File copy = agents.folder(second).getParentFile();
        String told = "In " + copy + ", not " + project + "-old, ~/app.py or /x" + project + ".\nwrite " + copy + "/src/a.txt two";
        assertEquals(told, puppet.told.get(1).substring(puppet.told.get(1).lastIndexOf("In ")));
        agents.send(second, "write $HOME/app/b.txt three", false);
        untilEnded(second.chatId);
        assertEquals("three", text(new File(copy, "b.txt")));
        puppet.letGo("first");
        untilEnded(first.chatId);
        // Alone, it works in the project itself unless a copy is asked for.
        StartedAgent third = agents.start(chat, "third", "claude", null, "say x", project, false, () -> false);
        assertNull(agents.branch(third));
        untilEnded(third.chatId);
        StartedAgent fourth = agents.start(chat, "fourth", "claude", null, "say x", project, true, () -> false);
        assertNotNull(agents.branch(fourth));
        untilEnded(fourth.chatId);
        assertTrue(refusal(chat, "fifth", home, true).contains("is in no Git project"));
        assertNull("one that could not start leaves nothing", agents.called(chat, "fifth"));
    }

    /** Seen on an emulator: the branch stayed, and git would not delete it, as a copy that was gone still used it. */
    @Test
    public void aProjectForgetsACopyWhoseFilesTheUserDeleted() throws Exception {
        File project = new File(home, "app"), hook = new File(project, ".git/hooks/reference-transaction"), ran = new File(home, "ran");
        assertTrue(project.mkdirs());
        Files.write(new File(project, "a.txt").toPath(), "one".getBytes(StandardCharsets.UTF_8));
        for (String[] each : new String[][] {{"init", "-q"}, {"add", "."}, {"commit", "-qm", "first"}}) assertNull(git(project, each));
        StartedAgent plain = agents.start(chat, "plain", "claude", null, "write b.txt two", project, true, () -> false);
        untilEnded(plain.chatId);
        StartedAgent kept = agents.start(chat, "kept", "claude", null, "write b.txt two", project, true, () -> false);
        untilEnded(kept.chatId);
        for (String[] each : new String[][] {{"add", "."}, {"commit", "-qm", "its own"}}) assertNull(git(agents.folder(kept), each));
        StartedAgent lacks = agents.start(chat, "lacks", "claude", null, "say x", project, true, () -> false);
        untilEnded(lacks.chatId);
        assertTrue(hook.getParentFile().isDirectory() || hook.getParentFile().mkdirs());
        Files.write(hook.toPath(), ("#!/bin/sh\ntouch " + ran).getBytes(StandardCharsets.UTF_8));
        assertTrue(hook.setExecutable(true));
        // Git fetches what is missing in a project that says it was cloned in part, with a program the project names.
        for (String[] each : new String[][] {{"core.repositoryFormatVersion", "1"}, {"extensions.partialClone", "origin"}, {"remote.origin.promisor", "true"},
            {"remote.origin.url", "ssh://nowhere.invalid/x"}, {"core.sshCommand", "touch " + ran + "; false"}}) assertNull(git(project, "config", each[0], each[1]));
        Files.write(new File(project, ".git/refs/heads/agent/lacks-" + lacks.chatId).toPath(), "0123456789012345678901234567890123456789\n".getBytes(StandardCharsets.UTF_8));
        AssistantStorage storage = new AssistantStorage(store, home, null, null, id -> false);
        storage.setGit((folder, words, gone) -> git(folder, words.toArray(new String[0])));
        for (StartedAgent each : new StartedAgent[] {plain, kept, lacks}) {
            File copy = agents.folder(each);
            assertTrue(copy.isDirectory());
            store.deleteChat(each.chatId);
            storage.deleteFiles(each.chatId);
            assertFalse(copy.exists());
        }
        String[] noted = new File(project, ".git/worktrees").list();
        assertTrue("no copy is noted", noted == null || noted.length == 0);
        assertFalse("nothing of the project's was run", ran.exists());
        assertTrue(hook.delete());
        assertNotNull("a branch with nothing of its own is gone", git(project, "rev-parse", "--verify", "agent/plain-" + plain.chatId));
        assertNull("work that was committed stays", git(project, "rev-parse", "--verify", "agent/kept-" + kept.chatId));
        assertNull("and is the user's to delete", git(project, "branch", "-D", "agent/kept-" + kept.chatId));
        assertEquals("one", text(new File(project, "a.txt")));
    }

    /** Runs git, and gives what it said when it failed. */
    @Nullable
    private static String git(File folder, String... words) throws IOException {
        List<String> argv = new ArrayList<>(Arrays.asList("git", "-c", "user.name=a", "-c", "user.email=a@example.org", "-c", "commit.gpgsign=false"));
        argv.addAll(Arrays.asList(words));
        Process git = new ProcessBuilder(argv).directory(folder).redirectErrorStream(true).start();
        try (BufferedReader out = new BufferedReader(new InputStreamReader(git.getInputStream(), StandardCharsets.UTF_8))) {
            String said = out.lines().collect(Collectors.joining("\n"));
            return git.waitFor() == 0 ? null : said;
        } catch (InterruptedException e) {
            return "stopped";
        }
    }

    private static String text(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void oneThatEndedWithTheLauncherIsToldOfAndGoesOn() throws Exception {
        StartedAgent one = begin("one", "hold one");
        puppet.awaitHeld("one");
        until("its session is kept", () -> its("one").session != null);
        assertEquals("session-1", its("one").session);
        begin("two", "hold two");
        puppet.awaitHeld("two");
        StartedAgent waits = begin("three", "hold three");
        until("the third waits", () -> agents.stands(waits).state == OtherAgents.State.WAITING);
        // Another launcher over the same store, as after its process was killed.
        AssistantChatStore next = new AssistantChatStore(db);
        for (StartedAgent each : new StartedAgent[] {one, waits}) assertEquals(AssistantMessage.STATE_STOPPED, OtherAgents.last(next, each.chatId).state);
        assertTrue("nothing begins by itself", next.waiting().isEmpty());
        assertEquals(3, next.agentsWithNews(chat).size());
        next.close();
        rest();
        for (PuppetAgent.Its each : puppet.running) each.destroy();
        assertTrue(engine.send(one.chatId, "say Back"));
        untilEnded(one.chatId);
        assertEquals("a new program takes up its conversation", home + " session-1", puppet.starts.get(puppet.starts.size() - 1));
        assertEquals("say Back", puppet.told.get(puppet.told.size() - 1));
    }

    /** A message that comes before the end of the last program was read goes to a new one, not to the one that is gone. */
    @Test
    public void aMessageRightAfterTheProgramEndedStartsANewOne() throws Exception {
        StartedAgent one = begin("one", "say x");
        untilEnded(one.chatId);
        puppet.endsUnread = true;
        for (PuppetAgent.Its each : puppet.running) each.destroy();
        assertTrue(engine.send(one.chatId, "say Back"));
        untilEnded(one.chatId);
        assertEquals(home + " session-1", puppet.starts.get(puppet.starts.size() - 1));
        assertEquals("say Back", puppet.told.get(puppet.told.size() - 1));
    }

    @Test
    public void aChatThatIsDeletedTakesItsAgentsAlong() throws Exception {
        StartedAgent its = begin("one", "say x");
        untilEnded(its.chatId);
        assertEquals(1, puppet.running.size());
        File made = new File(home, "chats/" + its.chatId + "/made");
        assertTrue(made.getParentFile().isDirectory() || made.getParentFile().mkdirs());
        Files.write(made.toPath(), new byte[7]);
        assertEquals("what it made is part of the chat's", 7, new AssistantStorage(store, home, null, null, id -> false)
            .files(java.util.Collections.singleton(chat), Long.MAX_VALUE).bytes);
        engine.deleteChat(chat, true);
        until("both are gone", () -> store.allChats().isEmpty());
        until("its program has ended", () -> puppet.running.isEmpty());
        assertNull(store.agentOf(its.chatId));
    }

    @Test
    public void whatAPaneStartedIsThatPanesAlone() throws Exception {
        StartedAgent its = agents.start(-3L, "one", "claude", null, "say x", home, false, () -> false);
        assertEquals(OtherAgents.State.DONE, agents.await(its, 20_000L, () -> false).state);
        assertNotNull(agents.called(-3L, "one"));
        assertNull(agents.called(-4L, "one"));
        assertNull(agents.called(chat, "one"));
        assertEquals("it stands in the list, as nothing else leads to it", 2, store.listChats(null).size());
        assertFalse(store.agentsWithNews(chat).contains(its));
    }

    @Test
    public void aProgramWorksWithOneByItsNameAsWithATerminal() throws Exception {
        List<Long> opened = new ArrayList<>();
        NamedTerminals named = new NamedTerminals(new AssistantShells(new android.os.Handler(android.os.Looper.getMainLooper())));
        named.setAgents(new NamedAgents(() -> agents, () -> agents, opened::add));
        String pane = "pane-a", none = "no_such_terminal";
        BooleanSupplier stays = () -> false;
        Answer started = named.startAgent(pane, "one", "claude", null, "hold one", home.getPath(), stays);
        assertEquals("one (Claude Code) is at work: launcherctl wait one waits for it", started.note);
        assertEquals(0, started.exit);
        assertEquals(home.getPath(), started.fields.getString("cwd"));
        puppet.awaitHeld("one");
        Answer still = named.await(pane, "one", null, 100L, stays);
        assertEquals(NamedTerminals.GOES_ON, still.exit);
        assertEquals("one (Claude Code) is at work: launcherctl wait one goes on waiting", still.note);
        Answer status = named.status(pane, "Home 1");
        assertEquals("In front: Home 1\none  at work  Claude Code\n", status.text);
        assertEquals("", status.note);
        assertEquals("running", status.fields.getJSONArray("agents").getJSONObject(0).getString("state"));
        assertEquals(0, named.send(pane, "one", "use blue", null, stays).exit);
        until("it heard", () -> puppet.told.contains("use blue"));
        puppet.letGo("one");
        Answer done = named.await(pane, "one", null, 20_000L, stays);
        assertEquals("0 one (Claude Code) is done", done.exit + " " + done.note);
        assertTrue(done.text, done.text.endsWith("Held one."));
        assertEquals(done.text, named.read(pane, "one", 5).text);
        named.show(pane, "one");
        assertEquals(java.util.Collections.singletonList(agents.of(-1000L).get(0).chatId), opened);
        // What a terminal takes and an agent does not.
        for (Answer no : new Answer[] {named.send(pane, "one", null, "ctrl+c", stays), named.await(pane, "one", "ready", 100L, stays),
            named.run(pane, "one", "ls", null, 100L, false, stays), named.startAgent(pane, "one", "claude", null, "say x", home.getPath(), stays),
            named.startAgent(pane, "two", "codex", null, "say x", home.getPath(), stays), named.startAgent(pane, "two", "claude", null, "say x", null, stays)}) {
            assertEquals(no.note, NamedTerminals.REFUSED, no.exit);
        }
        assertEquals("another pane has names of its own", none, named.read("pane-b", "one", 0).fields.getString("error"));
        named.send(pane, "one", "hold two", null, stays);
        puppet.awaitHeld("two");
        assertEquals(0, named.stop(pane, "one").exit);
        until("it has stopped", () -> !agents.stands(agents.of(-1000L).get(0)).works());
        Answer stopped = named.await(pane, "one", null, 100L, stays);
        assertEquals("1 one (Claude Code) is stopped", stopped.exit + " " + stopped.note);
        on = false;
        assertEquals(OtherAgents.OFF, named.send(pane, "one", "say x", null, stays).note);
    }

    /** The question goes to the user, and whoever waits for the agent waits on. */
    @Test
    public void whoWaitsForAnAgentWaitsThroughItsQuestions() throws Exception {
        File keep = new File(home, "keep.txt");
        Files.write(keep.toPath(), "old".getBytes(StandardCharsets.UTF_8));
        word = null;
        StartedAgent its = agents.start(-3L, "one", "claude", null, "write " + keep + " new", home, false, () -> false);
        until("it asks", () -> agents.stands(its).state == OtherAgents.State.ASKS);
        assertEquals(OtherAgents.State.ASKS, agents.await(its, 100L, () -> false).state);
        assertEquals("its step still asks, and nobody is asked any more", OtherAgents.State.RUNNING, afterTheWord.stands(its).state);
        assertEquals("who asks is named", "one", engine.live(its.chatId).by.name);
        long message = engine.generatingMessageId(its.chatId);
        clock.schedule(() -> approvals.answer(message, 1, AssistantApprovals.Answer.RUN), 300, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(OtherAgents.State.DONE, agents.await(its, 20_000L, () -> false).state);
        assertEquals("new", text(keep));
        assertNull(engine.live(its.chatId));
        assertFalse("its folder is its conversation's", engine.setFolder(its.chatId, home.getPath()));
    }

    /** Its program takes a moment to start, and Stop may come before it was asked anything. */
    @Test
    public void aStopWhileItsProgramStartsHolds() throws Exception {
        puppet.starting = () -> {
            for (long each : engine.generatingChats()) engine.stopAgent(each);
        };
        StartedAgent its = begin("one", "hold one");
        untilEnded(its.chatId);
        until("its turn is over", () -> owed.get() == 0);
        assertEquals(AssistantMessage.STATE_STOPPED, last(its.chatId).state);
        assertEquals("it was told nothing", new ArrayList<>(), puppet.told);
        puppet.starting = null;
        assertTrue(engine.send(its.chatId, "say Back"));
        untilEnded(its.chatId);
        assertEquals("Back", last(its.chatId).text.trim());
    }
}
