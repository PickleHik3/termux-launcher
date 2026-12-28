package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Settings › AI features › Assistant, as an answer that starts now reads it. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantAgentSettingsTest {

    private final Context context = ApplicationProvider.getApplicationContext();
    private final AssistantAgentSettings settings = new AssistantAgentSettings(context);

    @Test
    public void untouchedNothingIsSentAndTheAppDecides() {
        assertEquals(ApprovalMode.AUTO, settings.mode());
        assertEquals(null, settings.instructions());
        assertTrue(settings.options().isEmpty());
        assertEquals(0, settings.window());
        assertTrue(settings.compaction().enabled);
        assertEquals(0, settings.compaction().atTokens);
    }

    @Test
    public void whatIsChosenReachesTheNextAnswer() {
        SharedPreferences prefs = TermuxAppSharedPreferences.build(context).getSharedPreferences();
        prefs.edit().putString(TERMUX_APP.KEY_ASSISTANT_ASK_BEFORE, "deleting_only")
            .putString(TERMUX_APP.KEY_ASSISTANT_TEMPERATURE, "0.7")
            .putString(TERMUX_APP.KEY_ASSISTANT_THINKING, "high")
            .putString(TERMUX_APP.KEY_ASSISTANT_CONTEXT_WINDOW, "1m")
            .putString(TERMUX_APP.KEY_ASSISTANT_SUMMARISE_AT, "50k").commit();
        TermuxAppSharedPreferences.build(context).setAssistantInstructions("Answer in rhymes.");
        assertEquals(ApprovalMode.FULL, settings.mode());
        assertEquals("Answer in rhymes.", settings.instructions());
        assertEquals(0.7, ((Number) settings.options().get("temperature")).doubleValue(), 0.0001);
        assertEquals("high", settings.options().get("reasoning_effort"));
        assertEquals(1_000_000, settings.window());
        assertEquals(50_000, settings.compaction().atTokens);
        prefs.edit().putBoolean(TERMUX_APP.KEY_ASSISTANT_SUMMARISE, false).commit();
        assertFalse(settings.compaction().enabled);
    }
}
