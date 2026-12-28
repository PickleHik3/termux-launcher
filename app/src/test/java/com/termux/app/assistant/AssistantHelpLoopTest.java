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

/** Help answers through the engine: a guided model gets the best sections with its question. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantHelpLoopTest {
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
    private String model = LOCAL;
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

    private static void answer(FeatureRequest.Sink sink, String text) throws Exception {
        sink.onEvent(FeatureRequest.Event.text(text));
        sink.onEvent(FeatureRequest.Event.text("", "stop"));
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
        transport.script = (request, sink) -> answer(sink, "Noon.");
        ask(engine(false), "what is the time");
        assertEquals("what is the time", message(transport.bodies.get(0), -1).getString("content"));
    }

    @Test
    public void anOnDeviceChatKeepsItsFirstQuestionAfterFourHelpTurns() throws Exception {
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
    public void anOnDeviceRequestGetsItsSettingsAndTheGuideForWhatNoneOfThemDoes() throws Exception {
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
        transport.script = (request, sink) -> answer(sink, "Pick a photo.");
        AssistantMessage answer = ask(engine(true), "how do I change the background behind the camera?");
        JSONObject body = transport.bodies.get(0);
        assertFalse(body.has("tools"));
        assertTrue(message(body, -1).getString("content").contains("Wallpaper\nPick a photo"));
        assertEquals("Pick a photo.", answer.text);
    }

    @Test
    public void anOnDeviceModelGetsTheBestSectionsWithItsQuestionInOneRequest() throws Exception {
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
