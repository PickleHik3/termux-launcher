package com.termux.app.fragments.settings;

import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceScreen;
import androidx.preference.PreferenceViewHolder;
import androidx.preference.SwitchPreferenceCompat;
import androidx.preference.TwoStatePreference;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;
import com.termux.R;
import com.termux.app.fragments.settings.termux.CategorySortProgressPreference;
import com.termux.app.fragments.settings.termux.TaiCatalogFilterPreference;
import com.termux.app.fragments.settings.termux.TaiModelCentreRowPreference;
import com.termux.app.fragments.settings.termux.TaiModelPreference;
import com.termux.app.fragments.settings.termux.TaiOverridesPreference;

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

    /**
     * Gives the title of a row whose controls are tapped, not the row itself, the colour every other
     * title has: Android writes it in the summary's, which beside its neighbours reads as greyed.
     */
    static void keepTitleColor(@NonNull PreferenceViewHolder holder) {
        TextView title = (TextView) holder.findViewById(android.R.id.title);
        if (title != null) title.setTextColor(MaterialColors.getColor(title,
            com.google.android.material.R.attr.colorOnSurface));
    }

    private static void applyLayouts(@NonNull PreferenceGroup screen, boolean rootRows) {
        boolean opensPage = true;
        for (int i = 0; i < screen.getPreferenceCount(); i++) {
            Preference preference = screen.getPreference(i);
            if (preference instanceof PreferenceCategory) {
                preference.setIconSpaceReserved(false);
                // Less air above a header that opens the page; one under other rows keeps it all.
                preference.setLayoutResource(opensPage
                    ? R.layout.preference_settings_category_first
                    : R.layout.preference_settings_category);
                opensPage = false;
                applyChildLayouts((PreferenceGroup) preference, rootRows);
            } else {
                applyItemLayout(preference, rootRows);
                // The search field keeps its own air below.
                if (preference.isVisible() && !(preference instanceof SettingsSearchPreference)) opensPage = false;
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

        // Glyphs lead the rows of Settings' front page only. Below it a row has none, so every
        // title starts at the same edge, except an app's own icon in a list of apps.
        if (rootRows) {
            if (preference.getIcon() == null) {
                int icon = SettingsRowIcons.forPreference(preference);
                if (icon != 0) preference.setIcon(icon);
            }
        } else if (keepsIcon(preference)) {
            if (preference.getIcon() == null) {
                int icon = SettingsRowIcons.forPreference(preference);
                if (icon != 0) preference.setIcon(icon);
            }
        } else if (preference.getIcon() != null) {
            preference.setIcon(null);
        }

        // Preferences that fully own their layout.
        if (preference instanceof SegmentedPillPreference
            || preference instanceof SliderPreference
            || preference instanceof CategorySortProgressPreference
            || preference instanceof StatusActionPreference
            || preference instanceof SettingsSearchPreference
            || preference instanceof StatusCardPreference
            || preference instanceof com.termux.app.processlimit.ProcessLimitNoticePreference
            || preference instanceof TaiOverridesPreference
            || preference instanceof TaiCatalogFilterPreference
            || preference instanceof SettingsFootnotePreference
            || preference instanceof TaiModelCentreRowPreference
            || preference instanceof TaiModelPreference
            || preference instanceof SettingsPickPreference) {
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


        // Switches: the Material 3 switch, whose on state is a filled primary track — the same role
        // the segmented pills' selected segment uses — instead of appcompat's pale track + thumb.
        if (preference instanceof SwitchPreferenceCompat) {
            preference.setWidgetLayoutResource(R.layout.preference_widget_material_switch);
            return;
        }

        if (opensEditor(preference)) {
            // Leaves Settings for edit mode or an editor: a pencil where the chevron goes.
            preference.setWidgetLayoutResource(R.layout.preference_widget_editor_door);
        } else if (preference instanceof SettingsValuePreference || preference instanceof SettingsChoicePreference) {
            preference.setWidgetLayoutResource(R.layout.preference_widget_value_chevron);
        } else if (usesChevron(preference)) {
            preference.setWidgetLayoutResource(R.layout.preference_widget_chevron);
        }
    }

    /** An app in a list of apps: its own icon, or the Linux app glyph when it has none. */
    private static boolean keepsIcon(@NonNull Preference preference) {
        if (preference instanceof AppIconPreference || preference instanceof AppSwitchPreference) return true;
        String key = preference.getKey();
        return key != null && key.startsWith(SettingsRowIcons.LINUX_APP_KEY_PREFIX);
    }

    /** Rows that leave Settings for edit mode or an on-screen editor. */
    @VisibleForTesting
    static boolean opensEditor(@NonNull Preference preference) {
        String key = preference.getKey();
        if (key == null) return false;
        return EDITOR_DOOR_KEYS.contains(key)
            || com.termux.app.fragments.settings.trmx.TrmxSettingsTree.isLayoutEditor(key)
            || key.startsWith(com.termux.app.fragments.settings.trmx.TrmxSettingsTree.CARD_KEY_PREFIX)
            || key.equals(com.termux.app.fragments.settings.trmx.TrmxSettingsTree.ACTION_KEY_PREFIX
                + com.termux.app.fragments.settings.trmx.TrmxSettingsTree.ACTION_ARRANGE_DOCK);
    }

    /** The root's Appearance row, and the "Edit on screen" rows of the older pages. */
    private static final Set<String> EDITOR_DOOR_KEYS = new java.util.HashSet<>(java.util.Arrays.asList(
        "assistant_instructions_row",
        "home_layout_editor", "terminal_layout_editor", "status_layout_editor",
        "terminal_text_layout_editor", "terminal_windows_layout_editor", "fonts_layout_editor",
        "customize_keyboard_surface",
        com.termux.app.fragments.settings.trmx.TrmxSettingsRoot.KEY_EDIT));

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
        // A group page's action rows (Reset usage ranking, Tips) run something too.
        if (key != null && (key.startsWith(
                com.termux.app.fragments.settings.trmx.TrmxSettingsTree.ACTION_KEY_PREFIX)
                || key.equals(com.termux.app.fragments.settings.trmx.TrmxSettingsTree.TIPS_KEY))) {
            return false;
        }
        if (key != null && key.startsWith(
                com.termux.app.fragments.settings.termux.DesktopsPreferencesFragment.INSTALL_KEY_PREFIX)
                || key != null && key.startsWith(com.termux.app.fragments.settings.termux.BackupRestorePreferencesFragment.STATE_KEY_PREFIX)) {
            return false;
        }
        return !(preference instanceof PreferenceCategory);
    }

    /**
     * Rows that run something on tap instead of opening a screen or a chooser. The chevron promises
     * navigation, so these keep a bare row.
     */
    private static final Set<String> ACTION_ROW_KEYS = new java.util.HashSet<>(java.util.Arrays.asList(
        "app_launcher_category_refresh", "app_launcher_hidden_apps", "gui_apps_copy",
        "tai_huggingface_token", "tai_endpoint_copy", "tai_share_diagnostics",
        "tai_runtime_logs",
        "tai_remote_test", "tai_remote_remove", "tai_delete_all_chats", "assistant_delete_data",
        "assistant_memory_add", "assistant_extensions_add", "assistant_extensions_setup",
        "speech_output_sample",
        "settings_backup_export", "settings_backup_import",
        "settings_backup_export_models", "settings_backup_import_models",
        "x11_desktop_remove"));
}
