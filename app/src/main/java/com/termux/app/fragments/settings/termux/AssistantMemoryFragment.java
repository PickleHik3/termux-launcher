package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.assistant.AssistantEngine;
import com.termux.app.assistant.agent.knowledge.AgentKnowledge;
import com.termux.app.assistant.agent.knowledge.AgentMemory;
import com.termux.app.fragments.settings.SettingsMaterialDialogs;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Settings › AI › Assistant › Memory: whether it keeps one, and each fact in it, to change or delete. */
@Keep
public class AssistantMemoryFragment extends AssistantKeepsFragment<AssistantMemoryFragment.Kept> {
    static final String KEY_ON = "assistant_memory_on";
    static final String KEY_ADD = "assistant_memory_add";

    static final class Kept {
        boolean on;
        @NonNull List<String> facts = new ArrayList<>();
        @NonNull final List<String> notes = new ArrayList<>();
    }

    @Override
    int title() {
        return R.string.assistant_memory_title;
    }

    @NonNull
    @Override
    Kept read(@NonNull Context app) {
        AssistantEngine engine = AssistantEngine.getInstance(app);
        AgentKnowledge knowledge = engine.knowledge();
        Kept kept = new Kept();
        kept.on = engine.memoryOn();
        if (knowledge == null) return kept;
        kept.facts = knowledge.memory().entries();
        for (File note : knowledge.memory().notes()) kept.notes.add(note.getName());
        return kept;
    }

    @Override
    void show(@NonNull Context context, @NonNull PreferenceScreen screen, @NonNull Kept kept) {
        Context app = context.getApplicationContext();
        SwitchPreferenceCompat on = new SwitchPreferenceCompat(context);
        on.setKey(KEY_ON);
        on.setPersistent(false);
        on.setTitle(R.string.assistant_memory_switch);
        on.setSummary(R.string.assistant_memory_switch_line);
        on.setChecked(kept.on);
        on.setOnPreferenceChangeListener((row, value) -> {
            change(() -> AssistantEngine.getInstance(app).setMemoryOn(Boolean.TRUE.equals(value)));
            return true;
        });
        screen.addPreference(on);

        PreferenceCategory facts = new PreferenceCategory(context);
        facts.setTitle(R.string.assistant_memory_facts);
        screen.addPreference(facts);
        for (String fact : kept.facts) facts.addPreference(row(context, fact, null, () -> edit(fact)));
        boolean full = kept.facts.size() >= AgentMemory.MOST_ENTRIES;
        Preference add = row(context, getString(R.string.assistant_memory_add),
            full ? getString(R.string.assistant_memory_full) : null, () -> edit(null));
        add.setKey(KEY_ADD);
        add.setEnabled(!full);
        facts.addPreference(add);
        if (!kept.notes.isEmpty()) {
            screen.addPreference(note(context, getString(R.string.assistant_memory_notes, String.join(", ", kept.notes))));
        }
    }

    /** {@code fact}: the one to change; null for a new one. */
    private void edit(@Nullable String fact) {
        Context context = getContext();
        if (context == null) return;
        Context app = context.getApplicationContext();
        EditText input = new EditText(context);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        // One line, as a fact is, that wraps to be read whole.
        input.setHorizontallyScrolling(false);
        input.setMaxLines(8);
        input.setHint(R.string.assistant_memory_hint);
        int most = fact == null ? AgentMemory.MOST_ENTRY_CHARS : Math.max(fact.length(), AgentMemory.MOST_ENTRY_CHARS);
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(most)});
        if (fact != null) {
            input.setText(fact);
            input.setSelection(fact.length());
        }
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(fact == null ? R.string.assistant_memory_add : R.string.assistant_memory_change)
            .setView(SettingsMaterialDialogs.wrap(context, input))
            .setPositiveButton(R.string.termux_ai_dialog_save, (d, which) -> {
                String said = input.getText().toString().trim().replaceAll("\\s+", " ");
                if (said.isEmpty() || said.equals(fact)) return;
                change(() -> {
                    if (fact == null) memory(app).add(said);
                    else memory(app).replace(still(app, fact), said);
                });
            })
            .setNegativeButton(android.R.string.cancel, null);
        if (fact != null) dialog.setNeutralButton(R.string.assistant_delete, (d, which) ->
            change(() -> memory(app).remove(still(app, fact))));
        dialog.show();
    }

    /** {@code fact}, if it is still there whole: the Assistant may have changed it meanwhile, and a part names another. */
    @NonNull
    private static String still(@NonNull Context app, @NonNull String fact) {
        if (!memory(app).entries().contains(fact)) throw new IllegalArgumentException("The fact is no longer there.");
        return fact;
    }

    @NonNull
    private static AgentMemory memory(@NonNull Context app) {
        AgentKnowledge knowledge = AssistantEngine.getInstance(app).knowledge();
        if (knowledge == null) throw new IllegalStateException("No agent.");
        return knowledge.memory();
    }
}
