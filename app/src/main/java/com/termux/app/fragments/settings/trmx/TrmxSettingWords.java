package com.termux.app.fragments.settings.trmx;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.settings.InputMethodAdapter;
import com.termux.app.settings.LiveBlurSettingAdapter;
import com.termux.app.settings.EffectsPresetAdapter;
import com.termux.app.settings.SearchPrefixSettingAdapter;
import com.termux.app.settings.UseAsAdapter;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import java.util.HashMap;
import java.util.Map;

/**
 * A setting's name and one-line description in the app's language. The declaration keeps its own
 * English for {@code launcherctl config}, the reference page and the Assistant; anything a person
 * reads in Settings comes from here.
 */
final class TrmxSettingWords {

    private TrmxSettingWords() {}

    private static final Map<String, int[]> BY_ID = new HashMap<>();

    private static void put(@NonNull String id, @StringRes int name, @StringRes int line) {
        BY_ID.put(id, new int[]{name, line});
    }

    static {
        put(SettingDeclarations.ASSISTANT_ASK_BEFORE.id, R.string.assistant_set_ask_title, R.string.assistant_set_ask_line);
        put(SettingDeclarations.ASSISTANT_MOODS.id, R.string.assistant_set_moods_title, R.string.assistant_set_moods_line);
        put(SettingDeclarations.ASSISTANT_TEMPERATURE.id, R.string.assistant_set_temperature_title, R.string.assistant_set_temperature_line);
        put(SettingDeclarations.ASSISTANT_THINKING.id, R.string.assistant_set_thinking_title, R.string.assistant_set_thinking_line);
        put(SettingDeclarations.ASSISTANT_CONTEXT_WINDOW.id, R.string.assistant_set_window_title, R.string.assistant_set_window_line);
        put(SettingDeclarations.ASSISTANT_SUMMARISE.id, R.string.assistant_set_summarise_title, R.string.assistant_set_summarise_line);
        put(SettingDeclarations.ASSISTANT_SUMMARISE_AT.id, R.string.assistant_set_summarise_at_title, R.string.assistant_set_summarise_at_line);
        put(SettingDeclarations.HOME_AI_PAGE.id, R.string.setting_home_ai_page_name,
            R.string.setting_home_ai_page_line);
        put(SettingDeclarations.HOME_LOCK_LAYOUT.id, R.string.settings_home_layout_locked_title,
            R.string.settings_home_layout_locked_summary);
        put(SettingDeclarations.HOME_LABELS.id, R.string.settings_home_labels_title,
            R.string.settings_home_labels_summary);
        put(SettingDeclarations.HOME_LABEL_SIZE.id, R.string.appearance_row_label_size,
            R.string.setting_home_label_size_line);
        put(SettingDeclarations.HOME_LABEL_TWO_LINES.id, R.string.appearance_row_two_line,
            R.string.setting_home_label_two_lines_line);
        put(SettingDeclarations.HOME_LABEL_SHADOW.id, R.string.appearance_row_label_shadow,
            R.string.setting_home_label_shadow_line);
        put(SettingDeclarations.HOME_FOLDERS.id, R.string.appearance_row_folders,
            R.string.setting_home_folders_line);
        put(SettingDeclarations.HOME_MONOCHROME_ICONS.id, R.string.settings_icon_appearance_title,
            R.string.setting_home_monochrome_icons_line);
        put(SettingDeclarations.DRAWER_SEARCH_ON_OPEN.id, R.string.setting_drawer_search_on_open_name,
            R.string.setting_drawer_search_on_open_line);
        put(SettingDeclarations.NOTIFICATION_DOTS.id, R.string.settings_notification_dots_title,
            R.string.setting_notifications_dots_line);
        put(SettingDeclarations.WALLPAPER_PARALLAX.id, R.string.setting_wallpaper_parallax_name,
            R.string.setting_wallpaper_parallax_line);
        put(SettingDeclarations.DOCK_HINTS.id, R.string.setting_dock_hints_name,
            R.string.setting_dock_hints_line);
        put(SettingDeclarations.DOCK_SWIPE_NAVIGATES.id, R.string.setting_dock_swipe_name,
            R.string.setting_dock_swipe_line);
        put(SettingDeclarations.DOCK_SWIPE_DIRECTION.id, R.string.setting_dock_swipe_direction_name,
            R.string.setting_dock_swipe_direction_line);
        put(SettingDeclarations.WORKSPACES_PLACE.id, R.string.trmx_hints_group_workspaces,
            R.string.setting_workspaces_place_line);
        put(SettingDeclarations.WINDOWS_KEYBOARD.id, R.string.edit_mode_fold_tabs,
            R.string.setting_fold_tabs_line);
        put(SettingDeclarations.TERMINAL_SCROLLBACK.id, R.string.setting_scrollback_name,
            R.string.setting_scrollback_line);
        put(SettingDeclarations.TERMINAL_BELL.id, R.string.terminal_notification_channel_bell,
            R.string.setting_bell_line);
        put(SettingDeclarations.TERMINAL_CURSOR_COMMANDS.id, R.string.setting_cursor_commands_name,
            R.string.setting_cursor_commands_line);
        put(SettingDeclarations.TERMINAL_CORE.id, R.string.setting_terminal_core_name,
            R.string.setting_terminal_core_line);
        put(SettingDeclarations.LINUX_DISPLAY_SERVER.id, R.string.settings_x11_app_display_title,
            R.string.setting_display_server_line);
        put(SettingDeclarations.LINUX_APPS_ALONE.id, R.string.setting_linux_alone_name,
            R.string.setting_linux_alone_line);
        put(SettingDeclarations.SEARCH_PREFIX_ENABLED.id, R.string.settings_app_search_prefix_enabled_title,
            R.string.settings_app_search_prefix_enabled_summary);
        put(SearchPrefixSettingAdapter.ID, R.string.settings_app_search_prefix_title,
            R.string.settings_app_search_prefix_summary);
        put(SettingDeclarations.OPEN_ONLY_MATCH.id, R.string.settings_open_only_match_title,
            R.string.settings_open_only_match_summary);
        put(SettingDeclarations.PALETTE_GLANCE.id, R.string.settings_palette_glance_title,
            R.string.setting_search_glance_line);
        put(SettingDeclarations.CUTOUT_MODE.id, R.string.settings_status_cutout_header,
            R.string.setting_cutout_line);
        put(SettingDeclarations.CUTOUT_INSET.id, R.string.setting_cutout_room_name,
            R.string.setting_cutout_room_line);
        put(InputMethodAdapter.ID, R.string.setting_keyboard_name,
            R.string.setting_keyboard_line);
        put(SettingDeclarations.KEYS_LEADER.id, R.string.settings_keys_leader_title,
            R.string.setting_leader_line);
        put(SettingDeclarations.KEYBOARD_LAYOUT.id, R.string.setting_keyboard_layout_name,
            R.string.setting_keyboard_layout_line);
        put(SettingDeclarations.KEYBOARD_KEY_SOUND.id, R.string.settings_keypress_sound_title,
            R.string.setting_key_sound_line);
        put(SettingDeclarations.KEYBOARD_KEY_POPUP.id, R.string.settings_key_popup_title,
            R.string.setting_key_popup_line);
        put(SettingDeclarations.KEYBOARD_HAPTICS.id, R.string.setting_key_haptics_name,
            R.string.setting_key_haptics_line);
        put(SettingDeclarations.DOCK_NAMES.id, R.string.setting_dock_names_name,
            R.string.setting_dock_names_line);
        put(UseAsAdapter.ID, R.string.setting_use_as_name,
            R.string.setting_use_as_line);
        put(SettingDeclarations.SHOW_IN_RECENTS.id, R.string.settings_show_recents_title,
            R.string.setting_show_in_recents_line);
        put(SettingDeclarations.VIBRATION.id, R.string.settings_behavior_vibration_title,
            R.string.setting_vibration_line);
        put(SettingDeclarations.LAUNCHER_VIBRATION.id, R.string.settings_behavior_launcher_vibration_title,
            R.string.setting_launcher_vibration_line);
        put(SettingDeclarations.SOUND.id, R.string.settings_launcher_sound_title,
            R.string.setting_sound_line);
        put(SettingDeclarations.MEDIA_CONTROLS.id, R.string.settings_launcher_media_controls_title,
            R.string.setting_media_controls_line);
        put(SettingDeclarations.REDUCE_IDLE.id, R.string.settings_behavior_idle_title,
            R.string.setting_reduce_idle_line);
        put(EffectsPresetAdapter.ID, R.string.effects_title, R.string.effects_line);
        put(SettingDeclarations.GLASS_REFRACTION.id, R.string.settings_performance_glass_refraction_title,
            R.string.setting_glass_refraction_line);
        put(LiveBlurSettingAdapter.ID, R.string.settings_performance_live_blur_title,
            R.string.setting_live_blur_line);
        put(SettingDeclarations.ANIMATION_SPEED.id, R.string.settings_animation_speed_title,
            R.string.setting_animation_speed_line);
    }

    /** The name of the setting {@code id}; 0 for one with no row in Settings. */
    @StringRes
    static int nameOf(@NonNull String id) {
        int[] words = BY_ID.get(id);
        return words == null ? 0 : words[0];
    }

    /** The setting's name; the declaration's English for one with no row in Settings. */
    @NonNull
    static String name(@NonNull Context context, @NonNull SettingDeclaration declaration) {
        int[] words = BY_ID.get(declaration.id);
        return words == null ? declaration.title : context.getString(words[0]);
    }

    /** What the setting does, in one line; the declaration's English for one with no row in Settings. */
    @NonNull
    static String line(@NonNull Context context, @NonNull SettingDeclaration declaration) {
        int[] words = BY_ID.get(declaration.id);
        return words == null ? declaration.summary : context.getString(words[1]);
    }
}
