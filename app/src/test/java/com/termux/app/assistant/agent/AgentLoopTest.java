package com.termux.app.assistant.agent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.ai.FeatureRequest;
import com.termux.ai.TaiRemoteClient;
import com.termux.app.assistant.ChatTransport;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/** The loop against a model that says what the test wrote for it. */
public class AgentLoopTest {
    /** What the model replies, one entry a request: a String is words, a JSONObject[] its chunks. */
    private final List<Object> replies = new ArrayList<>();
    private final List<JSONObject> bodies = new ArrayList<>();
    private final List<String> ran = new ArrayList<>();
    private final List<String> asked = new ArrayList<>();
    private final Set<String> activated = new HashSet<>();
    private final AtomicBoolean stopped = new AtomicBoolean();
    private final AgentTranscript transcript = new AgentTranscript();
    private boolean allow = true;
    private ToolRegistry tools;
    private AgentLoop loop;
    private ToolContext context;

    @Before
    public void setUp() {
        tools = new ToolRegistry().add(tool("look", Risk.READ, false)).add(tool("make", Risk.CHANGE, false))
            .add(tool("over", Risk.OVERWRITE, false)).add(tool("wipe", Risk.DESTRUCTIVE, false))
            .add(tool("root", Risk.ALWAYS, false)).add(tool("rare", Risk.READ, true)).add(tool("brick", Risk.NEVER, true));
        ChatTransport transport = (body, sink) -> {
            bodies.add(new JSONObject(body));
            Object reply = replies.remove(0);
            return new ChatTransport.Call() {
                @Override public void cancel() { }

                @Override public void await() throws Exception {
                    if (reply instanceof FeatureRequest.Event) {
                        sink.onEvent((FeatureRequest.Event) reply);
                    } else if (reply instanceof String) {
                        sink.onEvent(FeatureRequest.Event.of(chunk(new JSONObject().put("content", reply))));
                    } else {
                        for (JSONObject delta : (JSONObject[]) reply) sink.onEvent(FeatureRequest.Event.of(chunk(delta)));
                    }
                    sink.onEvent(FeatureRequest.Event.done());
                }
            };
        };
        loop = new AgentLoop(transport, transport, tools);
        loop.retryMs = 1;
        File dir = new File(System.getProperty("java.io.tmpdir"));
        context = new ToolContext(1, 2, dir, dir, stopped::get, piece -> { }, activated);
    }

