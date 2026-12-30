package com.termux.app.fragments.settings.termux;

import android.content.Context;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.assistant.AssistantEngine;
import com.termux.app.assistant.agent.knowledge.AgentKnowledge;
import com.termux.app.assistant.agent.knowledge.Skill;

/** Settings › AI › Assistant › Skills: the user's own ones that were found, and what was not loaded and why. */
@Keep
public class AssistantSkillsFragment extends AssistantKeepsFragment<AgentKnowledge.Loaded> {
    private static final int LINE_CHARS = 120;

    @Override
    int title() {
        return R.string.assistant_skills_title;
    }

    @Override
    int lede() {
        return R.string.assistant_skills_lede;
    }

    @NonNull
    @Override
    AgentKnowledge.Loaded read(@NonNull Context app) {
        AgentKnowledge knowledge = AssistantEngine.getInstance(app).knowledge();
        return knowledge == null ? new AgentKnowledge.Loaded() : knowledge.load(null);
    }

    @Override
    void show(@NonNull Context context, @NonNull PreferenceScreen screen, @NonNull AgentKnowledge.Loaded found) {
        if (found.skills.isEmpty()) {
            screen.addPreference(note(context, getString(R.string.assistant_skills_none)));
        } else {
            PreferenceCategory all = new PreferenceCategory(context);
            screen.addPreference(all);
            for (Skill skill : found.skills) {
                all.addPreference(row(context, skill.name, line(skill.description), () -> tell(skill)));
            }
        }
        if (found.diagnostics.isEmpty()) return;
        PreferenceCategory left = new PreferenceCategory(context);
        left.setTitle(R.string.assistant_skills_problems);
        screen.addPreference(left);
        left.addPreference(note(context, shown(String.join("\n\n", found.diagnostics))));
    }

    private void tell(@NonNull Skill skill) {
        Context context = getContext();
        if (context == null) return;
        new MaterialAlertDialogBuilder(context)
            .setTitle(skill.name)
            .setMessage(skill.description + "\n\n" + shown(skill.path))
            .setPositiveButton(R.string.action_sheet_close, null)
            .show();
    }

    /** The start of a description, which is written for a model and may be a page long. */
    @NonNull
    static String line(@NonNull String description) {
        String text = description.trim().replaceAll("\\s+", " ");
        if (text.length() <= LINE_CHARS) return text;
        int end = text.lastIndexOf(' ', LINE_CHARS);
        return text.substring(0, end > LINE_CHARS / 2 ? end : LINE_CHARS) + "…";
    }
}
