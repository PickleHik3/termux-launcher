package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Which apps a Dock layout's Frequent apps item shows: every app, or the Linux ones only. Each
 * layout holds its own ({@code bar.<layout>.frequent}, written only when the user chose the other
 * one than {@link #usual} for that layout).
 */
public enum FrequentShow {
    ALL("all"),
    LINUX("linux");

    @NonNull private final String mId;

    FrequentShow(@NonNull String id) {
        mId = id;
    }

    /** The name in a layout line. */
    @NonNull
    public String id() {
        return mId;
    }

    /** What {@code kind}'s Dock shows when nothing was chosen: every app on Home, Linux apps where Linux runs. */
    @NonNull
    public static FrequentShow usual(@NonNull DockLayoutKind kind) {
        return kind == DockLayoutKind.HOME ? ALL : LINUX;
    }

    /** {@code chosen}, or {@code kind}'s usual when nothing was. */
    @NonNull
    public static FrequentShow of(@Nullable FrequentShow chosen, @NonNull DockLayoutKind kind) {
        return chosen == null ? usual(kind) : chosen;
    }

    /** The choice a layout line's word stands for, or null. */
    @Nullable
    public static FrequentShow ofId(@Nullable String id) {
        for (FrequentShow show : values()) if (show.mId.equals(id)) return show;
        return null;
    }
}
