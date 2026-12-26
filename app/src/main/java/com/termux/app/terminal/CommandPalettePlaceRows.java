package com.termux.app.terminal;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.launcherctl.LauncherToolRegistry;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The palette's rows that depend on the place in front, read from {@link CommandPaletteTrmxHost}
 * on every open: Home's own rows while Home is in front, and a jump row per open pane.
 *
 * <p>These rows run through the host, under {@code home.*} and {@code palette.window} names the
 * registry does not know and the dispatcher is never asked to run ({@link #runHostRow}). Pure, so
 * what each place offers is testable without an activity.
 */
public final class CommandPalettePlaceRows {

    /** Display-only grouping keys, not registry categories. */
    static final String CATEGORY_HOME = "home";
    static final String CATEGORY_WINDOWS = "windows";

    static final String TOOL_ADD_WIDGET = "home.add_widget";
    /** A window's jump row; carries {@code window_id}. */
    static final String TOOL_FOCUS_WINDOW = "palette.window";

    private CommandPalettePlaceRows() {
    }

    /**
     * The rows the place in front adds: Home's (Add widget) while Home is in front, then a jump row
     * per open window.
     */
    @NonNull
    static List<CommandPaletteFilter.Entry> rows(@NonNull Context context,
                                                 @NonNull CommandPaletteTrmxHost host) {
        List<CommandPaletteFilter.Entry> out = new ArrayList<>();
        if (host.homeInFront()) {
            out.add(homeRow(context, TOOL_ADD_WIDGET, R.string.widget_add,
                R.string.palette_home_add_widget_hint));
        }
        for (CommandPaletteTrmxHost.Window window : host.windows()) {
            JSONObject arguments = new JSONObject();
            put(arguments, "window_id", window.id);
            out.add(row(TOOL_FOCUS_WINDOW, window.title,
                context.getString(window.focused ? R.string.palette_window_row_current
                    : R.string.palette_window_row, window.workspace),
                arguments, CATEGORY_WINDOWS));
        }
        return out;
    }

    /**
     * Whether a key typed on Home opens the palette with it, as a launcher's search does: Home in
     * front, nothing open, no Home float holding the typing, and text that starts with something
     * visible (a space or a control character is the caller's to handle, never a query's first
     * character).
     */
    public static boolean typingOpens(boolean onHome, boolean paletteOpen, boolean floatHasFocus,
                                      @Nullable String text) {
        return onHome && !floatHasFocus && opensOnTyped(paletteOpen, text);
    }

    /** Whether {@code text} may open a shut palette as its first query characters. */
    static boolean opensOnTyped(boolean paletteOpen, @Nullable String text) {
        if (paletteOpen || text == null || text.isEmpty()) return false;
        int first = text.codePointAt(0);
        return !Character.isWhitespace(first) && !Character.isISOControl(first);
    }

    /**
     * Runs a row of this class through the host. False for any other row, which the caller hands
     * on.
     */
    static boolean runHostRow(@NonNull CommandPaletteFilter.Entry entry,
                              @NonNull CommandPaletteTrmxHost host) {
        switch (entry.toolName) {
            case TOOL_ADD_WIDGET: host.addWidget(); return true;
            case TOOL_FOCUS_WINDOW: {
                long id = entry.arguments == null ? -1 : entry.arguments.optLong("window_id", -1);
                if (id >= 0) host.focusWindow(id);
                return true;
            }
            default: return false;
        }
    }

    private static void put(@NonNull JSONObject arguments, @NonNull String key, long value) {
        try {
            arguments.put(key, value);
        } catch (JSONException ignored) {
        }
    }

    @NonNull
    private static CommandPaletteFilter.Entry homeRow(@NonNull Context context, @NonNull String tool,
                                                      @StringRes int title, @StringRes int subtitle) {
        return row(tool, context.getString(title), context.getString(subtitle), null, CATEGORY_HOME);
    }

    @NonNull
    private static CommandPaletteFilter.Entry row(@NonNull String tool, @NonNull String title,
                                                  @NonNull String subtitle,
                                                  @Nullable JSONObject arguments,
                                                  @NonNull String category) {
        return new CommandPaletteFilter.Entry(tool, title, subtitle, category,
            Collections.<String>emptyList(), true, null, false,
            LauncherToolRegistry.ToolRisk.LOW, arguments);
    }
}
