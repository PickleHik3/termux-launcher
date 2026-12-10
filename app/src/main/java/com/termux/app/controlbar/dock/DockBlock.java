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
    PINNED_APPS("apps", 3),
    /** The A-Z strip; a row holding only this is not counted toward the row limit. */
    AZ("az", 1),
    /** The place chip: the Workspace number with its window dots; on Home, the Home mark. Alone in the Dock it is the Workspaces reel: one cell and one line at least, two lines tall at most. */
    PLACE("chip", 1),
    /** The window marks (a dot per Home page on Home). */
    MARKS("marks", 2),
    /** The processor's load. */
    CPU("cpu", 1),
    /** The memory in use. */
    MEMORY("memory", 1),
    /** The graphics processor's load. */
    GPU("gpu", 1),
    /** The battery's charge. */
    BATTERY("battery", 1),
    /** The weather: its glyph and the temperature. */
    WEATHER("weather", 1),
    /** The mark that notifications wait. */
    NOTIFICATIONS("notifications", 1),
    /** The terminal's text size, stepped by a tap. */
    TEXT_SIZE("text_size", 1),
    /** The time. */
    CLOCK("clock", 2),
    /** What is playing. */
    MEDIA("media", 2),
    /**
     * The readings as one cluster, as layouts held them before each reading was an item: read
     * only, and turned into the items it showed in the same cells ({@link StatusItems#split}).
     */
    READINGS("readings", 2),
    /**
     * Status as one item, as layouts held it on 2026-12-07: read only, and turned into its items
     * in the same cells ({@link StatusItems#split}).
     */
    STATUS("status", 2);

    /** The width a newly added Status takes: room for the chip, the marks and the readings. */
    static final int STATUS_ADD_CELLS = 6;
    /** The width a newly added Place block takes: the wide reel, as the chip was. It may be narrowed to one cell. */
    static final int PLACE_ADD_CELLS = 2;

    /** Whether a row holding only this block takes a row of the Dock's limit: the A-Z strip does not. */
    public boolean countsAsRow() {
        return this != AZ;
    }

    private final String mId;
    private final int mMinCells;

    DockBlock(@NonNull String id, int minCells) {
        mId = id;
        mMinCells = minCells;
    }

    /**
     * The fewest cells the block is drawn in. The A-Z strip has its own rule (alone in its row) and
     * stays at one.
     */
    public int minCells() {
        return mMinCells;
    }

    /** The width the block takes when it is added: its least, but Status gets room for every piece. */
    public int addCells() {
        return this == STATUS ? STATUS_ADD_CELLS : this == PLACE ? PLACE_ADD_CELLS : mMinCells;
    }

    /**
     * Whether the block is one of status's pieces stored on its own (the chip, the marks, the
     * readings), as layouts held them before Status was one item.
     */
    public boolean isStatusPiece() {
        return this == PLACE || this == MARKS || this == READINGS;
    }

    /**
     * Whether the block is a status item (the place chip, the marks, a reading, the notifications
     * mark, the text size, the clock): each stands once, in the Dock or in the top row.
     */
    public boolean isStatus() {
        return this == PLACE || this == MARKS || this == READINGS || this == STATUS || isReading()
            || this == NOTIFICATIONS || this == TEXT_SIZE || this == CLOCK;
    }

    /** Whether the block shows a reading a source feeds: the processor, memory, graphics, battery, weather or what plays. */
    public boolean isReading() {
        return this == CPU || this == MEMORY || this == GPU || this == BATTERY || this == WEATHER || this == MEDIA;
    }

    /** Whether the block is an older layout's form of several status items, kept only to be read ({@link StatusItems#split}). */
    public boolean isLegacyStatus() {
        return this == READINGS || this == STATUS;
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
