package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.app.assistant.agent.tools.LsTool;
import com.termux.app.assistant.agent.tools.PlanTool;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.HashSet;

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
}
