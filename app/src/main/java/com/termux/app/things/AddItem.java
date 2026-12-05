package com.termux.app.things;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * One entry of the Add sheet, handed to the provider that places it ({@link AddTarget}). The sheet
 * builds it from its sources (widgets, Dock buttons, apps, pages); the target reads {@link #kind}
 * and {@link #key} and, when it needs more, {@link #payload}, which the source and its target agree
 * on (a widget's provider info, a Dock catalogue entry…).
 */
public final class AddItem {

    /** A widget from the widget picker. */
    public static final String KIND_WIDGET = "widget";
    /** A Dock entry from the Dock's catalogue (keys, text, combos, actions, apps, fields, blocks). */
    public static final String KIND_DOCK = "dock";
    /** An app, as a Home shortcut or a Dock button. */
    public static final String KIND_APP = "app";
    /** A page: a Home page or a Workspace. */
    public static final String KIND_PAGE = "page";

    @NonNull public final String kind;
    /** The entry's identity within its kind, stable across openings of the sheet. */
    @NonNull public final String key;
    /** What the sheet shows for it. */
    @NonNull public final String label;
    /** The source's own object for the target, or null when the key says enough. */
    @Nullable public final Object payload;
    /** The group a table shows it under (a Dock entry's catalogue group), or null for none. */
    @Nullable public final String group;

    public AddItem(@NonNull String kind, @NonNull String key, @NonNull String label,
                   @Nullable Object payload) {
        this(kind, key, label, payload, null);
    }

    public AddItem(@NonNull String kind, @NonNull String key, @NonNull String label,
                   @Nullable Object payload, @Nullable String group) {
        this.kind = kind;
        this.key = key;
        this.label = label;
        this.payload = payload;
        this.group = group;
    }

    @NonNull
    @Override
    public String toString() {
        return kind + ":" + key;
    }
}
