package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.link.AgentModel;
import com.termux.app.assistant.link.CodingAgent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AgentModelListsTest {
    private static final CodingAgent OPEN = CodingAgent.OPENCODE;

    private static final class Phone implements AgentModelLists.Phone {
        final Map<CodingAgent, String> kept = new EnumMap<>(CodingAgent.class);
        List<String> says = Arrays.asList("a/one", "b/two");
        int asked;
        long now = 1_000_000L;

        @Nullable @Override public File find(@NonNull CodingAgent agent) { return new File("/bin/" + agent.program); }
        @NonNull @Override public List<String> ask(@NonNull CodingAgent agent, @NonNull File program) throws IOException {
            asked++;
            if (says == null) throw new IOException("It does not run");
            return says;
        }
        @Nullable @Override public String kept(@NonNull CodingAgent agent) { return kept.get(agent); }
        @Override public void keep(@NonNull CodingAgent agent, @Nullable String said) { kept.put(agent, said); }
        @Override public long now() { return now; }
    }

    private final Phone phone = new Phone();
    private int told;

    private AgentModelLists lists() {
        AgentModelLists lists = new AgentModelLists(phone, Runnable::run, Runnable::run);
        lists.setObserver(() -> told++);
        return lists;
    }

    @Test public void whatAnAgentSaidStandsAtOnceTheNextTime() {
        AgentModelLists lists = lists();
        assertNull("it has not said yet", lists.of(OPEN));
        lists.look(OPEN);
        assertEquals(2, lists.of(OPEN).size());
        assertEquals(1, told);
        AgentModelLists later = lists();
        assertEquals(lists.of(OPEN), later.of(OPEN));
        later.look(OPEN);
        assertEquals("nor is it asked again", 1, phone.asked);
        phone.now += AgentModelLists.HOLDS_MS;
        later.look(OPEN);
        assertEquals(2, phone.asked);
        assertEquals("the same is nothing new", 1, told);
    }

    @Test public void oneThatDoesNotRunKeepsWhatItHadAndIsLeftAloneForAWhile() {
        AgentModelLists lists = lists();
        lists.look(OPEN);
        phone.says = null;
        phone.now += AgentModelLists.HOLDS_MS;
        lists.look(OPEN);
        lists.look(OPEN);
        assertEquals(2, phone.asked);
        assertEquals(2, lists.of(OPEN).size());
        // The user signed in: it is asked at once.
        phone.says = Collections.singletonList("a/three");
        lists.forget(OPEN);
        lists.look(OPEN);
        assertEquals("a/three", lists.of(OPEN).get(0).id);
    }

    @Test public void eachHasANameAndNoTwoTheSame() {
        List<AgentModel> named = AgentModelLists.named(Arrays.asList(new AgentModel("a/gpt-5", "GPT-5", Collections.emptyList()),
            new AgentModel("b/gpt-5", "GPT-5", Collections.emptyList()), new AgentModel("a/other", "Other", Collections.emptyList())));
        assertEquals("GPT-5 (a)", named.get(0).name);
        assertEquals("GPT-5 (b)", named.get(1).name);
        assertEquals("Other", named.get(2).name);
        AgentModelLists lists = lists();
        lists.look(OPEN);
        assertEquals("one it does not list is called by its id", "Gone Model", lists.nameOf(OPEN, "a/gone-model"));
    }

    @Test public void theOneInUseAndFiveBeforeItAreKept() {
        UsedModels used = new UsedModels(androidx.test.core.app.ApplicationProvider.getApplicationContext());
        for (int i = 0; i < 7; i++) used.use(UsedModels.online("m" + i));
        used.use(UsedModels.of(CodingAgent.CLAUDE, "opus"));
        used.use(UsedModels.online("m5"));
        assertEquals(Arrays.asList("online m5", "claude opus", "online m6", "online m4", "online m3", "online m2"), used.all());
    }
}
