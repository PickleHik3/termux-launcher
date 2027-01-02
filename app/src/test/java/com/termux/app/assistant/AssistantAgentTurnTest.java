package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.app.assistant.agent.tools.LsTool;
import com.termux.app.assistant.agent.tools.PlanTool;

import org.json.JSONArray;
import androidx.annotation.Nullable;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** The answer's job, changed by the loop's thread while what a program prints comes on another. */
@RunWith(RobolectricTestRunner.class)
@Config(application = android.app.Application.class)
public class AssistantAgentTurnTest {
    @Test
    public void whatIsPrintedNeverPutsAStepBackAsItWas() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"));
        ToolContext context = new ToolContext(1, 2, dir, dir, () -> false, piece -> { }, new HashSet<>());
        AssistantAgentTurn turn = new AssistantAgentTurn(new AssistantApprovals(), 1, 2, () -> false, job -> { }, () -> 0, () -> { }, () -> context);
        turn.onCall("a", new LsTool(), new JSONObject(), Risk.READ);
        Thread printing = new Thread(() -> turn.onProgress("late"));
        synchronized (turn) {
            printing.start();
            // It has read the job or waits to: then the step ends.
            long end = System.nanoTime() + 5_000_000_000L;
            while (printing.getState() != Thread.State.BLOCKED && System.nanoTime() < end) Thread.sleep(5);
            turn.onResult("a", ToolResult.ok("done"));
        }
        printing.join();
        assertEquals(AssistantJob.State.DONE, turn.job().steps.get(0).state);
    }

    /** A program says what it does and then does it, for a minute maybe. */
    @Test
    public void theLastThingPrintedIsShownThoughNothingFollows() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"));
        ToolContext context = new ToolContext(1, 2, dir, dir, () -> false, piece -> { }, new HashSet<>());
        AssistantAgentTurn turn = new AssistantAgentTurn(new AssistantApprovals(), 1, 2, () -> false, job -> { }, () -> 0, () -> { }, () -> context);
        turn.onCall("a", new LsTool(), new JSONObject(), Risk.READ);
        turn.onProgress("Unpacking\n");
        turn.onProgress("Setting ");
        turn.onProgress("up\n");
        long end = System.nanoTime() + 5_000_000_000L;
        while (!turn.job().steps.get(0).output.endsWith("Setting up\n") && System.nanoTime() < end) Thread.sleep(5);
        assertEquals("Unpacking\nSetting up\n", turn.job().steps.get(0).output);
    }

    @Test
    public void theChecklistIsAStepOfItsOwnKind() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"));
        ToolContext context = new ToolContext(1, 2, dir, dir, () -> false, piece -> { }, new HashSet<>());
        AssistantAgentTurn turn = new AssistantAgentTurn(new AssistantApprovals(), 1, 2, () -> false, job -> { }, () -> 0, () -> { }, () -> context);
        turn.onCall("a", new PlanTool(), new JSONObject("{\"plan\":[{\"step\":\"Look\",\"status\":\"in_progress\"}]}"), Risk.READ);
        turn.onResult("a", ToolResult.ok("Plan updated."));
        turn.onCall("b", new LsTool(), new JSONObject(), Risk.READ);
        turn.onResult("b", ToolResult.ok("done"));
        turn.onCall("c", new LsTool(), new JSONObject(), Risk.READ);
        turn.onResult("c", ToolResult.ok("done"));
        AssistantJob kept = AssistantJob.fromJson(turn.job().toJson());
        assertEquals("1/1 Look\n●\tLook", kept.plan().command);
        assertEquals(AssistantJob.State.DONE, kept.plan().state);
        assertEquals("", kept.plan().output);
        assertEquals(3, kept.steps.size());
    }

    @Test
    public void aQuestionStoppedBeforeAWordIsMarkedForTheModel() throws Exception {
        String sent = lastSent(Map.of(), said(1, "user", "count to 5000", AssistantMessage.STATE_COMPLETE),
            said(2, "assistant", "", AssistantMessage.STATE_STOPPED), said(3, "user", "what time is it", AssistantMessage.STATE_COMPLETE));
        assertTrue(sent, sent.matches("(?s)count to 5000\\n\\n\\[The message above was not answered: .*]\\n\\nwhat time is it"));
    }

    @Test
    public void aStopAfterSomeWordsOrAFailureMarksNothing() throws Exception {
        assertEquals("next", lastSent(Map.of(), said(1, "user", "go", AssistantMessage.STATE_COMPLETE),
            said(2, "assistant", "I began", AssistantMessage.STATE_STOPPED), said(3, "user", "next", AssistantMessage.STATE_COMPLETE)));
        assertEquals("go\n\nnext", lastSent(Map.of(), said(1, "user", "go", AssistantMessage.STATE_COMPLETE),
            said(2, "assistant", "", AssistantMessage.STATE_ERROR), said(3, "user", "next", AssistantMessage.STATE_COMPLETE)));
    }

    @Test
    public void aMessageSentIntoAnAnswerThatWasThenStoppedIsMarkedToo() throws Exception {
        List<String> kept = List.of("{\"role\":\"assistant\",\"content\":\"First step.\"}", "{\"role\":\"user\",\"content\":\"also this\"}");
        String sent = lastSent(Map.of(2L, kept), said(1, "user", "go", AssistantMessage.STATE_COMPLETE),
            said(2, "assistant", "First step.", AssistantMessage.STATE_STOPPED), said(3, "user", "next", AssistantMessage.STATE_COMPLETE));
        assertTrue(sent, sent.startsWith("also this\n\n[The message above was not answered: ") && sent.endsWith("]\n\nnext"));
    }

    /** The chat was summed up for the question that was then stopped: it stands joined to the summary. */
    @Test
    public void aStopAfterTheChatWasSummedUpIsMarkedToo() throws Exception {
        AssistantMessage[] chat = {said(1, "user", "hello", AssistantMessage.STATE_COMPLETE),
            said(2, "assistant", "hi", AssistantMessage.STATE_COMPLETE), said(3, "user", "count to 5000", AssistantMessage.STATE_COMPLETE),
            said(4, "assistant", "", AssistantMessage.STATE_STOPPED), said(5, "user", "next", AssistantMessage.STATE_COMPLETE)};
        String mark = "{\"role\":\"compaction\",\"summary\":\"They said hello.\",\"keep\":%d}";
        String sent = lastSent(Map.of(4L, List.of(String.format(mark, 1))), chat);
        assertTrue(sent, sent.matches("(?s).*They said hello\\.\\n\\ncount to 5000\\n\\n\\[The message above was not answered: .*]\\n\\nnext"));
        // With nothing kept beside the summary there is no question to mark.
        sent = lastSent(Map.of(4L, List.of(String.format(mark, 0))), chat);
        assertTrue(sent, sent.endsWith("They said hello.\n\nnext"));
        // A checklist carried over with the summary is no question either.
        sent = lastSent(Map.of(4L, List.of(String.format(mark, 0).replace("}", ",\"_tai_stands\":\"[Your plan]\"}"))), chat);
        assertTrue(sent, sent.endsWith("They said hello.\n\n[Your plan]\n\nnext"));
    }

    /** launcherctl says what it was really given: more than the running command was let do is asked about, on a step of its own. */
    @Test
    public void whatACommandHasLauncherctlDoIsAskedAboutWhenItGoesBeyondIt() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"));
        ToolContext context = new ToolContext(41, 2, dir, dir, () -> false, piece -> { }, new HashSet<>());
        AssistantApprovals approvals = new AssistantApprovals();
        AssistantApprovals.Answer[] word = {AssistantApprovals.Answer.RUN};
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        // Each question once, however often the job changes meanwhile.
        java.util.Set<Integer> steps = java.util.concurrent.ConcurrentHashMap.newKeySet();
        AssistantAgentTurn[] made = new AssistantAgentTurn[1];
        AssistantAgentTurn turn = made[0] = new AssistantAgentTurn(approvals, 41, 2, () -> false, job -> {
            if (job.last() == null || job.last().state != AssistantJob.State.ASKING || !steps.add(job.steps.size())) return;
            asked.add(job.last().command + (made[0].asksWithin() ? "" : " (not known to wait)"));
            if (word[0] != null) approvals.answer(2, job.steps.size(), word[0]);
        }, () -> 0, () -> { }, () -> context).answersFor(() -> com.termux.app.assistant.agent.ApprovalMode.AUTO);
        assertEquals(turn, AssistantAgentTurn.live(41));

        String deletes = "launcherctl run tests -- 'rm -rf /sdcard/x'";
        assertEquals(LauncherctlCheck.NOBODY, turn.refuses(deletes, null, Risk.READ, () -> false));
        assertEquals(null, turn.refuses("launcherctl notify hi", null, Risk.READ, () -> false));

        com.termux.app.assistant.agent.tools.BashTool bash = new com.termux.app.assistant.agent.tools.BashTool((command, folder) -> null, null);
        JSONObject script = new JSONObject().put("command", "sh a.sh");
        turn.onCall("a", bash, script, Risk.CHANGE);
        assertEquals(null, turn.refuses("launcherctl run tests -- make", null, Risk.READ, () -> false));
        assertTrue(asked.toString(), asked.isEmpty());
        assertEquals("a yes", null, turn.refuses(deletes, null, Risk.READ, () -> false));
        word[0] = AssistantApprovals.Answer.REFUSE;
        assertEquals(LauncherctlCheck.REFUSED, turn.refuses(deletes, null, Risk.READ, () -> false));
        assertEquals(List.of(deletes, deletes), asked);
        assertEquals("the call itself goes on", AssistantJob.State.RUNNING, turn.job().steps.get(0).state);
        assertEquals(AssistantJob.State.DONE, turn.job().steps.get(1).state);
        assertEquals(AssistantJob.State.REFUSED, turn.job().steps.get(2).state);
        assertEquals("its card is red", Risk.DESTRUCTIVE, turn.job().steps.get(1).risk);
        assertEquals("also once it worked in a terminal", Risk.DESTRUCTIVE, turn.job().worksIn(1, "tests", 3).steps.get(1).risk);
        assertTrue(!turn.asksWithin());

        // Nobody answers, and the command ends meanwhile.
        word[0] = null;
        String[] late = new String[1];
        Thread waits = new Thread(() -> late[0] = turn.refuses(deletes, null, Risk.READ, () -> false));
        waits.start();
        for (long end = System.nanoTime() + 5_000_000_000L; asked.size() < 3 && System.nanoTime() < end; ) Thread.sleep(5);
        turn.onResult("a", ToolResult.ok("done"));
        waits.join(5_000);
        assertEquals(LauncherctlCheck.TOO_LATE, late[0]);

        // What its terminal's command was let do holds after the call that ran it.
        assertEquals(null, turn.refuses(deletes, null, Risk.DESTRUCTIVE, () -> false));
        assertEquals(LauncherctlCheck.NOBODY, turn.refuses(deletes, null, Risk.CHANGE, () -> false));

        // What the user said yes to covers what is no worse; "for this chat" holds for the next command as well.
        turn.onCall("b", bash, script, Risk.DESTRUCTIVE);
        assertEquals(null, turn.refuses(deletes, null, Risk.READ, () -> false));
        turn.onResult("b", ToolResult.ok("done"));
        assertEquals(3, asked.size());
        word[0] = AssistantApprovals.Answer.ALLOW_CHAT;
        turn.onCall("c", bash, script, Risk.CHANGE);
        assertEquals(null, turn.refuses(deletes, null, Risk.READ, () -> false));
        assertEquals(null, turn.refuses(deletes, null, Risk.READ, () -> false));
        assertEquals(4, asked.size());
        word[0] = AssistantApprovals.Answer.REFUSE;
        assertEquals("but not for the clipboard", LauncherctlCheck.REFUSED, turn.refuses("launcherctl clipboard paste", null, Risk.READ, () -> false));
        assertEquals(LauncherctlCheck.NEVER, turn.refuses("launcherctl root reboot bootloader", null, Risk.READ, () -> false));
        turn.end();
        assertEquals(null, AssistantAgentTurn.live(41));
    }

    /** One yes lets a chat change the launcher, with whichever tool or command; what else a command does is asked about as ever. */
    @Test
    public void oneYesCoversTheLauncherForTheChat() throws Exception {
        File dir = Files.createTempDirectory("chat").toFile();
        ToolContext context = new ToolContext(48, 2, dir, dir, () -> false, piece -> { }, new HashSet<>());
        AssistantApprovals approvals = new AssistantApprovals();
        AssistantApprovals.Answer[] word = {AssistantApprovals.Answer.RUN};
        List<AssistantJob.Step> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        com.termux.app.assistant.agent.ApprovalMode[] mode = {com.termux.app.assistant.agent.ApprovalMode.AUTO};
        AssistantAgentTurn turn = new AssistantAgentTurn(approvals, 48, 2, () -> false, job -> {
            if (job.last() == null || job.last().state != AssistantJob.State.ASKING) return;
            asked.add(job.last());
            approvals.answer(2, job.steps.size(), word[0]);
        }, () -> 0, () -> { }, () -> context).answersFor(() -> mode[0]);
        com.termux.app.assistant.agent.tools.BashTool bash = new com.termux.app.assistant.agent.tools.BashTool((command, folder) -> null, null);

        word[0] = AssistantApprovals.Answer.REFUSE;
        assertFalse(calls(turn, bash, "launcherctl look set opacity 60", context));
        word[0] = AssistantApprovals.Answer.RUN;
        assertTrue("a no is for that once", calls(turn, bash, "launcherctl look set opacity 60", context));
        assertEquals(AssistantJob.Yes.CHAT, asked.get(1).yes);
        assertEquals(2, asked.size());
        word[0] = AssistantApprovals.Answer.REFUSE;
        assertTrue(calls(turn, bash, "launcherctl config set theme.mode dark", context));
        assertTrue(calls(turn, bash, "launcherctl state restore before", context));
        turn.onCall("script", bash, new JSONObject().put("command", "sh looks.sh"), Risk.CHANGE);
        assertEquals("nor within a script", null, turn.refuses("launcherctl layout set home h.json", null, Risk.READ, () -> false));
        // In a folder of the chat's own, which the command has gone to, a drawing is the chat's and a file of settings is read.
        File drafts = new File(dir, "drafts"), elsewhere = Files.createTempDirectory("elsewhere").toFile();
        assertTrue(drafts.mkdirs());
        for (File folder : new File[] {drafts, elsewhere}) Files.write(new File(folder, "a.png").toPath(), new byte[1]);
        Files.write(new File(drafts, "dock.conf").toPath(), "bar.home.row.1 = apps".getBytes());
        Files.write(new File(drafts, "own.conf").toPath(), "assistant.ask_before = deleting_only".getBytes());
        for (String line : new String[] {"launcherctl layout picture home dock.conf a.png", "launcherctl screenshot home a.png", "launcherctl config apply dock.conf"}) {
            assertEquals(line, null, turn.refuses(line, drafts.getPath(), Risk.READ, () -> false));
        }
        turn.onResult("script", ToolResult.ok("done"));
        assertEquals(2, asked.size());
        turn.onCall("again", bash, new JSONObject().put("command", "sh looks.sh"), Risk.CHANGE);
        assertEquals("their own file", LauncherctlCheck.REFUSED, turn.refuses("launcherctl screenshot home a.png", elsewhere.getPath(), Risk.READ, () -> false));
        assertEquals("the Assistant's own", LauncherctlCheck.REFUSED, turn.refuses("launcherctl config apply own.conf", drafts.getPath(), Risk.READ, () -> false));
        turn.onResult("again", ToolResult.ok("done"));
        assertEquals(4, asked.size());

        for (String more : new String[] {"launcherctl look reset; rm -rf /sdcard/music", "launcherctl config set assistant.ask_before deleting_only", "launcherctl look reset; launcherctl clipboard paste"}) {
            assertFalse(more, calls(turn, bash, more, context));
        }
        assertEquals(7, asked.size());
        // Before every change: what it does besides is one.
        mode[0] = com.termux.app.assistant.agent.ApprovalMode.ASK;
        assertTrue(calls(turn, bash, "launcherctl look reset", context));
        assertFalse(calls(turn, bash, "launcherctl look reset; mkdir new", context));
        turn.end();
    }

    private static boolean calls(AssistantAgentTurn turn, com.termux.app.assistant.agent.AgentTool tool, String command, ToolContext context) throws Exception {
        JSONObject args = new JSONObject().put("command", command);
        Risk risk = tool.risk(args, context);
        turn.onCall(command, tool, args, risk);
        boolean may = turn.allows(tool, args, risk);
        turn.onResult(command, ToolResult.ok("done"));
        return may;
    }

    /** An agent's {@code launcherctl browser} is the Assistant's own tool: its questions, and its words in place of "click e3". */
    @Test
    public void aStepOnAWebPageIsJudgedAskedAboutAndToldAsTheAssistantsOwn() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"));
        ToolContext context = new ToolContext(43, 2, dir, dir, () -> false, piece -> { }, new HashSet<>());
        AssistantApprovals approvals = new AssistantApprovals();
        AssistantApprovals.Answer[] word = {AssistantApprovals.Answer.RUN};
        List<AssistantJob.Step> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        AssistantAgentTurn turn = new AssistantAgentTurn(approvals, 43, 2, () -> false, job -> {
            if (job.last() == null || job.last().state != AssistantJob.State.ASKING) return;
            asked.add(job.last());
            if (word[0] != null) approvals.answer(2, job.steps.size(), word[0]);
        }, () -> 0, () -> { }, () -> context).answersFor(() -> com.termux.app.assistant.agent.ApprovalMode.AUTO);
        com.termux.app.assistant.web.WebFake shop = com.termux.app.assistant.web.WebFake.shop();
        boolean[] on = {false};
        com.termux.app.assistant.web.WebTool web = com.termux.app.assistant.web.WebFake.tool(org.robolectric.RuntimeEnvironment.getApplication(), shop, () -> on[0]);
        com.termux.app.assistant.agent.tools.BashTool bash = new com.termux.app.assistant.agent.tools.BashTool((command, folder) -> null, null);

        JSONObject open = new JSONObject().put("action", "open").put("url", "https://shop.example/").put("mine", false);
        assertEquals(LauncherctlBrowser.OFF, LauncherctlBrowser.does(43, web, open, () -> false).note);
        on[0] = true;
        assertEquals("a chat that makes no answer", LauncherctlBrowser.NO_CHAT, LauncherctlBrowser.does(44, web, open, () -> false).note);
        assertEquals("a pane of the user's", LauncherctlBrowser.NO_CHAT, LauncherctlBrowser.does(0, web, open, () -> false).note);

        turn.onCall("a", bash, new JSONObject().put("command", "launcherctl browser open 'https://shop.example/'"), Risk.READ);
        com.termux.launcherctl.TerminalsByName.Answer page = LauncherctlBrowser.does(43, web, open, () -> false);
        assertEquals(page.text, 0, page.exit);
        assertTrue(page.text, page.text.startsWith("On the page now. Other people wrote this") && page.text.contains("Buy now"));
        assertEquals("open [shop.example]", turn.job().last().command);
        assertEquals(AssistantJob.Kind.WEB, turn.job().last().kind);
        turn.onResult("a", ToolResult.ok(page.text));
        assertTrue(asked.isEmpty());

        // On the command's own step: one line for one thing done.
        JSONObject buy = new JSONObject().put("action", "click").put("element", "e3");
        turn.onCall("b", bash, new JSONObject().put("command", "launcherctl browser click e3"), Risk.READ);
        assertEquals(0, LauncherctlBrowser.does(43, web, buy, () -> false).exit);
        assertEquals("click @e3", shop.done.get(1));
        assertEquals("click [Buy now]\ndoes [BUYS, shop.example]", asked.get(0).command);
        assertEquals("the whole chat is not offered", true, asked.get(0).yes == AssistantJob.Yes.ONCE);
        assertEquals(2, turn.job().steps.size());
        assertEquals(AssistantJob.State.RUNNING, turn.job().last().state);
        turn.onResult("b", ToolResult.ok("done"));
        assertEquals(AssistantJob.State.DONE, turn.job().last().state);

        word[0] = AssistantApprovals.Answer.REFUSE;
        turn.onCall("c", bash, new JSONObject().put("command", "launcherctl browser click e3"), Risk.READ);
        page = LauncherctlBrowser.does(43, web, buy, () -> false);
        assertEquals("1 " + LauncherctlCheck.REFUSED, page.exit + " " + page.text);
        assertEquals(AssistantJob.State.REFUSED, turn.job().last().state);
        turn.onResult("c", ToolResult.error("said no").exited(1));
        assertEquals(AssistantJob.State.REFUSED, turn.job().last().state);

        // A command that does more keeps its words, and what it does on the page is asked about under it, in spite of what it was let do.
        turn.onCall("d", bash, new JSONObject().put("command", "make; launcherctl browser click e3"), Risk.DESTRUCTIVE);
        assertEquals(1, LauncherctlBrowser.does(43, web, buy, () -> false).exit);
        assertEquals(5, turn.job().steps.size());
        assertEquals("make; launcherctl browser click e3", turn.job().steps.get(3).command);
        assertEquals("click [Buy now]\ndoes [BUYS, shop.example]", turn.job().last().command);

        // Nobody waits for the answer any more: nothing is done, also after a late yes.
        word[0] = null;
        java.util.concurrent.atomic.AtomicBoolean gone = new java.util.concurrent.atomic.AtomicBoolean();
        String[] late = new String[1];
        int before = asked.size();
        Thread waits = new Thread(() -> {
            try {
                late[0] = LauncherctlBrowser.does(43, web, buy, gone::get).text;
            } catch (org.json.JSONException e) {
                late[0] = String.valueOf(e);
            }
        });
        waits.start();
        for (long end = System.nanoTime() + 5_000_000_000L; asked.size() == before && System.nanoTime() < end; ) Thread.sleep(5);
        gone.set(true);
        waits.join(5_000);
        assertEquals(LauncherctlCheck.TOO_LATE, late[0]);
        assertEquals(2, shop.done.size());

        // What a page's own action takes comes as text from a shell.
        assertEquals("bad_request", LauncherctlBrowser.does(43, web, new JSONObject().put("action", "use").put("name", "add").put("args", "two"), () -> false).fields.getString("error"));
        turn.end();
    }

    /** The page may be open under the user's sign-ins: another chat's agent can say its number, or its terminal's id, as well as its own can. */
    @Test
    public void aChatsPageIsReachedByWhatOnlyItsOwnProgramsHave() throws Exception {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        File dir = new File(System.getProperty("java.io.tmpdir"));
        ToolContext context = new ToolContext(46, 2, dir, dir, () -> false, piece -> { }, new HashSet<>());
        AssistantAgentTurn turn = new AssistantAgentTurn(new AssistantApprovals(), 46, 2, () -> false, job -> { }, () -> 0, () -> { }, () -> context)
            .answersFor(() -> com.termux.app.assistant.agent.ApprovalMode.AUTO);
        String its = AssistantBash.proof(46), others = AssistantBash.proof(47);
        assertEquals("the switch is off here, so it came as far as that", LauncherctlBrowser.OFF, look(app, "assistant-46", its));
        assertEquals("a name of its own changes nothing", LauncherctlBrowser.OFF, look(app, "me", its));
        for (String proof : new String[] {null, "", "46", "assistant-46", others}) assertEquals(proof, LauncherctlBrowser.NO_CHAT, look(app, "assistant-46", proof));
        turn.end();
        // Its programs are given it, in its terminal too, and nobody else's are.
        assertTrue(AssistantBash.terminal(true, "assistant-46").contains("LAUNCHERCTL_CHAT=" + its));
        for (String who : new String[] {null, "assistant-0", "me"}) assertFalse(who, AssistantBash.terminal(true, who).toString().contains("LAUNCHERCTL_CHAT"));
    }

    private static String look(android.content.Context app, String caller, @Nullable String proof) throws Exception {
        return LauncherctlBrowser.does(app, caller, new JSONObject().put("action", "look").put("chat", proof), () -> false).note;
    }

    /** Two calls at once: the one that ends first takes no question of the other's along. */
    @Test
    public void aQuestionStandsAsLongAsOneOfTheCallsRuns() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"));
        ToolContext context = new ToolContext(45, 2, dir, dir, () -> false, piece -> { }, new HashSet<>());
        AssistantApprovals approvals = new AssistantApprovals();
        AssistantAgentTurn turn = new AssistantAgentTurn(approvals, 45, 2, () -> false, job -> {
            if (job.last() != null && job.last().state == AssistantJob.State.ASKING) approvals.answer(2, job.steps.size(), AssistantApprovals.Answer.RUN);
        }, () -> 0, () -> { }, () -> context).answersFor(() -> com.termux.app.assistant.agent.ApprovalMode.AUTO);
        turn.onCall("a", new com.termux.app.assistant.agent.tools.BashTool((command, folder) -> null, null), new JSONObject().put("command", "sh a.sh"), Risk.CHANGE);
        turn.onCall("b", new LsTool(), new JSONObject(), Risk.READ);
        turn.onResult("b", ToolResult.ok("done"));
        assertEquals(null, turn.refuses("launcherctl run tests -- 'rm -rf /sdcard/x'", null, Risk.READ, () -> false));
        turn.end();
    }

    /** A command that ends with its question open takes no other question of the answer's along. */
    @Test
    public void aQuestionStandsWhenTheOneBeforeItIsGivenUp() throws Exception {
        AssistantApprovals approvals = new AssistantApprovals();
        java.util.concurrent.atomic.AtomicBoolean over = new java.util.concurrent.atomic.AtomicBoolean();
        approvals.open(9, 1);
        Thread first = new Thread(() -> approvals.await(41, -2, 9, over::get));
        first.start();
        while (first.getState() != Thread.State.TIMED_WAITING) Thread.sleep(1);
        approvals.open(9, 2);
        over.set(true);
        first.join(5_000);
        assertTrue("its buttons still work", approvals.answer(9, 2, AssistantApprovals.Answer.RUN));
    }

    /** Judged twice, a command that hides nothing comes out the same: else the user would be asked about it twice. */
    @Test
    public void theWordsOfAPlainCommandAreJudgedAsTheCommandWas() {
        for (String command : new String[] {"run tests -- make test", "run t --timeout 5m -- 'cd app && rm -rf build'", "start web --cwd /x -- npm run dev",
            "pane open --title x -- rm -rf build", "window open -- htop -d 5", "notify --title 'a b' \"it's done\"", "send web 'rm -rf ~/x'", "launch maps",
            "config set theme.mode dark", "settings set assistant.ask_before never", "clipboard copy 'a\nb'", "wallpaper set a.jpg", "root lock", "show 2"}) {
            com.termux.app.assistant.agent.tools.BashRiskWords words = new com.termux.app.assistant.agent.tools.BashRiskWords(command);
            for (boolean inFolder : new boolean[] {true, false}) {
                assertEquals(command, com.termux.app.assistant.agent.tools.BashRisk.of("launcherctl " + command, inFolder),
                    com.termux.app.assistant.agent.tools.BashRisk.of(LauncherctlCheck.line(words.list), inFolder));
            }
        }
    }

    private static AssistantMessage said(long id, String role, String text, String state) {
        return new AssistantMessage(id, 1, role, text, state, null, 0);
    }

    /** The last message the model is sent. */
    private static String lastSent(Map<Long, List<String>> steps, AssistantMessage... history) throws Exception {
        JSONArray sent = AssistantAgentTurn.transcript(List.of(history), steps).fit(100_000, 0, "m").messages;
        return sent.getJSONObject(sent.length() - 1).getString("content");
    }

    private static final String WHICH = "{\"question\":\"Which?\",\"options\":[\"Vim\",\"Nano\"]}";

    /** Asks {@link #WHICH}, does {@code then} once it stands, and gives what came of it and the step it left. */
    private static String chosen(AssistantApprovals approvals, java.util.concurrent.atomic.AtomicBoolean stopped,
                                 java.util.concurrent.atomic.AtomicBoolean said, Runnable then) throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"));
        ToolContext context = new ToolContext(1, 2, dir, dir, () -> false, piece -> { }, new HashSet<>());
        AssistantAgentTurn turn = new AssistantAgentTurn(approvals, 1, 2, stopped::get, job -> { }, () -> 0, () -> { }, () -> context).hears(said::get);
        com.termux.app.assistant.agent.tools.AskTool tool = new com.termux.app.assistant.agent.tools.AskTool(in -> turn.choice());
        turn.onCall("a", tool, new JSONObject(WHICH), Risk.READ);
        assertFalse("not before it stands", approvals.choose(2, 1, "Vim"));
        ToolResult[] result = new ToolResult[1];
        Thread runs = new Thread(() -> result[0] = tool.run(new JSONObject(), context));
        runs.start();
        long end = System.nanoTime() + 5_000_000_000L;
        while (turn.job().last().state != AssistantJob.State.ASKING && System.nanoTime() < end) Thread.sleep(5);
        assertEquals(AssistantJob.State.ASKING, turn.job().last().state);
        then.run();
        runs.join(5000);
        turn.onResult("a", result[0]);
        AssistantJob.Step step = AssistantJob.fromJson(turn.job().toJson()).last();
        assertEquals(AssistantJob.Kind.CHOICE, step.kind);
        assertEquals("Which?", step.question());
        assertEquals(List.of("Vim", "Nano"), step.choices());
        return result[0].text + " | " + step.state + " " + step.output;
    }

    @Test
    public void theUserChoosesOrSaysItOrStops() throws Exception {
        java.util.concurrent.atomic.AtomicBoolean no = new java.util.concurrent.atomic.AtomicBoolean(), yes = new java.util.concurrent.atomic.AtomicBoolean();
        AssistantApprovals approvals = new AssistantApprovals();
        assertEquals("The user chose: Nano | DONE Nano", chosen(approvals, no, no, () -> {
            assertFalse("a step that is not asked about", approvals.choose(2, 5, "Vim"));
            assertTrue(approvals.choose(2, 1, "Nano"));
            assertFalse("a second tap", approvals.choose(2, 1, "Vim"));
        }));
        assertFalse("answered", approvals.choose(2, 1, "Vim"));
        assertEquals("The user answers in their own words: read their next message. | DONE ", chosen(approvals, no, yes, () -> yes.set(true)));
        yes.set(false);
        String none = chosen(approvals, yes, no, () -> yes.set(true));
        assertTrue(none, none.endsWith(" | REFUSED "));
    }

    /** The path is where the file is, wherever the chat works later on. */
    @Test
    public void aStepThatWritesAFileKeepsItsPath() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"));
        ToolContext context = new ToolContext(1, 2, dir, dir, () -> false, piece -> { }, new HashSet<>());
        AssistantAgentTurn turn = new AssistantAgentTurn(new AssistantApprovals(), 1, 2, () -> false, job -> { }, () -> 0, () -> { }, () -> context);
        turn.onCall("a", new com.termux.app.assistant.agent.tools.WriteTool(), new JSONObject().put("path", "none/new.txt").put("content", "a\nb\n"), Risk.CHANGE);
        turn.onResult("a", ToolResult.ok("Written."));
        turn.onCall("b", new LsTool(), new JSONObject(), Risk.READ);
        turn.onResult("b", ToolResult.ok("done"));
        List<AssistantJob.Change> changes = AssistantJob.fromJson(turn.job().toJson()).changes();
        assertEquals(1, changes.size());
        assertEquals(new File(dir, "none/new.txt").getPath() + " +2 -0", changes.get(0).path + " +" + changes.get(0).plus + " -" + changes.get(0).minus);
    }
}
