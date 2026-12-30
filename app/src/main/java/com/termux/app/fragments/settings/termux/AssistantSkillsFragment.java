package com.termux.app.fragments.settings.termux;

import android.content.Context;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.assistant.AssistantEngine;
import com.termux.app.assistant.LauncherSkill;
import com.termux.app.assistant.agent.knowledge.AgentKnowledge;
import com.termux.app.assistant.agent.knowledge.Skill;

/** Settings › AI › Assistant › Skills: the user's own ones that were found, and what was not loaded and why. */
@Keep
public class AssistantSkillsFragment extends AssistantKeepsFragment<AssistantSkillsFragment.Found> {
    private static final int LINE_CHARS = 120;

    static final class Found {
        @NonNull final AgentKnowledge.Loaded all;
        /** How the one that the launcher writes stands, and where it lies. */
        @NonNull final LauncherSkill.State own;
        @NonNull final String ownPath;

        Found(@NonNull AgentKnowledge.Loaded all, @NonNull LauncherSkill own) {
            this.all = all;
            this.own = own.state();
            ownPath = own.file().getPath();
        }
    }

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
    Found read(@NonNull Context app) {
        AgentKnowledge knowledge = AssistantEngine.getInstance(app).knowledge();
        return new Found(knowledge == null ? new AgentKnowledge.Loaded() : knowledge.load(null), LauncherSkill.forApp(app));
    }

    @Override
    void show(@NonNull Context context, @NonNull PreferenceScreen screen, @NonNull Found found) {
        PreferenceCategory all = new PreferenceCategory(context);
        screen.addPreference(all);
        boolean changed = found.own == LauncherSkill.State.CHANGED, own = false;
        for (Skill skill : found.all.skills) {
            boolean ours = skill.path.equals(found.ownPath);
            own |= ours;
            all.addPreference(row(context, skill.name, ours && changed ? getString(R.string.assistant_skill_changed) : line(skill.description),
                () -> tell(skill.name, skill.description, ours ? found.own : LauncherSkill.State.NONE, skill.path)));
        }
        // Gone, or changed so that it is no skill any more.
        if (!own && (changed || found.own == LauncherSkill.State.GONE)) {
            String line = getString(changed ? R.string.assistant_skill_changed : R.string.assistant_skill_gone);
            all.addPreference(row(context, LauncherSkill.NAME, line, () -> tell(LauncherSkill.NAME, "", found.own, found.ownPath)));
        }
        if (all.getPreferenceCount() == 0) {
            screen.removePreference(all);
            screen.addPreference(note(context, getString(R.string.assistant_skills_none)));
        }
        if (found.all.diagnostics.isEmpty()) return;
        PreferenceCategory left = new PreferenceCategory(context);
        left.setTitle(R.string.assistant_skills_problems);
        screen.addPreference(left);
        left.addPreference(note(context, shown(String.join("\n\n", found.all.diagnostics))));
    }

    /** {@code own}: how it stands with the launcher's own skill; NONE for any other. */
    private void tell(@NonNull String name, @NonNull String description, @NonNull LauncherSkill.State own, @NonNull String path) {
        Context context = getContext();
        if (context == null) return;
        Context app = context.getApplicationContext();
        boolean changed = own == LauncherSkill.State.CHANGED, gone = own == LauncherSkill.State.GONE;
        StringBuilder text = new StringBuilder(description);
        if (own == LauncherSkill.State.KEPT) text.append("\n\n").append(getString(R.string.assistant_skill_own));
        if (changed) text.append("\n\n").append(getString(R.string.assistant_skill_changed)).append(' ').append(getString(R.string.assistant_skill_put_back_line));
        if (gone) text.append(getString(R.string.assistant_skill_gone));
        text.append("\n\n").append(shown(path));
        MaterialAlertDialogBuilder card = new MaterialAlertDialogBuilder(context)
            .setTitle(name)
            .setMessage(text.toString().trim())
            .setPositiveButton(R.string.action_sheet_close, null);
        if (changed || gone) {
            card.setNegativeButton(R.string.assistant_skill_put_back, (dialog, which) -> change(() -> LauncherSkill.forApp(app).putBack(app)));
        }
        card.show();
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
