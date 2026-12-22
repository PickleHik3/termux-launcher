package com.termux.app.fragments.settings.trmx;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;

import com.termux.R;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceGroup;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.app.fragments.settings.SegmentedPillPreference;
import com.termux.app.fragments.settings.SliderPreference;
import com.termux.app.fragments.settings.termux.LeaderRow;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The rows of a Trmx group page, built from the tree: a setting row from its declaration (a switch
 * for on or off, segments for two or three choices, a list for more, a slider for a number), a
 * link as a row that opens v1's page, a heading as a section. Rows are keyed by registry id, so
 * the page's data store saves each through the registry.
 */
final class TrmxSettingRows {

    private TrmxSettingRows() {}

    /** The most choices shown as segments; more open a list. */
    private static final int MAX_SEGMENTS = 3;

    /** Registry id to registry id for every setting row: the rows map of the page's data store. */
    @NonNull
    static Map<String, String> rowsMap() {
        Map<String, String> rows = new LinkedHashMap<>();
        for (String id : TrmxSettingsTree.settingIds()) rows.put(id, id);
        return Collections.unmodifiableMap(rows);
    }

    /**
     * Adds {@code group}'s rows to {@code screen}, under their headings. {@code homeRows} is v1's
     * Home page inflated, whose rows a {@link TrmxSettingsTree.Item.Kind#HOME_ROW} takes; null for
     * a group with none.
     */
    static void addRows(@NonNull Context context, @NonNull PreferenceGroup screen,
                        @NonNull TrmxSettingsTree.Group group, @NonNull SettingsRegistry registry,
                        @Nullable PreferenceGroup homeRows) {
        PreferenceGroup into = screen;
        for (TrmxSettingsTree.Item item : TrmxSettingsTree.items(group)) {
            // A section this phone or build has no use for (Linux apps without the X server).
            if (!TrmxSettings.has(context, item.need)) continue;
            switch (item.kind) {
                case HEADING: {
                    PreferenceCategory heading = new PreferenceCategory(context);
                    heading.setKey(item.key());
                    heading.setTitle(item.titleRes);
                    heading.setPersistent(false);
                    screen.addPreference(heading);
                    into = heading;
                    break;
                }
                case LINK:
                    into.addPreference(link(context, item));
                    break;
                case CARD:
                    into.addPreference(card(context, item));
                    break;
                case ACTION:
                    into.addPreference(action(context, item));
                    break;
                case HOME_ROW: {
                    Preference row = homeRow(context, item, homeRows);
                    if (row != null) into.addPreference(row);
                    break;
                }
                default: {
                    Preference row = setting(context, item, registry);
                    if (row != null) into.addPreference(row);
                }
            }
        }
    }

    /**
     * v1's Home row {@code item} names, taken from the inflated Home page and saved where v1 saves
     * it (the page's own store, which hands Home's keys to {@code HomeSettings} and the terminal
     * swipe to the terminal store). Null when the page has no such row.
     */
    @Nullable
    private static Preference homeRow(@NonNull Context context, @NonNull TrmxSettingsTree.Item item,
                                      @Nullable PreferenceGroup homeRows) {
        Preference row = homeRows == null || item.id == null ? null : homeRows.findPreference(item.id);
        if (row == null || row.getParent() == null) return null;
        row.getParent().removePreference(row);
        row.setPreferenceDataStore(com.termux.app.fragments.settings.termux.HomeGesturesRows.store(context));
        return row;
    }

    @NonNull
    private static Preference link(@NonNull Context context, @NonNull TrmxSettingsTree.Item item) {
        Preference row = new Preference(context);
        row.setKey(item.key());
        row.setPersistent(false);
        row.setTitle(item.titleRes);
        if (item.summaryRes != 0) row.setSummary(item.summaryRes);
        if (item.page.endsWith("KeyboardLayoutEditorFragment")) {
            // The editor on the launcher layout (it opens only with the layout named); saving it
            // makes it the one in use, nothing before.
            row.setOnPreferenceClickListener(clicked -> {
                Context host = context;
                while (host instanceof android.content.ContextWrapper
                    && !(host instanceof com.termux.app.activities.SettingsActivity))
                    host = ((android.content.ContextWrapper) host).getBaseContext();
                if (host instanceof com.termux.app.activities.SettingsActivity) {
                    android.os.Bundle args = new android.os.Bundle();
                    args.putString(com.termux.app.fragments.settings.termux
                        .KeyboardLayoutEditorFragment.ARG_LAYOUT_ID, "main");
                    ((com.termux.app.activities.SettingsActivity) host).openScreen(
                        com.termux.app.fragments.settings.termux.KeyboardLayoutEditorFragment.class,
                        item.titleRes, args);
                }
                return true;
            });
        } else {
            row.setFragment(item.page);
        }
        return row;
    }

    /** A row opening edit mode on its card, as a search hit on a look does (#454). */
    @NonNull
    private static Preference card(@NonNull Context context, @NonNull TrmxSettingsTree.Item item) {
        Preference row = new Preference(context);
        row.setKey(item.key());
        row.setPersistent(false);
        row.setTitle(item.titleRes);
        if (item.summaryRes != 0) row.setSummary(item.summaryRes);
        // The pencil at the row's end marks a row that leaves Settings for edit mode (#508);
        // SettingsLayoutUtils puts it there by the card key.
        String card = item.page;
        row.setOnPreferenceClickListener(clicked -> {
            if (card != null) context.startActivity(com.termux.app.fragments.settings.termux
                .SettingsEditorDoors.editModeIntent(context, card));
            return true;
        });
        return row;
    }

