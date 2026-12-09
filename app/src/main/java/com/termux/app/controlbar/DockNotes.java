package com.termux.app.controlbar;

import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.NotificationsWidgetData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the Dock's Notifications item shows beyond the bell (spec dock-items-by-size-2026-12-09,
 * "Notifications"): the notifications in the shade newest first, the apps they come from in that
 * order, and those apps' icons. Immutable; made off the main thread by {@link DockNotesFeed}.
 */
final class DockNotes {

    static final DockNotes EMPTY = new DockNotes(Collections.emptyList(), Collections.emptyMap());

    /** Every notification, newest first. */
    @NonNull final List<NotificationsWidgetData.Item> items;
    /** The apps they come from, each once, newest first. */
    @NonNull final List<String> apps;
    @NonNull private final Map<String, Drawable> mIcons;

    DockNotes(@NonNull List<NotificationsWidgetData.Item> items, @NonNull Map<String, Drawable> icons) {
        this.items = Collections.unmodifiableList(new ArrayList<>(items));
        Set<String> apps = new LinkedHashSet<>();
        for (NotificationsWidgetData.Item item : items) apps.add(item.packageName);
        this.apps = Collections.unmodifiableList(new ArrayList<>(apps));
        mIcons = icons;
    }

    /** {@code packageName}'s icon, or null when it could not be drawn. */
    @Nullable
    Drawable icon(@NonNull String packageName) {
        return mIcons.get(packageName);
    }

    /** Whether drawing {@code other} would show the same. */
    boolean sameAs(@Nullable DockNotes other) {
        if (other == null || other.items.size() != items.size()) return false;
        for (int i = 0; i < items.size(); i++) if (!items.get(i).sameAs(other.items.get(i))) return false;
        for (String app : apps) if (icon(app) != other.icon(app)) return false;
        return true;
    }
}
