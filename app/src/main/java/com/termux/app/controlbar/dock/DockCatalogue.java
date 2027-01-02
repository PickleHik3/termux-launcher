package com.termux.app.controlbar.dock;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.models.LauncherToolRegistry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every button the Dock's table offers, each stated once: its id, its glyph, the section it
 * stands in and the value it carries. The table, its search, a placed button's face and its form
 * all read this list, so a button looks and is filed the same everywhere.
 *
 * <p>An id is the Add entry's ({@code action:pane.split}, {@code key:esc}, {@code mod:ctrl},
 * {@code form:macro}) and never changes. An action's name is the Dock's own where the button states
 * one ({@link Button#name}), else the registry's title or a Dock tool's string; a key says its own
 * name. An action that is not listed is not offered: a stored button naming one still runs and
 * wears the glyph it had.
 */
public final class DockCatalogue {

    /** The table's sections, in the order they are shown. Items (the blocks) comes first and is not listed here. */
    public enum Section {
        LAUNCHER, MULTIPLEXER, TERMINAL, EXTRA_KEYS, MACRO
    }

    /** What a button carries beyond its act. */
    public enum Value {
        NONE,
        /** A number, 1 to {@link #MAX_NUMBER}: the tile offers the next free one, the form steps it. */
        NUMBER,
        /** An app, picked when the button is placed; its face is the app's icon. */
        APP,
        /** A keyboard layout, picked in the button's card ({@code keyboard.select_layout:layout=<id>}). */
        LAYOUT,
        /** A keyboard type, Docked or Floating, picked in the button's card ({@code keyboard.set_form:form=<type>}). */
        FORM
    }

    /** The keyboard types a Keyboard type button can carry, in the order its card offers them. */
    public static final String[] KEYBOARD_FORMS = {"docked", "floating"};

    /** The greatest number a number button carries (a pane or a Workspace). */
    public static final int MAX_NUMBER = LauncherToolRegistry.MAX_NUMBERED;

    /** One button of the table. */
    public static final class Button {
        /** The Add entry's id; for a number button the id without its number ({@code action:pane.go.}). */
        @NonNull public final String id;
        @NonNull public final Section section;
        /** The glyph, or 0 for a key that reads by its own cap. */
        @DrawableRes public final int glyph;
        @NonNull public final Value value;
        /** The Dock's own name for it, or 0 for the registry's title (a Dock tool's own string). */
        @StringRes public final int name;

        private Button(@NonNull String id, @NonNull Section section, @DrawableRes int glyph, @NonNull Value value) {
            this(id, section, glyph, value, 0);
        }

        private Button(@NonNull String id, @NonNull Section section, @DrawableRes int glyph, @NonNull Value value,
                       @StringRes int name) {
            this.id = id;
            this.section = section;
            this.glyph = glyph;
            this.value = value;
            this.name = name;
        }

        /**
         * The argument a placed button of this kind carries after its action ({@code layout} for
         * {@link Value#LAYOUT}, {@code form} for {@link Value#FORM}), or null when it carries none.
         */
        @Nullable
        public String argument() {
            switch (value) {
                case LAYOUT: return "layout";
                case FORM: return "form";
                default: return null;
            }
        }

        /** The value a newly placed button carries until its card picks another: the launcher's own layout, Floating. */
        @Nullable
        public String defaultValue() {
            switch (value) {
                case LAYOUT: return "main";
                case FORM: return KEYBOARD_FORMS[1];
                default: return null;
            }
        }

        /** The value {@code action} carries for this button ({@code floating} in {@code keyboard.set_form:form=floating}), or null. */
        @Nullable
        public String valueIn(@NonNull String action) {
            String argument = argument();
            int colon = action.indexOf(':');
            if (argument == null || colon < 0) return null;
            for (String pair : action.substring(colon + 1).split(",")) {
                int equals = pair.indexOf('=');
                if (equals > 0 && pair.substring(0, equals).trim().equals(argument)) {
                    String chosen = pair.substring(equals + 1).trim();
                    return chosen.isEmpty() ? null : chosen;
                }
            }
            return null;
        }

        /** This button's action carrying {@code chosen} ({@code keyboard.set_form:form=floating}); the bare action when it carries none. */
        @Nullable
        public String carrying(@NonNull String chosen) {
            String action = action();
            String argument = argument();
            return action == null || argument == null ? action : action + ':' + argument + '=' + chosen;
        }

        /** The action's id (a number button's without its number), or null when it is not an action. */
        @Nullable
        public String action() {
            return id.startsWith(ACTION) ? id.substring(ACTION.length()) : null;
        }
    }

    private static final String ACTION = "action:";
    private static final String KEY = "key:";
    private static final String MODIFIER = "mod:";
    /** The Text field's id: no longer offered; only tests name it. */
    public static final String FIELD = "field";
    /** The forms' entries: Type text (a button that types one line) and Macro (keys pressed in turn). */
    public static final String TEXT = "form:text";
    public static final String MACRO = "form:macro";

    private static final List<Button> ALL;
    private static final Map<String, Button> BY_ID;

    static {
        List<Button> all = new ArrayList<>();
        // Launcher first: App… (any app of the drawer's index, one button each) leads it.
        Section s = Section.LAUNCHER;
        all.add(new Button(ACTION + "app.launch", s, R.drawable.ic_dk_app_launch, Value.APP));
        named(all, s, "drawer", R.drawable.ic_ms_apps, R.string.dock_quick_drawer);
        // The command palette: the bar's Search tool, which a placed Command palette becomes (DockAct.actionId).
        action(all, s, "search", R.drawable.ic_ms_search);
        action(all, s, "overview.toggle", R.drawable.ic_rl_sessions);
        action(all, s, "wall.widgets", R.drawable.ic_rl_home);
        named(all, s, "wall.terminal", R.drawable.ic_rl_terminal, R.string.dock_name_go_workspace);
        action(all, s, "wall.display", R.drawable.ic_rl_display);
        action(all, s, "wall.assistant", R.drawable.ic_rl_assistant);
        named(all, s, "assistant.chats", R.drawable.ic_assistant_chats, R.string.assistant_chats_button);
        named(all, s, "assistant.new_chat", R.drawable.ic_assistant_add, R.string.assistant_new_chat);
        named(all, s, "assistant.share_terminal", R.drawable.ic_assistant_attach, R.string.assistant_add_title);
        action(all, s, "app.open_settings", R.drawable.ic_rl_settings);

        // Multiplexer: ADR 0054's set, Workspace, window, pane; then Window menu and Navigation mode.
        s = Section.MULTIPLEXER;
        action(all, s, "workspace.next", R.drawable.ic_dk_workspace_next);
        action(all, s, "workspace.previous", R.drawable.ic_dk_workspace_previous);
        number(all, s, "workspace.go.", R.drawable.ic_dk_workspace_number);
        action(all, s, "workspace.auto_tile", R.drawable.ic_dk_auto_tile_on);
        action(all, s, "window.new", R.drawable.ic_rl_add);
        action(all, s, "window.next", R.drawable.ic_dk_window_next);
        action(all, s, "window.previous", R.drawable.ic_dk_window_previous);
        action(all, s, "pane.split", R.drawable.ic_dk_window_split_here);
        action(all, s, "pane.split_other", R.drawable.ic_dk_window_split_other);
        action(all, s, "pane.close_focused", R.drawable.ic_dk_pane_close);
        action(all, s, "pane.focus_left", R.drawable.ic_rl_pane_focus_left);
        action(all, s, "pane.focus_right", R.drawable.ic_rl_pane_focus_right);
        action(all, s, "pane.focus_up", R.drawable.ic_rl_pane_focus_up);
        action(all, s, "pane.focus_down", R.drawable.ic_rl_pane_focus_down);
        number(all, s, "pane.go.", R.drawable.ic_dk_window_number);
        action(all, s, "pane.move_left", R.drawable.ic_dk_window_move_left);
        action(all, s, "pane.move_right", R.drawable.ic_dk_window_move_right);
        action(all, s, "pane.move_up", R.drawable.ic_dk_window_to_workspace_up);
        action(all, s, "pane.move_down", R.drawable.ic_dk_window_to_workspace_down);
        number(all, s, "pane.send.", R.drawable.ic_dk_window_to_workspace_number);
        action(all, s, "pane.size_next", R.drawable.ic_dk_window_width_next);
        action(all, s, "pane.size_previous", R.drawable.ic_dk_window_width_previous);
        action(all, s, "pane.fit", R.drawable.ic_dk_window_fit);
        action(all, s, "pane.maximise", R.drawable.ic_dk_window_full_width);
        action(all, s, "pane.fullscreen", R.drawable.ic_dk_window_fullscreen);
        action(all, s, "pane.float", R.drawable.ic_dk_window_float);
        action(all, s, "pane.pop_out", R.drawable.ic_dk_window_pop_out);
        action(all, s, "pane.separate", R.drawable.ic_ms_open_in_new);
        action(all, s, "pane.tab", R.drawable.ic_dk_window_tab);
        action(all, s, "pane.rename_prompt", R.drawable.ic_dk_pane_rename);
        action(all, s, "window_menu", R.drawable.ic_ms_more_horiz);
        action(all, s, "navigation", R.drawable.ic_ms_open_with);

        s = Section.TERMINAL;
        action(all, s, "keyboard", R.drawable.ic_ms_keyboard);
        action(all, s, "keyboard.toggle_enabled", R.drawable.ic_dk_keyboard_toggle);
        action(all, s, "keyboard.cycle_layout", R.drawable.ic_dk_keyboard_cycle_layout);
        all.add(new Button(ACTION + "keyboard.select_layout", s, R.drawable.ic_dk_keyboard_select_layout, Value.LAYOUT));
        all.add(new Button(ACTION + "keyboard.set_form", s, R.drawable.ic_dk_keyboard_type, Value.FORM));
        action(all, s, "keyboard.clipboard", R.drawable.ic_rl_clipboard);
        action(all, s, "clipboard.copy_selected", R.drawable.ic_rl_copy);
        action(all, s, "clipboard.paste", R.drawable.ic_rl_paste);
        action(all, s, "terminal.font_size_increase", R.drawable.ic_rl_zoom_in);
        action(all, s, "terminal.font_size_decrease", R.drawable.ic_rl_zoom_out);
        action(all, s, "terminal.font_size_toggle_compact", R.drawable.ic_dk_font_size_toggle);
        action(all, s, "terminal.select_all", R.drawable.ic_rl_select_all);
        action(all, s, "terminal.select_at_cursor", R.drawable.ic_rl_select);
        action(all, s, "terminal.select_url", R.drawable.ic_rl_link);
        action(all, s, "terminal.hints", R.drawable.ic_rl_quick_select);
        action(all, s, "terminal.search_scrollback", R.drawable.ic_rl_find);
        action(all, s, "terminal.share_selected", R.drawable.ic_dk_share_selected);
        action(all, s, "terminal.share_transcript", R.drawable.ic_dk_share_transcript);
        action(all, s, "terminal.reset", R.drawable.ic_rl_reset);
        action(all, s, "terminal.action_sheet", R.drawable.ic_rl_menu);
        action(all, s, "voice.dictate", R.drawable.ic_rl_mic);
        action(all, s, "mouse_mode", R.drawable.ic_ms_mouse);

        // Extra keys: the keys and modifiers as caps (no glyph: the cap is its own face), then Scroll.
        // Paste is the Terminal section's Paste; the Text field sent nothing and is not offered.
        s = Section.EXTRA_KEYS;
        for (String key : new String[] {"esc", "tab", "up", "down", "left", "right", "home", "end", "pgup", "pgdn",
            "enter", "bksp", "del", "ins", "f1", "f2", "f3", "f4", "f5", "f6", "f7", "f8", "f9", "f10", "f11",
            "f12", "/", "-", "|", "~"}) {
            all.add(new Button(KEY + key, s, 0, Value.NONE));
        }
        for (String modifier : DockAct.MODIFIERS) all.add(new Button(MODIFIER + modifier, s, 0, Value.NONE));
        all.add(new Button(KEY + DockNames.SCROLL, s, 0, Value.NONE));

        all.add(new Button(TEXT, Section.MACRO, R.drawable.ic_dk_text_field, Value.NONE));
        all.add(new Button(MACRO, Section.MACRO, R.drawable.ic_ms_keyboard_command_key, Value.NONE));

        Map<String, Button> byId = new LinkedHashMap<>();
        for (Button button : all) {
            if (byId.put(button.id, button) != null) throw new IllegalStateException("twice: " + button.id);
        }
        ALL = Collections.unmodifiableList(all);
        BY_ID = Collections.unmodifiableMap(byId);
    }

    private DockCatalogue() {}

    private static void action(@NonNull List<Button> all, @NonNull Section section, @NonNull String action,
                               @DrawableRes int glyph) {
        all.add(new Button(ACTION + action, section, glyph, Value.NONE));
    }

    private static void named(@NonNull List<Button> all, @NonNull Section section, @NonNull String action,
                              @DrawableRes int glyph, @StringRes int name) {
        all.add(new Button(ACTION + action, section, glyph, Value.NONE, name));
    }

    private static void number(@NonNull List<Button> all, @NonNull Section section, @NonNull String prefix,
                               @DrawableRes int glyph) {
        all.add(new Button(ACTION + prefix, section, glyph, Value.NUMBER));
    }

    /** Every button, section by section, in the order the table shows them. */
    @NonNull
    public static List<Button> buttons() {
        return ALL;
    }

    /** The button of the Add entry {@code id} ({@code action:pane.go.3} is the Go to pane button), or null. */
    @Nullable
    public static Button of(@Nullable String id) {
        if (id == null) return null;
        Button exact = BY_ID.get(id);
        if (exact != null) return exact;
        if (!id.startsWith(ACTION)) return null;
        return ofAction(id.substring(ACTION.length()));
    }

    /**
     * The button that runs launcher action {@code action} (an old id resolves to its successor; an
     * argument after {@code :} is the button's own and is left out), or null when the table has none.
     */
    @Nullable
    public static Button ofAction(@Nullable String action) {
        if (action == null) return null;
        int colon = action.indexOf(':');
        String base = DockAct.actionId(colon < 0 ? action : action.substring(0, colon));
        Button exact = BY_ID.get(ACTION + base);
        if (exact != null) return exact;
        int number = numberOf(base);
        return number < 0 ? null : BY_ID.get(ACTION + base.substring(0, base.length() - String.valueOf(number).length()));
    }

    /** The number at the end of a number button's action ({@code pane.go.3} is 3), or -1. */
    public static int numberOf(@NonNull String action) {
        int dot = action.lastIndexOf('.');
        if (dot < 0 || dot == action.length() - 1) return -1;
        Button button = BY_ID.get(ACTION + action.substring(0, dot + 1));
        if (button == null || button.value != Value.NUMBER) return -1;
        try {
            int number = Integer.parseInt(action.substring(dot + 1));
            return number >= 1 && number <= MAX_NUMBER ? number : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
