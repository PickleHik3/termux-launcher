package com.termux.app.fragments.settings.trmx;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.fragment.app.FragmentActivity;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.SettingsSearchIndex;
import com.termux.app.fragments.settings.termux.SettingsEditorDoors;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Settings' own search ({@link TrmxSettingsIndex}) as the command palette reads it, and the way a
 * hit is opened from outside Settings. Nothing is kept here, and nothing changes a value.
 */
public final class PaletteSettings {

    /** One setting the palette can list. */
    public static final class Setting {
        @NonNull public final String title;
        /** Its summary and the other words Settings finds it by. */
        @NonNull public final String summary;
        /** How people say they want it changed ({@link SettingDeclaration#phrases}). */
        @NonNull public final List<String> phrases;
        @NonNull public final String breadcrumb;
        /** What {@link #intent} opens it by. */
        @NonNull public final String target;
        public final boolean editMode;
        /** One name per stored value, or per place where none is stored. */
        @NonNull public final String identity;

        private Setting(@NonNull TrmxSettingsSearch.Entry entry, @NonNull String summary,
                        @NonNull List<String> phrases) {
            this.title = entry.title;
            this.summary = summary;
            this.phrases = phrases;
            this.breadcrumb = entry.breadcrumb;
            this.target = targetOf(entry);
            this.editMode = entry.kind == TrmxSettingsSearch.Kind.EDIT_MODE;
            this.identity = entry.id != null ? entry.id : target;
        }
    }

    private static final String KIND = "kind";
    private static final String GROUP = "group";
    private static final String ID = "id";
    private static final String PAGE = "page";
    private static final String KEY = "key";
    private static final String CARD = "card";

    private PaletteSettings() {}

    /**
     * Every setting, in Settings' search order among equals. Left out: group pages, which are not a
     * setting, and the shortcut-keys rows, which name the actions the palette already lists. Where
     * a setting has a control in edit mode, that wins over its row, as in Settings' search.
     */
    @WorkerThread
    @NonNull
    public static List<Setting> load(@NonNull Context context) {
        // Built and dropped with this call, not the process-wide cache Settings' pages share.
        SettingsSearchIndex rows = SettingsSearchIndex.build(context);
        Map<String, String> rowSummaries = new HashMap<>();
        // A page has words too: those of the row that opens it (Settings › AI's "Read aloud").
        for (SettingsSearchIndex.Entry row : rows.entries())
            rowSummaries.put(row.screenClass + '#' + row.key, row.summaryWords());
        SettingsRegistry registry = TrmxSettings.registry(context);
        List<TrmxSettingsSearch.Entry> entries = new ArrayList<>();
        for (TrmxSettingsSearch.Entry entry : TrmxSettingsIndex.build(context, rows).entries()) {
            if (entry.kind == TrmxSettingsSearch.Kind.GROUP
                || TrmxSettingsTree.BINDINGS_PAGE.equals(entry.page)) continue;
            entries.add(entry);
        }
        // Settings' own rows before the older pages' rows.
        Collections.sort(entries, (a, b) -> Boolean.compare(
            a.kind == TrmxSettingsSearch.Kind.PAGE_ROW, b.kind == TrmxSettingsSearch.Kind.PAGE_ROW));
        List<Setting> settings = new ArrayList<>();
        for (TrmxSettingsSearch.Entry entry : TrmxSettingsSearch.unique(entries, Integer.MAX_VALUE)) {
            SettingDeclaration declaration =
                entry.id == null ? null : registry.declaration(entry.id);
            // Edit mode's Theme control carries no setting id, so it is given its declaration's
            // words here.
            if (declaration == null && entry.kind == TrmxSettingsSearch.Kind.EDIT_MODE
                && entry.title.equals(context.getString(R.string.edit_mode_theme)))
                declaration = SettingDeclarations.THEME_MODE;
            String summary;
            if (entry.kind == TrmxSettingsSearch.Kind.PAGE_ROW) {
                // The row's words there are its path; its summary is in the search index.
                String words = rowSummaries.get(entry.page + '#' + entry.key);
                summary = words == null ? "" : words;
            } else if (declaration != null && entry.kind == TrmxSettingsSearch.Kind.SETTING) {
                summary = TrmxSettingWords.line(context, declaration);
            } else {
                summary = entry.wordsLower;
            }
            settings.add(new Setting(entry, summary,
                declaration == null ? Collections.<String>emptyList() : declaration.phrases));
        }
        return settings;
    }

    @NonNull
    private static String targetOf(@NonNull TrmxSettingsSearch.Entry entry) {
        JSONObject target = new JSONObject();
        try {
            target.put(KIND, entry.kind.name());
            if (entry.group != null) target.put(GROUP, entry.group.name());
            target.putOpt(ID, entry.id);
            target.putOpt(PAGE, entry.page);
            target.putOpt(KEY, entry.key);
            target.putOpt(CARD, entry.card);
        } catch (JSONException ignored) {
        }
        return target.toString();
    }

    /** The entry {@code target} names, without its words; null for anything else. */
    @Nullable
    private static TrmxSettingsSearch.Entry entryOf(@Nullable String target) {
        if (target == null) return null;
        try {
            JSONObject json = new JSONObject(target);
            String group = string(json, GROUP);
            return new TrmxSettingsSearch.Entry(
                TrmxSettingsSearch.Kind.valueOf(json.getString(KIND)), "", null, "",
                group == null ? null : TrmxSettingsTree.Group.valueOf(group),
                string(json, ID), string(json, PAGE), string(json, KEY), string(json, CARD));
        } catch (JSONException | IllegalArgumentException e) {
            return null;
        }
    }

    @Nullable
    private static String string(@NonNull JSONObject json, @NonNull String name) {
        return json.has(name) ? json.optString(name) : null;
    }

    /** The Intent that opens {@code target}'s setting, in Settings or edit mode; null for none. */
    @Nullable
    public static Intent intent(@NonNull Context context, @Nullable String target) {
        TrmxSettingsSearch.Entry entry = entryOf(target);
        if (entry == null) return null;
        if (entry.kind == TrmxSettingsSearch.Kind.EDIT_MODE)
            return entry.card == null ? null
                : SettingsEditorDoors.editModeIntent(context, entry.card);
        return SettingsActivity.settingIntent(context, target);
    }

    /** Walks an open Settings window down to {@code target}. */
    public static void openIn(@NonNull FragmentActivity activity, @Nullable String target) {
        TrmxSettingsSearch.Entry entry = entryOf(target);
        if (entry != null) TrmxSettingsNavigator.open(activity, entry);
    }
}
