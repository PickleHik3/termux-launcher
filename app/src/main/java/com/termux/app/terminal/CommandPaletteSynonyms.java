package com.termux.app.terminal;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.launcherctl.LauncherToolRegistry;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The plain-language names of actions, from resources in the app's language, phrases separated by
 * {@code |}. An action without one is found by its name alone.
 */
final class CommandPaletteSynonyms {

    private CommandPaletteSynonyms() {}

    /** Tool name to its phrases, each as {@link CommandPalettePhrases#words}. */
    @NonNull
    static Map<String, List<List<String>>> load(@NonNull Context context) {
        Map<String, List<List<String>>> synonyms = new HashMap<>();
        put(synonyms, context, LauncherToolRegistry.TOOL_PANE_SPLIT,
            R.string.palette_words_pane_split);
        put(synonyms, context, LauncherToolRegistry.TOOL_PANE_NEW,
            R.string.palette_words_pane_new);
        put(synonyms, context, LauncherToolRegistry.TOOL_PANE_CLOSE_FOCUSED,
            R.string.palette_words_pane_close_focused);
        put(synonyms, context, LauncherToolRegistry.TOOL_WINDOW_NEW,
            R.string.palette_words_window_new);
        put(synonyms, context, LauncherToolRegistry.TOOL_OVERVIEW_TOGGLE,
            R.string.palette_words_overview_toggle);
        put(synonyms, context, LauncherToolRegistry.TOOL_WORKSPACE_NEXT,
            R.string.palette_words_workspace_next);
        put(synonyms, context, LauncherToolRegistry.TOOL_WORKSPACE_AUTO_TILE,
            R.string.palette_words_workspace_auto_tile);
        put(synonyms, context, LauncherToolRegistry.TOOL_TERMINAL_FONT_SIZE_INCREASE,
            R.string.palette_words_terminal_font_size_increase);
        put(synonyms, context, LauncherToolRegistry.TOOL_TERMINAL_FONT_SIZE_DECREASE,
            R.string.palette_words_terminal_font_size_decrease);
        put(synonyms, context, LauncherToolRegistry.TOOL_TERMINAL_SEARCH_SCROLLBACK,
            R.string.palette_words_terminal_search_scrollback);
        put(synonyms, context, LauncherToolRegistry.TOOL_TERMINAL_HINTS,
            R.string.palette_words_terminal_hints);
        put(synonyms, context, LauncherToolRegistry.TOOL_TERMINAL_SELECT_URL,
            R.string.palette_words_terminal_select_url);
        put(synonyms, context, LauncherToolRegistry.TOOL_TERMINAL_SELECT_ALL,
            R.string.palette_words_terminal_select_all);
        put(synonyms, context, LauncherToolRegistry.TOOL_TERMINAL_SHARE_TRANSCRIPT,
            R.string.palette_words_terminal_share_transcript);
        put(synonyms, context, LauncherToolRegistry.TOOL_TERMINAL_RESET,
            R.string.palette_words_terminal_reset);
        put(synonyms, context, LauncherToolRegistry.TOOL_TERMINAL_JUMP_PREVIOUS_PROMPT,
            R.string.palette_words_terminal_jump_previous_prompt);
        put(synonyms, context, LauncherToolRegistry.TOOL_CLIPBOARD_PASTE,
            R.string.palette_words_clipboard_paste);
        put(synonyms, context, LauncherToolRegistry.TOOL_KEYBOARD_CLIPBOARD,
            R.string.palette_words_keyboard_clipboard);
        put(synonyms, context, LauncherToolRegistry.TOOL_TERMINAL_TOGGLE_SOFT_KEYBOARD,
            R.string.palette_words_terminal_toggle_soft_keyboard);
        put(synonyms, context, LauncherToolRegistry.TOOL_VOICE_DICTATE,
            R.string.palette_words_voice_dictate);
        put(synonyms, context, LauncherToolRegistry.TOOL_MOUSE_TOGGLE,
            R.string.palette_words_mouse_toggle);
        put(synonyms, context, LauncherToolRegistry.TOOL_APPEARANCE_SET_WALLPAPER,
            R.string.palette_words_appearance_set_wallpaper);
        put(synonyms, context, LauncherToolRegistry.TOOL_APPEARANCE_TOGGLE_WALLPAPER,
            R.string.palette_words_appearance_toggle_wallpaper);
        put(synonyms, context, LauncherToolRegistry.TOOL_APPEARANCE_SURFACE_EDITOR,
            R.string.palette_words_appearance_surface_editor);
        put(synonyms, context, LauncherToolRegistry.TOOL_FONTS_PICK,
            R.string.palette_words_fonts_pick);
        put(synonyms, context, LauncherToolRegistry.TOOL_APP_OPEN_SETTINGS,
            R.string.palette_words_app_open_settings);
        put(synonyms, context, LauncherToolRegistry.TOOL_APP_OPEN_HELP,
            R.string.palette_words_app_open_help);
        put(synonyms, context, LauncherToolRegistry.TOOL_APP_OPEN_APP_DRAWER,
            R.string.palette_words_app_open_app_drawer);
        put(synonyms, context, LauncherToolRegistry.TOOL_WALL_WIDGETS,
            R.string.palette_words_wall_widgets);
        put(synonyms, context, LauncherToolRegistry.TOOL_WALL_TERMINAL,
            R.string.palette_words_wall_terminal);
        put(synonyms, context, LauncherToolRegistry.TOOL_WALL_DISPLAY,
            R.string.palette_words_wall_display);
        put(synonyms, context, LauncherToolRegistry.TOOL_WALL_ASSISTANT,
            R.string.palette_words_wall_assistant);
        put(synonyms, context, LauncherToolRegistry.TOOL_ASSISTANT_CALL, R.string.palette_words_assistant_call);
        put(synonyms, context, LauncherToolRegistry.TOOL_ASSISTANT_CHATS, R.string.palette_words_assistant_chats);
        put(synonyms, context, LauncherToolRegistry.TOOL_ASSISTANT_NEW_CHAT, R.string.palette_words_assistant_new_chat);
        put(synonyms, context, LauncherToolRegistry.TOOL_ASSISTANT_SHARE_TERMINAL, R.string.palette_words_assistant_share_terminal);
        put(synonyms, context, LauncherToolRegistry.TOOL_ASSISTANT_MODEL, R.string.palette_words_assistant_model);
        put(synonyms, context, LauncherToolRegistry.TOOL_PANE_RENAME_PROMPT,
            R.string.palette_words_pane_rename_prompt);
        put(synonyms, context, LauncherToolRegistry.TOOL_PANE_SEPARATE, R.string.palette_words_pane_separate);
        put(synonyms, context, LauncherToolRegistry.TOOL_EXTRA_KEYS_EDIT,
            R.string.palette_words_extra_keys_edit);
        put(synonyms, context, LauncherToolRegistry.TOOL_APP_KEY_INSPECTOR,
            R.string.palette_words_app_key_inspector);
        return synonyms;
    }

    private static void put(@NonNull Map<String, List<List<String>>> synonyms,
                            @NonNull Context context, @NonNull String tool, int phrases) {
        synonyms.put(tool, CommandPalettePhrases.phrases(
            Arrays.asList(context.getString(phrases).split("\\|"))));
    }
}