    private AgentTool tool(String name, Risk risk, boolean deferred) {
        return new AgentTool() {
            @NonNull @Override public String name() { return name; }
            @NonNull @Override public String description() { return name + " things"; }
            @NonNull @Override public JSONObject parameters() throws JSONException {
                return new JSONObject().put("type", "object");
            }
            @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) { return risk; }
            @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) {
                ran.add(name + args);
                if (args.has("stop")) stopped.set(true);
                if (args.has("fail")) throw new IllegalStateException("it broke");
                return ToolResult.ok(name + " done");
            }
            @Override public boolean deferred() { return deferred; }
        };
    }

    private static JSONObject chunk(JSONObject delta) throws JSONException {
        return new JSONObject().put("choices", new JSONArray().put(delta.has("cut")
            ? new JSONObject().put("delta", new JSONObject()).put("finish_reason", "length") : new JSONObject().put("delta", delta)));
    }

    /** A reply that calls {@code name}, its arguments split in two pieces as a stream sends them. */
    private static JSONObject[] calls(String... nameAndArgs) throws JSONException {
        List<JSONObject> chunks = new ArrayList<>();
        for (int i = 0; i < nameAndArgs.length; i += 2) {
            String args = nameAndArgs[i + 1];
            int half = args.length() / 2;
            chunks.add(new JSONObject().put("tool_calls", new JSONArray().put(new JSONObject().put("index", i / 2)
                .put("id", "c" + i).put("function", new JSONObject().put("name", nameAndArgs[i]).put("arguments", args.substring(0, half))))));
            chunks.add(new JSONObject().put("tool_calls", new JSONArray().put(new JSONObject().put("index", i / 2)
                .put("function", new JSONObject().put("arguments", args.substring(half))))));
        }
        return chunks.toArray(new JSONObject[0]);
    }

    private String model = "m";
    private Runnable whenAsked = () -> { };
    private int window = 100_000;
    private AgentCompaction.Settings compaction = AgentCompaction.Settings.DEFAULT;
    private Map<String, Object> options = Map.of();

    private AgentLoop.Outcome run(ApprovalMode mode, int steps) {
        return loop.run(new AgentLoop.Request(() -> model, "SYSTEM", window, steps, mode, compaction, options), transcript, context,
            (tool, args, risk) -> {
                asked.add(tool.name());
                whenAsked.run();
                return allow;
            }, new AgentLoop.Listener() { });
    }

    private JSONArray sent(int request) throws JSONException {
        return bodies.get(request).getJSONArray("messages");
    }

    private static FeatureRequest.Event error(int status, String code, String mark, Object value) throws JSONException {
        return FeatureRequest.Event.of(new JSONObject().put("error", new JSONObject().put("code", code).put("message", "refused"))
            .put("tai", new JSONObject().put("remote", true).put("_statusCode", status).put(mark, value)));
    }

    @Test
    public void aRequestThatFailedInPassingIsSentAgainThreeTimesAtMost() throws Exception {
        FeatureRequest.Event broken = error(502, "server_error", TaiRemoteClient.PASSING, true);
        // The model's call as Groq says it could not be read, and as other services pass it on.
        FeatureRequest.Event lost = error(400, "tool_use_failed", TaiRemoteClient.FAILED_GENERATION, "{\"name\":\"look\",");
        String leaked = "<|start|>assistant<|channel|>commentary to=functions.look <|message|>{}<|call|>";
        transcript.addUser("look around");
        replies.addAll(List.of(broken, lost, leaked, calls("look", "{}"), broken, "All clear."));
        assertEquals(AgentLoop.End.ANSWERED, run(ApprovalMode.AUTO, 10).end);
        assertEquals(1, ran.size());
        assertEquals(sent(0).toString(), sent(3).toString());
        assertFalse(sent(5).toString().contains("<|call|>"));

        transcript.addUser("and now?");
        replies.addAll(List.of(broken, broken, broken, broken));
        assertEquals(AgentLoop.End.FAILED, run(ApprovalMode.AUTO, 10).end);
        assertTrue(replies.isEmpty());
    }

    @Test
    public void aLostNetworkFailsAFirstRequestAtOnceAndIsWaitedOutInTheMiddleOfWork() throws Exception {
        FeatureRequest.Event offline = error(502, "remote_unreachable", "ok", false);
        transcript.addUser("look around");
        replies.add(offline);
        assertEquals(AgentLoop.End.FAILED, run(ApprovalMode.AUTO, 10).end);

        replies.addAll(List.of(calls("look", "{}"), offline, "All clear."));
        assertEquals(AgentLoop.End.ANSWERED, run(ApprovalMode.AUTO, 10).end);
    }

    @Test
    public void aCallsResultGoesBackAndTheChatKeepsBoth() throws Exception {
        transcript.addUser("look around");
        replies.add(calls("look", "{\"at\":\"here\"}"));
        replies.add("All clear.");

        AgentLoop.Outcome outcome = run(ApprovalMode.AUTO, 10);

        assertEquals(AgentLoop.End.ANSWERED, outcome.end);
        assertTrue(outcome.worked);
        assertEquals(List.of("look{\"at\":\"here\"}"), ran);
        JSONArray second = sent(1);
        assertEquals("SYSTEM", second.getJSONObject(0).getString("content"));
        assertEquals("look", second.getJSONObject(2).getJSONArray("tool_calls").getJSONObject(0).getJSONObject("function").getString("name"));
        assertEquals("c0", second.getJSONObject(3).getString("tool_call_id"));
        assertEquals("look done", second.getJSONObject(3).getString("content"));

        // The next question carries what the tool was asked and what it returned.
        transcript.addUser("and now?");
        replies.add("Still clear.");
        run(ApprovalMode.AUTO, 10);
        assertEquals("look done", sent(2).getJSONObject(3).getString("content"));
        assertEquals("and now?", sent(2).getJSONObject(5).getString("content"));
    }

    @Test
    public void whatTheModelThoughtGoesBackToItAndToNoOther() throws Exception {
        transcript.addUser("go");
        JSONObject signature = new JSONObject().put("google", new JSONObject().put("thought_signature", "SIGN"));
        JSONObject[] call = calls("look", "{}");
        call[0].getJSONArray("tool_calls").getJSONObject(0).put("extra_content", signature);
        replies.add(new JSONObject[] {new JSONObject().put("reasoning_content", "Let me ").put("reasoning", "Let me "),
            new JSONObject().put("content", JSONObject.NULL).put("reasoning_content", "look."), call[0], call[1]});
        replies.add(new JSONObject[] {
            new JSONObject().put("reasoning", "So").put("reasoning_details", new JSONArray().put(
                new JSONObject().put("type", "reasoning.text").put("index", 0).put("text", "So"))),
            new JSONObject().put("reasoning", " it is.").put("reasoning_details", new JSONArray().put(
                new JSONObject().put("type", "reasoning.text").put("index", 0).put("text", " it is.").put("signature", "S"))
                .put(new JSONObject().put("type", "reasoning.encrypted").put("index", 1).put("data", "D"))),
            new JSONObject().put("content", "All clear.")});
        run(ApprovalMode.AUTO, 10);

        JSONObject asked = sent(1).getJSONObject(2);
        assertEquals("Let me look.", asked.getString("reasoning_content"));
        assertFalse("one name, not both", asked.has("reasoning"));
        assertEquals(signature.toString(), asked.getJSONArray("tool_calls").getJSONObject(0).getJSONObject("extra_content").toString());

        transcript.addUser("and now?");
        replies.add("Still clear.");
        run(ApprovalMode.AUTO, 10);
        JSONObject answered = sent(2).getJSONObject(4);
        assertFalse("the details say it all", answered.has("reasoning"));
        JSONArray details = answered.getJSONArray("reasoning_details");
        assertEquals("pieces of one are joined", 2, details.length());
        assertEquals("So it is.", details.getJSONObject(0).getString("text"));
        assertEquals("S", details.getJSONObject(0).getString("signature"));
        assertEquals("D", details.getJSONObject(1).getString("data"));

        String other = transcript.fit(100_000, 0, "another").messages.toString();
        assertTrue(other, other.contains("All clear."));
        for (String thought : new String[] {"reasoning", "SIGN", "So it is"}) assertFalse(other, other.contains(thought));
    }

    /** A card can wait long: what one model thought must not go to the one that takes over, nor be kept as the other's. */
    @Test
    public void aModelChosenWhileACardWaitsGoesOnWithItsOwnThoughts() throws Exception {
        transcript.addUser("go");
        whenAsked = () -> model = "other";
        JSONObject[] first = calls("wipe", "{}"), second = calls("look", "{}");
        replies.add(new JSONObject[] {new JSONObject().put("reasoning", "The first's."), first[0], first[1]});
        replies.add(new JSONObject[] {new JSONObject().put("reasoning", "The other's."), second[0], second[1]});
        replies.add("Done.");
        run(ApprovalMode.AUTO, 10);

        assertEquals("m other other", bodies.get(0).getString("model") + " " + bodies.get(1).getString("model") + " "
            + bodies.get(2).getString("model"));
        assertFalse(sent(1).toString().contains("The first's."));
        assertEquals("The other's.", sent(2).getJSONObject(4).getString("reasoning"));
    }

    @Test
    public void theModeDecidesWhatIsAskedAndANoIsToldToTheModel() throws Exception {
        String[] all = {"look", "{}", "make", "{}", "over", "{}", "wipe", "{}", "root", "{}"};
        Object[][] modes = {{ApprovalMode.ASK, List.of("make", "over", "wipe", "root")},
            {ApprovalMode.AUTO, List.of("over", "wipe", "root")}, {ApprovalMode.FULL, List.of("wipe", "root")}};
        for (Object[] mode : modes) {
            asked.clear();
            transcript.addUser("go");
            replies.add(calls(all));
            replies.add("Done.");
            run((ApprovalMode) mode[0], 10);
            assertEquals(mode[1], asked);
        }

        ran.clear();
        allow = false;
        replies.add(calls("wipe", "{}"));
        replies.add("I wanted to wipe.");
        transcript.addUser("once more");
        run(ApprovalMode.FULL, 10);
        assertTrue(ran.isEmpty());
        JSONArray last = sent(bodies.size() - 1);
        assertEquals(AgentLoop.DENIED, last.getJSONObject(last.length() - 1).getString("content"));
    }

    /** Not even the mode that asks least, or a user who would say yes, lets it run. */
    @Test
    public void whatIsNeverRunIsNeitherAskedAboutNorRun() throws Exception {
        activated.add("brick");
        for (ApprovalMode mode : ApprovalMode.values()) {
            transcript.addUser("go");
            replies.add(calls("brick", "{}"));
            replies.add("Run it yourself.");
            run(mode, 10);
            JSONArray last = sent(bodies.size() - 1);
            assertEquals(AgentLoop.NEVER, last.getJSONObject(last.length() - 1).getString("content"));
        }
        assertTrue(asked.isEmpty());
        assertTrue(ran.isEmpty());
    }

    @Test
    public void whatTheModelGetsWrongIsToldToItNotThrown() throws Exception {
        transcript.addUser("go");
        replies.add(calls("nothing", "{}", "look", "{not json", "look", "{\"fail\":1}", "rare", "{}"));
        replies.add("Sorry.");

        assertEquals(AgentLoop.End.ANSWERED, run(ApprovalMode.FULL, 10).end);

        JSONArray second = sent(1);
        assertTrue(second.getJSONObject(3).getString("content").contains("no tool named nothing. You have: look, make, over, wipe, root."));
        assertTrue(second.getJSONObject(4).getString("content").contains("not valid JSON"));
        assertEquals("it broke", second.getJSONObject(5).getString("content"));
        // A deferred tool nobody brought in cannot be called, and is not offered.
        assertTrue(second.getJSONObject(6).getString("content").contains("no tool named rare"));
        assertEquals(5, bodies.get(0).getJSONArray("tools").length());
    }

    @Test
    public void aToolBroughtInIsOfferedFromTheNextRequest() throws Exception {
        transcript.addUser("go");
        activated.add("rare");
        replies.add("ok");
        run(ApprovalMode.AUTO, 10);
        assertEquals(6, bodies.get(0).getJSONArray("tools").length());
    }

    @Test
    public void stoppedInAStepEveryCallStillHasAResult() throws Exception {
        transcript.addUser("go");
        replies.add(calls("look", "{\"stop\":1}", "wipe", "{}"));

        assertEquals(AgentLoop.End.STOPPED, run(ApprovalMode.FULL, 10).end);

        assertEquals(1, ran.size());
        JSONArray kept = transcript.fit(100_000, 0, "m").messages;
        assertEquals(4, kept.length());
        assertEquals(AgentLoop.STOPPED, kept.getJSONObject(3).getString("content"));
    }

    @Test
    public void outOfStepsItIsAskedOnceMoreWithNoToolsAndSaysWhereItStands() throws Exception {
        transcript.addUser("go");
        replies.add(calls("look", "{\"n\":1}"));
        replies.add(calls("look", "{\"n\":2}"));
        replies.add("Half done.");

        assertEquals(AgentLoop.End.OUT_OF_STEPS, run(ApprovalMode.AUTO, 2).end);

        assertFalse(bodies.get(2).has("tools"));
        assertEquals(2, ran.size());
    }

    @Test
    public void aChatGrownPastTheWindowHasItsOlderPartSummedUpAndReadsTheSameWhenPutTogetherAgain() throws Exception {
        window = 12_000;
        List<JSONObject> kept = new ArrayList<>();
        transcript.addUser("first question " + "a".repeat(15000));
        kept.add(new JSONObject().put("role", "user").put("content", "first question " + "a".repeat(15000)));
        transcript.keepWith(kept::add);
        replies.add("First answer " + "b".repeat(15000));
        run(ApprovalMode.AUTO, 10);
        transcript.addUser("second question");
        kept.add(new JSONObject().put("role", "user").put("content", "second question"));
        // Past the window now: the first request is the summary's, then the answer is made.
        replies.add("## Goal\nThe user asked a first question.");
        replies.add(calls("look", "{}"));
        replies.add("Second answer.");

        assertEquals(AgentLoop.End.ANSWERED, run(ApprovalMode.AUTO, 10).end);

        JSONObject asked = bodies.get(1);
        assertFalse(asked.has("tools"));
        assertTrue(asked.getJSONArray("messages").getJSONObject(1).getString("content").contains("[User]\nfirst question"));
        JSONArray after = sent(3);
        assertTrue(after.getJSONObject(1).getString("content").startsWith(AgentCompaction.SUMMARY + "## Goal"));
        assertTrue(after.getJSONObject(1).getString("content").endsWith("second question"));
        assertEquals("look done", after.getJSONObject(3).getString("content"));
        assertFalse(after.toString().contains("bbbbbbbb"));

        // Put together again from what was kept, it is the same chat.
        AgentTranscript again = new AgentTranscript();
        for (JSONObject each : kept) again.addKept(each);
        again.keepWith(null);
        assertEquals(transcript.fit(100_000, 0, "m").messages.toString(), again.fit(100_000, 0, "m").messages.toString());
    }

    @Test
    public void theUsersOwnLengthSumsAChatUpLongBeforeTheWindowIsFull() throws Exception {
        compaction = new AgentCompaction.Settings(true, 16_384, 20_000, 6000);
        transcript.addUser("first question " + "a".repeat(15000));
        replies.add("First answer " + "b".repeat(15000));
        run(ApprovalMode.AUTO, 10);
        transcript.addUser("second question");
        replies.add("A summary.");
        replies.add("Second answer.");

        run(ApprovalMode.AUTO, 10);

        assertTrue(sent(2).getJSONObject(1).getString("content").startsWith(AgentCompaction.SUMMARY + "A summary."));

        // Switched off, nothing is summed up.
        compaction = new AgentCompaction.Settings(false, 16_384, 20_000, 6000);
        transcript.addUser("third " + "c".repeat(30000));
        replies.add("Third answer.");
        run(ApprovalMode.AUTO, 10);
        assertEquals(4, bodies.size());
    }

    @Test
    public void aRequestRefusedAsTooLongIsSummedUpAndSentOnceMore() throws Exception {
        transcript.addUser("first question " + "a".repeat(15000));
        replies.add("First answer " + "b".repeat(15000));
        run(ApprovalMode.AUTO, 10);
        transcript.addUser("second question");
        replies.add(FeatureRequest.Event.error("invalid_request_error", "This model's maximum context length is 4096 tokens."));
        replies.add("A summary.");
        replies.add("Second answer.");

        assertEquals(AgentLoop.End.ANSWERED, run(ApprovalMode.AUTO, 10).end);
        assertTrue(sent(3).getJSONObject(1).getString("content").startsWith(AgentCompaction.SUMMARY + "A summary."));

        // Only once: a service that goes on refusing ends the answer.
        transcript.addUser("third");
        replies.add(FeatureRequest.Event.error("invalid_request_error", "maximum context length"));
        replies.add(FeatureRequest.Event.error("invalid_request_error", "maximum context length"));
        assertEquals(AgentLoop.End.FAILED, run(ApprovalMode.AUTO, 10).end);
    }

    @Test
    public void aFailedRequestEndsItWithTheErrorAndTheChatStaysWhole() throws Exception {
        transcript.addUser("go");
        replies.add(calls("look", "{}"));
        replies.add(FeatureRequest.Event.error("server_busy", "busy"));

        AgentLoop.Outcome outcome = run(ApprovalMode.AUTO, 10);

        assertEquals(AgentLoop.End.FAILED, outcome.end);
        assertEquals(3, transcript.fit(100_000, 0, "m").messages.length());
    }

    @Test
    public void whatTheUserSetForTheModelGoesWithEachRequestAndNothingElseDoes() throws Exception {
        transcript.addUser("look");
        replies.add("Yes.");
        run(ApprovalMode.AUTO, 10);
        assertFalse(bodies.get(0).has("temperature"));
        assertFalse(bodies.get(0).has("reasoning_effort"));

        options = Map.of("temperature", 0.2, "reasoning_effort", "high");
        transcript.addUser("again");
        replies.add(calls("look", "{}"));
        replies.add("Yes.");
        run(ApprovalMode.AUTO, 10);
        for (int i = 1; i < 3; i++) {
            assertEquals(0.2, bodies.get(i).getDouble("temperature"), 0);
            assertEquals("high", bodies.get(i).getString("reasoning_effort"));
        }
    }

    private static JSONObject[] cut(JSONObject... chunks) throws JSONException {
        JSONObject[] all = java.util.Arrays.copyOf(chunks, chunks.length + 1);
        all[chunks.length] = new JSONObject().put("cut", true);
        return all;
    }

    /** A call that lost its end could write half a file. */
    @Test
    public void aCallThatWasCutOffIsNotRunAndTheModelHearsWhy() throws Exception {
        transcript.addUser("go");
        replies.add(cut(calls("make", "{\"a\":1}")));
        replies.add(calls("make", "{\"a\":2}"));
        replies.add("Done.");
        assertEquals(AgentLoop.End.ANSWERED, run(ApprovalMode.AUTO, 10).end);
        assertEquals(List.of("make{\"a\":2}"), ran);
        assertEquals(AgentLoop.CUT_OFF, sent(1).getJSONObject(3).getString("content"));

        ran.clear();
        transcript.addUser("again");
        for (int i = 0; i < 3; i++) replies.add(cut(calls("make", "{}")));
        assertEquals(AgentLoop.End.CUT_OFF, run(ApprovalMode.AUTO, 10).end);
        assertTrue(ran.isEmpty());
        // The chat is whole for the next question.
        transcript.addUser("go on");
        replies.add("Yes.");
        assertEquals(AgentLoop.End.ANSWERED, run(ApprovalMode.AUTO, 10).end);
    }

    @Test
    public void anAnswerThatWasCutOffSaysSoAndKeepsItsWords() throws Exception {
        transcript.addUser("go");
        replies.add(cut(new JSONObject().put("content", "Half an")));
        assertEquals(AgentLoop.End.CUT_OFF, run(ApprovalMode.AUTO, 10).end);
        assertTrue(transcript.fit(100_000, 0, "m").messages.toString().contains("Half an"));
    }

    @Test
    public void anAnswerThatOnlySpeaksOfACallsMarkupIsNotAskedAgain() throws Exception {
        String[] answers = {
            "Harmony marks a channel with <|channel|> and names the tool as to=functions.look in its header.",
            "A raw reply looks so:\n```\n<|start|>assistant<|channel|>commentary to=functions.look <|message|>{}<|call|>\n```",
            "The call ends with `<|call|>`",
        };
        for (String answer : answers) {
            bodies.clear();
            transcript.addUser("what is it?");
            replies.add(answer);
            assertEquals(AgentLoop.End.ANSWERED, run(ApprovalMode.AUTO, 10).end);
            assertEquals(answer, 1, bodies.size());
        }
        String[] leaked = {
            "assistantcommentary to=functions.look code{\"a\":1}",
            "to=functions.look {}",
            "<|channel|>analysis<|message|>I should look.<|end|><|start|>assistant<|channel|>commentary to=functions.look<|message|>{}<|call|>",
            "{\"a\":1}<|call|>",
        };
        for (String reply : leaked) {
            bodies.clear();
            transcript.addUser("look");
            replies.addAll(List.of(reply, "Done."));
            assertEquals(AgentLoop.End.ANSWERED, run(ApprovalMode.AUTO, 10).end);
            assertEquals(reply, 2, bodies.size());
        }
    }

    @Test
    public void whatAServiceCountedOfAChangedRequestIsNotTheChatsLength() throws Exception {
        transcript.addUser("hi");
        replies.add(FeatureRequest.Event.of(chunk(new JSONObject().put("content", "Hello."))
            .put("usage", new JSONObject().put("prompt_tokens", 100).put("completion_tokens", 5).put("total_tokens", 105))));
        AgentHooks changes = new AgentHooks() {
            @NonNull @Override public JSONObject payload(@NonNull JSONObject body) {
                try {
                    return new JSONObject(body.toString()).put("temperature", 0);
                } catch (JSONException e) {
                    throw new IllegalStateException(e);
                }
            }
        };
        loop.run(new AgentLoop.Request(() -> "m", "s", 100_000, 10, ApprovalMode.AUTO, AgentCompaction.Settings.DEFAULT, Map.of()),
            transcript, context, (tool, args, risk) -> true, new AgentLoop.Listener() { }, changes);
        assertFalse(transcript.measured());
    }

    private static final String PLAN = "{\"plan\":[{\"step\":\"Look\",\"status\":\"completed\"},{\"step\":\"Build\",\"status\":\"in_progress\"}]}";
    private static final String DONE = "{\"plan\":[{\"step\":\"Look\",\"status\":\"completed\"},{\"step\":\"Build\",\"status\":\"completed\"}]}";
    private static final String STANDS = "[Your plan, as you last sent it with update_plan]\n- completed: Look\n- in_progress: Build";

    private static int count(String text, String part) {
        return text.split(java.util.regex.Pattern.quote(part), -1).length - 1;
    }

    @Test
    public void aPlanOutlivesTheSummariesOfTheChatWordForWordUntilItIsDone() throws Exception {
        tools.add(new com.termux.app.assistant.agent.tools.PlanTool());
        window = 12_000;
        List<JSONObject> kept = new ArrayList<>();
        transcript.keepWith(kept::add);
        String[] questions = {"build it " + "a".repeat(15000), "go on " + "c".repeat(15000), "and on " + "d".repeat(15000), "last"};
        java.util.function.Consumer<String> ask = question -> {
            transcript.addUser(question);
            try {
                kept.add(new JSONObject().put("role", "user").put("content", question));
            } catch (JSONException e) {
                throw new AssertionError(e);
            }
        };
        ask.accept(questions[0]);
        replies.add(calls("update_plan", PLAN));
        replies.add("Working " + "b".repeat(15000));
        run(ApprovalMode.AUTO, 10);

        // The first summary says nothing of the plan; the second is made of the first, with no newer plan between.
        for (int i = 1; i <= 2; i++) {
            ask.accept(questions[i]);
            replies.add("Summary " + i + ".");
            replies.add("More " + "e".repeat(15000));
            run(ApprovalMode.AUTO, 10);
            String sent = sent(bodies.size() - 1).getJSONObject(1).getString("content");
            assertTrue(sent, sent.startsWith(AgentCompaction.SUMMARY + "Summary " + i + ".\n\n" + STANDS + "\n\n"));
            assertEquals("said once", 1, count(sent, "Your plan, as you last"));
            assertEquals("SYSTEM", sent(bodies.size() - 1).getJSONObject(0).getString("content"));
        }
        String writer = bodies.get(bodies.size() - 2).toString();
        assertTrue(writer.contains("Summary 1."));
        assertFalse("the summary's writer is not given what the app carries over", writer.contains("Your plan, as you last"));

        AgentTranscript again = new AgentTranscript();
        for (JSONObject each : kept) again.addKept(new JSONObject(each.toString()));
        again.keepWith(null);
        assertEquals(transcript.fit(100_000, 0, "m").messages.toString(), again.fit(100_000, 0, "m").messages.toString());

        // Once all of it is done nothing stands any more.
        ask.accept(questions[3]);
        replies.add("Summary 3.");
        replies.add(calls("update_plan", DONE));
        replies.add("Done " + "f".repeat(30000));
        run(ApprovalMode.AUTO, 10);
        ask.accept("thanks " + "g".repeat(15000));
        replies.add("Summary 4.");
        replies.add("Welcome.");
        run(ApprovalMode.AUTO, 10);
        assertFalse(sent(bodies.size() - 1).toString().contains("Your plan, as you last"));
    }

    @Test
    public void aPlanThatIsCutOrLeftOutIsSaidInThePrompt() throws Exception {
        tools.add(new com.termux.app.assistant.agent.tools.PlanTool());
        compaction = new AgentCompaction.Settings(false, 0, 0, 0);
        transcript.addUser("build it");
        replies.add(calls("update_plan", PLAN));
        replies.add("Working.");
        run(ApprovalMode.AUTO, 10);
        // While the chat fits, the call itself is sent and nothing is said twice.
        assertFalse(bodies.get(1).toString().contains("Your plan, as you last"));

        window = 6000;
        transcript.addUser("go on " + "a".repeat(14000));
        replies.add("On it.");
        run(ApprovalMode.AUTO, 10);
        String system = sent(2).getJSONObject(0).getString("content");
        assertTrue(system, system.endsWith("was left out.)\n\n" + STANDS));
    }
}
