package com.termux.app.statusbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** One reading or mark the status bar's stored order names, in its shipped order. */
public enum StatusRowItem {
    CPU("cpu"),
    GPU("gpu"),
    RAM("ram"),
    BATTERY("battery"),
    WEATHER("weather"),
    TEXT_SIZE("text_size"),
    NOTIFICATIONS("notifications"),
    AI("ai"),
    MOUSE("mouse");

    /** The name the order preference stores; never changes once shipped. */
    @NonNull public final String key;

    StatusRowItem(@NonNull String key) {
        this.key = key;
    }

    /** The item stored as {@code key}; null for one this build does not know. */
    @Nullable
    public static StatusRowItem forKey(@Nullable String key) {
        if (key == null) return null;
        for (StatusRowItem item : values())
            if (item.key.equals(key)) return item;
        return null;
    }
}
