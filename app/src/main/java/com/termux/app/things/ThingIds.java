package com.termux.app.things;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The ids and kinds of the things edit mode knows. A thing's id names it everywhere: the
 * selection, the bar's path, the list, a door and edit mode's carry across a rebuild. A thing that
 * exists once has its kind as its id; a widget's id carries its {@code appWidgetId}; a Dock item's
 * id is the Dock provider's own, under {@link #DOCK_ITEM_PREFIX}.
 */
public final class ThingIds {

    private ThingIds() { }

    public static final String WALLPAPER = "wallpaper";
    public static final String DEPTH = "depth";
    /** The widget behind a Layered photo's subject (ADR 0064). */
    public static final String BEHIND = "behind";
    public static final String HOME = "home";
    public static final String WORKSPACE = "workspace";
    public static final String GLOBAL = "global";
    public static final String KEYBOARD = "keyboard";
    public static final String DOCK = "dock";
    public static final String STATUS = "status";
    /** The kind of every widget thing. */
    public static final String WIDGET = "widget";
    /** The kind of every page in the pages view; its id is the pages provider's own. */
    public static final String PAGE = "page";

    public static final String WIDGET_PREFIX = "widget:";
    public static final String DOCK_ITEM_PREFIX = "dock:";

    /** The id of the widget {@code appWidgetId}. */
    @NonNull
    public static String widget(int appWidgetId) {
        return WIDGET_PREFIX + appWidgetId;
    }

    public static boolean isWidget(@Nullable String id) {
        return id != null && id.startsWith(WIDGET_PREFIX);
    }

    /** The {@code appWidgetId} a widget's id carries; {@code fallback} for any other id. */
    public static int widgetId(@Nullable String id, int fallback) {
        if (!isWidget(id)) return fallback;
        try {
            return Integer.parseInt(id.substring(WIDGET_PREFIX.length()));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
