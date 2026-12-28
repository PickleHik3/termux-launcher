package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.FeatureRequest;
import com.termux.shared.termux.settings.registry.InMemorySettingStore;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingRefresh;
import com.termux.shared.termux.settings.registry.SettingStore;
import com.termux.shared.termux.settings.registry.SettingsApplier;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The Assistant's settings turn through its engine: a fake transport for the model, the real
 * registry on an in-memory store, and the cards the turn leaves.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantSettingsTurnTest {
    private static final SettingDeclaration CUTOUT_INSET = SettingDeclarations.CUTOUT_INSET;

    private static final class Transport implements ChatTransport {
        interface Script {
            void run(String body, FeatureRequest.Sink sink) throws Exception;
        }

        Script script = (body, sink) -> { };
        final List<String> bodies = new ArrayList<>();

        @NonNull
        @Override
        public Call start(@NonNull String body, @NonNull FeatureRequest.Sink sink) {
            bodies.add(body);
            return new Call() {
                @Override
                public void cancel() {
                }

                @Override
                public void await() throws Exception {
                    script.run(body, sink);
                }
            };
        }
    }

    private File file;
    private AssistantChatStore store;
    private Transport transport;
    private AssistantEngine engine;
    private AssistantCards cards;
    private SettingsRegistry registry;
    private final List<SettingRefresh> refreshed = new ArrayList<>();

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        file = new File(context.getCacheDir(), "settings_turn_" + System.nanoTime() + ".db");
        store = new AssistantChatStore(file);
        transport = new Transport();
        SettingStore memory = new InMemorySettingStore();
        registry = new SettingsRegistry(which -> memory, SettingDeclarations.ALL);
        cards = new AssistantCards();
        engine = new AssistantEngine(store, transport, () -> 4096, Runnable::run, Runnable::run,
            Runnable::run, new AtomicLong(1000)::get, () -> registry, cards);
    }

    @After
    public void tearDown() {
        store.close();
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    private static FeatureRequest.Event toolCall(String name, String arguments) throws Exception {
        JSONObject call = new JSONObject().put("index", 0).put("id", "call_0").put("type", "function")
            .put("function", new JSONObject().put("name", name).put("arguments", arguments));
        JSONObject chunk = new JSONObject().put("choices", new JSONArray().put(new JSONObject()
            .put("index", 0).put("delta", new JSONObject().put("tool_calls", new JSONArray().put(call)))
            .put("finish_reason", JSONObject.NULL)));
        return FeatureRequest.Event.of(chunk);
    }

    private static FeatureRequest.Event toolCall(int index, String name, String arguments) throws Exception {
        JSONObject call = new JSONObject().put("index", index).put("id", "call_" + index)
            .put("type", "function")
            .put("function", new JSONObject().put("name", name).put("arguments", arguments));
        JSONObject chunk = new JSONObject().put("choices", new JSONArray().put(new JSONObject()
            .put("index", 0).put("delta", new JSONObject().put("tool_calls", new JSONArray().put(call)))
            .put("finish_reason", JSONObject.NULL)));
        return FeatureRequest.Event.of(chunk);
    }

    private SettingsCard ask(String message) {
        long chat = store.createChat(1);
        assertTrue(engine.send(chat, message));
        List<AssistantMessage> all = store.messages(chat);
        AssistantMessage answer = all.get(all.size() - 1);
        assertEquals(AssistantMessage.STATE_COMPLETE, answer.state);
        return cards.get(answer.id);
    }

    private String shown(int bodyIndex) throws Exception {
        return new JSONObject(transport.bodies.get(bodyIndex)).getJSONArray("messages")
            .getJSONObject(0).getString("content");
    }

    private String stored(String id) {
        return registry.get(id);
    }

    private static final String SET_INSET_UP = "{\"id\":\"cutout.inset\",\"value\":\"up\"}";

    @Test
    public void aProperToolCallBecomesACard() throws Exception {
        transport.script = (body, sink) -> {
            sink.onEvent(toolCall("set_setting", SET_INSET_UP));
            sink.onEvent(FeatureRequest.Event.text("", "tool_calls"));
        };
        SettingsCard card = ask("about the camera");
        assertNotNull(card);
        assertEquals(SettingsCard.Kind.CHANGES, card.kind);
        assertEquals(1, card.items.size());
        assertEquals("Room around the camera", card.items.get(0).title);
        assertEquals("4", card.items.get(0).oldLabel);
        assertEquals("6", card.items.get(0).newLabel);
        assertEquals(SettingsCard.State.PROPOSED, card.state());
    }

    @Test
    public void aLooseTextCallBecomesTheSameCard() throws Exception {
        transport.script = (body, sink) -> {
            sink.onEvent(toolCall("set_setting", SET_INSET_UP));
            sink.onEvent(FeatureRequest.Event.done());
        };
        SettingsCard proper = ask("about the camera");
        String[] loose = {
            "set_setting{id:<|\"|>cutout.inset<|\"|>,value:<|\"|>up<|\"|>}",
            "set_setting(id=\"cutout.inset\", value=\"up\")",
            "set_setting {\"id\": \"cutout.inset\", \"value\": \"up\"}",
            "```json\n{\"name\": \"set_setting\", \"arguments\": {\"id\": \"cutout.inset\", \"value\": \"up\"}}\n```",
        };
        for (String text : loose) {
            transport.script = (body, sink) -> {
                sink.onEvent(FeatureRequest.Event.text(text));
                sink.onEvent(FeatureRequest.Event.done());
            };
            SettingsCard card = ask("about the camera");
            assertNotNull(text, card);
            assertEquals(text, proper.summary(), card.summary());
            assertEquals(text, SettingsCard.Kind.CHANGES, card.kind);
        }
    }

    @Test
    public void aCallStreamedInPiecesIsOneCall() throws Exception {
        transport.script = (body, sink) -> {
            sink.onEvent(toolCall("set_setting", "{\"id\":\"cutout.inset\","));
            sink.onEvent(toolCall("", "\"value\":\"up\"}"));
        };
        SettingsCard card = ask("about the camera");
        assertEquals(SettingsCard.Kind.CHANGES, card.kind);
        assertEquals("6", card.items.get(0).newLabel);
    }

    @Test
    public void anInventedIdIsDropped() throws Exception {
        transport.script = (body, sink) ->
            sink.onEvent(toolCall("set_setting", "{\"id\":\"cutout.bigness\",\"value\":\"12\"}"));
        SettingsCard card = ask("about the camera");
        assertEquals(SettingsCard.Kind.NO_MATCH, card.kind);
        assertEquals("about the camera", card.links.get(0).query);
        assertEquals("4", stored("cutout.inset"));
    }

    /** Slide only (#513): asking for a retired page effect changes nothing, so no card offers it. */
    @Test
    public void aRetiredPageEffectIsNotOfferedAsAChange() throws Exception {
        transport.script = (body, sink) ->
            sink.onEvent(toolCall("set_setting", "{\"id\":\"motion.page_transition\",\"value\":\"stack\"}"));
        SettingsCard card = ask("change the page animation");
        assertNotEquals(SettingsCard.Kind.CHANGES, card.kind);
        assertEquals("slide", stored("motion.page_transition"));
    }

    @Test
    public void noCallsAndNoTextIsNoMatchingSettingNotAnError() throws Exception {
        transport.script = (body, sink) -> { };
        SettingsCard card = ask("about the camera");
        assertEquals(SettingsCard.Kind.NO_MATCH, card.kind);
        assertEquals("about the camera", card.links.get(0).query);
    }

    @Test
    public void theNoMatchWordsInTheStringsFileAreTheStoredOnes() {
        android.content.Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        assertEquals(SettingsCard.NO_MATCH_TEXT, context.getString(com.termux.R.string.assistant_card_no_match));
    }

    @Test
    public void anIdOffThisTurnsShortlistIsDropped() throws Exception {
        assertFalse(shortlistIds("about the camera").contains("theme.mode"));
        transport.script = (body, sink) ->
            sink.onEvent(toolCall("set_setting", "{\"id\":\"theme.mode\",\"value\":\"dark\"}"));
        SettingsCard card = ask("about the camera");
        assertEquals(SettingsCard.Kind.NO_MATCH, card.kind);
        assertEquals("system", stored("theme.mode"));
    }

    @Test
    public void anOutOfRangeValueIsDropped() throws Exception {
        String[] values = {"9999", "-1", "huge", ""};
        for (String value : values) {
            transport.script = (body, sink) -> sink.onEvent(toolCall("set_setting",
                "{\"id\":\"cutout.inset\",\"value\":\"" + value + "\"}"));
            SettingsCard card = ask("about the camera");
            assertEquals(value, SettingsCard.Kind.NO_MATCH, card.kind);
        }
        assertEquals("4", stored("cutout.inset"));
    }

    @Test
    public void aValidChangeSurvivesNextToAnInvalidOne() throws Exception {
        transport.script = (body, sink) -> {
            sink.onEvent(toolCall(0, "set_setting", "{\"id\":\"nope\",\"value\":\"1\"}"));
            sink.onEvent(toolCall(1, "set_setting", SET_INSET_UP));
        };
        SettingsCard card = ask("about the camera");
        assertEquals(SettingsCard.Kind.CHANGES, card.kind);
        assertEquals(1, card.items.size());
    }

    @Test
    public void upIsOneStepFromWhereTheSettingIs() throws Exception {
        registry.set("cutout.inset", "12");
        transport.script = (body, sink) ->
            sink.onEvent(toolCall("set_setting", "{\"id\":\"cutout.inset\",\"value\":\"down\"}"));
        SettingsCard card = ask("about the camera a little less");
        assertEquals("12", card.items.get(0).oldLabel);
        assertEquals("10", card.items.get(0).newLabel);
        assertEquals("12", stored("cutout.inset"));
    }

    @Test
    public void twoChangesMakeOneCard() throws Exception {
        transport.script = (body, sink) -> {
            sink.onEvent(toolCall(0, "set_setting", SET_INSET_UP));
            sink.onEvent(toolCall(1, "set_setting", "{\"id\":\"theme.mode\",\"value\":\"dark\"}"));
        };
        SettingsCard card = ask("about the camera and switch to dark mode");
        assertEquals(SettingsCard.Kind.CHANGES, card.kind);
        assertEquals(2, card.items.size());
        assertEquals("Theme: System → Dark", card.items.get(1).line());
    }

    @Test
    public void aThirdChangeIsDropped() throws Exception {
        transport.script = (body, sink) -> {
            sink.onEvent(toolCall(0, "set_setting", SET_INSET_UP));
            sink.onEvent(toolCall(1, "set_setting", "{\"id\":\"theme.mode\",\"value\":\"dark\"}"));
            sink.onEvent(toolCall(2, "set_setting",
                "{\"id\":\"terminal.contrast\",\"value\":\"harder\"}"));
        };
        SettingsCard card = ask("about the camera, dark mode and harder contrast");
        assertEquals(2, card.items.size());
    }

    @Test
    public void aSettingThatIsNotOfferedIsNeverSentAndShowsAsALink() throws Exception {
        transport.script = (body, sink) -> sink.onEvent(FeatureRequest.Event.done());
        SettingsCard card = ask("stop the glitching");
        String request = transport.bodies.get(0);
        assertFalse(request, request.contains("motion.idle_animations"));
        assertFalse(request, request.contains("Idle animations"));
        assertNotNull(card);
        assertEquals(SettingsCard.Kind.LINKS, card.kind);
        assertEquals("Idle animations", card.links.get(0).title);
        assertEquals("Idle animations", card.links.get(0).query);
    }

    private SettingsCard askWithText(String text, String message) {
        transport.script = (body, sink) -> {
            sink.onEvent(FeatureRequest.Event.text(text));
            sink.onEvent(FeatureRequest.Event.done());
        };
        return ask(message);
    }

    @Test
    public void aCallWrittenOnALineBecomesTheSameCard() {
        String[] lines = {"set_setting cutout.inset up", "set_setting cutout.inset \"up\"", "set_setting cutout.inset 6",
            "  - set_setting `cutout.inset` 'up'", "cutout.inset up",
            "`set_setting cutout.inset up`", "`cutout.inset` `up`"};
        for (String text : lines) {
            SettingsCard card = askWithText(text, "about the camera");
            assertNotNull(text, card);
            assertEquals(text, "Room around the camera: 4 → 6", card.summary());
        }
        SettingsCard off = askWithText("set_setting motion.animation_speed \"off\"", "turn off animations");
        assertTrue(off.summary(), off.summary().startsWith("Animation speed: Normal → Off"));
        SettingsCard smaller = askWithText("set_setting cutout.inset 3", "about the camera a bit less");
        assertTrue(smaller.summary(), smaller.summary().startsWith("Room around the camera: 4 → 3"));
    }

    /** Its own leash is no answer of the Assistant's. */
    @Test
    public void whatIsSetForTheAssistantItselfIsNeitherOfferedNorLinked() {
        AssistantSettingsTurn.Shortlist list = AssistantSettingsTurn.lookup(registry, "ask me before the assistant changes anything");
        for (AssistantSettingsTurn.Candidate each : list.offered) assertFalse(each.declaration.id.startsWith("assistant."));
        for (SettingDeclaration each : list.linked) assertFalse(each.id.startsWith("assistant."));
    }

    /** Until the reply ends there is no card yet, and the line would stand in the answer. */
    @Test
    public void aCallWrittenOnALineIsKnownFromItsFirstLetters() {
        AssistantSettingsTurn.Shortlist list = AssistantSettingsTurn.lookup(registry, "about the camera");
        for (String text : new String[]{"set", "`set_sett", "set_setting ", "set_setting cutout.inset up", "- cutout.ins", "cutout.inset up"}) {
            assertTrue(text, AssistantSettingsTurn.beginsCallLine(list, text));
        }
        for (String text : new String[]{"", "Settings has it", "set the inset in Settings", "The cutout.inset setting", "Hello"}) {
            assertFalse(text, AssistantSettingsTurn.beginsCallLine(list, text));
        }
    }

    @Test
    public void twoCallLinesMakeOneCardAndAThirdIsDropped() {
        SettingsCard two = askWithText("set_setting cutout.inset up\nset_setting theme.mode dark",
            "about the camera and dark mode");
        assertEquals(2, two.items.size());
        assertEquals("Room around the camera", two.items.get(0).title);
        assertEquals("Dark", two.items.get(1).newLabel);
        SettingsCard three = askWithText(
            "set_setting cutout.inset up\nset_setting theme.mode dark\nset_setting motion.animation_speed off",
            "about the camera and dark mode and no animation");
        assertEquals(2, three.items.size());
    }

    @Test
    public void aCallLineOffTheShortlistOrOutOfRangeIsDropped() {
        String[] bad = {"set_setting motion.animation_speed \"faster\"", "set_setting cutout.inset 900",
            "set_setting nonsense.id up"};
        for (String text : bad) {
            SettingsCard card = askWithText(text, "about the camera");
            assertTrue(text, card == null || card.kind != SettingsCard.Kind.CHANGES);
        }
    }

    @Test
    public void anAskUserLineIsTheQuestion() {
        long chat = store.createChat(1);
        transport.script = (body, sink) -> sink.onEvent(FeatureRequest.Event.text(
            "ask_user \"Bigger in the terminal or everywhere?\""));
        engine.send(chat, "about the camera");
        List<AssistantMessage> all = store.messages(chat);
        assertEquals("Bigger in the terminal or everywhere?", all.get(1).text);
    }

    @Test
    public void aSettingsIdInShownTextIsItsTitle() {
        AssistantSettingsTurn.Shortlist list = AssistantSettingsTurn.lookup(registry, "stop the keyboard vibrating");
        assertNotNull(list.find("keyboard.haptics"));
        String said = AssistantSettingsTurn.titled(list,
            "Do you want to turn on or off `keyboard.haptics`? Or keyboard.haptics, or cutout.inset.");
        assertFalse(said, said.contains("keyboard.haptics"));
        assertTrue(said, said.startsWith("Do you want to turn on or off Vibrate on keypress? Or "));
        long chat = store.createChat(1);
        transport.script = (body, sink) -> sink.onEvent(FeatureRequest.Event.text(
            "Do you want to turn on or off `keyboard.haptics`?"));
        engine.send(chat, "stop the keyboard vibrating");
        assertEquals("Do you want to turn on or off Vibrate on keypress?",
            store.messages(chat).get(1).text);
    }

    @Test
    public void thePlainChatTextIsKept() throws Exception {
        transport.script = (body, sink) -> sink.onEvent(FeatureRequest.Event.text("It is sunny."));
        long chat = store.createChat(1);
        engine.send(chat, "what is the weather today");
        List<AssistantMessage> all = store.messages(chat);
        assertEquals("It is sunny.", all.get(1).text);
        assertNull(cards.get(all.get(1).id));
    }

    @Test
    public void aQuestionIsKeptAsText() throws Exception {
        transport.script = (body, sink) ->
            sink.onEvent(toolCall("ask_user", "{\"question\":\"Bigger in the terminal or everywhere?\"}"));
        long chat = store.createChat(1);
        engine.send(chat, "about the camera");
        List<AssistantMessage> all = store.messages(chat);
        assertEquals("Bigger in the terminal or everywhere?", all.get(1).text);
        assertNull(cards.get(all.get(1).id));
    }

    @Test
    public void theRequestCarriesOnlyTheShortlist() throws Exception {
        transport.script = (body, sink) -> sink.onEvent(FeatureRequest.Event.text("ok"));
        long chat = store.createChat(1);
        engine.send(chat, "leave more room around the camera");
        JSONObject body = new JSONObject(transport.bodies.get(0));
        JSONArray tools = body.getJSONArray("tools");
        JSONObject set = tools.getJSONObject(0).getJSONObject("function");
        assertEquals("set_settings", set.getString("name"));
        JSONObject changes = set.getJSONObject("parameters").getJSONObject("properties").getJSONObject("changes");
        assertEquals(AssistantSettingsTurn.MAX_CHANGES, changes.getInt("maxItems"));
        JSONArray ids = changes.getJSONObject("items").getJSONObject("properties").getJSONObject("id")
            .getJSONArray("enum");
        assertTrue(ids.length() <= AssistantSettingsTurn.SHORTLIST);
        assertEquals("cutout.inset", ids.getString(0));
        String system = shown(0);
        assertTrue(system, system.contains("cutout.inset | Room around the camera"));
        assertTrue(system, system.contains("now: 4"));
        assertTrue(system, system.contains("number 0 to 24"));
        assertTrue(system, system.contains("call set_settings once with every change"));
        assertFalse(system, system.contains("theme.mode"));
    }

    @Test
    public void oneSetSettingsCallWithTwoChangesIsOneCardOfTwo() throws Exception {
        transport.script = (body, sink) -> sink.onEvent(toolCall("set_settings",
            "{\"changes\":[{\"id\":\"cutout.inset\",\"value\":\"up\"},{\"id\":\"theme.mode\",\"value\":\"dark\"}]}"));
        SettingsCard card = ask("more room around the camera and a dark theme");
        assertEquals(SettingsCard.Kind.CHANGES, card.kind);
        assertEquals(2, card.items.size());
        assertEquals("6", card.items.get(0).newLabel);
        assertEquals("Dark", card.items.get(1).newLabel);
    }

    @Test
    public void aSetSettingsCallWrittenAsTextIsReadToo() {
        SettingsCard card = askWithText(
            "set_settings{changes:[{id:<|\"|>cutout.inset<|\"|>,value:<|\"|>up<|\"|>}]}", "about the camera");
        assertNotNull(card);
        assertEquals("Room around the camera: 4 → 6", card.summary());
    }

    /** A remote server's error chunk as the client hands it on: the code, and the marks in {@code tai}. */
    private static FeatureRequest.Event remoteError(String code, int status, JSONObject marks) throws Exception {
        JSONObject tai = new JSONObject(marks.toString()).put("ok", false).put("error", code)
            .put("_statusCode", status).put("remote", true);
        return FeatureRequest.Event.of(new JSONObject().put("ok", false).put("code", code)
            .put("error", new JSONObject().put("code", code).put("message", "refused"))
            .put("tai", tai).put("_statusCode", status));
    }

    @Test
    public void aCallTheServerRefusedIsReadFromWhatTheModelWrote() throws Exception {
        String[] refused = {
            "<tool_call>\n<function=set_setting>\n<parameter=id>\ncutout.inset\n</parameter>\n"
                + "<parameter=value>\nup\n</parameter>\n</function>\n</tool_call>",
            "{\"name\": \"set_settings\", \"arguments\": {\"changes\":[{\"id\":\"cutout.inset\",\"value\":\"up\"}]\"}",
        };
        for (String generated : refused) {
            transport.script = (body, sink) -> {
                sink.onEvent(remoteError("tool_use_failed", 400,
                    new JSONObject().put("failed_generation", generated)));
                sink.onEvent(FeatureRequest.Event.done());
            };
            SettingsCard card = ask("about the camera");
            assertNotNull(generated, card);
            assertEquals(generated, "Room around the camera: 4 → 6", card.summary());
        }
    }

    @Test
    public void aRefusedCallWithNothingReadableIsAnError() throws Exception {
        transport.script = (body, sink) -> {
            sink.onEvent(remoteError("tool_use_failed", 400, new JSONObject().put("failed_generation",
                "<tool_call>\n<function=setStudents>\n</function>\n</tool_call>")));
            sink.onEvent(FeatureRequest.Event.done());
        };
        long chat = store.createChat(1);
        engine.send(chat, "about the camera");
        List<AssistantMessage> all = store.messages(chat);
        AssistantMessage answer = all.get(all.size() - 1);
        assertEquals(AssistantMessage.STATE_ERROR, answer.state);
        assertEquals(AssistantMessage.ERROR_OTHER, answer.errorCode);
        assertEquals("4", stored("cutout.inset"));
    }

    @Test
    public void aFreeLimitKeepsWhenItLifts() throws Exception {
        transport.script = (body, sink) -> {
            sink.onEvent(remoteError("rate_limit_exceeded", 429, new JSONObject().put("retry_at_ms", 1_539_000L)));
            sink.onEvent(FeatureRequest.Event.done());
        };
        long chat = store.createChat(1);
        engine.send(chat, "about the camera");
        List<AssistantMessage> all = store.messages(chat);
        AssistantMessage answer = all.get(all.size() - 1);
        assertEquals(AssistantMessage.STATE_ERROR, answer.state);
        assertEquals("free_limit@1539000", answer.errorCode);
        assertEquals(1_539_000L, AssistantMessage.freeLimitLiftsAt(answer.errorCode));
    }

    @Test
    public void nothingChangesUntilApplyAndApplyGoesThroughTheRegistryAndTheApplier() throws Exception {
        transport.script = (body, sink) -> sink.onEvent(toolCall("set_setting", SET_INSET_UP));
        long chat = store.createChat(1);
        engine.send(chat, "about the camera");
        long answer = store.messages(chat).get(1).id;
        assertEquals("4", stored("cutout.inset"));
        assertTrue(refreshed.isEmpty());

        SettingsApplier applier = new SettingsApplier(new SettingsApplier.Host() {
            @Override
            public boolean isLauncherResumed() {
                return true;
            }

            @Override
            public void run(@NonNull SettingRefresh refresh) {
                refreshed.add(refresh);
            }
        });
        assertTrue(cards.apply(answer, registry, applier));
        assertEquals("6", stored("cutout.inset"));
        assertEquals(SettingRefresh.RESTYLE, refreshed.get(0));
        assertEquals(SettingsCard.State.APPLIED, cards.get(answer).state());
        assertFalse("a second tap writes nothing", cards.apply(answer, registry, applier));
        assertEquals(1, refreshed.size());
    }

    @Test
    public void aCardsWordsAreProductCopy() throws Exception {
        transport.script = (body, sink) -> sink.onEvent(toolCall("set_setting", SET_INSET_UP));
        SettingsCard card = ask("about the camera");
        String shown = card.summary();
        assertFalse(shown, shown.contains("cutout.inset"));
        assertFalse(shown.toLowerCase().contains("gemma"));
        assertEquals("Room around the camera: 4 → 6", shown);
    }

    @Test
    public void theKeywordLookupFindsAProblemInThePersonsWords() {
        List<String> ids = shortlistIds("my eyes hurt at night");
        assertTrue(ids.toString(), ids.contains("theme.mode"));
        assertTrue(ids.toString(), ids.contains("terminal.contrast"));
        assertTrue(shortlistIds("leave more room around the camera").get(0).equals("cutout.inset"));
        assertTrue(shortlistIds("zzzz qqqq").isEmpty());
    }

    private List<String> shortlistIds(String message) {
        List<String> ids = new ArrayList<>();
        for (AssistantSettingsTurn.Candidate c : AssistantSettingsTurn.lookup(registry, message).offered) {
            ids.add(c.declaration.id);
        }
        return ids;
    }
}
