package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.FeatureRequest;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.settings.TrmxLookSettingsAdapter;
import com.termux.shared.termux.settings.registry.InMemorySettingStore;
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
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/** A settings card keeps its state: Undo, "changed since", the chat store and the next request. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantCardStateTest {
    private static final class Transport implements ChatTransport {
        final List<String> bodies = new ArrayList<>();
        boolean call = true;
        /** The change it asks for. */
        String change = "{\"id\":\"cutout.inset\",\"value\":\"up\"}";

        @NonNull
        @Override
        public Call start(@NonNull String body, @NonNull FeatureRequest.Sink sink) {
            bodies.add(body);
            boolean makeCall = call;
            return new Call() {
                @Override
                public void cancel() {
                }

                @Override
                public void await() throws Exception {
                    if (makeCall) {
                        JSONObject c = new JSONObject().put("index", 0).put("id", "call_0").put("type", "function")
                            .put("function", new JSONObject().put("name", "set_setting")
                                .put("arguments", change));
                        JSONObject chunk = new JSONObject().put("choices", new JSONArray().put(new JSONObject()
                            .put("index", 0).put("delta", new JSONObject().put("tool_calls",
                                new JSONArray().put(c))).put("finish_reason", JSONObject.NULL)));
                        sink.onEvent(FeatureRequest.Event.of(chunk));
                    } else {
                        sink.onEvent(FeatureRequest.Event.text("Sunny."));
                        sink.onEvent(FeatureRequest.Event.done());
                    }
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
    private SettingsApplier applier;
    private final List<SettingRefresh> refreshed = new ArrayList<>();

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        file = new File(context.getCacheDir(), "card_state_" + System.nanoTime() + ".db");
        store = new AssistantChatStore(file);
        transport = new Transport();
        SettingStore memory = new InMemorySettingStore();
        registry = new SettingsRegistry(which -> memory, SettingDeclarations.ALL);
        applier = new SettingsApplier(new SettingsApplier.Host() {
            @Override
            public boolean isLauncherResumed() {
                return true;
            }

            @Override
            public void run(@NonNull SettingRefresh refresh) {
                refreshed.add(refresh);
            }
        });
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

    /** Asks for bigger text on a chat; returns the answer's message id. */
    private long askBigger(long chat) {
        return ask(chat, "about the camera");
    }

    private long ask(long chat, String words) {
        transport.call = true;
        assertTrue(engine.send(chat, words));
        List<AssistantMessage> all = store.messages(chat);
        return all.get(all.size() - 1).id;
    }

    @Test
    public void applyThenUndoRestoresTheOldValuesThroughTheRegistry() {
        // One the launcher reloads for; most settings it follows by itself.
        transport.change = "{\"id\":\"theme.mode\",\"value\":\"dark\"}";
        String before = registry.get("theme.mode");
        long answer = ask(store.createChat(1), "make it dark");
        assertTrue(cards.apply(answer, registry, applier));
        assertEquals("dark", registry.get("theme.mode"));
        SettingsCard card = cards.get(answer);
        assertEquals(SettingsCard.State.APPLIED, card.state());
        refreshed.clear();
        assertTrue(cards.undo(answer, registry, applier));
        assertEquals(before, registry.get("theme.mode"));
        assertEquals(SettingsCard.State.UNDONE, card.state());
        assertFalse("the launcher refreshes as it does from Settings", refreshed.isEmpty());
        assertFalse("Undo is once", cards.undo(answer, registry, applier));
    }

    @Test
    public void undoRestoresTheValueFromJustBeforeApplyNotFromTheProposal() {
        long answer = askBigger(store.createChat(1));
        registry.set("cutout.inset", "10");
        assertTrue(cards.apply(answer, registry, applier));
        assertEquals("6", registry.get("cutout.inset"));
        assertTrue(cards.undo(answer, registry, applier));
        assertEquals("10", registry.get("cutout.inset"));
    }

    /** The Dock's Opacity shows the Look's number until it is set: after Undo it follows the Look again. */
    @Test
    public void undoHasAValueThatFollowedFollowAgain() {
        TrmxLookStore look = new StoredTrmxLookStore(new MemoryLookStore());
        SettingsRegistry looks = new SettingsRegistry(which -> new InMemorySettingStore(), Collections.emptyList(),
            Collections.singletonList(new TrmxLookSettingsAdapter(look)));
        String id = "look.control-bar.opacity", shown = looks.get(id);
        long answer = askBigger(store.createChat(1));
        cards.put(answer, SettingsCard.changes(Collections.singletonList(
            new SettingsCard.Item(id, "Dock opacity", shown, "35", shown, "35")), Collections.emptyList()));
        assertTrue(cards.apply(answer, looks, applier));
        assertEquals("35", looks.get(id));
        assertTrue(cards.undo(answer, looks, applier));
        assertTrue("it holds no value of its own", looks.follows(id));
        assertEquals(shown, looks.get(id));
    }

    /** The same for a value an online model set itself: twice in one answer, then one Undo. */
    @Test
    public void undoOfAnAgentsChangeHasTheValueFollowAgain() throws Exception {
        TrmxLookStore look = new StoredTrmxLookStore(new MemoryLookStore());
        SettingsRegistry looks = new SettingsRegistry(which -> new InMemorySettingStore(), Collections.emptyList(),
            Collections.singletonList(new TrmxLookSettingsAdapter(look)));
        String id = "look.control-bar.opacity", shown = looks.get(id);
        long answer = askBigger(store.createChat(1));
        AssistantLauncherTool tool = new AssistantLauncherTool(() -> looks, () -> applier, cards, null);
        File here = ApplicationProvider.getApplicationContext().getCacheDir();
        ToolContext context = new ToolContext(1, answer, here, here, () -> false, piece -> { }, new HashSet<>());
        for (String value : new String[] {"35", "40"}) {
            tool.run(new JSONObject().put("action", "settings_set").put("id", id).put("value", value), context);
            assertEquals(value, looks.get(id));
        }
        assertTrue(cards.undo(answer, looks, applier));
        assertTrue("it holds no value of its own", looks.follows(id));
        assertEquals(shown, looks.get(id));
    }

    @Test
    public void leavingThePageDropsMemoryAndReopeningReadsTheStore() {
        cards.attach(store);
        long answer = askBigger(store.createChat(1));
        cards.apply(answer, registry, applier);
        cards.clear();
        assertTrue(cards.all().isEmpty());
        assertEquals(SettingsCard.State.APPLIED, cards.get(answer).state());
    }

    @Test
    public void forgettingAChatsMessagesDropsTheirCards() {
        long chat = store.createChat(1);
        askBigger(chat);
        assertFalse(cards.all().isEmpty());
        cards.forget(store.messages(chat));
        assertTrue(cards.all().isEmpty());
    }

    /** A theme that changes draws the page anew, and the one that goes still holds the chat as it was. */
    @Test
    public void aPageWithAnOlderCopyOfTheChatBringsNoOlderCardBack() {
        cards.attach(store);
        long chat = store.createChat(1), answer = askBigger(chat);
        cards.apply(answer, registry, applier);
        java.util.List<AssistantMessage> older = store.messages(chat);
        cards.undo(answer, registry, applier);
        cards.adopt(older);
        assertEquals(SettingsCard.State.UNDONE, cards.all().get(answer).state());
        cards.remove(answer);
        cards.adopt(older);
        assertNull(cards.all().get(answer));
        assertNull(cards.get(answer));
        SettingsCard again = SettingsCard.fromJson(older.get(older.size() - 1).card);
        cards.put(answer, again);
        cards.adopt(older);
        assertEquals(again, cards.all().get(answer));
    }

    @Test
    public void anOutsideChangeDisablesUndoAndTheCardSaysSo() {
        long answer = askBigger(store.createChat(1));
        cards.apply(answer, registry, applier);
        registry.set("cutout.inset", "13");
        SettingsCard card = cards.get(answer);
        assertTrue(cards.refresh(answer, card, registry));
        assertEquals(SettingsCard.State.CHANGED_SINCE, card.state());
        assertFalse(cards.undo(answer, registry, applier));
        assertEquals("nothing is written", "13", registry.get("cutout.inset"));
        assertEquals(SettingsCard.State.CHANGED_SINCE, card.state());
        registry.set("cutout.inset", "6");
        cards.refresh(answer, card, registry);
        assertEquals("set back, Undo works again", SettingsCard.State.APPLIED, card.state());
    }

    @Test
    public void undoChecksTheValuesItselfWhenNothingRefreshedFirst() {
        long answer = askBigger(store.createChat(1));
        cards.apply(answer, registry, applier);
        registry.set("cutout.inset", "2");
        assertFalse(cards.undo(answer, registry, applier));
        assertEquals(SettingsCard.State.CHANGED_SINCE, cards.get(answer).state());
        assertEquals("2", registry.get("cutout.inset"));
    }

    @Test
    public void aCardsStateSurvivesTheStoreAndAReopen() {
        long chat = store.createChat(1);
        long answer = askBigger(chat);
        cards.apply(answer, registry, applier);
        store.close();

        AssistantChatStore reopened = new AssistantChatStore(file);
        try {
            AssistantCards fresh = new AssistantCards();
            fresh.attach(reopened);
            fresh.adopt(reopened.messages(chat));
            SettingsCard card = fresh.all().get(answer);
            assertNotNull(card);
            assertEquals(SettingsCard.State.APPLIED, card.state());
            assertEquals("Room around the camera: 4 → 6", card.items.get(0).line());
            assertEquals("6", card.items.get(0).written);
            assertTrue("Undo still works after a restart", fresh.undo(answer, registry, applier));
            assertEquals("4", registry.get("cutout.inset"));

            AssistantCards again = new AssistantCards();
            again.attach(reopened);
            assertEquals(SettingsCard.State.UNDONE, again.get(answer).state());
        } finally {
            reopened.close();
        }
    }

    @Test
    public void notNowWritesNothingAndTheDeclinedCardSurvivesAReopen() {
        long chat = store.createChat(1);
        long answer = askBigger(chat);
        assertTrue(cards.decline(answer));
        assertEquals("4", registry.get("cutout.inset"));
        assertEquals(SettingsCard.State.NOT_APPLIED, cards.get(answer).state());
        assertFalse("A declined card cannot be applied", cards.apply(answer, registry, applier));
        assertFalse("or declined again", cards.decline(answer));
        assertFalse("or undone", cards.undo(answer, registry, applier));
        assertEquals("4", registry.get("cutout.inset"));
        assertNull("a declined card sends no note to the model", cards.get(answer).note());
        store.close();

        AssistantChatStore reopened = new AssistantChatStore(file);
        try {
            AssistantCards fresh = new AssistantCards();
            fresh.attach(reopened);
            fresh.adopt(reopened.messages(chat));
            assertEquals(SettingsCard.State.NOT_APPLIED, fresh.all().get(answer).state());
            assertEquals("Room around the camera: 4 → 6", fresh.all().get(answer).items.get(0).line());
        } finally {
            reopened.close();
        }
    }

    @Test
    public void aStoredCardFromBeforeNotNowStillReads() {
        String old = "{\"v\":1,\"kind\":\"CHANGES\",\"state\":\"UNDONE\",\"items\":[],\"links\":[]}";
        assertEquals(SettingsCard.State.UNDONE, SettingsCard.fromJson(old).state());
    }

    @Test
    public void aStoredChatWithoutCardDataStillLoads() {
        store.close();
        // A version 3 file: no card column.
        SQLiteDatabase old = SQLiteDatabase.openOrCreateDatabase(file, null);
        old.execSQL("CREATE TABLE chats (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL DEFAULT '', "
            + "created_ms INTEGER NOT NULL, updated_ms INTEGER NOT NULL)");
        old.execSQL("CREATE TABLE messages (id INTEGER PRIMARY KEY AUTOINCREMENT, chat_id INTEGER NOT NULL, "
            + "role TEXT NOT NULL, text TEXT NOT NULL DEFAULT '', state TEXT NOT NULL, error_code TEXT, "
            + "created_ms INTEGER NOT NULL, duration_ms INTEGER, ttft_ms INTEGER, output_tokens INTEGER, "
            + "thinking TEXT, thinking_ms INTEGER)");
        old.execSQL("INSERT INTO chats (title, created_ms, updated_ms) VALUES ('t', 1, 1)");
        old.execSQL("INSERT INTO messages (chat_id, role, text, state, created_ms) "
            + "VALUES (1, 'assistant', 'Room around the camera: 4 → 5', 'complete', 1)");
        old.setVersion(3);
        old.close();

        AssistantChatStore migrated = new AssistantChatStore(file);
        try {
            List<AssistantMessage> messages = migrated.messages(1);
            assertEquals(1, messages.size());
            assertEquals("Room around the camera: 4 → 5", messages.get(0).text);
            assertNull(messages.get(0).card);
        } finally {
            migrated.close();
        }
        assertNull(SettingsCard.fromJson("not json"));
        assertNull(SettingsCard.fromJson("{\"kind\":\"GONE\",\"state\":\"APPLIED\"}"));
    }

    @Test
    public void onlyAOneLineNoteOfAnAppliedChangeReachesTheNextRequest() throws Exception {
        long chat = store.createChat(1);
        long answer = askBigger(chat);
        cards.apply(answer, registry, applier);
        transport.call = false;
        assertTrue(engine.send(chat, "what is the weather"));
        String second = assistantTexts(transport.bodies.get(transport.bodies.size() - 1));
        assertEquals("Applied: Room around the camera: 4 → 6", second);

        // An offered card, and an undone one, send nothing of themselves.
        long other = askBigger(store.createChat(2));
        transport.call = false;
        long otherChat = store.message(other).chatId;
        assertTrue(engine.send(otherChat, "what is the weather"));
        assertEquals("", assistantTexts(transport.bodies.get(transport.bodies.size() - 1)));
        cards.apply(other, registry, applier);
        cards.undo(other, registry, applier);
        assertTrue(engine.send(otherChat, "and tomorrow"));
        assertEquals("", assistantTexts(transport.bodies.get(transport.bodies.size() - 1)));
    }

    @Test
    public void anOfferedOrUndoneCardTakesItsRequestWithIt() throws Exception {
        long chat = store.createChat(1);
        long answer = askBigger(chat);
        transport.call = false;
        assertTrue(engine.send(chat, "what is the weather"));
        assertAlternates(transport.bodies.get(transport.bodies.size() - 1), "what is the weather");

        cards.apply(answer, registry, applier);
        cards.undo(answer, registry, applier);
        assertTrue(engine.send(chat, "and tomorrow"));
        assertAlternates(transport.bodies.get(transport.bodies.size() - 1), "and tomorrow");
    }

    @Test
    public void anAppliedCardKeepsItsRequestAndNote() throws Exception {
        long chat = store.createChat(1);
        long answer = askBigger(chat);
        cards.apply(answer, registry, applier);
        transport.call = false;
        assertTrue(engine.send(chat, "what is the weather"));
        JSONArray messages = new JSONObject(transport.bodies.get(transport.bodies.size() - 1))
            .getJSONArray("messages");
        List<String> roles = new ArrayList<>();
        for (int i = 0; i < messages.length(); i++) roles.add(messages.getJSONObject(i).getString("role"));
        assertTrue(roles.toString(), roles.contains("assistant"));
        assertEquals("user", roles.get(roles.indexOf("assistant") - 1));
    }

    /** No two user messages in a row, and the last one is {@code lastUser}. */
    private static void assertAlternates(String body, String lastUser) throws Exception {
        JSONArray messages = new JSONObject(body).getJSONArray("messages");
        String previous = "";
        for (int i = 0; i < messages.length(); i++) {
            String role = messages.getJSONObject(i).getString("role");
            assertFalse("two user turns in a row: " + body, role.equals("user") && previous.equals("user"));
            previous = role;
        }
        assertEquals(lastUser, messages.getJSONObject(messages.length() - 1).getString("content"));
    }

    private static String assistantTexts(String body) throws Exception {
        JSONArray messages = new JSONObject(body).getJSONArray("messages");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < messages.length(); i++) {
            JSONObject m = messages.getJSONObject(i);
            if (!"assistant".equals(m.getString("role"))) continue;
            String content = m.getString("content");
            if (content.equals("Sunny.")) continue;
            if (out.length() > 0) out.append('\n');
            out.append(content);
        }
        return out.toString();
    }
}
