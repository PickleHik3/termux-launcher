package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.FeatureRequest;
import com.termux.app.assistant.mood.MoodTagPrompt;
import com.termux.shared.termux.settings.registry.InMemorySettingStore;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingStore;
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
import java.util.function.Supplier;

/**
 * Help answers through the engine: a cloud model reads the guide with tools and answers in a
 * fresh request; an on-device model gets the best sections with its question.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantHelpLoopTest {
    private static final String CLOUD = "remote/openai/gpt-oss-120b";
    private static final String LOCAL = "gemma-4-e2b-it";

    /** Each request runs the script for its number, from 0. */
    private static final class Transport implements ChatTransport {
        interface Script {
            void run(int request, FeatureRequest.Sink sink) throws Exception;
        }

        Script script = (request, sink) -> { };
        /** Runs as a request starts, before its call is handed back. */
        java.util.function.IntConsumer onStart = request -> { };
        final List<JSONObject> bodies = new ArrayList<>();
        final List<Integer> cancelled = new ArrayList<>();

        @NonNull
        @Override
        public Call start(@NonNull String body, @NonNull FeatureRequest.Sink sink) throws Exception {
            bodies.add(new JSONObject(body));
            int request = bodies.size() - 1;
            onStart.accept(request);
            return new Call() {
                @Override
                public void cancel() {
                    cancelled.add(request);
                }

                @Override
                public void await() throws Exception {
                    script.run(request, sink);
                }
            };
        }
    }

    private File file;
    private AssistantChatStore store;
    private Transport transport;
    private String model = CLOUD;
    private SettingsRegistry registry;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        file = new File(context.getCacheDir(), "help_loop_" + System.nanoTime() + ".db");
        store = new AssistantChatStore(file);
        transport = new Transport();
        SettingStore memory = new InMemorySettingStore();
        registry = new SettingsRegistry(which -> memory, SettingDeclarations.ALL);
    }

    @After
    public void tearDown() {
        store.close();
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    private AssistantEngine engine(boolean settings) {
        Supplier<SettingsRegistry> registries = settings ? () -> registry : null;
        AssistantEngine engine = new AssistantEngine(store, transport, () -> 8192, Runnable::run,
            Runnable::run, Runnable::run, new AtomicLong(1000)::get, registries, new AssistantCards(),
            () -> model);
        engine.setHelp(() -> {
            try {
                return new AssistantHelpTurn(GuideIndex.parse(AssistantHelpTurnTest.INDEX),
                    AssistantHelpTurnTest.FLOOR);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        return engine;
    }

    private AssistantMessage ask(AssistantEngine engine, String question) {
        long chat = store.createChat(1);
        assertTrue(engine.send(chat, question));
        List<AssistantMessage> all = store.messages(chat);
        return all.get(all.size() - 1);
    }

    private static FeatureRequest.Event toolCall(int index, String name, String arguments) throws Exception {
        JSONObject call = new JSONObject().put("index", index).put("id", "call_" + index)
            .put("type", "function")
            .put("function", new JSONObject().put("name", name).put("arguments", arguments));
        return FeatureRequest.Event.of(new JSONObject().put("choices", new JSONArray().put(new JSONObject()
            .put("index", 0).put("delta", new JSONObject().put("tool_calls", new JSONArray().put(call)))
            .put("finish_reason", JSONObject.NULL))));
    }

    private static void answer(FeatureRequest.Sink sink, String text) throws Exception {
        sink.onEvent(FeatureRequest.Event.text(text));
        sink.onEvent(FeatureRequest.Event.text("", "stop"));
        sink.onEvent(FeatureRequest.Event.done());
    }

    private static void calls(FeatureRequest.Sink sink, FeatureRequest.Event... calls) throws Exception {
        for (FeatureRequest.Event call : calls) sink.onEvent(call);
        sink.onEvent(FeatureRequest.Event.text("", "tool_calls"));
        sink.onEvent(FeatureRequest.Event.done());
    }

    private static List<String> toolNames(JSONObject body) throws Exception {
        List<String> out = new ArrayList<>();
        JSONArray tools = body.optJSONArray("tools");
        if (tools == null) return out;
        for (int i = 0; i < tools.length(); i++) {
            out.add(tools.getJSONObject(i).getJSONObject("function").getString("name"));
        }
        return out;
    }

    private static JSONObject message(JSONObject body, int index) throws Exception {
        JSONArray messages = body.getJSONArray("messages");
        return messages.getJSONObject(index < 0 ? messages.length() + index : index);
    }

    @Test
    public void aCloudModelReadsTheGuideThenAnswersInAFreshRequest() throws Exception {
        transport.script = (request, sink) -> {
            if (request == 0) {
                calls(sink, toolCall(0, AssistantHelpTurn.TOOL_SEARCH, "{\"query\":\"dock button\"}"));
            } else if (request == 1) {
                sink.onEvent(FeatureRequest.Event.text("Let me read that."));
                calls(sink, toolCall(0, AssistantHelpTurn.TOOL_READ, "{\"id\":\"s1\"}"));
            } else {
                answer(sink, "Hold the Dock, then tap +.");
            }
        };
        AssistantMessage answer = ask(engine(false), "how do I add a button to the dock");

        assertEquals(3, transport.bodies.size());
        JSONObject first = transport.bodies.get(0);
        assertEquals("a plain turn: the guide's instructions, then the tag line",
            AssistantHelpTurn.INSTRUCTIONS + "\n\n" + MoodTagPrompt.TEXT, message(first, 0).getString("content"));
        assertEquals(4, toolNames(first).size());

        JSONObject second = transport.bodies.get(1);
        JSONObject asked = message(second, -2);
        assertEquals("assistant", asked.getString("role"));
        assertEquals("call_0", asked.getJSONArray("tool_calls").getJSONObject(0).getString("id"));
        JSONObject found = message(second, -1);
        assertEquals("tool", found.getString("role"));
        assertEquals("call_0", found.getString("tool_call_id"));
        assertTrue(found.getString("content"), found.getString("content").startsWith("s1 | The Dock > Items"));

        // The answering request: no guide instructions, tools or tool calls; the read section rides along.
        JSONObject last = transport.bodies.get(2);
        assertFalse(last.has("tools"));
        assertEquals(MoodTagPrompt.TEXT, message(last, 0).getString("content"));
        assertEquals(2, last.getJSONArray("messages").length());
        String question = message(last, -1).getString("content");
        assertTrue(question, question.startsWith("how do I add a button to the dock\n\n"
            + AssistantHelpTurn.EXCERPTS_LEAD));
        assertTrue(question, question.contains("The Dock > Items\nHold the Dock for edit mode"));

        assertEquals(AssistantMessage.STATE_COMPLETE, answer.state);
        assertEquals("Hold the Dock, then tap +.", answer.text);
    }

    @Test
    public void aStopWhileTheGuideIsReadSendsNoMoreRequests() throws Exception {
        AssistantEngine engine = engine(false);
        transport.script = (request, sink) -> {
            calls(sink, toolCall(0, AssistantHelpTurn.TOOL_SEARCH, "{\"query\":\"dock\"}"));
            ConversationFakes.stopAll(engine);
        };
        AssistantMessage answer = ask(engine, "how do I add a button to the dock");
        assertEquals(1, transport.bodies.size());
        assertEquals(AssistantMessage.STATE_STOPPED, answer.state);
    }

    @Test
    public void aStopAsTheNextRequestStartsCancelsThatRequest() throws Exception {
        AssistantEngine engine = engine(false);
        transport.script = (request, sink) -> {
            if (request == 0) calls(sink, toolCall(0, AssistantHelpTurn.TOOL_SEARCH, "{\"query\":\"dock\"}"));
        };
        transport.onStart = request -> {
            if (request == 1) ConversationFakes.stopAll(engine);
        };
        AssistantMessage answer = ask(engine, "how do I add a button to the dock");
        assertEquals(2, transport.bodies.size());
        assertEquals(java.util.Collections.singletonList(1), transport.cancelled);
        assertEquals(AssistantMessage.STATE_STOPPED, answer.state);
    }

    @Test
    public void aLaterRequestsErrorEndsTheAnswerWithIt() throws Exception {
        transport.script = (request, sink) -> {
            if (request == 0) {
                calls(sink, toolCall(0, AssistantHelpTurn.TOOL_SEARCH, "{\"query\":\"dock\"}"));
                return;
            }
            JSONObject tai = new JSONObject().put("ok", false).put("error", "server_busy")
                .put("_statusCode", 503).put("remote", true);
            sink.onEvent(FeatureRequest.Event.of(new JSONObject().put("ok", false).put("code", "server_busy")
                .put("error", new JSONObject().put("code", "server_busy").put("message", "busy"))
                .put("tai", tai).put("_statusCode", 503)));
            sink.onEvent(FeatureRequest.Event.done());
        };
        AssistantMessage answer = ask(engine(false), "how do I add a button to the dock");
        assertEquals(2, transport.bodies.size());
        assertEquals(AssistantMessage.STATE_ERROR, answer.state);
        assertEquals(AssistantMessage.ERROR_SERVER_BUSY, answer.errorCode);
    }

    @Test
    public void aCombinedTurnAnswersWithItsSettingsToolsAndInstructionsOnly() throws Exception {
        transport.script = (request, sink) -> {
            if (request == 0) calls(sink, toolCall(0, AssistantHelpTurn.TOOL_SEARCH, "{\"query\":\"camera\"}"));
            else if (request == 1) calls(sink, toolCall(0, AssistantHelpTurn.TOOL_READ, "{\"id\":\"s0\"}"));
            else calls(sink, toolCall(0, AssistantSettingsTurn.TOOL_SET,
                "{\"changes\":[{\"id\":\"cutout.inset\",\"value\":\"up\"}]}"));
        };
        AssistantMessage answer = ask(engine(true), "about the camera");
        assertEquals(3, transport.bodies.size());
        JSONObject last = transport.bodies.get(2);
        List<String> tools = toolNames(last);
        assertFalse(tools.toString(), tools.contains(AssistantHelpTurn.TOOL_SEARCH));
        assertTrue(tools.toString(), tools.contains(AssistantSettingsTurn.TOOL_SET));
        assertTrue(message(last, 0).getString("content").startsWith("You change settings"));
        assertTrue(message(last, -1).getString("content").contains("The Dock\nThe Dock stands"));
        assertEquals("Room around the camera: 4 → 6", answer.text);
    }

    @Test
    public void theAnswersTokensAddUpOverItsRequestsAndACallWithoutAnIdGetsOne() throws Exception {
        transport.script = (request, sink) -> {
            if (request == 0) {
                JSONObject call = new JSONObject().put("index", 0).put("type", "function").put("function",
                    new JSONObject().put("name", AssistantHelpTurn.TOOL_SEARCH).put("arguments", "{\"query\":\"dock\"}"));
                sink.onEvent(FeatureRequest.Event.of(new JSONObject().put("choices", new JSONArray().put(
                    new JSONObject().put("index", 0).put("delta", new JSONObject()
                        .put("tool_calls", new JSONArray().put(call)))))));
                sink.onEvent(usage(30));
                sink.onEvent(FeatureRequest.Event.text("", "tool_calls"));
                sink.onEvent(FeatureRequest.Event.done());
            } else {
                sink.onEvent(FeatureRequest.Event.text("It holds apps."));
                sink.onEvent(usage(12));
                sink.onEvent(FeatureRequest.Event.text("", "stop"));
                sink.onEvent(FeatureRequest.Event.done());
            }
        };
        transport.script = wrapTwoRounds(transport.script);
        AssistantMessage answer = ask(engine(false), "what is the dock");
        JSONObject asked = message(transport.bodies.get(1), -2);
        String id = asked.getJSONArray("tool_calls").getJSONObject(0).getString("id");
        assertEquals("call_1_0", id);
        assertEquals(id, message(transport.bodies.get(1), -1).getString("tool_call_id"));
        assertEquals(Integer.valueOf(30 + 30 + 12), answer.outputTokens);
    }

    /** Request 1 repeats request 0's call, so the answer comes from the third request. */
    private static Transport.Script wrapTwoRounds(Transport.Script script) {
        return (request, sink) -> script.run(request == 0 || request == 1 ? 0 : 1, sink);
    }

    private static FeatureRequest.Event usage(int completionTokens) throws Exception {
        return FeatureRequest.Event.of(new JSONObject().put("choices", new JSONArray())
            .put("usage", new JSONObject().put("completion_tokens", completionTokens)));
    }

    @Test
    public void anOnDeviceFollowUpSendsTheEarlierQuestionAsItWasSent() throws Exception {
        model = LOCAL;
        transport.script = (request, sink) -> answer(sink, request == 0 ? "Pick a photo." : "You're welcome.");
        AssistantEngine engine = engine(false);
        long chat = store.createChat(1);
        assertTrue(engine.send(chat, "change my background"));
        assertTrue(engine.send(chat, "thanks"));
        String first = message(transport.bodies.get(0), -1).getString("content");
        assertTrue(first, first.contains(AssistantHelpTurn.LOCAL_EXCERPTS_LEAD));
        JSONArray again = transport.bodies.get(1).getJSONArray("messages");
        assertEquals(first, again.getJSONObject(again.length() - 3).getString("content"));
        assertEquals("Pick a photo.", again.getJSONObject(again.length() - 2).getString("content")
            .replaceAll("\\s*\\[\\[mood:.*$", ""));
    }

    @Test
    public void onDeviceChatCarriesNoSections() throws Exception {
        model = LOCAL;
        transport.script = (request, sink) -> answer(sink, "Noon.");
        ask(engine(false), "what is the time");
        assertEquals("what is the time", message(transport.bodies.get(0), -1).getString("content"));
    }

    @Test
    public void anOnDeviceChatKeepsItsFirstQuestionAfterFourHelpTurns() throws Exception {
        model = LOCAL;
        transport.script = (request, sink) -> answer(sink, "Answer " + request + ".");
        AssistantEngine engine = engine(false);
        long chat = store.createChat(1);
        String[] questions = {"change my background", "add a button to the dock", "where are my apps",
            "change my background again", "and the dock button?"};
        for (String question : questions) assertTrue(engine.send(chat, question));
        JSONArray last = transport.bodies.get(questions.length - 1).getJSONArray("messages");
        assertTrue(message(transport.bodies.get(questions.length - 1), 1).getString("content")
            .startsWith("change my background\n\n" + AssistantHelpTurn.LOCAL_EXCERPTS_LEAD));
        assertEquals(1 + 2 * questions.length - 1, last.length());
    }

    @Test
    public void aQuestionRetriedOnACloudModelDropsTheSectionsItWasSentWithOnDevice() throws Exception {
        model = LOCAL;
        transport.script = (request, sink) -> answer(sink, "Pick a photo.");
        AssistantEngine engine = engine(false);
        AssistantMessage first = ask(engine, "change my background");
        model = CLOUD;
        assertTrue(engine.retry(first.id));
        JSONObject retried = transport.bodies.get(1);
        assertEquals("change my background", message(retried, -1).getString("content"));
        long question = store.messages(first.chatId).get(0).id;
        assertEquals(null, store.message(question).guide);
    }

    @Test
    public void anOnDeviceRequestGetsItsSettingsAndTheGuideForWhatNoneOfThemDoes() throws Exception {
        model = LOCAL;
        transport.script = (request, sink) -> answer(sink, "Pick a photo.");
        ask(engine(true), "change the background behind the camera");
        JSONObject body = transport.bodies.get(0);
        assertEquals("nothing to ask back with", java.util.Collections.singletonList(AssistantSettingsTurn.TOOL_SET),
            toolNames(body));
        assertTrue(message(body, 0).getString("content").contains("cutout.inset"));
        assertTrue(message(body, -1).getString("content").contains("Wallpaper\nPick a photo"));
    }

    @Test
    public void anOnDeviceQuestionIsAnsweredFromTheGuideThoughSettingsMatchIt() throws Exception {
        model = LOCAL;
        transport.script = (request, sink) -> answer(sink, "Pick a photo.");
        AssistantMessage answer = ask(engine(true), "how do I change the background behind the camera?");
        JSONObject body = transport.bodies.get(0);
        assertFalse(body.has("tools"));
        assertTrue(message(body, -1).getString("content").contains("Wallpaper\nPick a photo"));
        assertEquals("Pick a photo.", answer.text);
    }

    @Test
    public void aCallWrittenOutAsTextIsNeverTheAnswer() throws Exception {
        transport.script = (request, sink) -> {
            if (request == 0) {
                answer(sink, "<|start|>assistant<|channel|>commentary to=functions.search_guides "
                    + "<|constrain|>json<|message|>{\"query\": \"background\"}<|call|>");
            } else {
                answer(sink, "Pick a photo.");
            }
        };
        AssistantMessage answer = ask(engine(false), "change my background");
        assertEquals(2, transport.bodies.size());
        assertTrue(message(transport.bodies.get(1), -1).getString("content").contains("Wallpaper\nPick a photo"));
        assertEquals("Pick a photo.", answer.text);
    }

    @Test
    public void aCloudAnswerWithoutToolsTakesOneRequest() throws Exception {
        transport.script = (request, sink) -> answer(sink, "Hello!");
        AssistantMessage answer = ask(engine(false), "hi there");
        assertEquals(1, transport.bodies.size());
        assertEquals("Hello!", answer.text);
    }

    @Test
    public void aGuideCallTheServerRefusedGoesStraightToTheAnswerWithTheBestSections() throws Exception {
        transport.script = (request, sink) -> {
            if (request == 0) {
                JSONObject tai = new JSONObject().put("ok", false).put("error", "tool_use_failed")
                    .put("_statusCode", 400).put("remote", true)
                    .put("failed_generation", "{\"name\":\"search_guides\",\"arguments\":{\"query\":");
                sink.onEvent(FeatureRequest.Event.of(new JSONObject().put("ok", false)
                    .put("code", "tool_use_failed").put("error", new JSONObject()
                        .put("code", "tool_use_failed").put("message", "refused"))
                    .put("tai", tai).put("_statusCode", 400)));
                sink.onEvent(FeatureRequest.Event.done());
            } else {
                answer(sink, "Pick a photo.");
            }
        };
        AssistantMessage answer = ask(engine(false), "change my background");
        assertEquals(2, transport.bodies.size());
        assertTrue(message(transport.bodies.get(1), -1).getString("content").contains("Wallpaper\nPick a photo"));
        assertEquals(AssistantMessage.STATE_COMPLETE, answer.state);
        assertEquals("Pick a photo.", answer.text);
    }

    @Test
    public void aCloudSettingsTurnKeepsItsToolsBesideTheGuides() throws Exception {
        transport.script = (request, sink) -> calls(sink, toolCall(0, AssistantSettingsTurn.TOOL_SET,
            "{\"changes\":[{\"id\":\"cutout.inset\",\"value\":\"up\"}]}"));
        AssistantMessage answer = ask(engine(true), "about the camera");
        assertEquals(1, transport.bodies.size());
        List<String> tools = toolNames(transport.bodies.get(0));
        assertTrue(tools.toString(), tools.contains(AssistantHelpTurn.TOOL_SEARCH));
        assertTrue(tools.toString(), tools.contains(AssistantSettingsTurn.TOOL_SET));
        String system = message(transport.bodies.get(0), 0).getString("content");
        assertTrue(system.startsWith(AssistantHelpTurn.INSTRUCTIONS + "\n\n"
            + AssistantHelpTurn.SETTINGS_FIRST + "\n\nYou change settings"));
        assertEquals("Room around the camera: 4 → 6", answer.text);
    }

    @Test
    public void anOnDeviceModelGetsTheBestSectionsWithItsQuestionInOneRequest() throws Exception {
        model = LOCAL;
        transport.script = (request, sink) -> answer(sink, "Pick a photo.");
        ask(engine(false), "change my background");
        assertEquals(1, transport.bodies.size());
        JSONObject body = transport.bodies.get(0);
        assertFalse(body.has("tools"));
        assertEquals(AssistantHelpTurn.LOCAL_INSTRUCTIONS + "\n\n" + MoodTagPrompt.TEXT,
            message(body, 0).getString("content"));
        String question = message(body, -1).getString("content");
        assertTrue(question, question.startsWith("change my background\n\n" + AssistantHelpTurn.LOCAL_EXCERPTS_LEAD));
        assertTrue(question, question.contains("Wallpaper\nPick a photo"));
    }

    @Test
    public void anOnDeviceQuestionNoSectionMatchesGoesAlone() throws Exception {
        model = LOCAL;
        transport.script = (request, sink) -> answer(sink, "Stripes.");
        ask(engine(false), "zebra");
        assertEquals("zebra", message(transport.bodies.get(0), -1).getString("content"));
    }

    @Test
    public void anUnreadableGuideLeavesHelpOut() throws Exception {
        AssistantEngine engine = engine(false);
        engine.setHelp(() -> null);
        transport.script = (request, sink) -> answer(sink, "Hello!");
        assertNotNull(ask(engine, "how do I add a button to the dock"));
        assertFalse(transport.bodies.get(0).has("tools"));
    }
}
