package com.termux.app.controlbar;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.shared.termux.tools.ToolAliases;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;

import java.util.Locale;

/**
 * The words of a held Dock button's hint: what the button does in one line, what a swipe up on it
 * does, and the row at its foot. Holding a button that can be held (a modifier, a repeating key)
 * is that row; any other button offers Edit Dock there.
 */
final class DockHintText {

    @NonNull final CharSequence title;
    @NonNull final CharSequence line;
    /** What a swipe up on the button does; null when it has no second key. */
    @Nullable final CharSequence up;
    @NonNull final CharSequence row;
    /** The row holds the button; else it opens the Dock's editor. */
    final boolean holds;
    /** The row's hold locks a modifier rather than repeating a key. */
    final boolean locks;
    /** What it does in pictures; null when the words say enough. */
    @Nullable final DockPreview preview;

    private DockHintText(@NonNull CharSequence title, @NonNull CharSequence line, @Nullable CharSequence up,
                         @NonNull CharSequence row, boolean holds, boolean locks, @Nullable DockPreview preview) {
        this.title = title;
        this.line = line;
        this.up = up;
        this.row = row;
        this.holds = holds;
        this.locks = locks;
        this.preview = preview;
    }

    /**
     * The hint of {@code button}, called {@code title} and its second key {@code up};
     * {@code usable} false while it has nothing to act on, which the line then says;
     * {@code preview} what the button would do now, or null.
     */
    @NonNull
    static DockHintText of(@NonNull Context context, @NonNull DockButton button, @NonNull CharSequence title,
                           @Nullable CharSequence up, boolean usable, @Nullable DockPreview preview) {
        boolean holds = usable && DockButtonPress.holds(button);
        boolean locks = button.tap().kind() == DockAct.Kind.MODIFIER;
        CharSequence line = !usable ? context.getString(R.string.dock_hint_no_target)
            : preview != null && preview.line != 0 ? context.getString(preview.line) : line(context, button.tap());
        CharSequence row = context.getString(!holds ? R.string.dock_hint_edit
            : locks ? R.string.dock_hint_lock : R.string.dock_hint_repeat);
        return new DockHintText(title, line,
            up == null || up.length() == 0 ? null : context.getString(R.string.dock_hint_up, up), row, holds, locks,
            !usable || preview == null || preview.pictures.isEmpty() ? null : preview);
    }

    @NonNull
    private static CharSequence line(@NonNull Context context, @NonNull DockAct act) {
        switch (act.kind()) {
            case MODIFIER: return context.getString(R.string.dock_hint_modifier);
            case KEY: return context.getString(R.string.dock_hint_key);
            case KEYS: return context.getString(R.string.dock_hint_keys);
            case TEXT: return context.getString(R.string.dock_hint_text);
            case APP: return context.getString(R.string.dock_hint_app);
            case ACTION: {
                ControlBarTool tool = ControlBarToolOrder.tool(act.value());
                if (tool != null) return context.getString(toolLine(tool));
                String id = act.value();
                int colon = id.indexOf(':');
                LauncherToolRegistry.ToolMetadata meta = LauncherToolRegistry.getInstance()
                    .getTool(ToolAliases.canonical(colon < 0 ? id : id.substring(0, colon)));
                return meta == null || meta.descriptionRes == 0 ? "" : context.getString(meta.descriptionRes);
            }
            default: return "";
        }
    }

    /**
     * A key or combination in words ({@code ctrl+left} is Ctrl+Left arrow): a cap's arrows are
     * glyphs of the key font, which no other text can draw.
     */
    @NonNull
    static String keyWords(@NonNull Context context, @NonNull String value) {
        if (value.length() <= 1 || value.indexOf('+') <= 0 || value.endsWith("+")) return keyWord(context, value);
        StringBuilder out = new StringBuilder();
        for (String part : value.split("\\+")) {
            if (out.length() > 0) out.append('+');
            out.append(part.length() == 1 ? part.toUpperCase(Locale.ROOT) : keyWord(context, part));
        }
        return out.toString();
    }

    @NonNull
    private static String keyWord(@NonNull Context context, @NonNull String key) {
        String upper = key.toUpperCase(Locale.ROOT);
        String alias = ExtraKeysConstants.CONTROL_CHARS_ALIASES.get(upper);
        switch (alias != null ? alias : upper) {
            case "LEFT": return context.getString(R.string.dock_key_left);
            case "RIGHT": return context.getString(R.string.dock_key_right);
            case "UP": return context.getString(R.string.dock_key_up);
            case "DOWN": return context.getString(R.string.dock_key_down);
            case "PGUP": return context.getString(R.string.dock_key_page_up);
            case "PGDN": return context.getString(R.string.dock_key_page_down);
            case "BKSP": return context.getString(R.string.dock_key_backspace);
            case "DEL": return context.getString(R.string.dock_key_delete);
            case "INS": return context.getString(R.string.dock_key_insert);
            default: return DockButtonLook.keyName(key);
        }
    }

    @StringRes
    private static int toolLine(@NonNull ControlBarTool tool) {
        switch (tool) {
            case KEYBOARD: return R.string.dock_hint_tool_keyboard;
            case SPLIT: return R.string.dock_hint_split_beside;
            case NEW_TERMINAL: return R.string.dock_hint_tool_new_terminal;
            case WINDOW_MENU: return R.string.dock_hint_tool_window_menu;
            case MOUSE_MODE: return R.string.dock_hint_tool_trackpad;
            case NAVIGATION: return R.string.dock_hint_tool_navigation;
            case SEARCH: return R.string.dock_hint_tool_search;
            case DRAWER:
            case PINNED_APPS:
            default: return R.string.dock_hint_tool_drawer;
        }
    }
}
