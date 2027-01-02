package com.termux.app.controlbar.dock.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The four Dock layouts (ADR 0051): Home, Terminal, Linux apps (the Display and full desktops
 * included), and the Assistant's page. The Dock shows the layout of the pane in front; {@link #id()} names it in stored
 * text ({@code bar.<id>.row.1}).
 */
public enum DockLayoutKind {
    HOME("home"),
    TERMINAL("terminal"),
    LINUX_APPS("linux_apps"),
    /** The Assistant's page: its rows stand under the text field, which is no item of the layout. */
    ASSISTANT("assistant");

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

    /** Whether it is the Dock of one of Home's pages: Home's own, or the Assistant's. */
    public boolean onHome() {
        return this == HOME || this == ASSISTANT;
    }

    /**
     * Whether it has a row on top of the screen of its own. The Assistant's page has not: Home's stays
     * over it.
     */
    public boolean hasTop() {
        return this != ASSISTANT;
    }

    /**
     * The layout for what is in front: the Assistant's page, a page of Home, gives its own; any other
     * Home page always gives Home (a floating terminal on it included); otherwise a Linux app, the Display or a desktop gives Linux apps, and a terminal or
     * an Assistant pane gives Terminal. Linux apps' own arrangement may be linked to Terminal's:
     * ask {@code DockLayouts.of(DockLayoutKind)} for the arrangement itself.
     */
    @NonNull
    public static DockLayoutKind of(boolean homePageInFront, boolean assistantInFront, boolean linuxWindowInFront) {
        if (homePageInFront) return assistantInFront ? ASSISTANT : HOME;
        return linuxWindowInFront ? LINUX_APPS : TERMINAL;
    }
}
