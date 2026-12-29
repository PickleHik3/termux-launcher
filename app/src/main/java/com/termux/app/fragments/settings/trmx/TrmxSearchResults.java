package com.termux.app.fragments.settings.trmx;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;

import com.termux.R;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.fragments.settings.SettingsSearchPreference;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.util.ArrayList;
import java.util.List;

/**
 * What Trmx's search field shows: while it is empty the page's own rows; once it has text, those
 * rows step aside for one list of hits from Trmx's tree. A hit opens where it lives; the keyboard's
 * search key opens the first.
 */
final class TrmxSearchResults {

    private static final int LIMIT = 40;
    private static final String KEY_RESULTS = "terl_settings_search_results";
    private static final String KEY_RESULTS_SETTINGS = "terl_settings_search_results_in_settings";

    @NonNull private final PreferenceFragmentCompat mFragment;
    @NonNull private final SettingsSearchPreference mSearch;
    @Nullable private TrmxSettingsSearch mIndex;
    @NonNull private List<TrmxSettingsSearch.Entry> mResults = new ArrayList<>();
    @NonNull private final List<Preference> mOwnRows = new ArrayList<>();
    @NonNull private final List<Boolean> mOwnVisible = new ArrayList<>();
    private boolean mResultOpened;

    private TrmxSearchResults(@NonNull PreferenceFragmentCompat fragment,
                              @NonNull SettingsSearchPreference search) {
        mFragment = fragment;
        mSearch = search;
    }

    @NonNull
    static TrmxSearchResults attach(@NonNull PreferenceFragmentCompat fragment,
                                    @NonNull SettingsSearchPreference search) {
        TrmxSearchResults results = new TrmxSearchResults(fragment, search);
        search.setHint(search.getContext().getString(R.string.trmx_settings_search_hint));
        search.setOnQueryChangedListener(results::show);
        search.setOnQuerySubmitListener(query -> results.openFirst());
        return results;
    }

    boolean openFirst() {
        if (mResults.isEmpty()) return false;
        open(mResults.get(0));
        return true;
    }

    /** After a hit was opened from here, a reader who comes Back finds the page, not the query. */
    void onViewDestroyed() {
        if (!mResultOpened) return;
        mResultOpened = false;
        mSearch.clearQuery();
    }

    private void open(@NonNull TrmxSettingsSearch.Entry entry) {
        mResultOpened = true;
        TrmxSettingsNavigator.open(mFragment.getActivity(), entry);
    }

    private void show(@NonNull String query) {
        PreferenceScreen screen = mFragment.getPreferenceScreen();
        Context context = mFragment.getContext();
        if (screen == null || context == null) return;
        boolean searching = !query.trim().isEmpty();
        if (searching && mIndex == null) mIndex = TrmxSettingsIndex.build(context);
        mResults = searching ? TrmxSettingsSearch.grouped(mIndex.search(query, LIMIT)) : new ArrayList<>();

        PreferenceCategory list = screen.findPreference(KEY_RESULTS);
        PreferenceCategory settingsList = screen.findPreference(KEY_RESULTS_SETTINGS);
        if (!searching) {
            // The next search reads the rows as they are then: a page opened from a result may have
            // changed which rows there are (Dictation's Processor, while a model of the phone's dictates).
            mIndex = null;
            if (list != null) screen.removePreference(list);
            if (settingsList != null) screen.removePreference(settingsList);
            restoreOwnRows();
            return;
        }
        // Holding a hit on a setting or an edit-mode control offers Copy as config, on any page.
        TrmxRowMenu.attach(mFragment, () -> { });
        hideOwnRows(screen);
        // Looks on the screen itself first, then Settings' own rows, each under its heading.
        list = resultsCategory(screen, list, KEY_RESULTS, Integer.MAX_VALUE - 1);
        settingsList = resultsCategory(screen, settingsList, KEY_RESULTS_SETTINGS, Integer.MAX_VALUE);
        list.removeAll();
        settingsList.removeAll();
        boolean anyOnScreen = false;
        boolean anyInSettings = false;
        for (TrmxSettingsSearch.Entry entry : mResults) {
            if (entry.kind == TrmxSettingsSearch.Kind.EDIT_MODE) anyOnScreen = true;
            else anyInSettings = true;
        }
        list.setVisible(anyOnScreen);
        settingsList.setVisible(anyInSettings || mResults.isEmpty());
        list.setTitle(R.string.settings_search_group_on_screen);
        settingsList.setTitle(mResults.isEmpty() ? context.getString(R.string.settings_search_no_results)
            : context.getString(R.string.settings_search_group_in_settings));
        SettingsRegistry registry = TrmxSettings.registry(context);
        for (TrmxSettingsSearch.Entry entry : mResults) {
            Preference row = new Preference(context);
            row.setPersistent(false);
            // A hold on an edit-mode control's hit offers Copy as config, as a setting row does.
            if (entry.kind == TrmxSettingsSearch.Kind.EDIT_MODE && entry.id != null) {
                row.setKey(TrmxRowMenu.HIT_KEY_PREFIX + entry.id);
            }
            row.setTitle(entry.title);
            row.setSummary(summary(entry, valueText(context, registry.declaration(entry.id), registry.get(entry.id))));
            row.setSingleLineTitle(true);
            SettingsLayoutUtils.applyRowLayout(row);
            if (entry.kind == TrmxSettingsSearch.Kind.EDIT_MODE || TrmxSettingsTree.isLayoutEditor(entry.page)) {
                row.setWidgetLayoutResource(R.layout.preference_widget_editor_door);
            }
            row.setOnPreferenceClickListener(clicked -> {
                open(entry);
                return true;
            });
            (entry.kind == TrmxSettingsSearch.Kind.EDIT_MODE ? list : settingsList).addPreference(row);
        }
    }

