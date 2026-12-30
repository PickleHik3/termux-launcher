package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.ai.AgentAnswers;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.RegistryPreferenceDataStore;
import com.termux.app.fragments.settings.SettingsMaterialDialogs;
import com.termux.app.fragments.settings.SliderPreference;
import com.termux.app.material.M3;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import java.util.List;
import java.util.Locale;

/**
 * Settings › AI › Assistant: the rows for what an online model may do, what it uses and what its
 * answers are made with. Most save themselves through the registry; the two here do not fit a plain row.
 */
final class AssistantAgentRows {
    static final String CATEGORY = "tai_assistant_category";
    static final String MAY_CATEGORY = "assistant_may_category";
    static final String USES_CATEGORY = "assistant_uses_category";
    private static final String KEY_INSTRUCTIONS = "assistant_instructions_row";
    private static final String KEY_TEMPERATURE = "assistant_temperature_row";
    private static final int EDITOR_LINES_LEAST = 5, EDITOR_LINES_MOST = 12;

    private AssistantAgentRows() {
    }

    static void bind(@NonNull PreferenceFragmentCompat page, @NonNull RegistryPreferenceDataStore store) {
        Context context = page.requireContext();
        SliderPreference temperature = page.findPreference(KEY_TEMPERATURE);
        if (temperature != null) {
            List<String> steps = SettingDeclarations.ASSISTANT_TEMPERATURE.choices;
            temperature.setMin(0);
            temperature.setMax(steps.size() - 1);
            temperature.setReadout(at -> at == 0 ? context.getString(R.string.assistant_set_default)
                : String.format(Locale.getDefault(), "%.1f", Double.valueOf(steps.get(at))));
            temperature.setValue(Math.max(0, steps.indexOf(store.getString(TERMUX_APP.KEY_ASSISTANT_TEMPERATURE, steps.get(0)))));
            temperature.setOnPreferenceChangeListener((row, at) -> {
                store.putString(TERMUX_APP.KEY_ASSISTANT_TEMPERATURE, steps.get((Integer) at));
                return true;
            });
        }
        opens(page, "assistant_memory", AssistantMemoryFragment.class, R.string.assistant_memory_title);
        opens(page, "assistant_skills", AssistantSkillsFragment.class, R.string.assistant_skills_title);
        opens(page, "assistant_projects", AssistantProjectsFragment.class, R.string.assistant_projects_title);
        opens(page, "assistant_extensions", AssistantExtensionsFragment.class, R.string.assistant_extensions_title);
        opens(page, "assistant_storage", AssistantStorageFragment.class, R.string.assistant_storage_title);
        Preference instructions = page.findPreference(KEY_INSTRUCTIONS);
        if (instructions != null) instructions.setOnPreferenceClickListener(row -> {
            editInstructions(context, () -> refresh(page));
            return true;
        });
    }

    private static void opens(@NonNull PreferenceFragmentCompat page, @NonNull String key,
                              @NonNull Class<? extends Fragment> opened, @StringRes int title) {
        Preference row = page.findPreference(key);
        if (row != null) row.setOnPreferenceClickListener(tapped -> {
            if (page.getActivity() instanceof SettingsActivity) {
                ((SettingsActivity) page.getActivity()).openScreen(opened, title, null);
            }
            return true;
        });
    }

    /** Shown while an online model answers as an agent; what is said of the instructions follows them. */
    static void refresh(@NonNull PreferenceFragmentCompat page) {
        Context context = page.getContext();
        Preference group = page.findPreference(CATEGORY);
        if (context == null || group == null) return;
        boolean agent = AgentAnswers.configurable(context);
        group.setVisible(agent);
        for (String other : new String[] {MAY_CATEGORY, USES_CATEGORY}) {
            Preference with = page.findPreference(other);
            if (with != null) with.setVisible(agent);
        }
        Preference instructions = page.findPreference(KEY_INSTRUCTIONS);
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        String own = prefs == null ? null : prefs.getAssistantInstructions();
        if (instructions != null) instructions.setSummary(own == null ? context.getString(R.string.assistant_set_instructions_line)
            : own.trim().replaceAll("\\s+", " "));
    }

    private static void editInstructions(@NonNull Context context, @NonNull Runnable saved) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        if (prefs == null) return;
        String apps = AgentAnswers.opening(AgentAnswers.appName(context));
        String own = prefs.getAssistantInstructions();
        EditText input = new EditText(context);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setMinLines(EDITOR_LINES_LEAST);
        input.setMaxLines(EDITOR_LINES_MOST);
        input.setText(own == null ? apps : own);
        // A custom view is not scrolled by the dialog; in a scroll view the buttons stay in reach.
        ScrollView scroll = new ScrollView(context);
        LinearLayout all = SettingsMaterialDialogs.wrap(context, input);
        if (prefs.hasAssistantMoods()) showMoods(all);
        scroll.addView(all);
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.assistant_set_instructions_title)
            .setView(scroll)
            .setPositiveButton(R.string.termux_ai_dialog_save, (d, which) -> {
                String text = input.getText().toString().trim();
                prefs.setAssistantInstructions(text.equals(apps) ? null : text);
                saved.run();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.trmx_settings_reset, null)
            .show();
        // Reset puts the app's words back to be read; Save keeps them.
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(button -> {
            input.setText(apps);
            input.setSelection(apps.length());
        });
    }

    /** What Moods on the face adds after the user's own words, to be read: it stays as it is whatever they write. */
    private static void showMoods(@NonNull LinearLayout under) {
        Context context = under.getContext();
        TextView adds = new TextView(context), lines = new TextView(context);
        adds.setText(R.string.assistant_set_moods_adds);
        adds.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelLarge);
        adds.setTextColor(M3.onSurfaceVariant(context));
        lines.setText(AgentAnswers.MOODS);
        lines.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        lines.setTextColor(M3.onSurfaceVariant(context));
        float density = context.getResources().getDisplayMetrics().density;
        // In line with the words in the field, which stand a little in from its underline.
        int side = under.getChildAt(0).getPaddingStart();
        adds.setPaddingRelative(side, Math.round(16 * density), side, Math.round(4 * density));
        lines.setPaddingRelative(side, 0, side, Math.round(8 * density));
        under.addView(adds);
        under.addView(lines);
    }
}
