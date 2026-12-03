package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The wide things of a Dock layout that have their own behaviour and are placed like a button
 * (spec "Buttons and blocks"). Search and the four-arrow Navigation are not blocks: they are Action
 * buttons ({@code search}, {@code navigation}). {@link #id()} is the name in a row line.
 */
public enum DockBlock {
    /** The app deck: one shared block, the same pins, pages and folders wherever it is placed. */
    PINNED_APPS("apps"),
    /** The A-Z strip; a row holding only this is not counted toward the row limit. */
    AZ("az"),
    /** The place chip: the Workspace number with its window dots; on Home, the Home mark. */
    PLACE("chip"),
    /** The window marks (a dot per Home page on Home). */
    MARKS("marks"),
    /** The readings. */
    READINGS("readings"),
    /** The search field. */
    SEARCH_FIELD("search_field");

    private final String mId;

    DockBlock(@NonNull String id) {
        mId = id;
    }

    /** The name in a row line. */
    @NonNull
    public String id() {
        return mId;
    }

    /** The block a row-line name stands for, or null. */
    @Nullable
    public static DockBlock ofId(@Nullable String id) {
        if (id == null) return null;
        for (DockBlock block : values()) if (block.mId.equals(id)) return block;
        return null;
    }
}
