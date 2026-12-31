package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.FeatureRequest;
import com.termux.ai.TaiCallerRequests;
import com.termux.ai.TaiFeaturePlans;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiRemoteSettings;
import com.termux.app.launcher.widget.builtin.NotificationsWidgetData;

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
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** "What did I miss?" through the engine: what it may send, what it answers by itself, and what stays of it. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantMissedLoopTest {

    private static final String SUMS_UP = "Now: Sara waits for you\n1: Sara asks about 8 pm";

    private final List<String> bodies = new ArrayList<>();
    private final List<NotificationsWidgetData.Item> shade = new ArrayList<>();
    private boolean access = true;
    @Nullable private Boolean sends;
    private Set<String> told = Collections.emptySet();
    private String answers = SUMS_UP;
    private Runnable whileAnswered = () -> { };
    private String model = "remote/openai/gpt-oss-120b";
    private File file;
    private AssistantChatStore store;
    private AssistantEngine engine;
    private long chat;

    @Before
    public void setUp() {
        file = new File(ApplicationProvider.getApplicationContext().getCacheDir(), "missed_" + System.nanoTime() + ".db");
        store = new AssistantChatStore(file);
        engine = new AssistantEngine(store, (body, sink) -> {
            bodies.add(body);
            return new ChatTransport.Call() {
                @Override public void cancel() { }

                @Override public void await() throws Exception {
                    sink.onEvent(FeatureRequest.Event.of(new JSONObject().put("choices", new JSONArray().put(
                        new JSONObject().put("delta", new JSONObject().put("content", answers))))));
                    whileAnswered.run();
                    sink.onEvent(FeatureRequest.Event.done());
                }
            };
        }, () -> 4096, Runnable::run, Runnable::run, Runnable::run, () -> 1000L, null, new AssistantCards(), () -> model);
        engine.setMissed(new AssistantMissedSource(ApplicationProvider.getApplicationContext()) {
            @Override boolean access() { return access; }
            @Override Boolean sends() { return sends; }
            @Override void told(@NonNull Set<String> seen) { told = seen; }

            @NonNull @Override AssistantMissed.Picked read(boolean all) {
                return AssistantMissed.pick(shade, "p.own", all ? Collections.emptySet() : told);
            }
        });
        chat = store.createChat(1L);
        shade.add(new NotificationsWidgetData.Item("k", "p.messages", "Messages", "Sara", "Does 8 pm work?", 500L, null, 0, true));
    }

    @After
    public void tearDown() {
        store.close();
        file.delete();
    }

    private AssistantMessage ask(String question) {
        assertTrue(engine.send(chat, question));
        return last();
    }

    private AssistantMessage last() {
        List<AssistantMessage> all = store.messages(chat);
        return all.get(all.size() - 1);
    }

    @Test
    public void anOnlineModelGetsThemOnlyAfterTheUserSaidYes() {
        AssistantMessage asks = ask("What did I miss?");
        assertEquals(AssistantMissed.Kind.ASKS, asks.missed().kind);
        assertTrue(bodies.isEmpty());
        sends = false;
        assertTrue(engine.retry(asks.id));
        assertEquals(AssistantMissed.Kind.KEPT, last().missed().kind);
        assertTrue(bodies.isEmpty());
        sends = true;
        assertTrue(engine.retry(asks.id));
        assertEquals(1, bodies.size());
        assertTrue(bodies.get(0).contains("Does 8 pm work?"));
        assertEquals("Sara waits for you", last().text);
        assertEquals("Sara asks about 8 pm", last().missed().apps.get(0).says());
    }

    @Test
    public void aModelOnThePhoneNeedsNoWordAndIsAskedForThemAlone() {
        model = "gemma-4-e2b";
        ask("How do I split a pane?");
        bodies.clear();
        ask("What did I miss?");
        assertEquals(1, bodies.size());
        assertFalse(bodies.get(0).contains("split a pane"));
        assertEquals(1, told.size());
        // Asked again with nothing new, it tells what still stands in the shade.
        ask("What did I miss?");
        assertEquals("Sara waits for you", last().text);
    }

    /** Summed up on the phone, they do not leave it with the next question to another model. */
    @Test
    public void aSummaryStaysOutOfWhatAnOnlineModelWasNotAllowed() {
        model = "gemma-4-e2b";
        ask("What did I miss?");
        model = "remote/openai/gpt-oss-120b";
        bodies.clear();
        answers = "Hi.";
        ask("hello");
        assertFalse(bodies.get(0), bodies.get(0).contains("Sara"));
        sends = true;
        ask("who wants what?");
        assertTrue(bodies.get(1), bodies.get(1).contains("Sara asks about 8 pm"));
    }

    /** An update or a crash ends the process while a summary is written: what is in the store then is all there is. */
    @Test
    public void aSummaryCutOffWithTheProcessIsStillKnownAsOne() {
        model = "gemma-4-e2b";
        AssistantMessage[] stored = {null};
        whileAnswered = () -> stored[0] = last();
        ask("What did I miss?");
        assertEquals(AssistantMissed.Kind.SUMMARY, stored[0].missed().kind);
        assertEquals("Sara waits for you", stored[0].text);
    }

    @Test
    public void aCardThatCannotBeReadIsNotSentOnlineEither() {
        model = "gemma-4-e2b";
        AssistantMessage summary = ask("What did I miss?");
        store.setCard(summary.id, "{\"missed\":\"LATER_KIND\",\"apps\":[],\"others\":[]}");
        model = "remote/openai/gpt-oss-120b";
        bodies.clear();
        answers = "Hi.";
        ask("hello");
        assertFalse(bodies.get(0), bodies.get(0).contains("Sara"));
    }

    /** Whether they may leave the phone was decided by this model, so no other may get them. */
    @Test
    public void theRequestNamesTheModelThatWasJudged() throws Exception {
        model = "gemma-4-e2b";
        ask("What did I miss?");
        assertEquals(model, new JSONObject(bodies.get(0)).getString("model"));
        bodies.clear();
        model = null;
        assertEquals(AssistantMessage.STATE_ERROR, ask("What did I miss?").state);
        assertTrue(bodies.isEmpty());
    }

    /** With online second and no model on the phone, the request goes online: it must not pass for one on the phone. */
    @Test
    public void aModelThatIsOnlyFallenBackToCountsAsOnline() {
        android.content.Context context = ApplicationProvider.getApplicationContext();
        TaiRemoteSettings online = new TaiRemoteSettings(context);
        online.setBaseUrl("https://api.example.com/v1");
        online.setModelId("big");
        online.setRouting(TaiRemoteSettings.ROUTING_LOCAL_FIRST);
        assertTrue(TaiCallerRequests.isRemoteModel(TaiFeaturePlans.modelOf(context, TaiFunction.ASSISTANT)));
    }

    @Test
    public void withoutAccessOrNotificationsNoModelIsAsked() {
        model = "gemma-4-e2b";
        access = false;
        assertEquals(AssistantMissed.Kind.NO_ACCESS, ask("What did I miss?").missed().kind);
        access = true;
        shade.clear();
        assertEquals(AssistantMessage.STATE_COMPLETE, ask("What did I miss?").state);
        assertTrue(bodies.isEmpty() && told.isEmpty());
    }

    @Test
    public void stoppedItKeepsWhatItToldAndIsNotCountedAsTold() {
        sends = true;
        answers = "Now: Sara waits for you\n1: Sara asks about 8 pm\n2";
        whileAnswered = () -> {
            assertEquals("Sara waits for you", engine.live(last().chatId).text);
            assertEquals(1, engine.live(last().chatId).missed.apps.size());
            ConversationFakes.stopAll(engine);
        };
        AssistantMessage cut = ask("What did I miss?");
        assertEquals("Sara waits for you", cut.text);
        assertEquals(1, cut.missed().apps.size());
        assertTrue(told.isEmpty());
    }
}
