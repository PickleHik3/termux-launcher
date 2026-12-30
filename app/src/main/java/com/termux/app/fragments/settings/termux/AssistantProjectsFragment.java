package com.termux.app.fragments.settings.termux;

import android.content.Context;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;

import com.termux.R;
import com.termux.app.assistant.AssistantEngine;
import com.termux.app.assistant.agent.knowledge.AgentKnowledge;
import com.termux.app.assistant.agent.knowledge.ProjectTrust;
import com.termux.app.fragments.settings.SettingsChoicePreference;

import java.util.Collections;
import java.util.Map;

/**
 * Settings › AI › Assistant › Projects: every folder the user was asked about ({@link ProjectTrust}), with
 * the answer, to change it or be asked again.
 */
@Keep
public class AssistantProjectsFragment extends AssistantKeepsFragment<Map<String, Boolean>> {
    private static final String ASK = ProjectTrust.Trust.ASKS.name();

    @Override
    int title() {
        return R.string.assistant_projects_title;
    }

    @Override
    int lede() {
        return R.string.assistant_projects_lede;
    }

    @NonNull
    @Override
    Map<String, Boolean> read(@NonNull Context app) {
        AgentKnowledge knowledge = AssistantEngine.getInstance(app).knowledge();
        return knowledge == null ? Collections.emptyMap() : knowledge.trust().answers();
    }

    @Override
    void show(@NonNull Context context, @NonNull PreferenceScreen screen, @NonNull Map<String, Boolean> answers) {
        if (answers.isEmpty()) {
            screen.addPreference(note(context, getString(R.string.assistant_projects_none)));
            return;
        }
        Context app = context.getApplicationContext();
        PreferenceCategory all = new PreferenceCategory(context);
        screen.addPreference(all);
        for (Map.Entry<String, Boolean> answer : answers.entrySet()) {
            String folder = answer.getKey();
            SettingsChoicePreference row = new SettingsChoicePreference(context, null);
            row.setPersistent(false);
            row.setTitle(shown(folder));
            row.setDialogTitle(shown(folder));
            row.setEntries(new CharSequence[] {getString(R.string.assistant_project_use),
                getString(R.string.assistant_project_ignore), getString(R.string.assistant_projects_ask)});
            row.setEntryValues(new CharSequence[] {ProjectTrust.Trust.TRUSTED.name(), ProjectTrust.Trust.UNTRUSTED.name(), ASK});
            row.setValue((answer.getValue() ? ProjectTrust.Trust.TRUSTED : ProjectTrust.Trust.UNTRUSTED).name());
            row.setOnPreferenceChangeListener((changed, value) -> {
                change(() -> {
                    AgentKnowledge knowledge = AssistantEngine.getInstance(app).knowledge();
                    if (knowledge != null) knowledge.trust().change(folder, ProjectTrust.Trust.valueOf(String.valueOf(value)));
                });
                return true;
            });
            all.addPreference(row);
        }
    }
}
