package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Several calls of one reply that only read. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantParallelToolsTest extends AgentHarness {
    /** Both calls must be running for either to end. */
    private final CountDownLatch both = new CountDownLatch(2);
    private final List<String> ran = Collections.synchronizedList(new ArrayList<>());
    private Runnable inPeek = () -> { };

    /** {@code peek} reads and may run beside others; {@code poke} changes. */
    private AgentTool tool(String name, Risk risk, boolean beside) {
        return new AgentTool() {
            @NonNull @Override public String name() { return name; }
            @NonNull @Override public String description() { return name; }
            @NonNull @Override public JSONObject parameters() { return new JSONObject(); }
            @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) { return risk; }
            @Override public boolean parallelSafe() { return beside; }
            @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) throws Exception {
                String n = args.optString("n");
                if (args.optBoolean("meet")) {
                    both.countDown();
                    if (!both.await(10, TimeUnit.SECONDS)) return ToolResult.error("alone");
                    // The first to be called ends last.
                    if (n.equals("1")) Thread.sleep(50);
                }
                ran.add(name + n);
                inPeek.run();
                if (args.optBoolean("fail")) throw new IllegalStateException("broke " + n);
                return ToolResult.ok("got " + n);
            }
        };
    }

    @Override ToolRegistry tools() {
        return new ToolRegistry().add(tool("peek", Risk.READ, true)).add(tool("poke", Risk.CHANGE, true));
    }

    private AssistantJob job() {
        return AssistantJob.fromJson(answer().job);
    }

    @Test
    public void theyRunAtOnceAndTheirResultsStandInTheOrderOfTheCalls() throws Exception {
        replies.add(calls("peek", "{\"n\":\"1\",\"meet\":true}", "peek", "{\"n\":\"2\",\"meet\":true,\"fail\":true}",
            "nothing", "{}"));
        replies.add(says("Done."));

        engine.send(chat, "look");

        assertEquals(List.of("peek2", "peek1"), ran);
        List<String> sent = sent(1);
        assertEquals("tool: got 1", sent.get(2));
        assertEquals("tool: broke 2", sent.get(3));
        assertTrue(sent.get(4).contains("no tool named nothing"));
        assertEveryCallHasOneResult(1);
        assertEquals(2, job().steps.size());
        assertEquals("", job().steps.get(0).output);
        assertEquals("broke 2", job().steps.get(1).output);
        assertEquals(AssistantJob.State.DONE, job().steps.get(0).state);
        assertEquals(Integer.valueOf(1), job().steps.get(1).exitCode);
        assertEquals(null, job().steps.get(0).exitCode);
    }

    @Test
    public void oneThatChangesMakesThemGoOneAfterAnother() throws Exception {
        replies.add(calls("peek", "{\"n\":\"1\"}", "poke", "{\"n\":\"2\"}", "peek", "{\"n\":\"3\"}"));
        replies.add(says("Done."));

        engine.send(chat, "look and change");

        assertEquals(List.of("peek1", "poke2", "peek3"), ran);
        assertEveryCallHasOneResult(1);
    }

    @Test
    public void stopEndsAllOfThemAndEveryCallStillHasItsResult() throws Exception {
        inPeek = () -> engine.stop(chat);
        replies.add(calls("peek", "{\"n\":\"1\"}", "peek", "{\"n\":\"2\"}", "peek", "{\"n\":\"3\"}", "peek", "{\"n\":\"4\"}",
            "peek", "{\"n\":\"5\"}", "peek", "{\"n\":\"6\"}"));

        engine.send(chat, "look");

        assertEquals(AssistantMessage.STATE_STOPPED, answer().state);
        for (AssistantJob.Step step : job().steps) assertTrue(step.state.name(), step.state == AssistantJob.State.STOPPED
            || step.state == AssistantJob.State.DONE);
        replies.add(says("Again."));
        engine.send(chat, "go on");
        assertEveryCallHasOneResult(1);
    }
}
