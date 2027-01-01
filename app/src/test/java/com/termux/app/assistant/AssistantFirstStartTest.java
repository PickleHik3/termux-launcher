package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.assistant.link.CodingAgent;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Who is asked who answers, and what comes of picking one that is not there yet (ADR 0105). */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantFirstStartTest {
    private final Context context = ApplicationProvider.getApplicationContext();
    private SharedPreferences store;

    @Before
    public void setUp() {
        store = context.getSharedPreferences("first_start_test", Context.MODE_PRIVATE);
        store.edit().clear().commit();
    }

    private AssistantFirstStart.Step after(boolean used, boolean answers) {
        store.edit().clear().commit();
        AssistantFirstStart start = new AssistantFirstStart(store);
        start.begin(used, answers);
        return start.step();
    }

    @Test
    public void onlyWhoNeverUsedItIsAsked() {
        assertEquals(AssistantFirstStart.Step.WHO, after(false, false));
        assertEquals("a key was given in setup", AssistantFirstStart.Step.TRY, after(false, true));
        assertEquals(AssistantFirstStart.Step.DONE, after(true, false));
        assertEquals(AssistantFirstStart.Step.DONE, after(true, true));
    }

    @Test
    public void whatWasDecidedStaysButForAKeyGivenMeanwhile() {
        AssistantFirstStart start = new AssistantFirstStart(store);
        start.begin(false, false);
        start.begin(true, false);
        assertEquals("the chat is this start's own", AssistantFirstStart.Step.WHO, start.step());
        start.begin(false, true);
        assertEquals(AssistantFirstStart.Step.TRY, start.step());
        start.to(AssistantFirstStart.Step.DONE);
        start.begin(false, false);
        assertEquals("shown once", AssistantFirstStart.Step.DONE, start.step());
    }

    @Test
    public void oneThatArrivesAnswersOnlyWhileItIsWaitedFor() {
        context.getSharedPreferences("assistant_agents", Context.MODE_PRIVATE).edit().clear().commit();
        OtherAgentSettings settings = new OtherAgentSettings(context);
        assertTrue("never switched", settings.mayOffer());
        assertFalse(settings.isOn());

        settings.setComing(CodingAgent.CODEX);
        assertFalse("another", settings.arrives(CodingAgent.OPENCODE));
        assertFalse(settings.isOn());
        assertTrue(settings.arrives(CodingAgent.CODEX));
        assertTrue(settings.isOn());
        assertEquals(new AgentPick(CodingAgent.CODEX, null, null), settings.picked());
        assertNull(settings.coming());

        settings.setComing(CodingAgent.OPENCODE);
        settings.setPicked(null);
        assertFalse("the user chose another meanwhile", settings.arrives(CodingAgent.OPENCODE));
        assertNull(settings.picked());

        settings.setComing(CodingAgent.CODEX);
        settings.setOn(false);
        assertFalse("switched off by the user", settings.mayOffer());
        assertFalse("and it stays off when the install ends", settings.arrives(CodingAgent.CODEX));
        assertFalse(settings.isOn());
    }

    @Test
    public void theStoreHasThreeOfThem() {
        assertEquals("claude-code", AgentInstalls.item(CodingAgent.CLAUDE));
        assertEquals("codex", AgentInstalls.item(CodingAgent.CODEX));
        assertEquals("opencode", AgentInstalls.item(CodingAgent.OPENCODE));
        for (CodingAgent each : CodingAgent.values()) {
            if (each != CodingAgent.CLAUDE && each != CodingAgent.CODEX && each != CodingAgent.OPENCODE) assertNull(each.title, AgentInstalls.item(each));
        }
    }
}
