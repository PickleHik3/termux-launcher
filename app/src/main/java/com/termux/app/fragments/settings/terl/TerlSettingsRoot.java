package com.termux.app.fragments.settings.terl;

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

/**
 * The root of Terl's Settings, built into Settings' own root page while the Terl desktop switch is
 * on: the search field first (waiting for a tap, the full width), then the Edit Home &amp; looks door and the groups (Home,
 * Workspace, AI, Keyboard &amp; input, System). The Changed list lives under System. v1's root stays as it
 * was with the switch off.
 */
public final class TerlSettingsRoot {

    /** The Edit Home &amp; looks row's key on the root. */
    static final String KEY_EDIT = "terl_edit_home";

    @NonNull private final PreferenceFragmentCompat mFragment;
    @NonNull private final TerlSearchResults mSearch;

    private TerlSettingsRoot(@NonNull PreferenceFragmentCompat fragment, @NonNull TerlSearchResults search) {
        mFragment = fragment;
        mSearch = search;
    }

    /** Builds Terl's root into {@code fragment}'s screen. */
    @NonNull
    public static TerlSettingsRoot build(@NonNull PreferenceFragmentCompat fragment) {
        Context context = fragment.getPreferenceManager().getContext();
        PreferenceScreen screen = fragment.getPreferenceManager().createPreferenceScreen(context);

        SettingsSearchPreference search = new SettingsSearchPreference(context, null);
        search.setKey("settings_search");
        search.setPersistent(false);
        search.setTitle(R.string.terl_settings_search_hint);
        // The field waits for a tap: Settings opens on it with the keyboard down (round 5).
        screen.addPreference(search);

        PreferenceCategory groups = new PreferenceCategory(context);
        groups.setKey("terl_groups");
        groups.setPersistent(false);
        screen.addPreference(groups);
        // The first row opens edit mode at rest, as the Home menu's Edit Home & looks does.
        Preference edit = new Preference(context);
        edit.setKey(KEY_EDIT);
        edit.setPersistent(false);
        edit.setIcon(R.drawable.ic_ms_palette);
        edit.setTitle(R.string.home_hold_menu_edit);
        edit.setSummary(R.string.terl_settings_edit_summary);
        edit.setOnPreferenceClickListener(clicked -> {
            fragment.startActivity(com.termux.app.fragments.settings.termux.SettingsEditorDoors
                .editModeIntent(context, com.termux.app.editmode.EditModeDoor.AT_REST));
            return true;
        });
        groups.addPreference(edit);
        for (TerlSettingsTree.Group group : TerlSettingsTree.groups()) {
            if (!TerlSettings.shows(context, group)) continue;
            Preference row = new Preference(context);
            row.setKey(group.key);
            row.setPersistent(false);
            row.setIcon(group.iconRes);
            row.setTitle(group.titleRes);
            row.setSummary(group.summaryRes);
            row.setFragment(TerlSettingsTree.pageOf(group));
            groups.addPreference(row);
        }

        fragment.setPreferenceScreen(screen);
        SettingsLayoutUtils.applyRootLayout(fragment);
        TerlSettingsRoot root = new TerlSettingsRoot(fragment, TerlSearchResults.attach(fragment, search));
        root.refresh();
        return root;
    }

    /** The counts and notes that move while Settings is away: Home is off. */
    public void refresh() {
        Context context = mFragment.getContext();
        if (context == null) return;
        Preference home = mFragment.findPreference(TerlSettingsTree.Group.HOME.key);
        if (home != null) {
            home.setSummary(TerlSettings.homeIsOff(context) ? R.string.terl_settings_home_off
                : TerlSettingsTree.Group.HOME.summaryRes);
        }
    }

    /** The root's view went away: a query a hit was opened from is spent. */
    public void onViewDestroyed() {
        mSearch.onViewDestroyed();
    }

    /** The search under the field, for tests. */
    @Nullable
    TerlSearchResults search() {
        return mSearch;
    }
}