    /** A row that runs a one-off action, as Tips does: it is no setting and saves nothing. */
    @NonNull
    private static Preference action(@NonNull Context context, @NonNull TrmxSettingsTree.Item item) {
        Preference row = new Preference(context);
        row.setKey(item.key());
        row.setPersistent(false);
        row.setTitle(item.titleRes);
        if (item.summaryRes != 0) row.setSummary(item.summaryRes);
        if (TrmxSettingsTree.ACTION_ARRANGE_DOCK.equals(item.page)) {
            row.setOnPreferenceClickListener(clicked -> {
                context.startActivity(com.termux.app.fragments.settings.termux
                    .SettingsEditorDoors.dockEditorIntent(context));
                return true;
            });
        } else if (TrmxSettingsTree.ACTION_HOME_APP.equals(item.page)) {
            row.setOnPreferenceClickListener(clicked -> {
                com.termux.app.HomeAppChooser.open(context);
                return true;
            });
        } else if (TrmxSettingsTree.ACTION_RESET_USAGE_RANKING.equals(item.page)) {
            row.setOnPreferenceClickListener(clicked -> {
                confirmResetUsageRanking(context);
                return true;
            });
        }
        return row;
    }

    /** Clears the learned app-use ranking after asking, as v1's App search page did. */
    private static void confirmResetUsageRanking(@NonNull Context context) {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle(R.string.termux_app_launcher_reset_usage_ranking_confirm_title)
            .setMessage(R.string.termux_app_launcher_reset_usage_ranking_confirm_message)
            .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                com.termux.app.launcher.data.LauncherUsageStatsStore.getInstance(context).clear();
                com.termux.app.notice.AppNotice.show(context,
                    R.string.termux_app_launcher_reset_usage_ranking_done, false);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** The row for one setting, or null for an id the registry does not know. */
    @Nullable
    static Preference setting(@NonNull Context context, @NonNull TrmxSettingsTree.Item item,
                              @NonNull SettingsRegistry registry) {
        SettingDeclaration declaration = registry.declaration(item.id);
        if (declaration == null) return null;
        if (declaration.id.equals(SettingDeclarations.KEYS_LEADER.id)) {
            // The leader's own chooser: Custom asks for the keys and refuses Android's.
            Preference leader = new Preference(context);
            leader.setKey(declaration.id);
            leader.setPersistent(false);
            leader.setTitle(TrmxSettingWords.name(context, declaration));
            LeaderRow.bind(context, leader);
            return leader;
        }
        Preference row;
        switch (declaration.kind) {
            case BOOLEAN: {
                SwitchPreferenceCompat toggle = new SwitchPreferenceCompat(context);
                TrmxSwitchSummaries.Pair says = TrmxSwitchSummaries.of(declaration.id);
                if (says != null) {
                    toggle.setSummaryOn(says.on);
                    toggle.setSummaryOff(says.off);
                } else {
                    toggle.setSummary(TrmxSettingWords.line(context, declaration));
                }
                row = toggle;
                break;
            }
            case CHOICE: {
                CharSequence[] labels = TrmxSettings.labels(context, declaration);
                CharSequence[] values = declaration.choices.toArray(new CharSequence[0]);
                if (values.length <= MAX_SEGMENTS) {
                    SegmentedPillPreference pills = new SegmentedPillPreference(context);
                    pills.setSegments(declaration.choices.toArray(new String[0]), labels);
                    row = pills;
                } else {
                    ListPreference list = new ListPreference(context);
                    list.setEntries(labels);
                    list.setEntryValues(values);
                    list.setDialogTitle(TrmxSettingWords.name(context, declaration));
                    list.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
                    row = list;
                }
                break;
            }
            case INTEGER: {
                SliderPreference slider = new SliderPreference(context);
                slider.setMin(declaration.min);
                slider.setMax(declaration.max);
                slider.setShowValue(true);
                slider.setSummary(TrmxSettingWords.line(context, declaration));
                row = slider;
                break;
            }
            case TEXT: {
                EditTextPreference text = new EditTextPreference(context);
                text.setSummary(TrmxSettingWords.line(context, declaration));
                text.setDialogTitle(TrmxSettingWords.name(context, declaration));
                // The setting may keep something other than what was typed (a blank entry is
                // stored as the default): once the entry is saved, the row reads it back.
                text.setOnPreferenceChangeListener((preference, value) -> {
                    EditTextPreference field = (EditTextPreference) preference;
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                        androidx.preference.PreferenceDataStore store =
                            field.getPreferenceDataStore();
                        if (store == null) return;
                        String stored = store.getString(field.getKey(), declaration.defaultValue());
                        if (stored != null && !stored.equals(field.getText())) field.setText(stored);
                    });
                    return true;
                });
                row = text;
                break;
            }
            default:
                return null;
        }
        row.setKey(declaration.id);
        row.setTitle(TrmxSettingWords.name(context, declaration));
        row.setDefaultValue(declaration.kind == SettingDeclaration.Kind.INTEGER
            ? (Object) declaration.defaultInt
            : declaration.kind == SettingDeclaration.Kind.BOOLEAN
                ? (Object) Boolean.parseBoolean(declaration.defaultValue())
                : declaration.defaultValue());
        return row;
    }
}
