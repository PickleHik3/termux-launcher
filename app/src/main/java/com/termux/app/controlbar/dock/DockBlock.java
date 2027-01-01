package com.termux.app.controlbar.dock;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.controlbar.ReadingKind;

/**
 * The wide things of a Dock layout that have their own behaviour and are placed like a button
 * (spec "Buttons and blocks"). Search and the four-arrow Navigation are not blocks: they are Action
 * buttons ({@code search}, {@code navigation}). {@link #id()} is the name in a row line.
 *
 * <p>Each kind is stated once, here: its saved name, its least width, its names, its glyph, how
 * tall it may stand and what it reads. Everything that asks about a kind (the editor's names and
 * tiles, the limits' sentences, the popover a tap opens, which feeds run) reads it from here, so a
 * new kind is one line and {@code DockBlockKindsTest} fails when a piece is missing.
 */
public enum DockBlock {
    /** The app deck: one shared block, the same pins, pages and folders wherever it is placed. */
    PINNED_APPS("apps", 3, new Kind("Apps item", R.string.dock_editor_block_apps, R.drawable.ic_rl_apps)
        .tallAsRows()),
    /** The apps opened most, as many as fit; which ones is the layout's own ({@link FrequentShow}). */
    FREQUENT_APPS("frequent", 3, new Kind("Frequent apps item", R.string.dock_editor_block_frequent, R.drawable.ic_ms_star)
        .tallAsRows()),
    /** The A-Z letters: an item like any other; a row holding only this is a thin band, not counted toward the row limit. */
    AZ("az", com.termux.app.launcher.az.AzFold.MIN_CELLS, new Kind("A-Z letters", R.string.dock_editor_block_az, R.drawable.ic_ms_sort_by_alpha)),
    /** The place chip: the Workspace number with its pane dots; on Home, the Home mark. Alone in the Dock it is the Workspaces reel: one cell and one line at least, two lines tall at most. */
    PLACE("chip", 1, new Kind("place chip", R.string.dock_editor_block_place, R.drawable.ic_rl_home)
        .tallAsRows().status()),
    /** The window marks (a dot per Home page on Home). */
    MARKS("marks", 2, new Kind("marks", R.string.dock_editor_block_marks, R.drawable.ic_ms_more_horiz)
        .status()),
    /** The processor's load. */
    CPU("cpu", 1, new Kind("CPU", R.string.dock_item_cpu, R.drawable.ic_reading_cpu_outline)
        .sized().reads(ReadingKind.CPU)),
    /** The memory in use. */
    MEMORY("memory", 1, new Kind("memory", R.string.dock_item_memory, R.drawable.ic_reading_ram_outline)
        .sized().reads(ReadingKind.RAM)),
    /** The graphics processor's load: its card is the processor's page. */
    GPU("gpu", 1, new Kind("GPU", R.string.dock_item_gpu, R.drawable.ic_ms_speed)
        .sized().reads(ReadingKind.CPU)),
    /** The battery's charge. */
    BATTERY("battery", 1, new Kind("battery", R.string.dock_item_battery, R.drawable.ic_reading_battery_outline)
        .sized().reads(ReadingKind.BATTERY)),
    /** The weather: its glyph and the temperature. */
    WEATHER("weather", 1, new Kind("weather", R.string.dock_item_weather, R.drawable.ic_reading_cloud)
        .sized().reads(ReadingKind.WEATHER)),
    /** The mark that notifications wait. */
    NOTIFICATIONS("notifications", 1, new Kind("notifications", R.string.dock_item_notifications, R.drawable.ic_rl_bell)
        .sized().item()),
    /** The terminal's text size, stepped by a tap. */
    TEXT_SIZE("text_size", 1, new Kind("text size", R.string.dock_item_text_size, R.drawable.ic_dk_font_size_toggle)
        .item()),
    /** The time. */
    CLOCK("clock", 2, new Kind("clock", R.string.dock_item_clock, R.drawable.ic_ms_schedule)
        .sized().item()),
    /** What is playing. */
    MEDIA("media", 2, new Kind("Now playing", R.string.dock_item_media, R.drawable.ic_ms_music_note)
        .sized().reads(ReadingKind.MEDIA)),
    /**
     * The model the Assistant answers with; a tap chooses another. Offered for the Assistant's Dock alone. Its
     * saved name is one no button can have: a stored Dock may hold a button of the user's called "model".
     */
    MODEL("assistant:model", 1, new Kind("model", R.string.dock_item_model, R.drawable.ic_ms_smart_toy)
        .item()),
    /** The Assistant's cursor, or as much more of what it does as its size holds; a tap calls it, or opens what it has to show. */
    ASSISTANT("assistant:status", 1, new Kind("Assistant", R.string.dock_item_assistant, R.drawable.ic_rl_assistant)
        .sized().item());

