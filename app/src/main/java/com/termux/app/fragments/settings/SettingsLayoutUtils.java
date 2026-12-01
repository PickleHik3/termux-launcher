package com.termux.app.fragments.settings;

import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;
import androidx.preference.TwoStatePreference;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.fragments.settings.termux.CategorySortProgressPreference;
import com.termux.app.fragments.settings.termux.TaiCatalogFilterPreference;
import com.termux.app.fragments.settings.termux.TaiModelCentreRowPreference;
import com.termux.app.fragments.settings.termux.TaiModelPreference;
import com.termux.app.fragments.settings.termux.TaiOverridesPreference;

import java.util.Collections;
import java.util.Set;

public final class SettingsLayoutUtils {

    private SettingsLayoutUtils() {}

    public static void applyRootLayout(@NonNull PreferenceFragmentCompat fragment) {
        PreferenceScreen screen = fragment.getPreferenceScreen();
        if (screen == null) return;
        applyLayouts(screen, true);
    }

    public static void applyScreenLayout(@NonNull PreferenceFragmentCompat fragment) {
        PreferenceScreen screen = fragment.getPreferenceScreen();
        if (screen == null) return;
        applyLayouts(screen, false);
    }

    /** Gives the page's list its grouped tonal cards ({@link SettingsGroupDecoration}), once its
     *  list exists. */
    public static void applyGroups(@NonNull PreferenceFragmentCompat fragment) {
        RecyclerView list = fragment.getListView();
        if (list != null) SettingsGroupDecoration.attach(list);
    }

    /** A row added after the page was built (a search result) gets a sub-page row's look. */
    public static void applyRowLayout(@NonNull Preference preference) {
        applyItemLayout(preference, false);
    }

    /** A section header added after the page was built; the first on a page has no hairline. */
    public static void applyCategoryLayout(@NonNull PreferenceCategory category, boolean first) {
        category.setIconSpaceReserved(false);
        category.setLayoutResource(first
            ? R.layout.preference_settings_category_first
            : R.layout.preference_settings_category);
    }

    private static void applyLayouts(@NonNull PreferenceGroup screen, boolean rootRows) {
        boolean seenCategory = false;
        for (int i = 0; i < screen.getPreferenceCount(); i++) {
            Preference preference = screen.getPreference(i);
            if (preference instanceof PreferenceCategory) {
                preference.setIconSpaceReserved(false);
                // The first section header on a page has no hairline divider above it.
                preference.setLayoutResource(seenCategory
                    ? R.layout.preference_settings_category
                    : R.layout.preference_settings_category_first);
                seenCategory = true;
                applyChildLayouts((PreferenceGroup) preference, rootRows);
            } else {
                applyItemLayout(preference, rootRows);
            }
        }
    }

    private static void applyChildLayouts(@NonNull PreferenceGroup group, boolean rootRows) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference preference = group.getPreference(i);
            applyItemLayout(preference, rootRows);
            if (preference instanceof PreferenceGroup) {
                applyChildLayouts((PreferenceGroup) preference, rootRows);
            }
        }
    }

    private static void applyItemLayout(@NonNull Preference preference, boolean rootRows) {
        preference.setIconSpaceReserved(false);

        // Every row leads with an icon; a row that declares its own keeps it.
        if (preference.getIcon() == null) {
            int icon = SettingsRowIcons.forPreference(preference);
            if (icon != 0) preference.setIcon(icon);
        }

        // Preferences that fully own their layout.
        if (preference instanceof SegmentedPillPreference
            || preference instanceof SliderPreference
            || preference instanceof CategorySortProgressPreference
            || preference instanceof StatusActionPreference
            || preference instanceof SettingsSearchPreference
            || preference instanceof StatusCardPreference
            || preference instanceof com.termux.app.fragments.settings.termux.DesktopInstallTerminalPreference
            || preference instanceof com.termux.app.processlimit.ProcessLimitNoticePreference
            || preference instanceof TaiOverridesPreference
            || preference instanceof TaiCatalogFilterPreference
            || preference instanceof TaiModelCentreRowPreference
            || preference instanceof TaiModelPreference) {
            return;
        }

        if (usesCardLayout(preference)) {
            preference.setLayoutResource(R.layout.preference_settings_card);
            return;
        }

        if (usesValueRowLayout(preference)) {
            preference.setLayoutResource(R.layout.preference_settings_value_row);
        } else {
            preference.setLayoutResource(rootRows
                ? R.layout.preference_settings_root_row
                : R.layout.preference_settings_row);
        }

        // PillPreference keeps its own trailing pill widget.
        if (preference instanceof PillPreference) return;

        // Switches: the Material 3 switch, whose on state is a filled primary track — the same role
        // the segmented pills' selected segment uses — instead of appcompat's pale track + thumb.
        if (preference instanceof SwitchPreferenceCompat) {
            preference.setWidgetLayoutResource(R.layout.preference_widget_material_switch);
            return;
        }

        if (usesChevron(preference)) {
            preference.setWidgetLayoutResource(R.layout.preference_widget_chevron);
        }
    }

    private static boolean usesCardLayout(@NonNull Preference preference) {
        return "tai_model_privacy_notice".equals(preference.getKey());
    }

    private static boolean usesValueRowLayout(@NonNull Preference preference) {
        return "tai_role_default_assistant".equals(preference.getKey());
    }

    private static boolean usesChevron(@NonNull Preference preference) {
        if (!preference.isSelectable()) return false;
        // A switch or a checkbox is its own widget; a chevron over it would hide the state.
        if (preference instanceof TwoStatePreference) return false;
        if (ACTION_ROW_KEYS.contains(preference.getKey())) return false;
        String key = preference.getKey();
        if (key != null && key.startsWith(
                com.termux.app.fragments.settings.termux.DesktopsPreferencesFragment.INSTALL_KEY_PREFIX)) {
            return false;
        }
        return !(preference instanceof PreferenceCategory);
    }

    /**
     * Rows that run something on tap instead of opening a screen or a chooser. The chevron promises
     * navigation, so these keep a bare row.
     */
    private static final Set<String> ACTION_ROW_KEYS = new java.util.HashSet<>(java.util.Arrays.asList(
        "app_launcher_category_refresh", "app_launcher_category_order_reset", "app_launcher_hidden_apps", "gui_apps_copy",
        "tai_huggingface_token", "tai_endpoint_copy", "tai_share_diagnostics",
        "tai_runtime_stop", "tai_runtime_unload", "tai_runtime_logs",
        "settings_backup_export", "settings_backup_import",
        "settings_backup_export_models", "settings_backup_import_models",
        "x11_desktop_remove"));
}
