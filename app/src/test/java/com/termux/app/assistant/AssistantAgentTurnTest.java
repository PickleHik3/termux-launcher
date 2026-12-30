package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.app.assistant.agent.tools.LsTool;
import com.termux.app.assistant.agent.tools.PlanTool;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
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

    @Test
    public void theChecklistIsAStepOfItsOwnKindAndIsNotCountedBesideWork() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"));
        ToolContext context = new ToolContext(1, 2, dir, dir, () -> false, piece -> { }, new HashSet<>());
        AssistantAgentTurn turn = new AssistantAgentTurn(new AssistantApprovals(), 1, 2, () -> false, job -> { }, () -> 0, () -> { }, () -> context);
        turn.onCall("a", new PlanTool(), new JSONObject("{\"plan\":[{\"step\":\"Look\",\"status\":\"in_progress\"}]}"), Risk.READ);
        turn.onResult("a", ToolResult.ok("Plan updated."));
        assertEquals(1, turn.job().counted());
        turn.onCall("b", new LsTool(), new JSONObject(), Risk.READ);
        turn.onResult("b", ToolResult.ok("done"));
        turn.onCall("c", new LsTool(), new JSONObject(), Risk.READ);
        turn.onResult("c", ToolResult.ok("done"));
        AssistantJob kept = AssistantJob.fromJson(turn.job().toJson());
        assertEquals("1/1 Look\n●\tLook", kept.plan().command);
        assertEquals(AssistantJob.State.DONE, kept.plan().state);
        assertEquals("", kept.plan().output);
        assertEquals(2, kept.counted());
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

    private static AssistantMessage said(long id, String role, String text, String state) {
        return new AssistantMessage(id, 1, role, text, state, null, 0);
    }

    /** The last message the model is sent. */
    private static String lastSent(Map<Long, List<String>> steps, AssistantMessage... history) throws Exception {
        JSONArray sent = AssistantAgentTurn.transcript(List.of(history), steps).fit(100_000, 0, "m").messages;
        return sent.getJSONObject(sent.length() - 1).getString("content");
    }
}