    /** A stored value as the row shows it: a switch reads On or Off, anything else as stored. */
    @Nullable
    static String valueText(@NonNull Context context,
                            @Nullable com.termux.shared.termux.settings.registry.SettingDeclaration declaration,
                            @Nullable String value) {
        if (declaration == null || value == null
                || declaration.kind != com.termux.shared.termux.settings.registry.SettingDeclaration.Kind.BOOLEAN) {
            return value;
        }
        return context.getString(Boolean.parseBoolean(value) ? R.string.settings_search_value_on
            : R.string.settings_search_value_off);
    }

    /** A hit's path, then its value now when it names a stored setting ("Edit mode › Dock · 60"). */
    @NonNull
    static String summary(@NonNull TrmxSettingsSearch.Entry entry, @Nullable String value) {
        if (value == null || value.isEmpty()) return entry.breadcrumb;
        return entry.breadcrumb + " · " + value;
    }

    @NonNull
    private PreferenceCategory resultsCategory(@NonNull PreferenceScreen screen,
                                               @Nullable PreferenceCategory existing,
                                               @NonNull String key, int order) {
        if (existing != null) return existing;
        PreferenceCategory category = new PreferenceCategory(screen.getContext());
        category.setKey(key);
        category.setPersistent(false);
        category.setOrder(order);
        SettingsLayoutUtils.applyCategoryLayout(category, true);
        screen.addPreference(category);
        return category;
    }

    private void hideOwnRows(@NonNull PreferenceScreen screen) {
        if (!mOwnRows.isEmpty()) return;
        // Rows above the field stay, so the focused field keeps its place in the list.
        boolean belowField = false;
        for (int i = 0; i < screen.getPreferenceCount(); i++) {
            Preference row = screen.getPreference(i);
            if (row instanceof SettingsSearchPreference) belowField = true;
            if (!belowField || row instanceof SettingsSearchPreference || KEY_RESULTS.equals(row.getKey())) continue;
            mOwnRows.add(row);
            mOwnVisible.add(row.isVisible());
            row.setVisible(false);
        }
    }

    /** Shows or hides a row of the page's own; while a search holds them all back, once it is over. */
    void setOwnRowVisible(@NonNull Preference row, boolean visible) {
        int held = mOwnRows.indexOf(row);
        if (held >= 0) mOwnVisible.set(held, visible);
        else row.setVisible(visible);
    }

    private void restoreOwnRows() {
        for (int i = 0; i < mOwnRows.size(); i++) mOwnRows.get(i).setVisible(mOwnVisible.get(i));
        mOwnRows.clear();
        mOwnVisible.clear();
    }
}
