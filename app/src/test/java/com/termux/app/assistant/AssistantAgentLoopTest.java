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

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.registry.InMemorySettingStore;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingRefresh;
import com.termux.shared.termux.settings.registry.SettingsApplier;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.io.File;
import java.util.function.BooleanSupplier;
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
    private final List<Boolean> once = new ArrayList<>();
    private AssistantApprovals.Answer word = AssistantApprovals.Answer.RUN;
    private final AtomicLong clock = new AtomicLong(1000);
    private final AssistantCards cards = new AssistantCards();
    private final InMemorySettingStore memory = new InMemorySettingStore();
    private final SettingsRegistry registry = new SettingsRegistry(which -> memory, SettingDeclarations.ALL);
    private final List<String> refreshed = new ArrayList<>();
    private final SettingsApplier applier = new SettingsApplier(new SettingsApplier.Host() {
        @Override public boolean isLauncherResumed() { return true; }
        @Override public void run(@NonNull SettingRefresh refresh) { refreshed.add(refresh.name()); }
    });
    /** What was typed in the Assistant's terminal, and the terminals the user shares. */
    private final List<String> typed = new ArrayList<>();
    private final List<AssistantTerminal.Shared> shares = new ArrayList<>();
    private final AssistantTerminal terminal = new AssistantTerminal() {
        @NonNull @Override public Result run(long id, int pane, @NonNull String command, long ms, @NonNull BooleanSupplier cancelled) {
            typed.add((pane == 0 ? "" : pane + ": ") + command);
            return new Result("ran", 0, false);
        }
        @NonNull @Override public String shellName() { return "bash"; }
        @Override public boolean ownIsBash() { return true; }
        @NonNull @Override public Result type(long id, int pane, @NonNull String keys, @NonNull BooleanSupplier cancelled) {
            typed.add("keys " + keys);
            return new Result("typed", null, true);
        }
        @NonNull @Override public Result read(long id, int pane, int lines, long waitMs, @NonNull BooleanSupplier cancelled) {
            return new Result("screen", null, true);
        }
        @NonNull @Override public Result build(long id, @NonNull String name, @NonNull List<String> commands, @NonNull BooleanSupplier cancelled) {
            typed.add(name + ": " + commands);
            return new Result("two panes", null, true);
        }
        @Override public String workspaceOf(long id, int pane) { return pane == 2 && !shares.isEmpty() ? "~/site" : null; }
        @Override public boolean isShared(long id, int pane) { return pane == 2 && !shares.isEmpty(); }
        @Override public boolean callsUpHistory(long id, int pane) { return false; }
        @NonNull @Override public List<Shared> shared(long id) { return shares; }
        @Override public void interrupt(long id) { }
        @Override public void endChat(long id) { }
        @Override public void beginChat(long id) { }
        @Override public void endAllChats() { }
    };
    private boolean moods = true;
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
                    if (reply instanceof FeatureRequest.Event[]) {
                        for (FeatureRequest.Event each : (FeatureRequest.Event[]) reply) sink.onEvent(each);
                    } else if (reply instanceof String) {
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
            clock::get, null, cards, () -> "remote/claude-sonnet");
        engine.setTerminal(terminal, approvals);
        ToolRegistry tools = new ToolRegistry().add(new ReadTool()).add(new WriteTool()).add(new BashTool((command, directory) ->
            new ProcessBuilder("/bin/sh", "-c", command).directory(directory).redirectErrorStream(true).start(), null))
            .add(new AssistantLauncherTool(() -> registry, () -> applier, cards));
        AssistantTerminalTools.addTo(tools, terminal);
        engine.setAgent(new AssistantAgent(tools, home, () -> ApprovalMode.AUTO, () -> null,
            (folder, model) -> new AgentPrompt.Place("Launcher", "Android", "sh", "/usr", home.getPath(), folder.getPath(), "today", model),
            model -> 100_000).feeling(() -> moods));
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) {
                AssistantJob job = engine.liveJob(chatId);
                if (job == null || job.isEmpty() || job.last().state != AssistantJob.State.ASKING) return;
                asked.add(job.last().command);
                once.add(job.last().once);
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

    /** Seen from Qwen: the page showed an answer with nothing in it. */
    @Test
    public void aMoodAloneIsNoAnswer() {
        replies.add("[[mood: calm 0.2]]");
        engine.send(chat, "are you there?");
        List<AssistantMessage> all = store.messages(chat);
        assertEquals(AssistantMessage.STATE_ERROR, all.get(all.size() - 1).state);
        assertEquals(AssistantMessage.ERROR_EMPTY_ANSWER, all.get(all.size() - 1).errorCode);
    }

    @Test
    public void theModelIsAskedForItsMoodWhileTheUserWantsItOnTheFace() throws Exception {
        List<String> heard = new ArrayList<>();
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) {
                Conversation.Live live = engine.live(chatId);
                if (live != null && live.text != null) heard.add(live.moodless ? "moodless" : "its own");
            }
            @Override public void onChatsChanged() { }
            @Override public void onMoodTag(long chatId, long messageId, @NonNull com.termux.app.assistant.mood.MoodTag tag) {
                heard.add("tag" + tag.count);
            }
        });
        for (boolean wanted : new boolean[] {true, false}) {
            moods = wanted;
            heard.clear();
            replies.add("Hello.\n[[mood: happiness 0.6]]");
            assertTrue(engine.send(chat, "hi"));
            assertEquals("Hello.", answer().text);
            assertEquals(wanted ? 1 : 0, java.util.Collections.frequency(heard, "tag1"));
            assertEquals(heard.toString(), !wanted, heard.contains("moodless"));
            assertEquals(heard.toString(), wanted, heard.contains("its own"));
            String system = bodies.get(bodies.size() - 1).getJSONArray("messages").getJSONObject(0).getString("content");
            assertEquals(wanted, system.contains(com.termux.ai.AgentAnswers.MOODS));
            assertEquals(wanted, system.contains("mood"));
        }
        moods = true;
        heard.clear();
        replies.add("Fine.\n[[mood: hap");
        engine.send(chat, "cut short");
        replies.add(new FeatureRequest.Event[] {FeatureRequest.Event.text("Half.\n[[mood: happiness 0.6]]"),
            FeatureRequest.Event.error("unauthorized", "no")});
        engine.send(chat, "and an error");
        assertEquals(AssistantMessage.STATE_ERROR, answer().state);
        assertFalse(heard.toString(), heard.contains("tag1"));
    }

    /** Written each time it printed, a build of an hour would write to the phone's storage all the while. */
    @Test
    public void whatARunningCommandPrintsIsShownAtOnceAndWrittenNowAndThen() throws Exception {
        List<String> shown = new ArrayList<>(), written = new ArrayList<>();
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) {
                AssistantJob live = engine.liveJob(chatId), kept = AssistantJob.fromJson(store.message(messageId).job);
                if (live == null || live.isEmpty() || live.last().state != AssistantJob.State.RUNNING) return;
                shown.add(live.last().output);
                written.add(kept.isEmpty() ? "none" : kept.last().output);
                if (live.last().output.endsWith("2\n")) clock.addAndGet(AssistantEngine.PERSIST_INTERVAL_MS);
            }

            @Override public void onChatsChanged() { }
        });
        replies.add(new String[] {"", "bash", "{\"command\":\"for i in 1 2 3; do echo $i; sleep .3; done\"}"});
        replies.add("Done.");
        engine.send(chat, "count");
        assertEquals("[, 1\n, 1\n2\n, 1\n2\n3\n]", shown.toString());
        assertEquals("[, , , 1\n2\n3\n]", written.toString());
        assertEquals("1\n2\n3\n", AssistantJob.fromJson(answer().job).last().output);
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
        assertEquals("write hello.sh\n+ echo hi from script", job.steps.get(0).command);
        assertEquals("sh hello.sh", job.steps.get(1).command);
        assertEquals(AssistantJob.State.DONE, job.steps.get(1).state);
        assertEquals("hi from script\n", job.steps.get(1).output);
        // The words the steps stand after are the ones the model said them with.
        assertEquals("I'll write it.".length(), job.steps.get(0).at);
        assertEquals(job.steps.get(0).at, job.steps.get(1).at);
        assertTrue("nothing in the chat's folder asks in Auto", asked.isEmpty());
        // The model's own window, its plain tools, and a prompt that says where it is.
        assertEquals(4, bodies.get(0).getJSONArray("tools").length());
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
        assertEquals(List.of("write ~/a.txt\n- all 1 line of the file as it is\n+ b", "rm ~/a.txt"), asked);
    }

    @Test
    public void aYesForTheChatIsNoYesToWhatAsksEachTime() throws Exception {
        java.nio.file.Files.write(new File(home, "a.txt").toPath(), "a".getBytes(StandardCharsets.UTF_8));
        word = AssistantApprovals.Answer.ALLOW_CHAT;
        // A yes to the user's files covers no setting changed from the shell, which has no Undo.
        replies.add(new String[] {"", "write", "{\"path\":\"~/a.txt\",\"content\":\"b\"}"});
        replies.add(new String[] {"", "bash", "{\"command\":\"echo launcherctl config set home.label_size small\"}"});
        replies.add(new String[] {"", "bash", "{\"command\":\"false && launcherctl config set home.label_size small\"}"});
        replies.add(new String[] {"", "bash", "{\"command\":\"false && launcherctl config set home.label_size small\"}"});
        // In a terminal they shared, a yes to ls covers no delete.
        shares.add(new AssistantTerminal.Shared(2, "~/site", "$", false));
        for (String each : new String[] {"ls", "pwd", "rm -r notes", "rm -r more"}) {
            replies.add(new String[] {"", "terminal_run", "{\"command\":\"" + each + "\",\"pane\":2}"});
        }
        replies.add("Done.");

        assertTrue(engine.send(chat, "go"));

        String set = "false && launcherctl config set home.label_size small";
        assertEquals(List.of(set, set, "ls", "rm -r notes", "rm -r more"), asked.subList(1, asked.size()));
        assertEquals(List.of(false, true, true, false, true, true), once);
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
    public void aSettingIsFoundChangedOnTheUsersYesAndStandsOnACardThatUndoes() throws Exception {
        String before = registry.get("home.label_size");
        replies.add(new String[] {"", "launcher", "{\"action\":\"settings_search\",\"query\":\"label size\"}"});
        replies.add(new String[] {"", "launcher", "{\"action\":\"settings_set\",\"changes\":[{\"id\":\"home.label_size\",\"value\":\"up\"},"
            + "{\"id\":\"home.label_size\",\"value\":\"huge\"},{\"id\":\"no.such\",\"value\":\"1\"}]}"});
        replies.add("Bigger now.");

        assertTrue(engine.send(chat, "make the text bigger"));

        // Found by words, with what it holds and takes.
        String found = bodies.get(1).getJSONArray("messages").getJSONObject(3).getString("content");
        assertTrue(found, found.contains("home.label_size | "));
        assertTrue(found, found.contains("now: " + before));
        // Asked about as Settings names it, and only the change the registry allows is written.
        assertEquals(1, asked.size());
        assertEquals("Label size: Default → Large", asked.get(0));
        String after = registry.get("home.label_size");
        assertFalse(before.equals(after));
        String told = bodies.get(2).getJSONArray("messages").getJSONObject(5).getString("content");
        assertTrue(told, told.contains("no.such: not changed"));
        assertTrue("Home's names follow the stored size by themselves", refreshed.isEmpty());
        // The answer's card puts it back.
        SettingsCard card = cards.get(answer().id);
        assertEquals(SettingsCard.State.APPLIED, card.state());
        assertTrue(cards.undo(answer().id, registry, applier));
        assertEquals(before, registry.get("home.label_size"));

        // "Always allow" on a setting is "don't ask again" for settings, not for the user's files.
        word = AssistantApprovals.Answer.ALLOW_CHAT;
        java.nio.file.Files.write(new File(home, "mine.txt").toPath(), "x".getBytes(StandardCharsets.UTF_8));
        replies.add(new String[] {"", "launcher", "{\"action\":\"settings_set\",\"id\":\"home.label_size\",\"value\":\"up\"}"});
        replies.add(new String[] {"", "launcher", "{\"action\":\"settings_set\",\"id\":\"home.label_size\",\"value\":\"small\"}"});
        replies.add(new String[] {"", "write", "{\"path\":\"~/mine.txt\",\"content\":\"y\"}"});
        replies.add("Done.");
        asked.clear();
        assertTrue(engine.send(chat, "twice more, and change my file"));
        assertEquals(2, asked.size());
        assertEquals("write ~/mine.txt\n- all 1 line of the file as it is\n+ y", asked.get(1));
    }

    @Test
    public void theTerminalIsFoundWhenNeededAndASharedOneIsInReachAndAsksInEveryMode() throws Exception {
        replies.add(new String[] {"", "terminal_run", "{\"command\":\"top\"}"});
        replies.add(new String[] {"", "tool_search", "{\"query\":\"interactive terminal\"}"});
        replies.add("Stuck.");
        assertTrue(engine.send(chat, "watch top"));
        // Not offered until it is looked for.
        assertTrue(bodies.get(1).getJSONArray("messages").getJSONObject(3).getString("content").contains("no tool named terminal_run"));
        assertTrue(typed.isEmpty());

        shares.add(new AssistantTerminal.Shared(2, "~/site", "$ npm run build\nERROR in app.js", false));
        word = AssistantApprovals.Answer.ALLOW_CHAT;
        replies.add(new String[] {"", "terminal_run", "{\"command\":\"ls\",\"pane\":2}"});
        replies.add(new String[] {"", "terminal_run", "{\"command\":\"ls\",\"pane\":2}"});
        replies.add("Listed.");
        asked.clear();
        assertTrue(engine.send(chat, "what went wrong there?"));

        JSONObject first = bodies.get(3);
        JSONArray sent = first.getJSONArray("messages");
        String question = sent.getJSONObject(sent.length() - 1).getString("content");
        assertTrue(question.startsWith("what went wrong there?"));
        assertTrue(question.contains("ERROR in app.js"));
        assertTrue(first.getJSONArray("tools").toString().contains("terminal_read"));
        // A harmless command, but in a terminal of the user's: asked in every mode, and their yes for the chat holds there.
        assertEquals(List.of("ls"), asked);
        assertEquals(List.of("2: ls", "2: ls"), typed);
        AssistantJob.Step step = AssistantJob.fromJson(answer().job).steps.get(0);
        assertEquals("~/site", step.workspace);
        // And the chat keeps no copy of their screen.
        replies.add("Yes.");
        shares.clear();
        assertTrue(engine.send(chat, "thanks"));
        assertFalse(bodies.get(bodies.size() - 1).toString().contains("ERROR in app.js"));
    }

    private static FeatureRequest.Event usage(int prompt, int cached, int completion) throws JSONException {
        return FeatureRequest.Event.of(new JSONObject().put("choices", new JSONArray()).put("usage", new JSONObject()
            .put("prompt_tokens", prompt).put("completion_tokens", completion)
            .put("prompt_tokens_details", new JSONObject().put("cached_tokens", cached))));
    }

    @Test
    public void whatEveryRequestTookIsKeptByAnswerChatDayAndModelAndOutlivesTheChat() throws Exception {
        List<Long> heard = new ArrayList<>();
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) { }
            @Override public void onChatsChanged() { }
            @Override public void onUsageChanged(long chatId, long messageId) { heard.add(messageId); }
        });
        engine.setMeter(new com.termux.app.assistant.usage.UsageMeter(engine.usage(), () -> new com.termux.app.assistant.usage.ModelPrices(
            "{}", "{\"claude-sonnet\":{\"input\":3,\"output\":15,\"cacheRead\":0.3}}"), clock::get));
        com.termux.app.assistant.usage.ContextUsage before = engine.contextUsage(chat);
        assertFalse(before.measured);
        assertEquals(100_000, before.windowTokens);

        replies.add(new FeatureRequest.Event[] {FeatureRequest.Event.of(delta(new JSONObject().put("tool_calls", new JSONArray().put(new JSONObject()
            .put("index", 0).put("id", "c").put("function", new JSONObject().put("name", "bash").put("arguments", "{\"command\":\"echo hi\"}")))))),
            usage(1000, 0, 100)});
        replies.add(new FeatureRequest.Event[] {FeatureRequest.Event.text("Done."), usage(1200, 1000, 50)});
        engine.send(chat, "go");
        assertEquals(AssistantMessage.STATE_COMPLETE, answer().state);

        com.termux.app.assistant.usage.UsageTotals of = engine.usage().ofAnswer(answer().id);
        assertEquals("2 1200 1000 150", of.requests + " " + of.input + " " + of.cacheRead + " " + of.output);
        assertEquals((1200 * 3 + 1000 * 0.3 + 150 * 15) / 1e6, of.cost, 1e-12);
        assertEquals(0, of.unpriced + of.estimated);
        assertEquals(List.of(answer().id, answer().id), heard);
        com.termux.app.assistant.usage.ContextUsage now = engine.contextUsage(chat);
        assertTrue(now.measured);
        assertEquals(1250, now.usedTokens);
        assertFalse("a count is no part of what is sent on", bodies.get(1).toString().contains("cached_tokens"));

        // A service that does not say: guessed, and said to be.
        replies.add("Words.");
        engine.send(chat, "again");
        of = engine.usage().ofChat(chat);
        assertEquals("3 1", of.requests + " " + of.estimated);

        store.deleteChat(chat);
        assertEquals(3, engine.usage().between(0, Long.MAX_VALUE).requests);
        assertEquals(java.util.Set.of("claude-sonnet"), engine.usage().by(com.termux.app.assistant.usage.UsageLedger.Group.MODEL, 0, Long.MAX_VALUE).keySet());
        assertEquals(1, engine.usage().by(com.termux.app.assistant.usage.UsageLedger.Group.DAY, 0, Long.MAX_VALUE).size());
        engine.usage().clear();
        assertEquals(0, engine.usage().between(0, Long.MAX_VALUE).requests);
    }

    @Test
    public void aModelNobodyKnowsThePriceOfIsNotSaidToBeFree() throws Exception {
        engine.setMeter(new com.termux.app.assistant.usage.UsageMeter(engine.usage(), () -> new com.termux.app.assistant.usage.ModelPrices("{}", null), clock::get));
        replies.add(new FeatureRequest.Event[] {FeatureRequest.Event.text("Done."), usage(1000, 0, 100)});
        engine.send(chat, "go");
        com.termux.app.assistant.usage.UsageTotals of = engine.usage().ofChat(chat);
        assertEquals(1, of.unpriced);
        assertFalse(of.hasCost());
        assertEquals(1100, of.tokens());
    }
}