    /**
     * What a kind is, beside its saved name and least width. Built once per constant above; read
     * through the block's own methods.
     */
    static final class Kind {
        @NonNull final String title;
        @StringRes final int name;
        @DrawableRes final int glyph;
        boolean tallAsRows;
        boolean sized;
        boolean status;
        boolean item;
        @Nullable ReadingKind page;

        Kind(@NonNull String title, @StringRes int name, @DrawableRes int glyph) {
            this.title = title;
            this.name = name;
            this.glyph = glyph;
        }

        /** As many lines tall as the Dock shows rows with the keyboard down. */
        Kind tallAsRows() {
            tallAsRows = true;
            return this;
        }

        /** One to {@link DockLimits#SIZED_ITEM_LINES} lines, showing the richest form its cells hold. */
        Kind sized() {
            sized = true;
            return this;
        }

        /** Stands once, in the Dock or in the top row. */
        Kind status() {
            status = true;
            return this;
        }

        /** A status item drawn in its own cells ({@code StatusItemCells}). */
        Kind item() {
            item = true;
            return status();
        }

        /** An item a source feeds, whose tap opens the readings card at {@code page}. */
        Kind reads(@NonNull ReadingKind page) {
            this.page = page;
            return item();
        }
    }

    /** Whether a row holding only this block takes a row of the Dock's limit: the A-Z letters' does not. */
    public boolean countsAsRow() {
        return this != AZ;
    }

    private final String mId;
    private final int mMinCells;
    @NonNull private final Kind mKind;

    DockBlock(@NonNull String id, int minCells, @NonNull Kind kind) {
        mId = id;
        mMinCells = minCells;
        mKind = kind;
    }

    /**
     * The least width the block is drawn in, in units: a twelfth of the line per least cell it had
     * on the old grid, the narrowest cell that grid had, so every saved layout stays within it. The
     * A-Z letters' is the least that still holds them folded
     * ({@link com.termux.app.launcher.az.AzFold#MIN_CELLS}).
     */
    public int leastWidth() {
        return mMinCells * DockLayout.LEAST_WIDTH;
    }

    /**
     * The width the block takes when it is added, in units: a standard item's, or its least when that
     * is wider. Where it is free, a row of apps or letters takes half the line, what plays a third and
     * the clock a quarter: narrower they hold a single icon, no title, or a time that touches both
     * ends. The editor's sheet shows each at this width.
     */
    public int addWidth() {
        switch (this) {
            case PINNED_APPS:
            case FREQUENT_APPS:
            case AZ:
                return Math.max(DockLayout.UNITS / 2, leastWidth());
            case MEDIA:
                return Math.max(DockLayout.UNITS / 3, leastWidth());
            case CLOCK:
                return Math.max(DockLayout.UNITS / 4, leastWidth());
            case MODEL:
                return Math.max(DockLayout.UNITS * 3 / 7, leastWidth());
            default:
                return Math.max(DockLayout.STANDARD_WIDTH, leastWidth());
        }
    }

    /**
     * Whether the block is a status item (the place chip, the marks, a reading, the notifications
     * mark, the text size, the clock): each stands once, in the Dock or in the top row.
     */
    public boolean isStatus() {
        return mKind.status;
    }

    /** Whether the block is a status item drawn in its own cells: a status item but the place chip and the marks. */
    public boolean isItem() {
        return mKind.item;
    }

    /** Whether the block shows a reading a source feeds: the processor, memory, graphics, battery, weather or what plays. */
    public boolean isReading() {
        return mKind.page != null;
    }

    /** The page of the readings card a tap on the block opens; null for a block with none. */
    @Nullable
    public ReadingKind page() {
        return mKind.page;
    }

    /**
     * Whether the block is a sized item (spec dock-items-by-size-2026-12-09): it takes one to
     * {@link DockLimits#SIZED_ITEM_LINES} lines and shows the richest form its cells hold.
     */
    public boolean isSized() {
        return mKind.sized;
    }

    /** Whether the block stands as many lines tall as the Dock shows rows: the Pinned apps, the Frequent apps and the place chip. */
    public boolean isTallAsRows() {
        return mKind.tallAsRows;
    }

    /** The block in an English sentence of the Dock's limits ("The clock is one row tall."). */
    @NonNull
    public String title() {
        return mKind.title;
    }

    /** The block's name as the editor shows it. */
    @StringRes
    public int nameRes() {
        return mKind.name;
    }

    /** The glyph the block's tile and its lifted face wear. */
    @DrawableRes
    public int glyphRes() {
        return mKind.glyph;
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
