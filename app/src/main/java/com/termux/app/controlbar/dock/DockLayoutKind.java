package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The three Dock layouts (ADR 0051): Home, Terminal, and Linux apps (the Display and full desktops
 * included). The Dock shows the layout of the window in front; {@link #id()} names it in stored
 * text ({@code bar.<id>.row.1}).
 */
public enum DockLayoutKind {
    HOME("home"),
    TERMINAL("terminal"),
    LINUX_APPS("linux_apps");

    private final String mId;

    DockLayoutKind(@NonNull String id) {
        mId = id;
    }

    /** The name in stored text. */
    @NonNull
    public String id() {
        return mId;
    }

    /** The layout a stored name stands for, or null. */
    @Nullable
    public static DockLayoutKind ofId(@Nullable String id) {
        if (id == null) return null;
        for (DockLayoutKind kind : values()) if (kind.mId.equals(id)) return kind;
        return null;
    }

    /**
     * The layout for what is in front: the Home page always gives Home (a floating terminal on it
     * included); otherwise a Linux app, the Display or a desktop gives Linux apps, and a terminal or
     * an Assistant window gives Terminal. Linux apps' own arrangement may be linked to Terminal's:
     * ask {@link DockLayouts#of(DockLayoutKind)} for the arrangement itself.
     */
    @NonNull
    public static DockLayoutKind of(boolean homePageInFront, boolean linuxWindowInFront) {
        if (homePageInFront) return HOME;
        return linuxWindowInFront ? LINUX_APPS : TERMINAL;
    }
}
