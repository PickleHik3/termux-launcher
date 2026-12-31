package com.termux.app.assistant;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentCompaction;
import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Settings › AI › Assistant, as an agent's answer reads it. Every value is looked up when
 * it is asked for, which is when an answer starts, so a change holds from the next question on.
 */
final class AssistantAgentSettings {
    @Nullable private final TermuxAppSharedPreferences prefs;

    AssistantAgentSettings(@NonNull Context app) {
        prefs = TermuxAppSharedPreferences.build(app);
    }

    @NonNull
    ApprovalMode mode() {
        return prefs == null ? ApprovalMode.AUTO : ApprovalMode.of(prefs.getAssistantAskBefore());
    }

    /** The user's own opening of the prompt; null for the app's. */
    @Nullable
    String instructions() {
        return prefs == null ? null : prefs.getAssistantInstructions();
    }

    /** Whether the model is asked for its mood. */
    boolean moods() {
        return prefs == null || prefs.hasAssistantMoods();
    }

    /** How hard an online model is to think; null for its own choice. */
    @Nullable
    String thinking() {
        String thinking = prefs == null ? TERMUX_APP.ASSISTANT_DEFAULT : prefs.getAssistantThinking();
        return TERMUX_APP.ASSISTANT_DEFAULT.equals(thinking) ? null : thinking;
    }

    /** What a request carries of the user's: nothing for what stands on Default. */
    @NonNull
    Map<String, Object> options() {
        Map<String, Object> options = new LinkedHashMap<>();
        if (prefs == null) return options;
        String temperature = prefs.getAssistantTemperature(), thinking = thinking();
        if (!TERMUX_APP.ASSISTANT_DEFAULT.equals(temperature)) options.put("temperature", Double.valueOf(temperature));
        if (thinking != null) options.put("reasoning_effort", thinking);
        return options;
    }

    /** The window the user says the model has, in tokens; 0 for what the app knows of it. */
    int window() {
        return prefs == null ? 0 : SettingDeclarations.tokens(prefs.getAssistantContextWindow());
    }

    @NonNull
    AgentCompaction.Settings compaction() {
        AgentCompaction.Settings pi = AgentCompaction.Settings.DEFAULT;
        return prefs == null ? pi : new AgentCompaction.Settings(prefs.isAssistantSummarising(), pi.reserveTokens,
            pi.keepRecentTokens, SettingDeclarations.tokens(prefs.getAssistantSummariseAt()));
    }
}
