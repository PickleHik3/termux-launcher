package com.termux.app.editmode.add;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.things.AddItem;

/**
 * The Layout tab's table as cells: a section's heading, then its tiles ({@link DockShelf}). Pure:
 * what a search keeps.
 */
public final class DockTable {

    private DockTable() { }

    /** The header of {@code group}. */
    @NonNull
    static Cell headerOf(@NonNull String group) {
        return new Cell(group, null);
    }

    /** The cap for {@code item}, with no header. */
    @NonNull
    static Cell cellOf(@NonNull AddItem item) {
        return new Cell(item.group, item);
    }

    /** One cell: a group's header ({@link #item} null) or a cap. */
    public static final class Cell {
        @Nullable public final String group;
        @Nullable public final AddItem item;

        private Cell(@Nullable String group, @Nullable AddItem item) {
            this.group = group;
            this.item = item;
        }

        public boolean isHeader() {
            return item == null;
        }
    }

    /** Whether {@code item} survives {@code query}: every word is in its name or in what it sends. */
    static boolean matches(@NonNull AddItem item, @Nullable String query) {
        int colon = item.key.lastIndexOf(':');
        return AddSheetPolicy.matches(query, item.label + " " + item.key.substring(colon + 1));
    }
}
